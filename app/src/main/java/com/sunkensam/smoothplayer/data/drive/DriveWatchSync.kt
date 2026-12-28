package com.sunkensam.smoothplayer.data.drive

import com.sunkensam.smoothplayer.data.WatchRules
import com.sunkensam.smoothplayer.data.WatchState
import com.sunkensam.smoothplayer.data.WatchStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Ok(val count: Int, val atMs: Long) : SyncStatus
    data class NeedsScope(val message: String) : SyncStatus
    data class Error(val message: String) : SyncStatus
}

/**
 * Opt-in watched-state sync using Google Drive's hidden `appDataFolder` (Plan 2, Phase 11).
 * Syncs Drive items only, merges item-by-item keeping newest `updatedAtMs` with tombstones.
 * Gracefully reports [SyncStatus.NeedsScope] if folio-auth's token does not grant `drive.appdata`.
 */
class DriveWatchSync(
    private val auth: FolioAuth,
    private val watchStateStore: WatchStateStore,
) {
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    suspend fun syncNow(): SyncStatus = withContext(Dispatchers.IO) {
        _status.value = SyncStatus.Syncing
        try {
            val token = auth.accessToken() ?: return@withContext SyncStatus.Error("Not signed in to Drive").also {
                _status.value = it
            }
            val fileId = findSyncFileId(token)
            val remote = if (fileId != null) readRemoteStates(token, fileId) else emptyMap()
            val local = watchStateStore.driveEntriesForSync()
            val merged = WatchRules.merge(local, remote)
            watchStateStore.applyMerged(merged)
            writeRemoteStates(token, fileId, merged)
            SyncStatus.Ok(merged.size, System.currentTimeMillis()).also { _status.value = it }
        } catch (s: MissingScopeException) {
            SyncStatus.NeedsScope(s.message ?: "folio-auth token does not include drive.appdata permission")
                .also { _status.value = it }
        } catch (e: Exception) {
            SyncStatus.Error(e.message ?: "Sync failed").also { _status.value = it }
        }
    }

    private class MissingScopeException(msg: String) : Exception(msg)

    private fun findSyncFileId(token: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=name%3D'$FILE_NAME'&fields=files(id)&pageSize=1"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 10_000; readTimeout = 15_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code == 403) {
                throw MissingScopeException(
                    "Drive sync requires the drive.appdata scope in folio-auth.pages.dev.",
                )
            }
            if (code !in 200..299) throw IllegalStateException("Sync lookup failed ($code)")
            val arr = JSONObject(body).optJSONArray("files")
            if (arr != null && arr.length() > 0) arr.optJSONObject(0)?.optString("id")?.takeIf(String::isNotBlank) else null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun readRemoteStates(token: String, fileId: String): Map<String, WatchState> {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 10_000; readTimeout = 15_000
            }
            val code = conn.responseCode
            if (code !in 200..299) return emptyMap()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            decodeJson(body)
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun writeRemoteStates(token: String, existingFileId: String?, states: Map<String, WatchState>) {
        val json = encodeJson(states).toByteArray(Charsets.UTF_8)
        var conn: HttpURLConnection? = null
        try {
            if (existingFileId != null) {
                conn = (URL("https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=media")
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "PATCH"
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connectTimeout = 10_000; readTimeout = 20_000
                }
                conn.outputStream.use { it.write(json) }
            } else {
                val boundary = "smoothsync${System.currentTimeMillis()}"
                val meta = JSONObject().put("name", FILE_NAME).put("parents", JSONArray().put("appDataFolder")).toString()
                val body = buildString {
                    append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(meta)
                    append("\r\n--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(String(json, Charsets.UTF_8))
                    append("\r\n--$boundary--\r\n")
                }.toByteArray(Charsets.UTF_8)
                conn = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                    connectTimeout = 10_000; readTimeout = 20_000
                }
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            if (code == 403) {
                throw MissingScopeException(
                    "Drive sync requires the drive.appdata scope in folio-auth.pages.dev.",
                )
            }
            if (code !in 200..299) throw IllegalStateException("Sync upload failed ($code)")
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    companion object {
        private const val FILE_NAME = "smoothplayer_watch_state.json"

        fun encodeJson(states: Map<String, WatchState>): String {
            val arr = JSONArray()
            states.values.forEach { s ->
                arr.put(
                    JSONObject()
                        .put("id", s.itemId)
                        .put("pos", s.positionMs)
                        .put("dur", s.durationMs)
                        .put("w", s.watched)
                        .put("t", s.updatedAtMs)
                        .put("d", s.deleted),
                )
            }
            return JSONObject().put("v", 1).put("items", arr).toString()
        }

        fun decodeJson(raw: String): Map<String, WatchState> {
            if (raw.isBlank()) return emptyMap()
            val out = LinkedHashMap<String, WatchState>()
            val arr = JSONObject(raw).optJSONArray("items") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                out[id] = WatchState(
                    itemId = id,
                    positionMs = o.optLong("pos", 0L),
                    durationMs = o.optLong("dur", 0L),
                    watched = o.optBoolean("w", false),
                    updatedAtMs = o.optLong("t", 0L),
                    isDrive = true,
                    deleted = o.optBoolean("d", false),
                )
            }
            return out
        }
    }
}
