package com.sunkensam.smoothplayer.data.drive

enum class TmdbMediaType { TV, MOVIE }

/** One override record per groupKey. splitKey scopes a sub-group (e.g. season folder). */
data class TmdbOverride(
    val groupKey: String,
    val tmdbId: Int? = null, val mediaType: TmdbMediaType? = null,
    val splitKey: String? = null,
    val seasonOffset: Int = 0, val episodeOffset: Int = 0,
    val searchTitle: String? = null,
    val fileExceptions: Map<String, String> = emptyMap(), // fileId -> note/action
)

data class TmdbCacheEntry(val groupKey: String, val tmdbId: Int, val mediaType: TmdbMediaType,
    val title: String, val posterPath: String? = null, val backdropPath: String? = null,
    val overview: String? = null, val year: Int? = null, val fetchedAtMs: Long = 0,
    val rawJson: String? = null)

interface OverrideStore {
    fun all(): List<TmdbOverride>
    fun get(groupKey: String): TmdbOverride?
    fun put(override: TmdbOverride)
    fun remove(groupKey: String)
}
interface TmdbCacheStore {
    fun get(groupKey: String): TmdbCacheEntry?
    fun put(entry: TmdbCacheEntry)
    fun clear()
}
