package com.sunkensam.smoothplayer.data.drive

/**
 * Smart clubbing of downloaded Drive files for the Home / Your Library
 * page (Rahul, 2026-12-28): downloads appear on the main page clubbed
 * by series + season separately — Series A S1, Series B, and Series A
 * S2 are three different cards. Movies are single-title clubs.
 *
 * Grouping metadata is persisted on the [DownloadRecord] at enqueue
 * time (see [DownloadGroupMeta]); records downloaded before this
 * existed are backfilled at read time from the cached Drive index
 * (parser groups + TMDB match), then from filename parsing
 * (SxxExx / NxNN), then as a single-file club. TMDB is used only for
 * the title cover, season grouping and (since 2026-12-29) episode
 * titles/stills; playable rows always come from Drive files.
 */

/** Grouping metadata captured when a download is enqueued. */
data class DownloadGroupMeta(
    val groupKey: String = "",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val episodeEnd: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val localPosterPath: String? = null,
    val localBackdropPath: String? = null,
    val isMovie: Boolean = false,
) {
    val isUsable: Boolean get() = groupKey.isNotBlank() || title.isNotBlank()
}

/** Metadata persisted on a record, if any. */
val DownloadRecord.groupMeta: DownloadGroupMeta
    get() = DownloadGroupMeta(
        groupKey = groupKey,
        title = groupTitle,
        season = season,
        episode = episode,
        episodeEnd = episodeEnd,
        posterPath = posterPath,
        backdropPath = backdropPath,
        localPosterPath = localPosterPath,
        localBackdropPath = localBackdropPath,
        isMovie = isMovie,
    )

/** One downloaded file inside a club, with its resolved metadata. */
data class DownloadedItem(
    val record: DownloadRecord,
    val meta: DownloadGroupMeta,
) {
    /** SxxExx label from parsed numbers; null for movies/extras. */
    val episodeLabel: String?
        get() {
            val s = meta.season ?: return null
            val e = meta.episode ?: return null
            val end = meta.episodeEnd
            return if (end != null && end > e) {
                "S%02dE%02d-E%02d".format(s, e, end)
            } else {
                "S%02dE%02d".format(s, e)
            }
        }
}

/** A series+season (or single movie / fallback) club of downloads. */
data class DownloadClub(
    val clubKey: String,
    val title: String,
    val season: Int?,
    val isMovie: Boolean,
    val posterPath: String?,
    val backdropPath: String? = null,
    val localPosterPath: String? = null,
    val localBackdropPath: String? = null,
    val items: List<DownloadedItem>,
) {
    val episodeCount: Int get() = items.size
    val totalSizeBytes: Long get() = items.sumOf { it.record.sizeBytes }
    val latestUpdatedMs: Long get() = items.maxOfOrNull { it.record.updatedAtMs } ?: 0L
    val seasonLabel: String
        get() = when {
            isMovie -> "Movie"
            season == 0 -> "Specials"
            season != null -> "Season $season"
            else -> "Downloaded"
        }
    val countLabel: String
        get() = when {
            isMovie && items.size == 1 -> "Available offline"
            season != null -> if (items.size == 1) "1 episode" else "${items.size} episodes"
            items.size == 1 -> "1 file"
            else -> "${items.size} files"
        }
}

/**
 * fileId -> grouping metadata for every file in the parsed library.
 * Used both to stamp new downloads at enqueue time and to backfill
 * records that predate persisted metadata.
 */
fun downloadMetaByFileId(
    groups: List<LibraryTitleGroup>,
    matches: Map<String, TmdbMatch>,
): Map<String, DownloadGroupMeta> {
    val out = mutableMapOf<String, DownloadGroupMeta>()
    groups.forEach { group ->
        val match = matches[group.groupKey]
        val title = match?.title?.takeIf { it.isNotBlank() } ?: group.displayTitle
        val poster = match?.posterPath
        val backdrop = match?.backdropPath
        when (group) {
            is ShowTitleGroup -> {
                group.seasons.forEach { (season, slots) ->
                    slots.forEach { slot ->
                        val meta = DownloadGroupMeta(
                            groupKey = group.groupKey,
                            title = title,
                            season = season,
                            episode = slot.episode,
                            posterPath = poster,
                            backdropPath = backdrop,
                            isMovie = false,
                        )
                        out[slot.primaryFileId] = meta
                        slot.variantFileIds.forEach { out[it] = meta }
                    }
                }
                // Extras / in-show movies / unclassified club with the
                // show but outside any season, so they never pollute
                // an episode club.
                (group.extraFileIds + group.movieFileIds + group.unclassifiedFileIds)
                    .forEach { id ->
                        out.putIfAbsent(
                            id,
                            DownloadGroupMeta(
                                groupKey = group.groupKey,
                                title = title,
                                posterPath = poster,
                                backdropPath = backdrop,
                                isMovie = false,
                            ),
                        )
                    }
            }
            is MovieLibraryGroup -> {
                (group.fileIdsInPlayOrder + group.variantFileIds).forEach { id ->
                    out[id] = DownloadGroupMeta(
                        groupKey = group.groupKey,
                        title = title,
                        posterPath = poster,
                        backdropPath = backdrop,
                        isMovie = true,
                    )
                }
            }
        }
    }
    return out
}

/**
 * Club completed downloads by series + season (separately), movies as
 * single titles. Resolution order per record: persisted metadata,
 * then [libraryMeta] backfill from the cached Drive index, then
 * filename parsing, then a single-file club.
 */
fun clubDownloads(
    records: List<DownloadRecord>,
    libraryMeta: Map<String, DownloadGroupMeta> = emptyMap(),
): List<DownloadClub> {
    val done = records.filter { it.state == DownloadState.DONE }
    if (done.isEmpty()) return emptyList()

    val items = done.map { record ->
        val persisted = record.groupMeta
        val fromLibrary = libraryMeta[record.fileId]
        val meta = when {
            persisted.isUsable -> persisted.copy(
                // Fill gaps (e.g. poster/backdrop matched after download) from
                // the library without overriding what was stamped.
                title = persisted.title.ifBlank { fromLibrary?.title.orEmpty() },
                season = persisted.season ?: fromLibrary?.season,
                episode = persisted.episode ?: fromLibrary?.episode,
                episodeEnd = persisted.episodeEnd ?: fromLibrary?.episodeEnd,
                posterPath = persisted.posterPath ?: fromLibrary?.posterPath,
                backdropPath = persisted.backdropPath ?: fromLibrary?.backdropPath,
                localPosterPath = persisted.localPosterPath ?: record.localPosterPath,
                localBackdropPath = persisted.localBackdropPath ?: record.localBackdropPath,
            )
            fromLibrary != null -> fromLibrary.copy(
                localPosterPath = record.localPosterPath,
                localBackdropPath = record.localBackdropPath,
            )
            else -> (filenameMeta(record) ?: DownloadGroupMeta(
                groupKey = "file:${record.fileId}",
                title = cleanDownloadTitle(record.name),
            )).copy(
                localPosterPath = record.localPosterPath,
                localBackdropPath = record.localBackdropPath,
            )
        }
        DownloadedItem(record, meta)
    }

    // Build an unambiguous mapping from normalized show title -> canonical
    // library groupKey so filename-parsed items for the same show merge into
    // the library card instead of splitting into two cards.
    val libKeysByTitle = mutableMapOf<String, MutableSet<String>>()
    items.forEach { item ->
        val key = item.meta.groupKey
        val norm = normalizeTitle(item.meta.title)
        if (!item.meta.isMovie && norm.isNotBlank() && key.isNotBlank() &&
            !key.startsWith("name:") && !key.startsWith("file:")
        ) {
            libKeysByTitle.getOrPut(norm) { mutableSetOf() }.add(key)
        }
    }
    val canonicalByTitle = libKeysByTitle
        .filterValues { it.size == 1 }
        .mapValues { it.value.first() }

    return items
        .groupBy { clubKeyOf(it.meta, it.record, canonicalByTitle) }
        .map { (key, clubItems) ->
            val sorted = clubItems.sortedWith(
                compareBy<DownloadedItem> { it.meta.episode ?: Int.MAX_VALUE }
                    .thenBy { it.record.name.lowercase() },
            )
            val bestMeta = sorted.firstOrNull {
                !it.meta.groupKey.startsWith("name:") && !it.meta.groupKey.startsWith("file:")
            }?.meta ?: sorted.first().meta
            DownloadClub(
                clubKey = key,
                title = bestMeta.title.ifBlank { cleanDownloadTitle(sorted.first().record.name) },
                season = bestMeta.season,
                isMovie = bestMeta.isMovie,
                posterPath = sorted.firstNotNullOfOrNull { it.meta.posterPath },
                backdropPath = sorted.firstNotNullOfOrNull { it.meta.backdropPath },
                localPosterPath = sorted.firstNotNullOfOrNull { it.meta.localPosterPath },
                localBackdropPath = sorted.firstNotNullOfOrNull { it.meta.localBackdropPath },
                items = sorted,
            )
        }
        .sortedWith(
            compareByDescending<DownloadClub> { it.latestUpdatedMs }
                .thenBy { it.title.lowercase() }
                .thenBy { it.season ?: Int.MAX_VALUE },
        )
}

private fun clubKeyOf(
    meta: DownloadGroupMeta,
    record: DownloadRecord,
    canonicalByTitle: Map<String, String> = emptyMap(),
): String {
    val norm = normalizeTitle(meta.title)
    val rawKey = meta.groupKey
    val base = when {
        !meta.isMovie && (rawKey.isBlank() || rawKey.startsWith("name:")) && norm in canonicalByTitle ->
            canonicalByTitle.getValue(norm)
        rawKey.isNotBlank() -> rawKey
        norm.isNotBlank() -> "name:$norm"
        else -> "file:${record.fileId}"
    }
    return when {
        meta.isMovie -> "movie:$base"
        meta.season != null -> "$base|s${meta.season}"
        else -> "$base|misc"
    }
}

private val FILENAME_SXXEXX = Regex(
    """(?i)(?<![A-Za-z0-9])S(\d{1,2})E(\d{1,3})((?:\s*[- ]?E\d{1,3})*)""",
)
private val FILENAME_NXNN = Regex("""(?<![\dxX])(\d{1,2})x(\d{1,3})(?!\d)""")
private val FILENAME_E_TAIL = Regex("""(?i)E(\d{1,3})""")

/**
 * Last-resort metadata from the filename alone (index unavailable or
 * file no longer in a selected folder): "The.Office.S02E03.mkv" clubs
 * under The Office / Season 2. Title is the cleaned prefix before the
 * episode marker; no marker means no guess.
 */
private fun filenameMeta(record: DownloadRecord): DownloadGroupMeta? {
    val name = record.name
    FILENAME_SXXEXX.find(name)?.let { m ->
        val title = cleanDownloadTitle(name.substring(0, m.range.first))
        if (title.isBlank()) return null
        val episode = m.groupValues[2].toIntOrNull() ?: return null
        val tail = FILENAME_E_TAIL.findAll(m.groupValues[3])
            .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull()
        return DownloadGroupMeta(
            groupKey = "name:${normalizeTitle(title)}",
            title = title,
            season = m.groupValues[1].toIntOrNull(),
            episode = episode,
            episodeEnd = tail?.takeIf { it > episode },
        )
    }
    FILENAME_NXNN.find(name)?.let { m ->
        val title = cleanDownloadTitle(name.substring(0, m.range.first))
        if (title.isBlank()) return null
        return DownloadGroupMeta(
            groupKey = "name:${normalizeTitle(title)}",
            title = title,
            season = m.groupValues[1].toIntOrNull(),
            episode = m.groupValues[2].toIntOrNull(),
        )
    }
    return null
}

private fun normalizeTitle(title: String): String =
    title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

private val MEDIA_EXT_SUFFIX = Regex("""(?i)\.(mkv|mp4|mov|m4v|avi|webm|wmv|flv|ts|m2ts|mpg|mpeg|ogv|3gp|mp3|m4a|aac|flac|ogg|opus|wav|wma|mka|ape|m4b)$""")

/** "The.Office.S02E03" prefix / raw filename -> readable title. */
fun cleanDownloadTitle(raw: String): String {
    var s = raw.replace(MEDIA_EXT_SUFFIX, "")
    s = s.replace(Regex("[._]+"), " ")
    s = s.replace(Regex("""\s*[-–—]\s*$"""), "")
    s = s.replace(Regex("""\s+"""), " ").trim()
    return s.ifBlank { raw }
}
