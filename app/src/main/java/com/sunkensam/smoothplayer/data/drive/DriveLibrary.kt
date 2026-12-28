package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Drive API v3 recursive scan/index over multi-selected folders. */
class DriveLibrary(context: Context, private val auth: FolioAuth,
    private val settings: () -> DriveSettings) : DriveLibrarySource {
    private val cacheFile = JsonFile(context, "drive_index.json")
    private val _index = MutableStateFlow<List<DriveFileItem>>(loadCache())
    override val index: StateFlow<List<DriveFileItem>> = _index.asStateFlow()
    private val _scan = MutableStateFlow(DriveScanState())
    override val scanState: StateFlow<DriveScanState> = _scan.asStateFlow()
    @Volatile private var scanning = false

    override suspend fun scan(force: Boolean) {
        if (scanning) return; scanning = true
        val roots = settings().selectedFolders
        if (roots.isEmpty()) { _scan.value = DriveScanState(DriveScanPhase.DONE, lastScanAtMs = System.currentTimeMillis()); scanning = false; return }
        _scan.value = DriveScanState(DriveScanPhase.SCANNING)
        try {
            val token = auth.accessToken() ?: throw IllegalStateException("Not signed in to Google Drive")
            val found = ConcurrentHashMap<String, DriveFileItem>() // dedupe by fileId (parent+child roots)
            val visited = ConcurrentHashMap.newKeySet<String>()
            val folders = AtomicInteger(0)
            coroutineScope {
                // Parallel branch listing: each root branch recurses with async children.
                roots.map { root -> async(Dispatchers.IO) {
                    walk(token, root.id, root.ancestorSegments + root.name, listOf(root.id), root.id, found, visited, folders) } }
                    .awaitAll()
            }
            val list = found.values.sortedWith(compareBy({ it.ancestorSegments.joinToString("/") }, { it.name.lowercase() }))
            _index.value = list; saveCache(list)
            _scan.value = DriveScanState(DriveScanPhase.DONE, folders.get(), list.size, System.currentTimeMillis())
        } catch (e: Exception) {
            _scan.value = DriveScanState(DriveScanPhase.ERROR, error = e.message ?: "Drive scan failed")
        } finally { scanning = false }
    }

    private suspend fun walk(token: String, folderId: String, segments: List<String>,
        chain: List<String>, rootId: String, found: ConcurrentHashMap<String, DriveFileItem>,
        visited: MutableSet<String>, folders: AtomicInteger) {
        if (!visited.add(folderId)) return
        folders.incrementAndGet()
        val children = listFolder(token, folderId)
        coroutineScope {
            val jobs = mutableListOf<Deferred<Unit>>()
            for (child in children) {
                val item = child.copy(ancestorSegments = segments, parentId = folderId,
                    parentChainIds = chain, selectedRootId = rootId)
                when {
                    item.isFolder -> jobs += async(Dispatchers.IO) {
                        walk(token, item.fileId, segments + item.name, chain + item.fileId, rootId, found, visited, folders) }
                    item.isShortcut -> { // keep marker; resolve target id, skip traversing target folder here
                        found.putIfAbsent(item.fileId, item) }
                    else -> found.putIfAbsent(item.fileId, item)
                }
            }
            jobs.awaitAll()
        }
    }

    private fun listFolder(token: String, folderId: String): List<DriveFileItem> {
        val out = mutableListOf<DriveFileItem>(); var page: String? = null
        do {
            val q = URLEncoder.encode("'$folderId' in parents and trashed = false", "UTF-8")
            val fields = URLEncoder.encode(
                "nextPageToken,files(id,name,mimeType,size,modifiedTime,md5Checksum,shortcutDetails,videoMediaMetadata)", "UTF-8")
            var url = "https://www.googleapis.com/drive/v3/files?q=$q&fields=$fields&pageSize=1000" +
                "&supportsAllDrives=true&includeItemsFromAllDrives=true&orderBy=folder,name"
            if (page != null) url += "&pageToken=${URLEncoder.encode(page, "UTF-8")}"
            val (code, body) = httpGet(url, token)
            if (code == 401) throw IllegalStateException("Drive session expired (401) — refresh and retry")
            if (code !in 200..299) throw IllegalStateException("Drive list failed ($code)")
            val obj = JSONObject(body); val arr = obj.optJSONArray("files") ?: JSONArray()
            for (i in 0 until arr.length()) { val f = arr.optJSONObject(i) ?: continue
                val vm = f.optJSONObject("videoMediaMetadata")
                out += DriveFileItem(
                    fileId = f.optString("id"), name = f.optString("name"), mime = f.optString("mimeType"),
                    sizeBytes = f.optString("size").toLongOrNull() ?: 0,
                    modifiedTimeMs = try { Instant.parse(f.optString("modifiedTime")).toEpochMilli() } catch (_: Exception) { 0 },
                    md5 = f.optString("md5Checksum").takeIf { it.isNotBlank() },
                    shortcutTargetId = f.optJSONObject("shortcutDetails")?.optString("targetId")?.takeIf { it.isNotBlank() },
                    durationMs = vm?.optString("durationMillis")?.toLongOrNull(),
                    width = vm?.optInt("width")?.takeIf { it > 0 }, height = vm?.optInt("height")?.takeIf { it > 0 }) }
            page = obj.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (page != null)
        return out
    }

    /** Folder browsing for the multi-select picker. parentId "root" = My Drive root.
     *  Returns child folders only, deduped by id, name-sorted. */
    suspend fun listFolders(parentId: String, ancestorSegments: List<String> = emptyList()): List<DriveFolderNode> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val token = auth.accessToken() ?: throw IllegalStateException("Not signed in to Google Drive")
            listFolder(token, parentId)
                .filter { it.isFolder }
                .distinctBy { it.fileId }
                .sortedBy { it.name.lowercase() }
                .map { DriveFolderNode(it.fileId, it.name, ancestorSegments) }
        }

    override suspend fun streamRequest(fileId: String): StreamRequest? {
        val token = auth.accessToken() ?: return null
        return StreamRequest(
            "https://www.googleapis.com/drive/v3/files/$fileId?alt=media&supportsAllDrives=true",
            mapOf("Authorization" to "Bearer $token"), fileId)
    }
    override suspend fun onUnauthorized(): Boolean = auth.refresh() != null

    override fun sidecarsFor(file: DriveFileItem): List<DriveFileItem> {
        val base = file.name.substringBeforeLast('.').lowercase()
        return _index.value.filter { it.isSidecar && it.parentId == file.parentId &&
            (it.name.substringBeforeLast('.').lowercase() == base ||
             it.name.lowercase().startsWith("$base.") || it.name.lowercase().startsWith("$base-")) }
    }

    private fun httpGet(url: String, token: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer $token"); connectTimeout = 15000; readTimeout = 30000 }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        return code to body
    }

    private fun saveCache(list: List<DriveFileItem>) {
        val arr = JSONArray(); list.forEach { f -> arr.put(JSONObject().apply {
            put("fileId", f.fileId); put("name", f.name); put("mime", f.mime); put("sizeBytes", f.sizeBytes)
            put("modifiedTimeMs", f.modifiedTimeMs); put("ancestorSegments", JSONArray(f.ancestorSegments))
            put("parentId", f.parentId); put("parentChainIds", JSONArray(f.parentChainIds))
            put("selectedRootId", f.selectedRootId); f.shortcutTargetId?.let { put("shortcutTargetId", it) }
            f.md5?.let { put("md5", it) }; f.durationMs?.let { put("durationMs", it) }
            f.width?.let { put("width", it) }; f.height?.let { put("height", it) } }) }
        cacheFile.write(arr)
    }
    private fun loadCache(): List<DriveFileItem> {
        val arr = cacheFile.readArray() ?: return emptyList(); val out = mutableListOf<DriveFileItem>()
        for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue
            fun strs(k: String): List<String> { val a = o.optJSONArray(k) ?: return emptyList()
                return (0 until a.length()).map { a.optString(it) } }
            out += DriveFileItem(o.optString("fileId"), o.optString("name"), o.optString("mime"),
                o.optLong("sizeBytes"), o.optLong("modifiedTimeMs"), strs("ancestorSegments"),
                o.optString("parentId"), strs("parentChainIds"), o.optString("selectedRootId"),
                o.optString("shortcutTargetId").takeIf { it.isNotBlank() },
                o.optString("md5").takeIf { it.isNotBlank() },
                if (o.has("durationMs")) o.optLong("durationMs") else null,
                if (o.has("width")) o.optInt("width") else null,
                if (o.has("height")) o.optInt("height") else null) }
        return out
    }
}
