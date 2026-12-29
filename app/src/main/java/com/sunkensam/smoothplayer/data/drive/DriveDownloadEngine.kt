package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Rebuilt Drive download engine (Phase 1):
 * - Single [Mutex] owns queue, records, and `running` map — zero duplicate writers.
 * - Parallel limit configurable 1..3 (default 2); remaining wait in episode/queue order.
 * - Exact stop(): disconnects socket to unblock read(), cancelAndJoin(), then removes from running.
 * - Writes to `.part`, verifies streaming MD5 + size, renames atomically only on success.
 * - In-memory progress flushed ~500 ms to UI, persisted to disk on state changes & every ~5 s.
 * - Auto-resumes WAITING downloads when Wi-Fi / network returns via NetworkCallback.
 * - Saves poster, backdrop, and sidecar subtitles beside the video for offline playback.
 */
class DriveDownloadEngine(
    context: Context,
    private val library: DriveLibrarySource,
    private val maxParallelProvider: () -> Int = { 2 },
) : DownloadEngine {

    private val appContext = context.applicationContext
    private val dir = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "drive-downloads")
        .apply { mkdirs() }
    private val artDir = File(dir, "art").apply { mkdirs() }
    private val subDir = File(dir, "subs").apply { mkdirs() }

    private val store = DownloadStore(JsonFile(appContext, "drive_downloads.json"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private class RunningTask(
        val task: DownloadTask,
        val job: Job,
    )

    private val running = mutableMapOf<String, RunningTask>()
    private val stoppingIds = mutableSetOf<String>()
    private val records = mutableListOf<DownloadRecord>()
    private val filesById = mutableMapOf<String, DriveFileItem>()
    private var nextQueueOrder = 1L
    private var lastDiskFlushMs = 0L
    private var lastNotifMs = 0L
    private var lastNotifSignature = ""
    private var lastProgressPublishMs = 0L
    // Coalesced async persistence: latest snapshot wins, written off-mutex.
    private val saveMutex = Mutex()
    @Volatile private var pendingSave: List<DownloadRecord>? = null

    private val _downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
    override val downloads: StateFlow<List<DownloadRecord>> = _downloads.asStateFlow()

    val storageUsedBytes: Long
        get() = _downloads.value
            .filter { it.state == DownloadState.DONE }
            .sumOf { File(it.localPath).takeIf { f -> f.exists() }?.length() ?: 0L }

    val availableStorageBytes: Long
        get() = try {
            StatFs(dir.absolutePath).availableBytes
        } catch (_: Throwable) {
            Long.MAX_VALUE
        }

    init {
        val loaded = store.load()
        records.addAll(loaded)
        nextQueueOrder = (loaded.maxOfOrNull { it.queueOrder } ?: 0L) + 1L
        publish(persist = false)
        registerNetworkCallback()
        if (loaded.any { it.state == DownloadState.QUEUED || it.state == DownloadState.WAITING }) {
            kickQueue()
        }
    }

    override fun enqueue(file: DriveFileItem, wifiOnly: Boolean, meta: DownloadGroupMeta?) {
        scope.launch {
            mutex.withLock {
                filesById[file.fileId] = file
                val idx = records.indexOfFirst { it.fileId == file.fileId }
                val existing = if (idx >= 0) records[idx] else null
                if (existing?.state == DownloadState.DONE && File(existing.localPath).exists()) {
                    if (meta != null && meta.isUsable && (!existing.groupMeta.isUsable || existing.backdropPath == null)) {
                        records[idx] = existing.withMeta(meta)
                        publish(persist = true)
                    }
                    return@withLock
                }
                val order = existing?.queueOrder ?: nextQueueOrder++
                val base = existing ?: DownloadRecord(
                    fileId = file.fileId,
                    name = file.name,
                    localPath = File(dir, "${file.fileId}-${sanitize(file.name)}").absolutePath,
                    sizeBytes = file.sizeBytes,
                    md5Expected = file.md5,
                    queueOrder = order,
                )
                val next = base.copy(
                    state = if (running.containsKey(file.fileId)) base.state else DownloadState.QUEUED,
                    wifiOnly = wifiOnly,
                    error = null,
                    sizeBytes = if (file.sizeBytes > 0L) file.sizeBytes else base.sizeBytes,
                    md5Expected = file.md5 ?: base.md5Expected,
                    queueOrder = order,
                    updatedAtMs = System.currentTimeMillis(),
                ).let { if (meta != null && meta.isUsable) it.withMeta(meta) else it }
                if (idx >= 0) records[idx] = next else records.add(next)
                publish(persist = true)
                scheduleNextLocked()
            }
        }
    }

    override fun pause(fileId: String) {
        scope.launch {
            mutex.withLock {
                updateLocked(fileId) {
                    it.copy(
                        state = DownloadState.PAUSED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        error = null,
                        updatedAtMs = System.currentTimeMillis(),
                    )
                }
                publish(persist = true)
            }
            stopSafely(fileId, reschedule = false)
            mutex.withLock {
                scheduleNextLocked()
                updateBackgroundServiceLocked()
            }
        }
    }

    override fun pauseAll() {
        scope.launch {
            val ids = mutex.withLock {
                for (i in records.indices) {
                    val r = records[i]
                    if (r.isActive || r.state == DownloadState.WAITING) {
                        records[i] = r.copy(
                            state = DownloadState.PAUSED,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    }
                }
                publish(persist = true)
                running.keys.toList()
            }
            ids.forEach { stopSafely(it, reschedule = false) }
            // Keep the paused notification (Resume/Cancel) instead of
            // stopping the service outright.
            mutex.withLock { updateBackgroundServiceLocked() }
        }
    }

    fun pauseAllForSystem() {
        scope.launch {
            val ids = mutex.withLock {
                for (i in records.indices) {
                    val r = records[i]
                    if (r.state == DownloadState.DOWNLOADING || r.state == DownloadState.VERIFYING) {
                        records[i] = r.copy(
                            state = DownloadState.QUEUED,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    }
                }
                publish(persist = true)
                running.keys.toList()
            }
            ids.forEach { stopSafely(it, reschedule = false) }
        }
    }

    override fun resumeAll() {
        scope.launch {
            mutex.withLock {
                var changed = false
                for (i in records.indices) {
                    val r = records[i]
                    if (r.state == DownloadState.PAUSED || r.state == DownloadState.WAITING) {
                        records[i] = r.copy(
                            state = DownloadState.QUEUED,
                            error = null,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                        changed = true
                    }
                }
                if (changed) publish(persist = true)
                scheduleNextLocked()
            }
        }
    }

    override fun cancelAllActive() {
        scope.launch {
            val ids = mutex.withLock {
                records.filter { it.isActive || it.state == DownloadState.WAITING ||
                    it.state == DownloadState.PAUSED }.map { it.fileId }
            }
            ids.forEach { cancel(it) }
        }
    }

    override fun resume(fileId: String) {
        scope.launch {
            mutex.withLock {
                val idx = records.indexOfFirst { it.fileId == fileId }
                if (idx < 0) return@withLock
                val rec = records[idx]
                if (rec.state == DownloadState.DONE && File(rec.localPath).exists()) return@withLock
                if (running.containsKey(fileId)) return@withLock
                records[idx] = rec.copy(
                    state = DownloadState.QUEUED,
                    error = null,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    updatedAtMs = System.currentTimeMillis(),
                )
                publish(persist = true)
                scheduleNextLocked()
            }
        }
    }

    override fun retry(fileId: String) = resume(fileId)

    override fun cancel(fileId: String) {
        scope.launch {
            val removed = mutex.withLock {
                val r = records.firstOrNull { it.fileId == fileId }
                records.removeAll { it.fileId == fileId }
                stoppingIds.add(fileId)
                publish(persist = true)
                r
            }
            stopSafely(fileId, reschedule = false, keepStopping = true)
            removed?.let { deleteFilesFor(it) }
            dir.listFiles { f -> f.name.startsWith("$fileId-") }.orEmpty()
                .forEach { try { it.delete() } catch (_: Throwable) {} }
            mutex.withLock {
                stoppingIds.remove(fileId)
                scheduleNextLocked()
                updateBackgroundServiceLocked()
            }
        }
    }

    override fun delete(fileId: String) = cancel(fileId)

    override fun deleteMany(fileIds: List<String>) {
        if (fileIds.isEmpty()) return
        val idSet = fileIds.toSet()
        scope.launch {
            val removed = mutex.withLock {
                val r = records.filter { it.fileId in idSet }
                records.removeAll { it.fileId in idSet }
                stoppingIds.addAll(idSet)
                publish(persist = true)
                r
            }
            idSet.forEach { stopSafely(it, reschedule = false, keepStopping = true) }
            removed.forEach { deleteFilesFor(it) }
            mutex.withLock {
                stoppingIds.removeAll(idSet)
                scheduleNextLocked()
                updateBackgroundServiceLocked()
            }
        }
    }

    override fun updateGroupMeta(fileIds: List<String>, title: String, season: Int?, isMovie: Boolean?) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        val idSet = fileIds.toSet()
        scope.launch {
            mutex.withLock {
                val newKey = "manual:${cleanTitle.lowercase().replace(Regex("[^a-z0-9]+"), "-")}"
                for (i in records.indices) {
                    val r = records[i]
                    if (r.fileId in idSet) {
                        records[i] = r.copy(
                            groupKey = newKey,
                            groupTitle = cleanTitle,
                            season = season ?: r.season,
                            isMovie = isMovie ?: r.isMovie,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                    }
                }
                publish(persist = true)
            }
        }
    }

    override fun persistBackfill(metaByFileId: Map<String, DownloadGroupMeta>) {
        if (metaByFileId.isEmpty()) return
        scope.launch {
            mutex.withLock {
                var changed = false
                for (i in records.indices) {
                    val r = records[i]
                    if (r.state != DownloadState.DONE) continue
                    if (r.groupKey.isNotBlank() && r.groupTitle.isNotBlank()) continue
                    val meta = metaByFileId[r.fileId] ?: continue
                    if (!meta.isUsable) continue
                    records[i] = r.withMeta(meta)
                    changed = true
                }
                if (changed) publish(persist = true)
            }
        }
    }

    override fun localFileFor(fileId: String): String? =
        _downloads.value
            .firstOrNull { it.fileId == fileId && it.state == DownloadState.DONE }
            ?.localPath
            ?.takeIf { File(it).exists() }

    override fun localSubtitlesFor(fileId: String): List<String> =
        _downloads.value
            .firstOrNull { it.fileId == fileId && it.state == DownloadState.DONE }
            ?.localSubtitlePaths
            ?.filter { File(it).exists() }
            .orEmpty()

    fun kickQueue() {
        scope.launch {
            mutex.withLock {
                var changed = false
                for (i in records.indices) {
                    val r = records[i]
                    if (r.state == DownloadState.WAITING && canUseNetwork(r.wifiOnly)) {
                        records[i] = r.copy(state = DownloadState.QUEUED, error = null)
                        changed = true
                    }
                }
                scheduleNextLocked()
                if (changed) publish(persist = false)
            }
        }
    }

    /**
     * Exact safe stop sequence (deadlock-free):
     * 1) remove from running & mark stopping inside mutex
     * 2) disconnect HTTP socket to wake blocked read(), cancelAndJoin outside mutex
     * 3) optionally unmark stopping inside mutex and reschedule queue
     */
    private suspend fun stopSafely(
        fileId: String,
        reschedule: Boolean = true,
        keepStopping: Boolean = false,
    ) {
        val entry = mutex.withLock {
            val e = running.remove(fileId) ?: return
            stoppingIds.add(fileId)
            e
        }
        entry.task.disconnectForStop()
        try {
            entry.job.cancelAndJoin()
        } catch (_: Throwable) {}
        mutex.withLock {
            if (!keepStopping) stoppingIds.remove(fileId)
            if (reschedule) scheduleNextLocked()
        }
    }

    private fun scheduleNextLocked() {
        val limit = maxParallelProvider().coerceIn(1, 3)
        while (running.size < limit) {
            val nextIdx = records
                .withIndex()
                .filter { (_, r) ->
                    r.state == DownloadState.QUEUED &&
                        !running.containsKey(r.fileId) &&
                        r.fileId !in stoppingIds
                }
                .minByOrNull { (_, r) -> r.queueOrder }
                ?.index ?: break
            val rec = records[nextIdx]
            if (!canUseNetwork(rec.wifiOnly)) {
                records[nextIdx] = rec.copy(
                    state = DownloadState.WAITING,
                    error = if (rec.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection",
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    updatedAtMs = System.currentTimeMillis(),
                )
                continue
            }
            val started = rec.copy(
                state = DownloadState.DOWNLOADING,
                error = null,
                updatedAtMs = System.currentTimeMillis(),
            )
            records[nextIdx] = started
            launchTaskLocked(started)
        }
        updateBackgroundServiceLocked()
    }

    private fun launchTaskLocked(record: DownloadRecord) {
        val task = DownloadTask(
            record = record,
            requestProvider = { library.streamRequest(record.fileId) },
            onUnauthorized = { library.onUnauthorized() },
            canUseNetwork = { wifiOnly -> canUseNetwork(wifiOnly) },
            availableBytes = { availableStorageBytes },
            onProgress = { bytes, speed, eta, totalSize ->
                scope.launch {
                    mutex.withLock {
                        // Only update if this task is still the active owner
                        if (running[record.fileId]?.job?.isActive != true) return@withLock
                        updateLocked(record.fileId) {
                            if (it.state != DownloadState.DOWNLOADING) it
                            else it.copy(
                                downloadedBytes = bytes,
                                sizeBytes = if (totalSize > 0L) totalSize else it.sizeBytes,
                                speedBytesPerSec = speed,
                                etaSeconds = eta,
                            )
                        }
                        val now = System.currentTimeMillis()
                        val needDisk = now - lastDiskFlushMs >= 5_000L
                        if (needDisk) lastDiskFlushMs = now
                        // Throttle UI emissions: progress ticks arrive every
                        // 450ms per task and collectors sit at the root of
                        // composition, so unthrottled publishes recompose
                        // the whole app several times a second.
                        if (needDisk || now - lastProgressPublishMs >= 1_000L) {
                            lastProgressPublishMs = now
                            publish(persist = needDisk)
                        }
                        if (now - lastNotifMs >= 1_000L) {
                            lastNotifMs = now
                            updateBackgroundServiceLocked()
                        }
                    }
                }
            },
            onVerifying = {
                scope.launch {
                    mutex.withLock {
                        if (running[record.fileId]?.job?.isActive != true) return@withLock
                        updateLocked(record.fileId) {
                            it.copy(state = DownloadState.VERIFYING, speedBytesPerSec = 0L, etaSeconds = -1L)
                        }
                        publish(persist = true)
                    }
                }
            },
        )

        val job = scope.launch {
            val result = task.run()
            mutex.withLock {
                // Guard against stale task touching newer job or cancelled record
                val currentRunning = running[record.fileId]
                if (currentRunning?.task !== task) return@withLock
                running.remove(record.fileId)

                val existsIdx = records.indexOfFirst { it.fileId == record.fileId }
                if (existsIdx < 0) {
                    // Cancelled while finishing — never re-add!
                    scheduleNextLocked()
                    publish(persist = true)
                    return@withLock
                }

                when (result) {
                    is DownloadTask.Result.Done -> {
                        val cur = records[existsIdx]
                        records[existsIdx] = cur.copy(
                            state = DownloadState.DONE,
                            downloadedBytes = result.finalBytes,
                            sizeBytes = if (cur.sizeBytes > 0L) cur.sizeBytes else result.finalBytes,
                            speedBytesPerSec = 0L,
                            etaSeconds = 0L,
                            error = null,
                            updatedAtMs = System.currentTimeMillis(),
                        )
                        // Download poster, backdrop, and sidecar subtitles for offline use.
                        // Capture the record now: existsIdx may shift before
                        // the coroutine runs (cancel/delete), which used to
                        // fetch for the wrong record or crash the app.
                        val doneRecord = records[existsIdx]
                        DownloadService.notifyComplete(
                            appContext,
                            doneRecord.fileId,
                            doneRecord.groupTitle.ifBlank { doneRecord.name },
                        )
                        scope.launch(Dispatchers.IO) {
                            fetchOfflineAssets(doneRecord)
                        }
                    }
                    is DownloadTask.Result.Waiting -> {
                        val cur = records[existsIdx]
                        if (cur.state != DownloadState.PAUSED) {
                            records[existsIdx] = cur.copy(
                                state = DownloadState.WAITING,
                                downloadedBytes = result.downloadedBytes,
                                speedBytesPerSec = 0L,
                                etaSeconds = -1L,
                                error = result.reason,
                                updatedAtMs = System.currentTimeMillis(),
                            )
                        }
                    }
                    is DownloadTask.Result.Failed -> {
                        val cur = records[existsIdx]
                        if (cur.state != DownloadState.PAUSED) {
                            DownloadService.notifyFailed(
                                appContext,
                                cur.fileId,
                                cur.groupTitle.ifBlank { cur.name },
                                result.reason,
                            )
                            records[existsIdx] = cur.copy(
                                state = DownloadState.FAILED,
                                downloadedBytes = result.downloadedBytes,
                                speedBytesPerSec = 0L,
                                etaSeconds = -1L,
                                error = result.reason,
                                updatedAtMs = System.currentTimeMillis(),
                            )
                        }
                    }
                    DownloadTask.Result.Cancelled -> Unit
                }
                publish(persist = true)
                scheduleNextLocked()
            }
        }
        running[record.fileId] = RunningTask(task, job)
    }

    private suspend fun fetchOfflineAssets(record: DownloadRecord) {
        var posterLocal = record.localPosterPath
        var backdropLocal = record.localBackdropPath
        val subPaths = mutableListOf<String>()
        subPaths.addAll(record.localSubtitlePaths.filter { File(it).exists() })

        // Cache TMDB poster & backdrop beside downloaded media
        val posterUrl = TmdbImages.posterUrl(record.posterPath)
        if (posterUrl != null && (posterLocal == null || !File(posterLocal).exists())) {
            val dest = File(artDir, "poster_${record.fileId}.jpg")
            if (downloadSmallFile(posterUrl, dest, null)) posterLocal = dest.absolutePath
        }
        val backdropUrl = TmdbImages.backdropUrl(record.backdropPath)
        if (backdropUrl != null && (backdropLocal == null || !File(backdropLocal).exists())) {
            val dest = File(artDir, "backdrop_${record.fileId}.jpg")
            if (downloadSmallFile(backdropUrl, dest, null)) backdropLocal = dest.absolutePath
        }

        // Save matching Drive subtitle sidecars beside video for offline playback
        val driveFile = filesById[record.fileId] ?: library.index.value.firstOrNull { it.fileId == record.fileId }
        if (driveFile != null) {
            val sidecars = library.sidecarsFor(driveFile).filter {
                it.name.substringAfterLast('.', "").lowercase() in setOf("srt", "ass", "ssa", "vtt", "sub")
            }
            for (sub in sidecars) {
                val dest = File(subDir, "${record.fileId}-${sanitize(sub.name)}")
                if (dest.exists() && dest.length() > 0L) {
                    if (dest.absolutePath !in subPaths) subPaths += dest.absolutePath
                    continue
                }
                val req = library.streamRequest(sub.fileId) ?: continue
                if (downloadSmallFile(req.url, dest, req.headers)) {
                    subPaths += dest.absolutePath
                }
            }
        }

        mutex.withLock {
            val idx = records.indexOfFirst { it.fileId == record.fileId }
            if (idx >= 0) {
                records[idx] = records[idx].copy(
                    localPosterPath = posterLocal,
                    localBackdropPath = backdropLocal,
                    localSubtitlePaths = subPaths.distinct(),
                )
                publish(persist = true)
            }
        }
    }

    private fun downloadSmallFile(url: String, dest: File, headers: Map<String, String>?): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                headers?.forEach { (k, v) -> setRequestProperty(k, v) }
                setRequestProperty("Accept-Encoding", "identity")
                connectTimeout = 12_000
                readTimeout = 20_000
            }
            if (conn.responseCode in 200..299) {
                val tmp = File(dest.parentFile, "${dest.name}.${System.nanoTime()}.tmp")
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                }
                if (tmp.length() > 0L) {
                    tmp.renameTo(dest)
                    true
                } else {
                    tmp.delete()
                    false
                }
            } else false
        } catch (_: Throwable) {
            false
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {}
        }
    }

    private fun deleteFilesFor(record: DownloadRecord) {
        try { File(record.localPath).delete() } catch (_: Throwable) {}
        try { File(record.partPath).delete() } catch (_: Throwable) {}
        record.localPosterPath?.let { try { File(it).delete() } catch (_: Throwable) {} }
        record.localBackdropPath?.let { try { File(it).delete() } catch (_: Throwable) {} }
        record.localSubtitlePaths.forEach { try { File(it).delete() } catch (_: Throwable) {} }
    }

    private fun updateLocked(fileId: String, transform: (DownloadRecord) -> DownloadRecord) {
        val idx = records.indexOfFirst { it.fileId == fileId }
        if (idx >= 0) records[idx] = transform(records[idx])
    }

    private fun publish(persist: Boolean) {
        val snapshot = records.toList()
        _downloads.value = snapshot
        if (persist) {
            lastDiskFlushMs = System.currentTimeMillis()
            // Write off the engine mutex, coalescing bursts (e.g. season
            // enqueue) into the latest snapshot only.
            pendingSave = snapshot
            scope.launch {
                saveMutex.withLock {
                    val toSave = pendingSave ?: return@withLock
                    pendingSave = null
                    store.save(toSave)
                }
            }
        }
    }

    private fun updateBackgroundServiceLocked() {
        // Active + paused/waiting all keep the YouTube-style notification so
        // background state stays visible and controllable.
        val visible = records.filter {
            it.isActive || it.state == DownloadState.PAUSED || it.state == DownloadState.WAITING
        }
        if (visible.isEmpty()) {
            lastNotifSignature = ""
            DownloadService.stop(appContext)
            return
        }
        val active = visible.filter { it.isActive }
        val paused = active.isEmpty()
        val counted = if (paused) visible else active
        val totalBytes = counted.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val doneBytes = counted.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
        val pct = if (totalBytes > 0L) ((doneBytes * 100L) / totalBytes).toInt() else 0
        val totalSpeed = active.sumOf {
            if (it.state == DownloadState.DOWNLOADING) it.speedBytesPerSec else 0L
        }
        val eta = if (totalSpeed > 0L && totalBytes > doneBytes) {
            (totalBytes - doneBytes) / totalSpeed
        } else -1L
        val first = counted.firstOrNull { it.state == DownloadState.DOWNLOADING } ?: counted.first()
        val title = first.groupTitle.ifBlank { first.name }
        // Notify at most on percent/state/count change (engine also caps
        // progress-driven calls to ~1/sec).
        val signature = "${counted.size}|$pct|$paused|${first.fileId}|${first.state}"
        if (signature == lastNotifSignature) return
        lastNotifSignature = signature
        DownloadService.update(
            context = appContext,
            activeCount = counted.size,
            title = title,
            percent = pct,
            downloadedBytes = doneBytes,
            totalBytes = totalBytes,
            speedBytesPerSec = totalSpeed,
            etaSeconds = eta,
            paused = paused,
            fileId = first.fileId,
        )
    }

    private fun registerNetworkCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                req,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        kickQueue()
                    }
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                        ) {
                            kickQueue()
                        }
                    }
                },
            )
        } catch (_: Throwable) {}
    }

    private fun canUseNetwork(wifiOnly: Boolean): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false
        return if (wifiOnly) {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } else true
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "download" }

}

private fun DownloadRecord.withMeta(meta: DownloadGroupMeta): DownloadRecord = copy(
    groupKey = meta.groupKey.ifBlank { groupKey },
    groupTitle = meta.title.ifBlank { groupTitle },
    season = meta.season ?: season,
    episode = meta.episode ?: episode,
    episodeEnd = meta.episodeEnd ?: episodeEnd,
    posterPath = meta.posterPath ?: posterPath,
    backdropPath = meta.backdropPath ?: backdropPath,
    isMovie = meta.isMovie,
)
