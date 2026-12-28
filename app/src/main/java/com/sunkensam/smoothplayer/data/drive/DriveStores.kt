package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class FileOverrideStore(context: Context) : OverrideStore {
    private val file = JsonFile(context, "drive_overrides.json")
    private val map = LinkedHashMap<String, TmdbOverride>()
    init { file.readArray()?.let { arr -> for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val exc = mutableMapOf<String, String>()
        o.optJSONObject("fileExceptions")?.let { e -> e.keys().forEach { exc[it] = e.optString(it) } }
        val ov = TmdbOverride(o.optString("groupKey"),
            if (o.has("tmdbId") && !o.isNull("tmdbId")) o.optInt("tmdbId") else null,
            o.optString("mediaType").takeIf { it.isNotBlank() }?.let { runCatching { TmdbMediaType.valueOf(it) }.getOrNull() },
            o.optString("splitKey").takeIf { it.isNotBlank() },
            o.optInt("seasonOffset"), o.optInt("episodeOffset"),
            o.optString("searchTitle").takeIf { it.isNotBlank() }, exc)
        if (ov.groupKey.isNotBlank()) map[ov.groupKey] = ov } } }
    @Synchronized override fun all() = map.values.toList()
    @Synchronized override fun get(groupKey: String) = map[groupKey]
    @Synchronized override fun put(override: TmdbOverride) { map[override.groupKey] = override; save() }
    @Synchronized override fun remove(groupKey: String) { map.remove(groupKey); save() }
    private fun save() { val arr = JSONArray(); map.values.forEach { ov -> arr.put(JSONObject().apply {
        put("groupKey", ov.groupKey); ov.tmdbId?.let { put("tmdbId", it) }
        ov.mediaType?.let { put("mediaType", it.name) }; ov.splitKey?.let { put("splitKey", it) }
        put("seasonOffset", ov.seasonOffset); put("episodeOffset", ov.episodeOffset)
        ov.searchTitle?.let { put("searchTitle", it) }
        put("fileExceptions", JSONObject(ov.fileExceptions)) }) }; file.write(arr) }
}

class FileTmdbCacheStore(context: Context) : TmdbCacheStore {
    private val file = JsonFile(context, "tmdb_cache.json")
    private val map = LinkedHashMap<String, TmdbCacheEntry>()
    init { file.readArray()?.let { arr -> for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val e = TmdbCacheEntry(o.optString("groupKey"), o.optInt("tmdbId"),
            runCatching { TmdbMediaType.valueOf(o.optString("mediaType")) }.getOrDefault(TmdbMediaType.TV),
            o.optString("title"), o.optString("posterPath").takeIf { it.isNotBlank() },
            o.optString("backdropPath").takeIf { it.isNotBlank() },
            o.optString("overview").takeIf { it.isNotBlank() },
            if (o.has("year") && !o.isNull("year")) o.optInt("year") else null,
            o.optLong("fetchedAtMs"), o.optString("rawJson").takeIf { it.isNotBlank() })
        if (e.groupKey.isNotBlank()) map[e.groupKey] = e } } }
    @Synchronized override fun get(groupKey: String) = map[groupKey]
    @Synchronized override fun put(entry: TmdbCacheEntry) { map[entry.groupKey] = entry; save() }
    @Synchronized override fun clear() { map.clear(); save() }
    private fun save() { val arr = JSONArray(); map.values.forEach { e -> arr.put(JSONObject().apply {
        put("groupKey", e.groupKey); put("tmdbId", e.tmdbId); put("mediaType", e.mediaType.name)
        put("title", e.title); e.posterPath?.let { put("posterPath", it) }
        e.backdropPath?.let { put("backdropPath", it) }; e.overview?.let { put("overview", it) }
        e.year?.let { put("year", it) }; put("fetchedAtMs", e.fetchedAtMs)
        e.rawJson?.let { put("rawJson", it) } }) }; file.write(arr) }
}

class DriveSettingsStoreImpl(context: Context, private val secure: SecureStore,
    private val auth: FolioAuth) : DriveSettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences("smooth_drive_v1", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<DriveSettings> = _settings.asStateFlow()
    override val authState: StateFlow<DriveAuthState> get() = auth.state
    private fun read(): DriveSettings {
        val folders = mutableListOf<SelectedFolder>()
        prefs.getString("selected_folders", null)?.let { raw -> try {
            val arr = JSONArray(raw); for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue
                val segs = mutableListOf<String>(); o.optJSONArray("ancestorSegments")?.let { s ->
                    for (j in 0 until s.length()) segs += s.optString(j) }
                folders += SelectedFolder(o.optString("id"), o.optString("name"), segs) }
        } catch (_: Exception) {} }
        return DriveSettings(
            selectedFolders = folders,
            downloadsWifiOnly = prefs.getBoolean("downloads_wifi_only", true),
            maxParallelDownloads = prefs.getInt("max_parallel_downloads", 2).coerceIn(1, 3),
            hasTmdbToken = secure.has(SecureKeys.TMDB_TOKEN),
            hasClientId = secure.has(SecureKeys.CLIENT_ID),
            hasSealedClient = secure.has(SecureKeys.SEALED_CLIENT),
        )
    }
    private fun refresh() { _settings.value = read() }
    override fun setSelectedFolders(folders: List<SelectedFolder>) {
        val arr = JSONArray(); folders.forEach { f -> arr.put(JSONObject().apply {
            put("id", f.id); put("name", f.name); put("ancestorSegments", JSONArray(f.ancestorSegments)) }) }
        prefs.edit().putString("selected_folders", arr.toString()).apply(); refresh() }
    override fun setDownloadsWifiOnly(v: Boolean) { prefs.edit().putBoolean("downloads_wifi_only", v).apply(); refresh() }
    override fun setMaxParallelDownloads(count: Int) {
        prefs.edit().putInt("max_parallel_downloads", count.coerceIn(1, 3)).apply()
        refresh()
    }
    override fun setTmdbToken(token: String?) { secure.put(SecureKeys.TMDB_TOKEN, token?.trim()); refresh() }
    override fun setClientId(id: String?) { secure.put(SecureKeys.CLIENT_ID, id?.trim()); refresh() }
    override fun setSealedClient(sealed: String?) { secure.put(SecureKeys.SEALED_CLIENT, sealed?.trim()); refresh() }
}
