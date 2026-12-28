package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.flow.StateFlow

enum class DownloadState {
    QUEUED,
    DOWNLOADING,
    VERIFYING,
    WAITING,
    PAUSED,
    DONE,
    FAILED,
}

data class DownloadRecord(
    val fileId: String,
    val name: String,
    val state: DownloadState = DownloadState.QUEUED,
    val localPath: String = "", // final file path in app-specific storage
    val sizeBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val wifiOnly: Boolean = true,
    val error: String? = null,
    val updatedAtMs: Long = 0,
    val speedBytesPerSec: Long = 0,
    val etaSeconds: Long = -1,
    val md5Expected: String? = null,
    val queueOrder: Long = 0L,
    // Grouping metadata stamped at enqueue time so completed downloads
    // club by series + season on the Home page even if the Drive index
    // is later cleared (see DownloadGrouping.kt).
    val groupKey: String = "",
    val groupTitle: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val episodeEnd: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val isMovie: Boolean = false,
    // Offline sidecar assets saved beside the downloaded video
    val localPosterPath: String? = null,
    val localBackdropPath: String? = null,
    val localSubtitlePaths: List<String> = emptyList(),
) {
    val partPath: String get() = if (localPath.isNotBlank()) "$localPath.part" else ""
    val isActive: Boolean
        get() = state == DownloadState.QUEUED ||
            state == DownloadState.DOWNLOADING ||
            state == DownloadState.VERIFYING
}

interface DownloadEngine {
    val downloads: StateFlow<List<DownloadRecord>>
    fun enqueue(file: DriveFileItem, wifiOnly: Boolean = true, meta: DownloadGroupMeta? = null)
    fun pause(fileId: String)
    fun pauseAll() {}
    fun resumeAll() {}
    fun cancelAllActive() {}
    fun resume(fileId: String)
    fun cancel(fileId: String)
    fun retry(fileId: String)
    fun delete(fileId: String)
    fun deleteMany(fileIds: List<String>) { fileIds.forEach { delete(it) } }
    fun updateGroupMeta(fileIds: List<String>, title: String, season: Int? = null, isMovie: Boolean? = null) {}
    fun persistBackfill(metaByFileId: Map<String, DownloadGroupMeta>) {}
    fun localFileFor(fileId: String): String?
    fun localSubtitlesFor(fileId: String): List<String> = emptyList()
}
