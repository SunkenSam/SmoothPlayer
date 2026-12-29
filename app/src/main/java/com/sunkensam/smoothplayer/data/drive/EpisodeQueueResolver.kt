package com.sunkensam.smoothplayer.data.drive

/**
 * One item inside a resolved Drive playback queue.
 */
data class QueuedEpisode(
    val fileId: String,
    val title: String,
    val episodeLabel: String,
    val isDownloaded: Boolean,
    val season: Int? = null,
    val episode: Int? = null,
)

data class ResolvedQueue(
    val items: List<QueuedEpisode>,
    val skippedOfflineCount: Int = 0,
) {
    val fileIds: List<String> get() = items.map { it.fileId }
    fun nextAfter(currentFileId: String): QueuedEpisode? {
        val idx = items.indexOfFirst { it.fileId == currentFileId }
        return if (idx >= 0 && idx + 1 < items.size) items[idx + 1] else null
    }
    fun previousBefore(currentFileId: String): QueuedEpisode? {
        val idx = items.indexOfFirst { it.fileId == currentFileId }
        return if (idx > 0) items[idx - 1] else null
    }
}

/**
 * Pure Kotlin queue builder (Plan 3, Phase 15):
 * 1. Finds the episode in the parsed Drive library (including alternate variants).
 * 2. Queues the rest of the season in episode order, then following seasons.
 * 3. Falls back to download records if the library is unavailable.
 * 4. For each slot, prefers the downloaded file, then same quality as the current file.
 * 5. Skips specials (season 0) unless playback started inside season 0.
 * 6. Double-episode files appear once; multi-part movies queue parts; single movie has empty queue.
 * 7. Offline mode queues only downloaded episodes and reports how many were skipped.
 */
object EpisodeQueueResolver {

    fun resolve(
        currentFileId: String,
        groups: List<LibraryTitleGroup>,
        filesById: Map<String, DriveFileItem>,
        downloads: Map<String, DownloadRecord>,
        offlineOnly: Boolean = false,
        titleOverrideByGroupKey: Map<String, String> = emptyMap(),
    ): ResolvedQueue {
        val currentFile = filesById[currentFileId]
        val currentQuality = currentFile?.height ?: 0

        // 1. Try parsed Drive library first
        for (group in groups) {
            when (group) {
                is ShowTitleGroup -> {
                    val foundSeason = group.seasons.entries.firstOrNull { (_, slots) ->
                        slots.any { it.primaryFileId == currentFileId || currentFileId in it.variantFileIds }
                    } ?: continue

                    val startedInSpecials = foundSeason.key == 0
                    val showTitle = titleOverrideByGroupKey[group.groupKey]?.takeIf { it.isNotBlank() }
                        ?: group.displayTitle

                    val orderedSeasons = group.seasons.toSortedMap()
                        .filterKeys { season -> season != 0 || startedInSpecials }

                    val rawSlots = mutableListOf<Pair<Int, EpisodeSlot>>()
                    orderedSeasons.forEach { (season, slots) ->
                        slots.sortedBy { it.episode }.forEach { slot ->
                            rawSlots += season to slot
                        }
                    }

                    val seenFiles = HashSet<String>()
                    val items = mutableListOf<QueuedEpisode>()
                    var skippedOffline = 0
                    val currentSlotIdx = rawSlots.indexOfFirst { (_, slot) ->
                        slot.primaryFileId == currentFileId || currentFileId in slot.variantFileIds
                    }

                    rawSlots.forEachIndexed { idx, (season, slot) ->
                        val chosenId = chooseVariant(
                            slot = slot,
                            currentFileId = currentFileId,
                            currentQuality = currentQuality,
                            filesById = filesById,
                            downloads = downloads,
                        )
                        if (!seenFiles.add(chosenId)) return@forEachIndexed
                        val isDownloaded = downloads[chosenId]?.isDownloaded == true
                        if (offlineOnly && !isDownloaded && idx != currentSlotIdx) {
                            skippedOffline++
                            return@forEachIndexed
                        }
                        val label = formatEpisodeLabel(season, slot.episode, filesById[chosenId]?.name.orEmpty())
                        items += QueuedEpisode(
                            fileId = chosenId,
                            title = showTitle,
                            episodeLabel = label,
                            isDownloaded = isDownloaded,
                            season = season,
                            episode = slot.episode,
                        )
                    }
                    return ResolvedQueue(items, skippedOffline)
                }

                is MovieLibraryGroup -> {
                    val allIds = group.fileIdsInPlayOrder + group.variantFileIds
                    if (currentFileId !in allIds) continue
                    // Single movie -> no queue
                    if (group.fileIdsInPlayOrder.size <= 1) {
                        return ResolvedQueue(emptyList())
                    }
                    val movieTitle = titleOverrideByGroupKey[group.groupKey]?.takeIf { it.isNotBlank() }
                        ?: group.displayTitle
                    val items = mutableListOf<QueuedEpisode>()
                    var skippedOffline = 0
                    val curIdx = group.fileIdsInPlayOrder.indexOf(currentFileId)
                    group.fileIdsInPlayOrder.forEachIndexed { idx, id ->
                        val isDl = downloads[id]?.isDownloaded == true
                        if (offlineOnly && !isDl && curIdx >= 0 && idx != curIdx) {
                            skippedOffline++
                            return@forEachIndexed
                        }
                        items += QueuedEpisode(
                            fileId = id,
                            title = movieTitle,
                            episodeLabel = "Part ${idx + 1}",
                            isDownloaded = isDl,
                        )
                    }
                    return ResolvedQueue(items, skippedOffline)
                }
            }
        }

        // 2. Fallback: build queue from download records
        val doneRecords = downloads.values.filter { it.state == DownloadState.DONE }
        if (doneRecords.isNotEmpty()) {
            val clubs = clubDownloads(doneRecords)
            val curClub = clubs.firstOrNull { c -> c.items.any { it.record.fileId == currentFileId } }
            if (curClub != null && !curClub.isMovie) {
                val startedInSpecials = curClub.season == 0
                val sameShow = clubs.filter {
                    !it.isMovie &&
                        it.title.equals(curClub.title, ignoreCase = true) &&
                        (it.season != 0 || startedInSpecials)
                }.sortedBy { it.season ?: Int.MAX_VALUE }

                val items = sameShow.flatMap { club ->
                    club.items.map { item ->
                        QueuedEpisode(
                            fileId = item.record.fileId,
                            title = club.title,
                            episodeLabel = item.episodeLabel ?: item.record.name,
                            isDownloaded = true,
                            season = item.meta.season,
                            episode = item.meta.episode,
                        )
                    }
                }
                return ResolvedQueue(items)
            }
        }

        return ResolvedQueue(emptyList())
    }

    private fun chooseVariant(
        slot: EpisodeSlot,
        currentFileId: String,
        currentQuality: Int,
        filesById: Map<String, DriveFileItem>,
        downloads: Map<String, DownloadRecord>,
    ): String {
        val candidates = (listOf(slot.primaryFileId) + slot.variantFileIds).distinct()
        if (currentFileId in candidates) return currentFileId
        // 1. Prefer downloaded file
        candidates.firstOrNull { downloads[it]?.isDownloaded == true }?.let { return it }
        // 2. Prefer matching video height/quality
        if (currentQuality > 0) {
            candidates.firstOrNull { (filesById[it]?.height ?: 0) == currentQuality }?.let { return it }
        }
        return slot.primaryFileId
    }

    private val DOUBLE_EP_REGEX = Regex("""(?i)S(\d{1,2})E(\d{1,3})\s*[- ]?E(\d{1,3})""")

    private fun formatEpisodeLabel(season: Int, episode: Int, fileName: String): String {
        DOUBLE_EP_REGEX.find(fileName)?.let { m ->
            val s = m.groupValues[1].toIntOrNull()
            val e1 = m.groupValues[2].toIntOrNull()
            val e2 = m.groupValues[3].toIntOrNull()
            if (s != null && e1 != null && e2 != null && e2 > e1) {
                return "S%02dE%02d-E%02d".format(s, e1, e2)
            }
        }
        return "S%02dE%02d".format(season, episode)
    }
}
