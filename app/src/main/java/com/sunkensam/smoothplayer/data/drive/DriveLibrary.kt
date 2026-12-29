package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Drive API v3 recursive scan/index over multi-selected folders. */
class DriveLibrary(context: Context, private val auth: FolioAuth,
    private val settings: () -> DriveSettings) : DriveLibrarySource {
    private val appContext = context.applicationContext
    private val cacheFile = JsonFile(context, "drive_index.json")
    private val _index = MutableStateFlow<List<DriveFileItem>>(loadCache())
    override val index: StateFlow<List<DriveFileItem>> = _index.asStateFlow()
    private val _scan = MutableStateFlow(DriveScanState())
    override val scanState: StateFlow<DriveScanState> = _scan.asStateFlow()
    // Scans run in this library-owned scope, never in a composition scope:
    // leaving the Drive tab used to cancel the scan and surface
    // "The coroutine scope left the composition" as a red error banner.
    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = kotlinx.coroutines.sync.Mutex()
    private var scanJob: Job? = null
    private var pendingForceScan = false

    override suspend fun scan(force: Boolean) {
        val job = scanMutex.withLock {
            val active = scanJob?.takeIf { it.isActive }
            if (active != null) {
                // Coalesce: a forced rescan queues exactly one more run.
                if (force) pendingForceScan = true
                active
            } else {
                scanScope.launch { runScanLoop() }.also { scanJob = it }
            }
        }
        // Awaiting a job owned by scanScope: caller cancellation (leaving
        // composition) does not cancel the scan itself.
        job.join()
    }

    private suspend fun runScanLoop() {
        do {
            scanMutex.withLock { pendingForceScan = false }
            doScan()
        } while (scanMutex.withLock { pendingForceScan })
    }

    private suspend fun doScan() {
        val previous = _scan.value
        val roots = settings().selectedFolders
        if (roots.isEmpty()) {
            _index.value = emptyList(); saveCache(emptyList())
            _scan.value = DriveScanState(DriveScanPhase.DONE, 0, 0, previous.lastScanAtMs)
            DriveScanNotification.cancelScanning(appContext)
            return
        }
        _scan.value = DriveScanState(
            DriveScanPhase.SCANNING,
            lastScanAtMs = previous.lastScanAtMs,
        )
        DriveScanNotification.showScanning(appContext, 0, 0)
        try {
            var token = auth.accessToken()
                ?: throw IllegalStateException("Not signed in to Google Drive")
            val found = ConcurrentHashMap<String, DriveFileItem>() // dedupe by fileId (parent+child roots)
            val visited = ConcurrentHashMap.newKeySet<String>()
            val folders = AtomicInteger(0)
            val semaphore = Semaphore(6)
            val lastProgressMs = java.util.concurrent.atomic.AtomicLong(0L)
            val onProgress: () -> Unit = {
                val now = System.currentTimeMillis()
                val last = lastProgressMs.get()
                if (now - last >= 500L && lastProgressMs.compareAndSet(last, now)) {
                    _scan.value = DriveScanState(
                        DriveScanPhase.SCANNING, folders.get(), found.size,
                        previous.lastScanAtMs,
                    )
                    DriveScanNotification.showScanning(appContext, folders.get(), found.size)
                }
            }
            try {
                coroutineScope {
                    // Parallel branch listing capped to 4 concurrent folder requests.
                    roots.map { root -> async(Dispatchers.IO) {
                        walk(token, root.id, root.ancestorSegments + root.name, listOf(root.id), root.id, found, visited, folders, semaphore, onProgress) } }
                        .awaitAll()
                }
            } catch (e: DriveUnauthorizedException) {
                // Token expired mid-scan: refresh once and redo the walk.
                token = auth.refresh(force = true)
                    ?: throw IllegalStateException("Drive session expired — sign in again")
                found.clear(); visited.clear(); folders.set(0)
                coroutineScope {
                    roots.map { root -> async(Dispatchers.IO) {
                        walk(token, root.id, root.ancestorSegments + root.name, listOf(root.id), root.id, found, visited, folders, semaphore, onProgress) } }
                        .awaitAll()
                }
            }
            val list = found.values.sortedWith(compareBy({ it.ancestorSegments.joinToString("/") }, { it.name.lowercase() }))
            _index.value = list; saveCache(list)
            _scan.value = DriveScanState(DriveScanPhase.DONE, folders.get(), list.size, System.currentTimeMillis())
            DriveScanNotification.showDone(appContext, folders.get(), list.size)
        } catch (e: CancellationException) {
            _scan.value = DriveScanState(DriveScanPhase.IDLE, lastScanAtMs = previous.lastScanAtMs)
            DriveScanNotification.cancelScanning(appContext)
            throw e
        } catch (e: Exception) {
            val friendly = friendlyScanError(e)
            _scan.value = DriveScanState(
                DriveScanPhase.ERROR,
                lastScanAtMs = previous.lastScanAtMs,
                error = friendly,
            )
            DriveScanNotification.showError(appContext, friendly)
        }
    }

    /** Never show raw exception text (hostnames, HTTP codes) to the user. */
    private fun friendlyScanError(e: Exception): String = when {
        e is IOException -> "Couldn't reach Google Drive — check your connection and retry"
        e.message?.contains("Not signed in") == true -> "Not signed in to Google Drive"
        e.message?.contains("session expired") == true ->
            "Drive session expired — sign in again from Drive settings"
        else -> "Drive scan failed — pull to retry or check Drive settings"
    }

    private class DriveUnauthorizedException : Exception("unauthorized")

    private suspend fun walk(token: String, folderId: String, segments: List<String>,
        chain: List<String>, rootId: String, found: ConcurrentHashMap<String, DriveFileItem>,
        visited: MutableSet<String>, folders: AtomicInteger, semaphore: Semaphore,
        onProgress: () -> Unit = {}) {
        if (!visited.add(folderId)) return
        folders.incrementAndGet()
        onProgress()
        val children = semaphore.withPermit { listFolder(token, folderId) }
        coroutineScope {
            val jobs = mutableListOf<Deferred<Unit>>()
            for (child in children) {
                val item = child.copy(ancestorSegments = segments, parentId = folderId,
                    parentChainIds = chain, selectedRootId = rootId)
                when {
                    item.isFolder -> jobs += async(Dispatchers.IO) {
                        walk(token, item.fileId, segments + item.name, chain + item.fileId, rootId, found, visited, folders, semaphore, onProgress) }
                    item.isShortcut -> {
                        // Traverse shortcut folders (v3.0.1 dropped their
                        // contents entirely), but attribute items to the
                        // shortcut's parent segments — not segments+name —
                        // so a shortcut season folder clubs into the parent
                        // show instead of splitting into its own card.
                        val targetId = item.shortcutTargetId
                        if (targetId != null && item.shortcutTargetMime == FOLDER_MIME) {
                            jobs += async(Dispatchers.IO) {
                                walk(token, targetId, segments, chain + targetId, rootId, found, visited, folders, semaphore, onProgress)
                            }
                        } else {
                            found.putIfAbsent(item.fileId, item)
                        }
                    }
                    else -> found.putIfAbsent(item.fileId, item)
                }
            }
            jobs.awaitAll()
        }
    }

    private suspend fun listFolder(token: String, folderId: String): List<DriveFileItem> {
        val out = mutableListOf<DriveFileItem>(); var page: String? = null
        do {
            val q = URLEncoder.encode("'$folderId' in parents and trashed = false", "UTF-8")
            val fields = URLEncoder.encode(
                "nextPageToken,files(id,name,mimeType,size,modifiedTime,md5Checksum,shortcutDetails,videoMediaMetadata)", "UTF-8")
            var url = "https://www.googleapis.com/drive/v3/files?q=$q&fields=$fields&pageSize=1000" +
                "&supportsAllDrives=true&includeItemsFromAllDrives=true"
            if (page != null) url += "&pageToken=${URLEncoder.encode(page, "UTF-8")}"
            val (code, body) = httpGetWithRetry(url, token)
            if (code == 401) throw DriveUnauthorizedException()
            if (code !in 200..299) throw IllegalStateException("Drive list failed ($code)")
            val obj = JSONObject(body); val arr = obj.optJSONArray("files") ?: JSONArray()
            for (i in 0 until arr.length()) { val f = arr.optJSONObject(i) ?: continue
                val vm = f.optJSONObject("videoMediaMetadata")
                val shortcut = f.optJSONObject("shortcutDetails")
                val targetId = shortcut?.optString("targetId")?.takeIf { it.isNotBlank() }
                val targetMime = shortcut?.optString("targetMimeType")?.takeIf { it.isNotBlank() }
                out += DriveFileItem(
                    fileId = f.optString("id"), name = f.optString("name"), mime = f.optString("mimeType"),
                    sizeBytes = f.optString("size").toLongOrNull() ?: 0,
                    modifiedTimeMs = try { Instant.parse(f.optString("modifiedTime")).toEpochMilli() } catch (_: Exception) { 0 },
                    md5 = f.optString("md5Checksum").takeIf { it.isNotBlank() },
                    shortcutTargetId = targetId,
                    shortcutTargetMime = targetMime,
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
            var token = auth.accessToken() ?: throw IllegalStateException("Not signed in to Google Drive")
            val children = try {
                listFolder(token, parentId)
            } catch (_: DriveUnauthorizedException) {
                token = auth.refresh(force = true)
                    ?: throw IllegalStateException("Drive session expired — sign in again")
                listFolder(token, parentId)
            }
            children
                .filter { it.isFolder }
                .distinctBy { it.fileId }
                .sortedBy { it.name.lowercase() }
                .map { DriveFolderNode(it.fileId, it.name, ancestorSegments) }
        }

    override suspend fun streamRequest(fileId: String): StreamRequest? {
        val token = auth.accessToken() ?: return null
        return StreamRequest(
            "https://www.googleapis.com/drive/v3/files/$fileId?alt=media&supportsAllDrives=true",
            mapOf("Authorization" to "Bearer $token", "Accept-Encoding" to "identity"), fileId)
    }
    override suspend fun onUnauthorized(): Boolean = auth.refresh(force = true) != null

    override fun sidecarsFor(file: DriveFileItem): List<DriveFileItem> {
        val base = file.name.substringBeforeLast('.').lowercase()
        return _index.value.filter { it.isSidecar && it.parentId == file.parentId &&
            (it.name.substringBeforeLast('.').lowercase() == base ||
             it.name.lowercase().startsWith("$base.") || it.name.lowercase().startsWith("$base-")) }
    }

    private suspend fun httpGetWithRetry(url: String, token: String): Pair<Int, String> {
        var lastError: Exception? = null
        var attempt = 0
        while (attempt < 3) {
            attempt++
            try {
                val res = httpGet(url, token)
                val code = res.first
                if (code == 429 || code in 500..599) {
                    if (attempt < 3) {
                        delay(500L * (1L shl (attempt - 1)))
                        continue
                    }
                }
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < 3) delay(500L * (1L shl (attempt - 1)))
            }
        }
        throw lastError ?: IOException("Drive request failed after retries")
    }

    private fun httpGet(url: String, token: String): Pair<Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 15000
                readTimeout = 30000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveCache(list: List<DriveFileItem>) {
        val arr = JSONArray(); list.forEach { f -> arr.put(JSONObject().apply {
            put("fileId", f.fileId); put("name", f.name); put("mime", f.mime); put("sizeBytes", f.sizeBytes)
            put("modifiedTimeMs", f.modifiedTimeMs); put("ancestorSegments", JSONArray(f.ancestorSegments))
            put("parentId", f.parentId); put("parentChainIds", JSONArray(f.parentChainIds))
            put("selectedRootId", f.selectedRootId); f.shortcutTargetId?.let { put("shortcutTargetId", it) }
            f.shortcutTargetMime?.let { put("shortcutTargetMime", it) }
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
                if (o.has("durationMs") && !o.isNull("durationMs")) o.optLong("durationMs") else null,
                if (o.has("width") && !o.isNull("width")) o.optInt("width") else null,
                if (o.has("height") && !o.isNull("height")) o.optInt("height") else null,
                o.optString("shortcutTargetMime").takeIf { it.isNotBlank() }) }
        return out
    }

    companion object {
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
