package com.sunkensam.smoothplayer.data.drive

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistence layer for [DownloadRecord] backed by `drive_downloads.json`.
 * Backward compatible with v2.3.2 records:
 * - finished DONE files are preserved untouched
 * - interrupted DOWNLOADING/QUEUED/VERIFYING records reload as QUEUED so they
 *   resume automatically after process death
 * - manually PAUSED records stay PAUSED
 */
class DownloadStore(private val file: JsonFile) {

    fun load(): List<DownloadRecord> {
        val arr = file.readArray() ?: return emptyList()
        val out = mutableListOf<DownloadRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawState = runCatching { DownloadState.valueOf(o.optString("state")) }
                .getOrDefault(DownloadState.PAUSED)
            val restoredState = when (rawState) {
                DownloadState.DOWNLOADING,
                DownloadState.VERIFYING,
                DownloadState.QUEUED,
                -> DownloadState.QUEUED
                else -> rawState
            }
            val localPath = o.optString("localPath")
            val subs = mutableListOf<String>()
            o.optJSONArray("localSubtitlePaths")?.let { sArr ->
                for (j in 0 until sArr.length()) {
                    val p = sArr.optString(j)
                    if (p.isNotBlank()) subs += p
                }
            }
            val fileId = o.optString("fileId")
            if (fileId.isBlank()) continue
            val downloaded = when {
                restoredState == DownloadState.DONE -> o.optLong("downloadedBytes")
                localPath.isNotBlank() && File("$localPath.part").exists() -> File("$localPath.part").length()
                localPath.isNotBlank() && File(localPath).exists() -> File(localPath).length()
                else -> o.optLong("downloadedBytes")
            }
            out += DownloadRecord(
                fileId = fileId,
                name = o.optString("name"),
                state = restoredState,
                localPath = localPath,
                sizeBytes = o.optLong("sizeBytes"),
                downloadedBytes = downloaded,
                wifiOnly = o.optBoolean("wifiOnly", true),
                error = if (restoredState == DownloadState.QUEUED) null else o.optString("error").takeIf { it.isNotBlank() },
                updatedAtMs = o.optLong("updatedAtMs"),
                md5Expected = o.optString("md5Expected").takeIf { it.isNotBlank() },
                queueOrder = o.optLong("queueOrder", i.toLong()),
                groupKey = o.optString("groupKey"),
                groupTitle = o.optString("groupTitle"),
                season = if (o.has("season") && !o.isNull("season")) o.optInt("season") else null,
                episode = if (o.has("episode") && !o.isNull("episode")) o.optInt("episode") else null,
                episodeEnd = if (o.has("episodeEnd") && !o.isNull("episodeEnd")) o.optInt("episodeEnd") else null,
                posterPath = o.optString("posterPath").takeIf { it.isNotBlank() },
                backdropPath = o.optString("backdropPath").takeIf { it.isNotBlank() },
                isMovie = o.optBoolean("isMovie", false),
                localPosterPath = o.optString("localPosterPath").takeIf { it.isNotBlank() },
                localBackdropPath = o.optString("localBackdropPath").takeIf { it.isNotBlank() },
                localSubtitlePaths = subs,
            )
        }
        return out
    }

    fun save(records: List<DownloadRecord>) {
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("fileId", r.fileId)
                    put("name", r.name)
                    put("state", r.state.name)
                    put("localPath", r.localPath)
                    put("sizeBytes", r.sizeBytes)
                    put("downloadedBytes", r.downloadedBytes)
                    put("wifiOnly", r.wifiOnly)
                    r.error?.let { put("error", it) }
                    put("updatedAtMs", r.updatedAtMs)
                    r.md5Expected?.let { put("md5Expected", it) }
                    put("queueOrder", r.queueOrder)
                    if (r.groupKey.isNotBlank()) put("groupKey", r.groupKey)
                    if (r.groupTitle.isNotBlank()) put("groupTitle", r.groupTitle)
                    r.season?.let { put("season", it) }
                    r.episode?.let { put("episode", it) }
                    r.episodeEnd?.let { put("episodeEnd", it) }
                    r.posterPath?.let { put("posterPath", it) }
                    r.backdropPath?.let { put("backdropPath", it) }
                    if (r.isMovie) put("isMovie", true)
                    r.localPosterPath?.let { put("localPosterPath", it) }
                    r.localBackdropPath?.let { put("localBackdropPath", it) }
                    if (r.localSubtitlePaths.isNotEmpty()) {
                        put("localSubtitlePaths", JSONArray(r.localSubtitlePaths))
                    }
                },
            )
        }
        file.write(arr)
    }
}
