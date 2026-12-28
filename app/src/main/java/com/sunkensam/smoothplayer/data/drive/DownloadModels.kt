package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.flow.StateFlow

enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED }

data class DownloadRecord(
    val fileId: String, val name: String, val state: DownloadState = DownloadState.QUEUED,
    val localPath: String = "", // file path in app-specific storage
    val sizeBytes: Long = 0, val downloadedBytes: Long = 0,
    val wifiOnly: Boolean = true, val error: String? = null, val updatedAtMs: Long = 0,
    val speedBytesPerSec: Long = 0, val etaSeconds: Long = -1,
)

interface DownloadEngine {
    val downloads: StateFlow<List<DownloadRecord>>
    fun enqueue(file: DriveFileItem, wifiOnly: Boolean = true)
    fun pause(fileId: String); fun resume(fileId: String); fun cancel(fileId: String)
    fun retry(fileId: String); fun delete(fileId: String)
    fun localFileFor(fileId: String): String?
}
