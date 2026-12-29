package com.sunkensam.smoothplayer.data.drive

import com.sunkensam.smoothplayer.data.HistoryEntry

/**
 * Anvil-side rich models layered over Asterion's landed contract
 * (021ac46, v2.1.0). Landed names are never redeclared: TmdbCacheEntry /
 * TmdbOverride / OverrideStore / TmdbCacheStore are the persistence
 * shapes; [TmdbMatch] is the UI-facing join built from them (extra
 * fields ride in TmdbCacheEntry.rawJson).
 */

val TmdbMediaType.apiValue: String
    get() = if (this == TmdbMediaType.TV) "tv" else "movie"

enum class MatchSource { AUTO, MANUAL }

/**
 * Match for one library group. A null [tmdbId] with source MANUAL means
 * "no match — keep folder name"; null with AUTO means not yet matched
 * confidently. Manual matches are sticky and never expire.
 */
data class TmdbMatch(
    val groupKey: String,
    val tmdbId: Int? = null,
    val mediaType: TmdbMediaType = TmdbMediaType.TV,
    val title: String = "",
    val year: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String = "",
    val rating: Double? = null,
    val voteCount: Int? = null,
    val genres: List<String> = emptyList(),
    /** Episode runtime for TV, total runtime for movies. */
    val runtimeMinutes: Int? = null,
    val status: String? = null,
    val source: MatchSource = MatchSource.AUTO,
    val confidence: ParseConfidence = ParseConfidence.HIGH,
    val matchedAtMs: Long = 0L,
    val candidatesTried: List<String> = emptyList(),
)

/**
 * Cached TMDB episode metadata for one Drive episode slot.
 * Re-added 2026-12-29 (Rahul reversed the 2026-12-28 title/season-only
 * rule): episode titles/stills come from TMDB when matched, with the
 * Drive filename / season poster as fallback. Drive files stay the
 * playable rows — TMDB never creates rows for missing episodes.
 */
data class TmdbEpisodeMeta(
    val groupKey: String,
    val tmdbId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String = "",
    val stillPath: String? = null,
    val overview: String = "",
    val rating: Double? = null,
    val airDate: String? = null,
    val runtimeMinutes: Int? = null,
)

/** Cached TMDB season metadata for a matched show, incl. its episodes. */
data class TmdbSeasonMeta(
    val groupKey: String,
    val tmdbId: Int,
    val seasonNumber: Int,
    val name: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val airDate: String? = null,
    val episodeCount: Int = 0,
    val fetchedAtMs: Long = 0L,
    val episodes: List<TmdbEpisodeMeta> = emptyList(),
) {
    fun episode(number: Int): TmdbEpisodeMeta? =
        episodes.firstOrNull { it.episodeNumber == number }
}

/** One TMDB search result, for auto-matching and the re-match sheet. */
data class TmdbSearchResult(
    val tmdbId: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val year: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String = "",
    val rating: Double? = null,
    val voteCount: Int? = null,
)

/** A browsable Drive folder for the multi-select folder picker. */
data class DriveFolderNode(
    val id: String,
    val name: String,
    val ancestorSegments: List<String> = emptyList(),
    val hasChildren: Boolean = true,
    val childCount: Int? = null,
)

/** Download helpers over the landed DownloadRecord shape. */
val DownloadRecord.progressFraction: Float
    get() = if (sizeBytes > 0L) {
        (downloadedBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

val DownloadRecord.isDownloaded: Boolean
    get() = state == DownloadState.DONE && localPath.isNotBlank()

val DownloadState.label: String
    get() = when (this) {
        DownloadState.QUEUED -> "Queued"
        DownloadState.DOWNLOADING -> "Downloading"
        DownloadState.VERIFYING -> "Verifying"
        DownloadState.WAITING -> "Waiting"
        DownloadState.PAUSED -> "Paused"
        DownloadState.DONE -> "Downloaded"
        DownloadState.FAILED -> "Failed"
    }

/**
 * UI view of a Drive history entry. Persistence is the merged
 * HistoryStore keyed `drive:fileId` (landed DriveHistory in
 * DriveGraph.kt); this is only the joined view for Continue Watching.
 */
data class DriveHistoryEntry(
    val fileId: String,
    val groupKey: String = "",
    val title: String = "",
    val episodeLabel: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    val finished: Boolean = false,
    val speed: Double? = null,
    val audioTrackId: Int? = null,
    val subTrackId: Int? = null,
    val subDisabled: Boolean = false,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)
}

/** HistoryEntry (drive:fileId uri) -> UI view. Null for local entries. */
fun HistoryEntry.toDriveHistoryEntry(
    groupKey: String = "",
    episodeLabel: String = "",
): DriveHistoryEntry? {
    val fileId = DriveHistory.fileId(uri) ?: return null
    return DriveHistoryEntry(
        fileId = fileId,
        groupKey = groupKey,
        title = title,
        episodeLabel = episodeLabel,
        positionMs = positionMs,
        durationMs = durationMs,
        lastPlayedAtMs = lastPlayedAt,
        finished = finished,
        speed = speed,
        audioTrackId = audioTrackId,
        subTrackId = subTrackId,
        subDisabled = subDisabled,
    )
}
