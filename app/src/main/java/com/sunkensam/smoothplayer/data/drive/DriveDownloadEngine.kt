package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Download engine: original-quality Drive files into app-specific storage,
 * range-resume, Wi-Fi-only gate, free-space check, md5/size integrity.
 * Records persist as JSON so states survive process death; an interrupted
 * DOWNLOADING record reloads as PAUSED with its partial file kept for resume.
 */
class DriveDownloadEngine(
    context: Context,
    private val library: DriveLibrarySource,
) : DownloadEngine {
    private val appContext = context.applicationContext
    private val dir = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "drive-downloads")
        .apply { mkdirs() }
    private val store = JsonFile(appContext, "drive_downloads.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()
    private val filesById = mutableMapOf<String, DriveFileItem>()

    private val _downloads = MutableStateFlow(loadRecords())
    override val downloads: StateFlow<List<DownloadRecord>> = _downloads.asStateFlow()

    val storageUsedBytes: Long
        get() = _downloads.value.filter { it.state == DownloadState.DONE }
            .sumOf { File(it.localPath).takeIf { f -> f.exists() }?.length() ?: 0L }

    @Synchronized
    override fun enqueue(file: DriveFileItem, wifiOnly: Boolean, meta: DownloadGroupMeta?) {
        filesById[file.fileId] = file
        val existing = _downloads.value.firstOrNull { it.fileId == file.fileId }
        if (existing?.state == DownloadState.DONE && File(existing.localPath).exists()) {
            // Already downloaded: still stamp grouping metadata if the
            // record predates it, so Home clubbing stays correct.
            if (meta != null && meta.isUsable && !existing.groupMeta.isUsable) {
                upsert(existing.withMeta(meta))
            }
            return
        }
        if (jobs[file.fileId]?.isActive == true) return
        val record = (existing ?: DownloadRecord(
            fileId = file.fileId, name = file.name,
            localPath = File(dir, "${file.fileId}-${sanitize(file.name)}").absolutePath,
            sizeBytes = file.sizeBytes,
        )).copy(
            state = DownloadState.QUEUED, wifiOnly = wifiOnly, error = null,
            sizeBytes = if (file.sizeBytes > 0) file.sizeBytes else existing?.sizeBytes ?: 0,
            updatedAtMs = System.currentTimeMillis(),
        ).let { if (meta != null && meta.isUsable) it.withMeta(meta) else it }
        upsert(record)
        jobs[file.fileId] = scope.launch { runDownload(file, record) }
    }

    @Synchronized
    override fun pause(fileId: String) {
        jobs.remove(fileId)?.cancel()
        update(fileId) { it.copy(state = DownloadState.PAUSED, updatedAtMs = System.currentTimeMillis()) }
    }

    override fun resume(fileId: String) {
        val record = _downloads.value.firstOrNull { it.fileId == fileId } ?: return
        val file = filesById[fileId] ?: library.index.value.firstOrNull { it.fileId == fileId }
            ?: DriveFileItem(fileId = fileId, name = record.name, mime = "", sizeBytes = record.sizeBytes)
        enqueue(file, record.wifiOnly)
    }

    @Synchronized
    override fun cancel(fileId: String) {
        jobs.remove(fileId)?.cancel()
        _downloads.value.firstOrNull { it.fileId == fileId }?.let { File(it.localPath).delete() }
        _downloads.value = _downloads.value.filterNot { it.fileId == fileId }
        persist()
    }

    override fun retry(fileId: String) = resume(fileId)
    @Synchronized override fun delete(fileId: String) = cancel(fileId)

    override fun localFileFor(fileId: String): String? =
        _downloads.value.firstOrNull { it.fileId == fileId && it.state == DownloadState.DONE }
            ?.localPath?.takeIf { File(it).exists() }

    private suspend fun runDownload(file: DriveFileItem, start: DownloadRecord) {
        var record = start
        try {
            if (record.wifiOnly && !onWifi()) {
                update(file.fileId) {
                    it.copy(state = DownloadState.PAUSED, error = "Waiting for Wi-Fi",
                        updatedAtMs = System.currentTimeMillis())
                }
                return
            }
            val target = File(record.localPath)
            val have = if (target.exists()) target.length() else 0L
            val remaining = (record.sizeBytes - have).coerceAtLeast(0L)
            val free = StatFs(dir.absolutePath).availableBytes
            if (record.sizeBytes > 0 && remaining > free) {
                fail(file.fileId, "Not enough free space")
                return
            }
            update(file.fileId) {
                it.copy(state = DownloadState.DOWNLOADING, downloadedBytes = have,
                    updatedAtMs = System.currentTimeMillis())
            }
            var retried401 = false
            while (true) {
                val req = library.streamRequest(file.fileId)
                    ?: run { fail(file.fileId, "Not signed in to Google Drive"); return }
                val offset = if (target.exists()) target.length() else 0L
                val conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
                    req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
                    connectTimeout = 20_000; readTimeout = 60_000
                }
                val code = conn.responseCode
                if (code == 401 && !retried401) {
                    retried401 = true
                    conn.disconnect()
                    if (library.onUnauthorized()) continue
                    fail(file.fileId, "Drive session expired"); return
                }
                if (code !in 200..299) {
                    conn.disconnect()
                    fail(file.fileId, "Download failed ($code)"); return
                }
                val append = offset > 0 && code == 206
                var written = if (append) offset else 0L
                var lastPersist = 0L; var lastBytes = written; var lastTime = System.currentTimeMillis(); var speed = 0L
                RandomAccessFile(target, "rw").use { raf ->
                    raf.seek(written)
                    if (!append) raf.setLength(0)
                    conn.inputStream.use { input ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            written += n
                            val now = System.currentTimeMillis()
                            if (now - lastPersist > 1000) {
                                lastPersist = now
                                val inst = (written - lastBytes) * 1000 / (now - lastTime).coerceAtLeast(1)
                                speed = if (speed == 0L) inst else (speed * 3 + inst) / 4
                                lastBytes = written; lastTime = now
                                val eta = if (speed > 0 && record.sizeBytes > written) (record.sizeBytes - written) / speed else -1L
                                update(file.fileId) {
                                    it.copy(downloadedBytes = written, speedBytesPerSec = speed, etaSeconds = eta, updatedAtMs = now)
                                }
                            }
                        }
                    }
                }
                conn.disconnect()
                break
            }
            val finalSize = target.length()
            if (record.sizeBytes > 0 && finalSize != record.sizeBytes) {
                fail(file.fileId, "Size mismatch ($finalSize of ${record.sizeBytes})"); return
            }
            val md5 = file.md5
            if (!md5.isNullOrBlank() && !md5Of(target).equals(md5, ignoreCase = true)) {
                target.delete()
                fail(file.fileId, "Checksum mismatch — download again"); return
            }
            record = record.copy(
                state = DownloadState.DONE, downloadedBytes = finalSize, speedBytesPerSec = 0, etaSeconds = 0,
                sizeBytes = if (record.sizeBytes > 0) record.sizeBytes else finalSize,
                error = null, updatedAtMs = System.currentTimeMillis(),
            )
            upsert(record)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            fail(file.fileId, e.message ?: "Download failed")
        } finally {
            synchronized(this) { jobs.remove(file.fileId) }
        }
    }

    private fun onWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun md5Of(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "download" }

    @Synchronized
    private fun upsert(record: DownloadRecord) {
        _downloads.value = _downloads.value.filterNot { it.fileId == record.fileId } + record
        persist()
    }

    @Synchronized
    private fun update(fileId: String, transform: (DownloadRecord) -> DownloadRecord) {
        _downloads.value = _downloads.value.map { if (it.fileId == fileId) transform(it) else it }
        persist()
    }

    private fun fail(fileId: String, message: String) {
        update(fileId) {
            it.copy(state = DownloadState.FAILED, error = message,
                updatedAtMs = System.currentTimeMillis())
        }
    }

    private fun persist() {
        val arr = JSONArray()
        _downloads.value.forEach { r ->
            arr.put(JSONObject().apply {
                put("fileId", r.fileId); put("name", r.name); put("state", r.state.name)
                put("localPath", r.localPath); put("sizeBytes", r.sizeBytes)
                put("downloadedBytes", r.downloadedBytes); put("wifiOnly", r.wifiOnly)
                r.error?.let { put("error", it) }; put("updatedAtMs", r.updatedAtMs)
                if (r.groupKey.isNotBlank()) put("groupKey", r.groupKey)
                if (r.groupTitle.isNotBlank()) put("groupTitle", r.groupTitle)
                r.season?.let { put("season", it) }
                r.episode?.let { put("episode", it) }
                r.episodeEnd?.let { put("episodeEnd", it) }
                r.posterPath?.let { put("posterPath", it) }
                if (r.isMovie) put("isMovie", true)
            })
        }
        store.write(arr)
    }

    private fun loadRecords(): List<DownloadRecord> {
        val arr = store.readArray() ?: return emptyList()
        val out = mutableListOf<DownloadRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val state = runCatching { DownloadState.valueOf(o.optString("state")) }
                .getOrDefault(DownloadState.PAUSED)
            out += DownloadRecord(
                fileId = o.optString("fileId"), name = o.optString("name"),
                state = if (state == DownloadState.DOWNLOADING || state == DownloadState.QUEUED)
                    DownloadState.PAUSED else state,
                localPath = o.optString("localPath"),
                sizeBytes = o.optLong("sizeBytes"),
                downloadedBytes = o.optLong("downloadedBytes"),
                wifiOnly = o.optBoolean("wifiOnly", true),
                error = o.optString("error").takeIf { it.isNotBlank() },
                updatedAtMs = o.optLong("updatedAtMs"),
                groupKey = o.optString("groupKey"),
                groupTitle = o.optString("groupTitle"),
                season = if (o.has("season") && !o.isNull("season")) o.optInt("season") else null,
                episode = if (o.has("episode") && !o.isNull("episode")) o.optInt("episode") else null,
                episodeEnd = if (o.has("episodeEnd") && !o.isNull("episodeEnd")) o.optInt("episodeEnd") else null,
                posterPath = o.optString("posterPath").takeIf { it.isNotBlank() },
                isMovie = o.optBoolean("isMovie", false),
            )
        }
        return out
    }
}

/** Stamp grouping metadata onto a record (Home download clubbing). */
private fun DownloadRecord.withMeta(meta: DownloadGroupMeta): DownloadRecord = copy(
    groupKey = meta.groupKey.ifBlank { groupKey },
    groupTitle = meta.title.ifBlank { groupTitle },
    season = meta.season ?: season,
    episode = meta.episode ?: episode,
    episodeEnd = meta.episodeEnd ?: episodeEnd,
    posterPath = meta.posterPath ?: posterPath,
    isMovie = meta.isMovie,
)
