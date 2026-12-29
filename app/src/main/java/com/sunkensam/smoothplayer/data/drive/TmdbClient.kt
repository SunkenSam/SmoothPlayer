package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * TMDB metadata lookup for selected-folder titles only.
 *
 * Endpoints used: /search/tv, /search/movie, /tv/{id}, /tv/{id}/season/{n},
 * /movie/{id}, /configuration. No discover/trending/catalog endpoints are
 * ever called — titles not in the user's selected Drive folders do not
 * exist in this app.
 *
 * Scope (Rahul, 2026-12-29, reversing the 2026-12-28 title/season-only
 * rule): TMDB provides title cover/backdrop, season grouping AND episode
 * titles/stills/overviews/ratings/air dates for episodes that exist as
 * Drive files. Playable rows always come from Drive; TMDB never creates
 * rows for missing episodes.
 *
 * The read-access token comes from Asterion's encrypted SecureStore via
 * [tokenProvider]; it is sent as a Bearer header and never logged. Crash
 * logs must redact Authorization headers (see PATCH.md).
 */
class TmdbClient(
    private val secureStore: SecureStore,
) {
    /** Serialises requests; a library is matched once, then cached. */
    private val gate = Mutex()
    private var lastRequestAtMs: Long = 0L
    private var imageBaseUrl: String = TmdbImages.DEFAULT_BASE

    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>
        data class Error(val message: String, val httpCode: Int = 0) : Result<Nothing>
        data object NoToken : Result<Nothing>
    }

    fun hasToken(): Boolean = secureStore.has(SecureKeys.TMDB_TOKEN)

    suspend fun search(
        query: String,
        mediaType: TmdbMediaType,
        year: Int? = null,
    ): Result<List<TmdbSearchResult>> {
        val params = mutableMapOf(
            "query" to query,
            "include_adult" to "false",
            "language" to "en-US",
            "page" to "1",
        )
        if (year != null) {
            params[if (mediaType == TmdbMediaType.TV) "first_air_date_year" else "year"] =
                year.toString()
        }
        val path = if (mediaType == TmdbMediaType.TV) "/search/tv" else "/search/movie"
        return when (val r = get(path, params)) {
            is Result.Ok -> Result.Ok(parseSearchResults(r.value, mediaType))
            is Result.Error -> r
            Result.NoToken -> Result.NoToken
        }
    }

    /** Full details for a matched title, as a cache-ready [TmdbMatch]. */
    suspend fun details(
        groupKey: String,
        tmdbId: Int,
        mediaType: TmdbMediaType,
        source: MatchSource,
        confidence: ParseConfidence,
        candidatesTried: List<String> = emptyList(),
    ): Result<TmdbMatch> {
        val path = "/${mediaType.apiValue}/$tmdbId"
        return when (val r = get(path, mapOf("language" to "en-US"))) {
            is Result.Ok -> Result.Ok(
                parseDetails(r.value, groupKey, tmdbId, mediaType, source, confidence, candidatesTried)
            )
            is Result.Error -> r
            Result.NoToken -> Result.NoToken
        }
    }

    /** Season metadata incl. episode titles/stills for one season. */
    suspend fun season(
        groupKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): Result<TmdbSeasonMeta> {
        val path = "/tv/$tmdbId/season/$seasonNumber"
        return when (val r = get(path, mapOf("language" to "en-US"))) {
            is Result.Ok -> Result.Ok(parseSeason(r.value, groupKey, tmdbId, seasonNumber))
            is Result.Error -> r
            Result.NoToken -> Result.NoToken
        }
    }

    /** Refreshes the image CDN base from /configuration; cached in memory. */
    suspend fun refreshImageConfiguration() {
        val r = get("/configuration", emptyMap())
        if (r is Result.Ok) {
            val base = r.value.optJSONObject("images")?.optString("secure_base_url").orEmpty()
            if (base.isNotBlank()) {
                imageBaseUrl = base
                TmdbImages.baseUrl = base
            }
        }
    }

    // -- transport -----------------------------------------------------------

    private suspend fun get(path: String, params: Map<String, String>): Result<JSONObject> {
        val token = secureStore.get(SecureKeys.TMDB_TOKEN)?.takeIf { it.isNotBlank() }
            ?: return Result.NoToken
        return gate.withLock {
            var attempt = 0
            var lastError = "TMDB request failed"
            while (attempt < MAX_ATTEMPTS) {
                attempt++
                val waitMs = MIN_INTERVAL_MS - (System.currentTimeMillis() - lastRequestAtMs)
                if (waitMs > 0) delay(waitMs)
                lastRequestAtMs = System.currentTimeMillis()
                try {
                    val (code, body) = httpGet(buildUrl(path, params), token)
                    when {
                        code in 200..299 -> return@withLock Result.Ok(JSONObject(body))
                        code == 429 || code >= 500 -> {
                            lastError = "TMDB HTTP $code"
                            delay(backoffMs(attempt))
                        }
                        else -> return@withLock Result.Error("TMDB HTTP $code", code)
                    }
                } catch (e: IOException) {
                    lastError = e.message ?: "Network error"
                    delay(backoffMs(attempt))
                }
            }
            Result.Error(lastError)
        }
    }

    private fun backoffMs(attempt: Int): Long =
        (500L shl (attempt - 1)).coerceAtMost(8_000L)

    private fun buildUrl(path: String, params: Map<String, String>): String {
        if (params.isEmpty()) return BASE_URL + path
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$BASE_URL$path?$query"
    }

    private suspend fun httpGet(url: String, token: String): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                code to body
            } finally {
                conn.disconnect()
            }
        }

    // -- parsing -------------------------------------------------------------

    private fun parseSearchResults(json: JSONObject, mediaType: TmdbMediaType): List<TmdbSearchResult> {
        val arr = json.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<TmdbSearchResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            if (id <= 0) continue
            out += TmdbSearchResult(
                tmdbId = id,
                mediaType = mediaType,
                title = o.optString(if (mediaType == TmdbMediaType.TV) "name" else "title"),
                year = yearOf(
                    o.optString(if (mediaType == TmdbMediaType.TV) "first_air_date" else "release_date")
                ),
                posterPath = o.optStringOrNull("poster_path"),
                backdropPath = o.optStringOrNull("backdrop_path"),
                overview = o.optString("overview"),
                rating = o.optDoubleOrNull("vote_average"),
                voteCount = o.optIntOrNull("vote_count"),
            )
        }
        return out
    }

    private fun parseDetails(
        json: JSONObject,
        groupKey: String,
        tmdbId: Int,
        mediaType: TmdbMediaType,
        source: MatchSource,
        confidence: ParseConfidence,
        candidatesTried: List<String>,
    ): TmdbMatch {
        val genres = mutableListOf<String>()
        json.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let(genres::add)
            }
        }
        val runtime = if (mediaType == TmdbMediaType.TV) {
            json.optJSONArray("episode_run_time")?.optInt(0, 0)?.takeIf { it > 0 }
        } else {
            json.optInt("runtime", 0).takeIf { it > 0 }
        }
        return TmdbMatch(
            groupKey = groupKey,
            tmdbId = tmdbId,
            mediaType = mediaType,
            title = json.optString(if (mediaType == TmdbMediaType.TV) "name" else "title"),
            year = yearOf(
                json.optString(if (mediaType == TmdbMediaType.TV) "first_air_date" else "release_date")
            ),
            posterPath = json.optStringOrNull("poster_path"),
            backdropPath = json.optStringOrNull("backdrop_path"),
            overview = json.optString("overview"),
            rating = json.optDoubleOrNull("vote_average"),
            voteCount = json.optIntOrNull("vote_count"),
            genres = genres,
            runtimeMinutes = runtime,
            status = json.optStringOrNull("status"),
            source = source,
            confidence = confidence,
            matchedAtMs = System.currentTimeMillis(),
            candidatesTried = candidatesTried,
        )
    }

    private fun parseSeason(
        json: JSONObject,
        groupKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): TmdbSeasonMeta {
        val episodes = mutableListOf<TmdbEpisodeMeta>()
        json.optJSONArray("episodes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val number = o.optInt("episode_number", 0)
                if (number <= 0) continue
                episodes += TmdbEpisodeMeta(
                    groupKey = groupKey,
                    tmdbId = tmdbId,
                    seasonNumber = o.optInt("season_number", seasonNumber),
                    episodeNumber = number,
                    title = o.optString("name"),
                    stillPath = o.optStringOrNull("still_path"),
                    overview = o.optString("overview"),
                    rating = o.optDoubleOrNull("vote_average"),
                    airDate = o.optStringOrNull("air_date"),
                    runtimeMinutes = o.optInt("runtime", 0).takeIf { it > 0 },
                )
            }
        }
        return TmdbSeasonMeta(
            groupKey = groupKey,
            tmdbId = tmdbId,
            seasonNumber = json.optInt("season_number", seasonNumber),
            name = json.optString("name"),
            overview = json.optString("overview"),
            posterPath = json.optStringOrNull("poster_path"),
            airDate = json.optStringOrNull("air_date"),
            episodeCount = episodes.size,
            fetchedAtMs = System.currentTimeMillis(),
            episodes = episodes,
        )
    }

    private fun yearOf(date: String?): Int? =
        date?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }

    companion object {
        private const val BASE_URL = "https://api.themoviedb.org/3"
        private const val MIN_INTERVAL_MS = 120L
        private const val MAX_ATTEMPTS = 4
    }
}

/** TMDB image CDN URL builder. Paths come from TMDB metadata only. */
object TmdbImages {
    const val DEFAULT_BASE = "https://image.tmdb.org/t/p/"
    @Volatile var baseUrl: String = DEFAULT_BASE

    fun posterUrl(path: String?): String? = url(path, "w500")
    fun backdropUrl(path: String?): String? = url(path, "w1280")
    fun stillUrl(path: String?): String? = url(path, "w500")

    private fun url(path: String?, size: String): String? {
        if (path.isNullOrBlank()) return null
        val base = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return base + size + if (path.startsWith("/")) path else "/$path"
    }
}

// org.json null-safe accessors (optString returns "null" for JSON null).
internal fun JSONObject.optStringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal fun JSONObject.optIntOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

internal fun JSONObject.optDoubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeUnless { it.isNaN() }
