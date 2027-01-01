package com.sunkensam.smoothplayer.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent playback history (B1, B4), Watch Later queue (F12), and
 * per-video / per-folder remembered preferences (F1 / Item 15).
 *
 * Stored as JSON in SharedPreferences so entries keep exact timestamps
 * and never scramble into reverse-alphabetical order like the old StringSet.
 */
class HistoryStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("smooth_history_v2", Context.MODE_PRIVATE)
    private val legacyPrefs = context.applicationContext.getSharedPreferences("smooth", Context.MODE_PRIVATE)

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    private val _watchLater = MutableStateFlow<Set<String>>(emptySet())
    val watchLater: StateFlow<Set<String>> = _watchLater.asStateFlow()

    private val folderChoices = mutableMapOf<String, RememberedChoice>()
    @Volatile private var watchStateStore: WatchStateStore? = null

    fun attachWatchState(store: WatchStateStore) {
        watchStateStore = store
    }

    init {
        migrateLegacyIfNeeded()
        loadAll()
    }

    private fun migrateLegacyIfNeeded() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val legacyRecent = legacyPrefs.getStringSet("recent", emptySet()).orEmpty()
        val migrated = mutableListOf<HistoryEntry>()
        var fakeTs = System.currentTimeMillis() - 60_000L
        for (raw in legacyRecent) {
            val parts = raw.split("\n", limit = 2)
            val title = parts.getOrNull(0)?.trim().orEmpty()
            val uriStr = parts.getOrNull(1)?.trim().orEmpty()
            if (uriStr.isEmpty()) continue
            val savedSec = legacyPrefs.getFloat("pos:${Uri.parse(uriStr).hashCode()}", 0f)
            val isExternal = uriStr.startsWith("http") || uriStr.startsWith("ftp")
            migrated += HistoryEntry(
                uri = uriStr,
                title = title.ifEmpty { uriStr.substringAfterLast('/') },
                cleanTitle = MediaFormat.cleanTitle(title.ifEmpty { uriStr.substringAfterLast('/') }),
                positionMs = (savedSec * 1000f).toLong().coerceAtLeast(0L),
                durationMs = 0L,
                lastPlayedAt = fakeTs,
                finished = false,
                isExternal = isExternal,
            )
            fakeTs -= 1_000L
        }
        saveEntriesInternal(migrated)
        prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    private fun loadAll() {
        val raw = prefs.getString(KEY_ENTRIES, null)
        val list = mutableListOf<HistoryEntry>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val uri = obj.optString("uri")
                    if (uri.isBlank()) continue
                    val title = obj.optString("title", uri.substringAfterLast('/'))
                    list += HistoryEntry(
                        uri = uri,
                        title = title,
                        cleanTitle = obj.optString("cleanTitle").ifBlank { MediaFormat.cleanTitle(title) },
                        positionMs = obj.optLong("positionMs", 0L),
                        durationMs = obj.optLong("durationMs", 0L),
                        lastPlayedAt = obj.optLong("lastPlayedAt", 0L),
                        finished = obj.optBoolean("finished", false),
                        folder = obj.optString("folder", ""),
                        isExternal = obj.optBoolean("isExternal", false),
                        audioTrackId = if (obj.has("audioTrackId") && !obj.isNull("audioTrackId")) obj.optInt("audioTrackId") else null,
                        subTrackId = if (obj.has("subTrackId") && !obj.isNull("subTrackId")) obj.optInt("subTrackId") else null,
                        subDisabled = obj.optBoolean("subDisabled", false),
                        speed = if (obj.has("speed") && !obj.isNull("speed")) obj.optDouble("speed") else null,
                    )
                }
            } catch (_: Exception) {}
        }
        _entries.value = list.sortedByDescending { it.lastPlayedAt }

        _watchLater.value = prefs.getStringSet(KEY_WATCH_LATER, emptySet())?.toSet().orEmpty()

        folderChoices.clear()
        val rawFolders = prefs.getString(KEY_FOLDER_CHOICES, null)
        if (!rawFolders.isNullOrBlank()) {
            try {
                val obj = JSONObject(rawFolders)
                obj.keys().forEach { key ->
                    val v = obj.optJSONObject(key) ?: return@forEach
                    folderChoices[key] = RememberedChoice(
                        speed = if (v.has("speed") && !v.isNull("speed")) v.optDouble("speed") else null,
                        audioTrackId = if (v.has("audioTrackId") && !v.isNull("audioTrackId")) v.optInt("audioTrackId") else null,
                        subTrackId = if (v.has("subTrackId") && !v.isNull("subTrackId")) v.optInt("subTrackId") else null,
                        subDisabled = v.optBoolean("subDisabled", false),
                    )
                }
            } catch (_: Exception) {}
        }
    }

    @Synchronized
    fun recordPlayback(
        uri: String,
        title: String,
        positionMs: Long,
        durationMs: Long,
        folder: String = "",
        isExternal: Boolean = false,
    ) {
        val current = _entries.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.uri == uri }
        val existing = if (existingIdx >= 0) current.removeAt(existingIdx) else null
        val effectiveDur = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)
        val finished = WatchRules.isWatched(positionMs, effectiveDur)
        val safePos = if (positionMs > 0L) positionMs else (existing?.positionMs ?: 0L)
        val now = System.currentTimeMillis()
        val updated = HistoryEntry(
            uri = uri,
            title = title.ifBlank { existing?.title ?: uri.substringAfterLast('/') },
            cleanTitle = MediaFormat.cleanTitle(title.ifBlank { existing?.title ?: uri.substringAfterLast('/') }),
            positionMs = if (finished) effectiveDur else safePos,
            durationMs = effectiveDur,
            lastPlayedAt = now,
            finished = finished,
            folder = folder.ifBlank { existing?.folder ?: "" },
            isExternal = isExternal || (existing?.isExternal == true),
            audioTrackId = existing?.audioTrackId,
            subTrackId = existing?.subTrackId,
            subDisabled = existing?.subDisabled ?: false,
            speed = existing?.speed,
        )
        current.add(0, updated)
        val trimmed = current.take(MAX_ENTRIES)
        saveEntriesInternal(trimmed)
        _entries.value = trimmed
        watchStateStore?.recordProgress(uri, updated.positionMs, effectiveDur, updatedAtMs = now)
    }

    @Synchronized
    fun savePosition(uri: String, positionMs: Long, durationMs: Long) {
        val current = _entries.value.toMutableList()
        val idx = current.indexOfFirst { it.uri == uri }
        if (idx < 0) return
        val existing = current.removeAt(idx)
        val effectiveDur = if (durationMs > 0L) durationMs else existing.durationMs
        val finished = WatchRules.isWatched(positionMs, effectiveDur)
        val now = System.currentTimeMillis()
        val updated = existing.copy(
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = effectiveDur,
            lastPlayedAt = now,
            finished = finished,
        )
        current.add(0, updated)
        saveEntriesInternal(current)
        _entries.value = current
        watchStateStore?.recordProgress(uri, updated.positionMs, effectiveDur, updatedAtMs = now)
    }

    @Synchronized
    fun saveChoiceForVideo(
        uri: String,
        speed: Double? = null,
        audioTrackId: Int? = null,
        subTrackId: Int? = null,
        subDisabled: Boolean? = null,
    ) {
        val current = _entries.value.toMutableList()
        val idx = current.indexOfFirst { it.uri == uri }
        if (idx < 0) return
        val existing = current[idx]
        current[idx] = existing.copy(
            speed = speed ?: existing.speed,
            audioTrackId = audioTrackId ?: existing.audioTrackId,
            subTrackId = if (subDisabled == true) null else (subTrackId ?: existing.subTrackId),
            subDisabled = subDisabled ?: existing.subDisabled,
        )
        saveEntriesInternal(current)
        _entries.value = current
    }

    @Synchronized
    fun saveChoiceForFolder(
        folder: String,
        speed: Double? = null,
        audioTrackId: Int? = null,
        subTrackId: Int? = null,
        subDisabled: Boolean? = null,
    ) {
        if (folder.isBlank()) return
        val existing = folderChoices[folder] ?: RememberedChoice()
        folderChoices[folder] = existing.copy(
            speed = speed ?: existing.speed,
            audioTrackId = audioTrackId ?: existing.audioTrackId,
            subTrackId = if (subDisabled == true) null else (subTrackId ?: existing.subTrackId),
            subDisabled = subDisabled ?: existing.subDisabled,
        )
        val root = JSONObject()
        folderChoices.forEach { (k, v) ->
            root.put(k, JSONObject().apply {
                v.speed?.let { put("speed", it) }
                v.audioTrackId?.let { put("audioTrackId", it) }
                v.subTrackId?.let { put("subTrackId", it) }
                put("subDisabled", v.subDisabled)
            })
        }
        prefs.edit().putString(KEY_FOLDER_CHOICES, root.toString()).apply()
    }

    fun getRememberedChoice(uri: String, folder: String): RememberedChoice {
        val video = _entries.value.firstOrNull { it.uri == uri }
        val fold = if (folder.isNotBlank()) folderChoices[folder] else null
        return RememberedChoice(
            speed = video?.speed ?: fold?.speed,
            audioTrackId = video?.audioTrackId ?: fold?.audioTrackId,
            subTrackId = video?.subTrackId ?: fold?.subTrackId,
            subDisabled = if (video?.subTrackId != null) false else (video?.subDisabled == true || fold?.subDisabled == true),
        )
    }

    fun getEntry(uri: String): HistoryEntry? = _entries.value.firstOrNull { it.uri == uri }

    fun getResumePositionMs(uri: String, durationMs: Long): Long {
        val entry = getEntry(uri) ?: return 0L
        if (entry.finished) return 0L
        if (entry.positionMs < 5_000L) return 0L
        if (durationMs > 0L && entry.positionMs > durationMs - 10_000L) return 0L
        return entry.positionMs
    }

    @Synchronized
    fun removeEntry(uri: String) {
        val updated = _entries.value.filterNot { it.uri == uri }
        saveEntriesInternal(updated)
        _entries.value = updated
        watchStateStore?.markDeleted(uri)
    }

    @Synchronized
    fun removeEntries(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val toRemove = uris.toSet()
        val updated = _entries.value.filterNot { it.uri in toRemove }
        saveEntriesInternal(updated)
        _entries.value = updated
        toRemove.forEach { watchStateStore?.markDeleted(it) }
    }

    @Synchronized
    fun addWatchLaterAll(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val next = _watchLater.value.toMutableSet().apply { addAll(uris) }
        prefs.edit().putStringSet(KEY_WATCH_LATER, next).apply()
        _watchLater.value = next
    }

    @Synchronized
    fun clearHistory() {
        val previous = _entries.value
        saveEntriesInternal(emptyList())
        _entries.value = emptyList()
        previous.forEach { watchStateStore?.markDeleted(it.uri) }
    }

    @Synchronized
    fun toggleWatchLater(uri: String): Boolean {
        val next = _watchLater.value.toMutableSet()
        val added = if (next.contains(uri)) {
            next.remove(uri)
            false
        } else {
            next.add(uri)
            true
        }
        prefs.edit().putStringSet(KEY_WATCH_LATER, next).apply()
        _watchLater.value = next
        return added
    }

    fun isWatchLater(uri: String): Boolean = _watchLater.value.contains(uri)

    @Synchronized
    fun refreshFromDisk() {
        loadAll()
    }

    private fun saveEntriesInternal(list: List<HistoryEntry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().apply {
                put("uri", e.uri)
                put("title", e.title)
                put("cleanTitle", e.cleanTitle)
                put("positionMs", e.positionMs)
                put("durationMs", e.durationMs)
                put("lastPlayedAt", e.lastPlayedAt)
                put("finished", e.finished)
                put("folder", e.folder)
                put("isExternal", e.isExternal)
                e.audioTrackId?.let { put("audioTrackId", it) }
                e.subTrackId?.let { put("subTrackId", it) }
                put("subDisabled", e.subDisabled)
                e.speed?.let { put("speed", it) }
            })
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    companion object {
        private const val KEY_MIGRATED = "migrated_from_v1"
        private const val KEY_ENTRIES = "history_entries_json"
        private const val KEY_WATCH_LATER = "watch_later_uris"
        private const val KEY_FOLDER_CHOICES = "folder_choices_json"
        private const val MAX_ENTRIES = 200
    }
}
