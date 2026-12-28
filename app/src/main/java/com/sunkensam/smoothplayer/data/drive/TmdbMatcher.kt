package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * Auto/manual TMDB matching over parser groups, persisted through
 * Asterion's landed stores: TmdbCacheStore (TmdbCacheEntry, extra match
 * fields in rawJson) and OverrideStore (one TmdbOverride per groupKey).
 * Season/episode metadata has no landed store, so it lives in
 * [JsonTmdbSeasonStore] (JSON file, HistoryStore precedent).
 *
 * Rules: manual matches/overrides are sticky and never overwritten by
 * auto re-matching; below-threshold titles stay unmatched (folder name +
 * Match action) rather than silently wrong.
 */
class TmdbMatcher(
    private val client: TmdbClient,
    private val cache: TmdbCacheStore,
    private val overrides: OverrideStore,
    private val seasonStore: JsonTmdbSeasonStore,
) {
    data class MatchSummary(
        val matched: Int = 0,
        val unmatched: Int = 0,
        val skippedManual: Int = 0,
        val skippedFresh: Int = 0,
        val noToken: Boolean = false,
        val errors: Int = 0,
    )

    /** UI-facing matches for [groups], joining cache + overrides. */
    fun matchesFor(groups: List<LibraryTitleGroup>): Map<String, TmdbMatch> {
        val out = mutableMapOf<String, TmdbMatch>()
        for (group in groups) {
            matchFor(group)?.let { out[group.groupKey] = it }
        }
        return out
    }

    fun matchFor(group: LibraryTitleGroup): TmdbMatch? {
        val override = overrides.get(group.groupKey)
        val entry = cache.get(group.groupKey)
        if (override != null && override.tmdbId == null &&
            (override.searchTitle != null || entry == null)
        ) {
            // Explicit manual no-match (searchTitle marker) or override-only.
            if (override.searchTitle == NO_MATCH_MARKER) {
                return TmdbMatch(
                    groupKey = group.groupKey,
                    tmdbId = null,
                    mediaType = override.mediaType
                        ?: if (group is ShowTitleGroup) TmdbMediaType.TV else TmdbMediaType.MOVIE,
                    title = group.displayTitle,
                    source = MatchSource.MANUAL,
                    confidence = ParseConfidence.HIGH,
                )
            }
        }
        if (entry == null) return null
        val extra = parseRawExtra(entry.rawJson)
        val manual = override?.tmdbId != null && override.tmdbId == entry.tmdbId
        return TmdbMatch(
            groupKey = group.groupKey,
            tmdbId = entry.tmdbId,
            mediaType = entry.mediaType,
            title = entry.title,
            year = entry.year,
            posterPath = entry.posterPath,
            backdropPath = entry.backdropPath,
            overview = entry.overview.orEmpty(),
            rating = extra.rating,
            voteCount = extra.voteCount,
            genres = extra.genres,
            runtimeMinutes = extra.runtimeMinutes,
            status = extra.status,
            source = if (manual) MatchSource.MANUAL else extra.source,
            confidence = extra.confidence,
            matchedAtMs = entry.fetchedAtMs,
            candidatesTried = extra.candidatesTried,
        )
    }

    /**
     * Matches every group that needs it. Safe after each scan: manual and
     * fresh auto matches are skipped. [onProgress] is (done, total).
     */
    suspend fun matchLibrary(
        groups: List<LibraryTitleGroup>,
        force: Boolean = false,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): MatchSummary {
        if (!client.hasToken()) return MatchSummary(noToken = true)
        var matched = 0
        var unmatched = 0
        var skippedManual = 0
        var skippedFresh = 0
        var errors = 0
        val now = System.currentTimeMillis()
        groups.forEachIndexed { index, group ->
            onProgress?.invoke(index, groups.size)
            val override = overrides.get(group.groupKey)
            val entry = cache.get(group.groupKey)
            when {
                override?.tmdbId != null || override?.searchTitle == NO_MATCH_MARKER ->
                    skippedManual++
                !force && entry != null && now - entry.fetchedAtMs < AUTO_TTL_MS ->
                    skippedFresh++
                else -> when (matchGroup(group)) {
                    GroupOutcome.Matched -> matched++
                    GroupOutcome.Unmatched -> unmatched++
                    GroupOutcome.Failed -> errors++
                }
            }
        }
        onProgress?.invoke(groups.size, groups.size)
        return MatchSummary(matched, unmatched, skippedManual, skippedFresh, errors = errors)
    }

    private enum class GroupOutcome { Matched, Unmatched, Failed }

    private suspend fun matchGroup(group: LibraryTitleGroup): GroupOutcome {
        val mediaType = if (group is ShowTitleGroup) TmdbMediaType.TV else TmdbMediaType.MOVIE
        val year = (group as? MovieLibraryGroup)?.year
        val overrideTitle = overrides.get(group.groupKey)?.searchTitle
            ?.takeIf { it != NO_MATCH_MARKER }
        val candidates = (listOfNotNull(overrideTitle) + group.searchTitleCandidates)
            .distinct()
            .ifEmpty { listOf(group.displayTitle) }
        val tried = mutableListOf<String>()
        var best: Pair<TmdbSearchResult, Double>? = null

        for (candidate in candidates) {
            if (candidate.isBlank()) continue
            tried += candidate
            when (val r = client.search(candidate, mediaType, year)) {
                is TmdbClient.Result.Ok -> {
                    for (result in r.value) {
                        val score = score(candidate, year, result)
                        if (best == null || score > best.second) best = result to score
                    }
                    if ((best?.second ?: 0.0) >= AUTO_ACCEPT_SCORE) break
                }
                is TmdbClient.Result.Error -> return GroupOutcome.Failed
                TmdbClient.Result.NoToken -> return GroupOutcome.Failed
            }
        }

        val winner = best
        if (winner == null || winner.second < AUTO_ACCEPT_SCORE) return GroupOutcome.Unmatched
        val confidence =
            if (winner.second >= HIGH_CONFIDENCE_SCORE) ParseConfidence.HIGH
            else ParseConfidence.MEDIUM
        return storeDetails(group, winner.first, MatchSource.AUTO, confidence, tried)
    }

    private suspend fun storeDetails(
        group: LibraryTitleGroup,
        result: TmdbSearchResult,
        source: MatchSource,
        confidence: ParseConfidence,
        candidatesTried: List<String>,
    ): GroupOutcome {
        return when (
            val r = client.details(
                group.groupKey, result.tmdbId, result.mediaType, source, confidence, candidatesTried
            )
        ) {
            is TmdbClient.Result.Ok -> {
                cache.put(r.value.toCacheEntry())
                if (group is ShowTitleGroup) fetchSeasons(group, result.tmdbId)
                GroupOutcome.Matched
            }
            is TmdbClient.Result.Error -> GroupOutcome.Failed
            TmdbClient.Result.NoToken -> GroupOutcome.Failed
        }
    }

    /** Fetches/caches season+episode metadata for seasons present on Drive. */
    suspend fun fetchSeasons(group: ShowTitleGroup, tmdbId: Int) {
        for (season in group.seasonNumbers) {
            if (season < 0) continue
            val existing = seasonStore.seasonMeta(group.groupKey, season)
            if (existing != null &&
                System.currentTimeMillis() - existing.fetchedAtMs < AUTO_TTL_MS
            ) {
                continue
            }
            val r = client.season(group.groupKey, tmdbId, season)
            if (r is TmdbClient.Result.Ok) {
                seasonStore.putSeasonMeta(r.value.first)
                seasonStore.putEpisodeMeta(r.value.second)
            }
        }
    }

    fun episodeMeta(groupKey: String): List<TmdbEpisodeMeta> =
        seasonStore.episodeMeta(groupKey)

    // -- manual re-match -----------------------------------------------------

    suspend fun searchForRematch(
        query: String,
        mediaType: TmdbMediaType,
    ): List<TmdbSearchResult> =
        when (val r = client.search(query, mediaType)) {
            is TmdbClient.Result.Ok -> r.value
            else -> emptyList()
        }

    /**
     * Pins [group] to [result], or explicit no-match when null. Merges into
     * the group's single landed TmdbOverride, preserving offsets/exceptions.
     */
    suspend fun applyManualMatch(group: LibraryTitleGroup, result: TmdbSearchResult?) {
        val existing = overrides.get(group.groupKey) ?: TmdbOverride(group.groupKey)
        overrides.put(
            existing.copy(
                tmdbId = result?.tmdbId,
                mediaType = result?.mediaType
                    ?: if (group is ShowTitleGroup) TmdbMediaType.TV else TmdbMediaType.MOVIE,
                searchTitle = result?.title ?: NO_MATCH_MARKER,
            )
        )
        if (result != null) {
            storeDetails(group, result, MatchSource.MANUAL, ParseConfidence.HIGH, emptyList())
        }
    }

    /** Season-scoped episode offset (Frieren S2 absolute 29-38 -> -28). */
    fun applySeasonOffset(group: ShowTitleGroup, season: Int, offset: Int) {
        val existing = overrides.get(group.groupKey) ?: TmdbOverride(group.groupKey)
        overrides.put(
            existing.copy(splitKey = season.toString(), episodeOffset = offset)
        )
    }

    /**
     * Split a sub-folder out as its own series (Steins;Gate 0 in S00):
     * splitKey = sub-folder segment name, searchTitle = new series title.
     * Parser creates group "<groupKey>#<splitKey>".
     */
    fun applySeparateSeries(groupKey: String, splitSegment: String, newTitle: String) {
        val existing = overrides.get(groupKey) ?: TmdbOverride(groupKey)
        overrides.put(existing.copy(splitKey = splitSegment, searchTitle = newTitle))
    }

    /** File-level exceptions: move/ignore/mark, via landed fileExceptions. */
    fun applyFileException(groupKey: String, fileId: String, action: String) {
        val existing = overrides.get(groupKey) ?: TmdbOverride(groupKey)
        overrides.put(
            existing.copy(fileExceptions = existing.fileExceptions + (fileId to action))
        )
    }

    fun applyMoveToGroup(groupKey: String, fileIds: List<String>, targetGroupKey: String) {
        fileIds.forEach { applyFileException(groupKey, it, "move:$targetGroupKey") }
    }

    // -- scoring -------------------------------------------------------------

    internal fun score(candidate: String, year: Int?, result: TmdbSearchResult): Double {
        val a = normalise(candidate)
        val b = normalise(result.title)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var score = when {
            a == b -> 1.0
            a.contains(b) || b.contains(a) -> 0.88
            else -> {
                val at = a.split(' ').toSet()
                val bt = b.split(' ').toSet()
                val jaccard = at.intersect(bt).size.toDouble() /
                    max(1, at.union(bt).size).toDouble()
                0.25 + 0.65 * jaccard
            }
        }
        if (year != null && result.year != null) {
            score += when (abs(year - result.year)) {
                0 -> 0.05
                1 -> 0.0
                else -> -0.12
            }
        }
        if ((result.voteCount ?: 0) > 100) score += 0.02
        return score.coerceIn(0.0, 1.0)
    }

    private fun normalise(title: String): String =
        title.lowercase()
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("the ")

    // -- cache-entry packing ---------------------------------------------------

    private data class RawExtra(
        val rating: Double? = null,
        val voteCount: Int? = null,
        val genres: List<String> = emptyList(),
        val runtimeMinutes: Int? = null,
        val status: String? = null,
        val source: MatchSource = MatchSource.AUTO,
        val confidence: ParseConfidence = ParseConfidence.HIGH,
        val candidatesTried: List<String> = emptyList(),
    )

    private fun TmdbMatch.toCacheEntry(): TmdbCacheEntry {
        val raw = JSONObject().apply {
            rating?.let { put("rating", it) }
            voteCount?.let { put("voteCount", it) }
            put("genres", JSONArray(genres))
            runtimeMinutes?.let { put("runtimeMinutes", it) }
            status?.let { put("status", it) }
            put("source", source.name)
            put("confidence", confidence.name)
            put("candidatesTried", JSONArray(candidatesTried))
        }
        return TmdbCacheEntry(
            groupKey = groupKey,
            tmdbId = tmdbId ?: 0,
            mediaType = mediaType,
            title = title,
            posterPath = posterPath,
            backdropPath = backdropPath,
            overview = overview,
            year = year,
            fetchedAtMs = matchedAtMs,
            rawJson = raw.toString(),
        )
    }

    private fun parseRawExtra(rawJson: String?): RawExtra {
        if (rawJson.isNullOrBlank()) return RawExtra()
        return try {
            val o = JSONObject(rawJson)
            RawExtra(
                rating = o.optDoubleOrNull("rating"),
                voteCount = o.optIntOrNull("voteCount"),
                genres = o.optJSONArray("genres").toStringList(),
                runtimeMinutes = o.optIntOrNull("runtimeMinutes"),
                status = o.optStringOrNull("status"),
                source = enumOrDefault(o.optString("source"), MatchSource.AUTO),
                confidence = enumOrDefault(o.optString("confidence"), ParseConfidence.HIGH),
                candidatesTried = o.optJSONArray("candidatesTried").toStringList(),
            )
        } catch (_: Exception) {
            RawExtra()
        }
    }

    companion object {
        const val AUTO_ACCEPT_SCORE = 0.72
        const val HIGH_CONFIDENCE_SCORE = 0.88
        const val AUTO_TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val NO_MATCH_MARKER = "__no_match__"
    }
}

/**
 * Season/episode metadata JSON store (no landed equivalent). Same
 * SharedPreferences-JSON precedent as HistoryStore.
 */
class JsonTmdbSeasonStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("smooth_drive_tmdb_v1", Context.MODE_PRIVATE)
    private var seasonsCache: MutableMap<String, TmdbSeasonMeta>? = null
    private var episodesCache: MutableMap<String, MutableList<TmdbEpisodeMeta>>? = null

    @Synchronized
    private fun readArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    @Synchronized
    private fun seasons(): MutableMap<String, TmdbSeasonMeta> {
        seasonsCache?.let { return it }
        val map = mutableMapOf<String, TmdbSeasonMeta>()
        val arr = readArray(KEY_SEASONS)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val meta = TmdbSeasonMeta(
                groupKey = o.optString("groupKey"),
                tmdbId = o.optInt("tmdbId"),
                seasonNumber = o.optInt("seasonNumber"),
                name = o.optString("name"),
                overview = o.optString("overview"),
                posterPath = o.optStringOrNull("posterPath"),
                airDate = o.optStringOrNull("airDate"),
                episodeCount = o.optInt("episodeCount"),
                fetchedAtMs = o.optLong("fetchedAtMs"),
            )
            if (meta.groupKey.isNotBlank()) map[seasonKey(meta.groupKey, meta.seasonNumber)] = meta
        }
        seasonsCache = map
        return map
    }

    fun seasonMeta(groupKey: String, season: Int): TmdbSeasonMeta? =
        seasons()[seasonKey(groupKey, season)]

    @Synchronized
    fun putSeasonMeta(meta: TmdbSeasonMeta) {
        seasons()[seasonKey(meta.groupKey, meta.seasonNumber)] = meta
        val arr = JSONArray()
        seasons().values.forEach { m ->
            arr.put(JSONObject().apply {
                put("groupKey", m.groupKey)
                put("tmdbId", m.tmdbId)
                put("seasonNumber", m.seasonNumber)
                put("name", m.name)
                put("overview", m.overview)
                m.posterPath?.let { put("posterPath", it) }
                m.airDate?.let { put("airDate", it) }
                put("episodeCount", m.episodeCount)
                put("fetchedAtMs", m.fetchedAtMs)
            })
        }
        prefs.edit().putString(KEY_SEASONS, arr.toString()).apply()
    }

    @Synchronized
    private fun episodes(): MutableMap<String, MutableList<TmdbEpisodeMeta>> {
        episodesCache?.let { return it }
        val map = mutableMapOf<String, MutableList<TmdbEpisodeMeta>>()
        val arr = readArray(KEY_EPISODES)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val meta = TmdbEpisodeMeta(
                groupKey = o.optString("groupKey"),
                tmdbId = o.optInt("tmdbId"),
                seasonNumber = o.optInt("seasonNumber"),
                episodeNumber = o.optInt("episodeNumber"),
                name = o.optString("name"),
                overview = o.optString("overview"),
                stillPath = o.optStringOrNull("stillPath"),
                airDate = o.optStringOrNull("airDate"),
                runtimeMinutes = o.optIntOrNull("runtimeMinutes"),
                rating = o.optDoubleOrNull("rating"),
                fetchedAtMs = o.optLong("fetchedAtMs"),
            )
            if (meta.groupKey.isNotBlank()) {
                map.getOrPut(meta.groupKey) { mutableListOf() } += meta
            }
        }
        episodesCache = map
        return map
    }

    fun episodeMeta(groupKey: String): List<TmdbEpisodeMeta> =
        episodes()[groupKey]?.toList().orEmpty()

    @Synchronized
    fun putEpisodeMeta(meta: List<TmdbEpisodeMeta>) {
        if (meta.isEmpty()) return
        val map = episodes()
        val groupKey = meta.first().groupKey
        val replacedSeasons = meta.map { it.seasonNumber }.toSet()
        val kept = map[groupKey].orEmpty().filterNot { it.seasonNumber in replacedSeasons }
        map[groupKey] = (kept + meta).toMutableList()
        val arr = JSONArray()
        map.values.flatten().forEach { m ->
            arr.put(JSONObject().apply {
                put("groupKey", m.groupKey)
                put("tmdbId", m.tmdbId)
                put("seasonNumber", m.seasonNumber)
                put("episodeNumber", m.episodeNumber)
                put("name", m.name)
                put("overview", m.overview)
                m.stillPath?.let { put("stillPath", it) }
                m.airDate?.let { put("airDate", it) }
                m.runtimeMinutes?.let { put("runtimeMinutes", it) }
                m.rating?.let { put("rating", it) }
                put("fetchedAtMs", m.fetchedAtMs)
            })
        }
        prefs.edit().putString(KEY_EPISODES, arr.toString()).apply()
    }

    private fun seasonKey(groupKey: String, season: Int) = "$groupKey#$season"

    companion object {
        private const val KEY_SEASONS = "tmdb_seasons_json"
        private const val KEY_EPISODES = "tmdb_episodes_json"
    }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until length()) {
        optString(i).takeIf { it.isNotBlank() }?.let(out::add)
    }
    return out
}

private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default
