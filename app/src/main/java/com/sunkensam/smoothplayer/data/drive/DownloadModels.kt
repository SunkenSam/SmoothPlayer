package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.flow.StateFlow

enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED }

data class DownloadRecord(
    val fileId: String, val name: String, val state: DownloadState = DownloadState.QUEUED,
    val localPath: String = "", // file path in app-specific storage
    val sizeBytes: Long = 0, val downloadedBytes: Long = 0,
    val wifiOnly: Boolean = true, val error: String? = null, val updatedAtMs: Long = 0,
    val speedBytesPerSec: Long = 0, val etaSeconds: Long = -1,
    // Grouping metadata stamped at enqueue time so completed downloads
    // club by series + season on the Home page even if the Drive index
    // is later cleared (see DownloadGrouping.kt). Empty/null on records
    // downloaded before this existed; those backfill from the index.
    val groupKey: String = "", val groupTitle: String = "",
    val season: Int? = null, val episode: Int? = null, val episodeEnd: Int? = null,
    val posterPath: String? = null, val isMovie: Boolean = false,
)

interface DownloadEngine {
    val downloads: StateFlow<List<DownloadRecord>>
    fun enqueue(file: DriveFileItem, wifiOnly: Boolean = true, meta: DownloadGroupMeta? = null)
    fun pause(fileId: String); fun resume(fileId: String); fun cancel(fileId: String)
    fun retry(fileId: String); fun delete(fileId: String)
    fun localFileFor(fileId: String): String?
}
