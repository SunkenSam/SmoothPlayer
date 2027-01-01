package com.sunkensam.smoothplayer.ui.drive

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.isDownloaded
import com.sunkensam.smoothplayer.data.drive.label
import com.sunkensam.smoothplayer.data.drive.progressFraction
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveFileItem
import com.sunkensam.smoothplayer.data.drive.DriveHistoryEntry
import com.sunkensam.smoothplayer.data.drive.EpisodeSlot
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import com.sunkensam.smoothplayer.data.drive.TmdbEpisodeMeta
import com.sunkensam.smoothplayer.data.drive.TmdbSeasonMeta
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

private enum class SeriesTab(val label: String) { EPISODES("Episodes"), DETAILS("Details") }

// Per-title remembered season (Rahul, 2026-12-28): reopening a title
// restores the season he was on instead of pushing him back to S1.
// Stored in the existing Drive prefs file ("smooth_drive_v1", same file
// DriveSettingsStoreImpl uses) under "remembered_season_<groupKey>",
// groupKey being the title's stable Drive-folder-based key. Season 0
// (Specials) is valid, so presence is checked with contains(), not a
// sentinel value.
private fun rememberedSeason(context: Context, groupKey: String): Int? {
    val prefs = context.applicationContext
        .getSharedPreferences("smooth_drive_v1", Context.MODE_PRIVATE)
    val key = "remembered_season_$groupKey"
    return if (prefs.contains(key)) prefs.getInt(key, 1) else null
}

private fun rememberSeason(context: Context, groupKey: String, season: Int) {
    context.applicationContext
        .getSharedPreferences("smooth_drive_v1", Context.MODE_PRIVATE)
        .edit()
        .putInt("remembered_season_$groupKey", season)
        .apply()
}

@Composable
fun SeriesDetailScreen(
    group: ShowTitleGroup,
    match: TmdbMatch?,
    // Season + episode TMDB metadata (re-added 2026-12-29): rows are the
    // Drive files; TMDB supplies episode title/still when matched.
    seasonMeta: Map<Int, TmdbSeasonMeta> = emptyMap(),
    filesById: Map<String, DriveFileItem>,
    downloads: Map<String, DownloadRecord>,
    historyByFileId: Map<String, DriveHistoryEntry>,
    isSaved: Boolean,
    onBack: () -> Unit,
    onPlayFile: (String, String, String) -> Unit,
    onDownloadFiles: (List<String>) -> Unit,
    onMarkWatched: (List<String>, Boolean) -> Unit,
    onToggleSaved: () -> Unit,
    onReMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = driveDisplayTitle(group, match)
    val context = LocalContext.current
    var tabName by rememberSaveable(group.groupKey) { mutableStateOf(SeriesTab.EPISODES.name) }
    val tab = SeriesTab.values().firstOrNull { it.name == tabName } ?: SeriesTab.EPISODES
    // Restore the remembered season for this title; if it no longer
    // exists in the title's seasons, fall back to the first available.
    var selectedSeason by rememberSaveable(group.groupKey) {
        mutableIntStateOf(
            rememberedSeason(context, group.groupKey)
                ?.takeIf { it in group.seasonNumbers }
                ?: group.seasonNumbers.firstOrNull()
                ?: 1
        )
    }
    fun selectSeason(number: Int) {
        selectedSeason = number
        rememberSeason(context, group.groupKey, number)
    }
    // Keep the selection valid if the group changes under us.
    val season = if (selectedSeason in group.seasonNumbers) {
        selectedSeason
    } else {
        group.seasonNumbers.firstOrNull() ?: selectedSeason
    }

    val orderedSlots = remember(group) {
        group.seasons.entries.sortedBy { it.key }
            .flatMap { (_, slots) -> slots.sortedBy { it.episode } }
    }
    val resumeSlot = remember(orderedSlots, historyByFileId) {
        orderedSlots.firstOrNull { slot ->
            val entry = historyByFileId[slot.primaryFileId]
            entry != null && !entry.finished && entry.positionMs > 0L
        } ?: orderedSlots.firstOrNull { slot ->
            historyByFileId[slot.primaryFileId]?.finished != true
        } ?: orderedSlots.firstOrNull()
    }
    val allPrimaryIds = remember(orderedSlots) { orderedSlots.map { it.primaryFileId } }
    val allWatched = allPrimaryIds.isNotEmpty() &&
        allPrimaryIds.all { historyByFileId[it]?.finished == true }
    val seasonSlots = remember(group, season) {
        (group.seasons[season] ?: emptyList()).sortedBy { it.episode }
    }
    val episodeNumbers = remember(seasonSlots) {
        seasonSlots.map { it.episode }.distinct().sorted()
    }
    val currentSeasonMeta = seasonMeta[season]

    LazyColumn(
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "header") {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                ) {
                    TmdbArtwork(
                        url = TmdbImages.backdropUrl(match?.backdropPath)
                            ?: TmdbImages.posterUrl(match?.posterPath),
                        title = title,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent, SmoothColors.HomeBg.copy(alpha = 0.60f)),
                                ),
                            ),
                    )
                    RoundIconAction(
                        icon = SmoothIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(SmoothDimens.SpaceMd)
                            .frostedGlass(CircleShape),
                    )
                }
                Column(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                    Row(verticalAlignment = Alignment.Top) {
                        TmdbArtwork(
                            url = TmdbImages.posterUrl(match?.posterPath),
                            title = title,
                            modifier = Modifier
                                .width(64.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(SmoothDimens.CardRadius)),
                        )
                        Spacer(Modifier.width(SmoothDimens.SpaceMd))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = SmoothColors.TextMain,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            DriveBadge("Series", accent = true)
                            val meta = driveMetaLine(
                                listOf(
                                    match?.year?.toString(),
                                    driveRuntimeText(match?.runtimeMinutes)?.let { "$it / ep" },
                                    group.seasonNumbers.size.takeIf { it > 0 }
                                        ?.let { if (it == 1) "1 season" else "$it seasons" },
                                    "${group.episodeCount} episodes",
                                    driveRatingText(match?.rating)?.let { "TMDB $it" },
                                ),
                            )
                            if (meta.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(meta, color = SmoothColors.TextSecondary, fontSize = 13.sp)
                            }
                            val genres = match?.genres.orEmpty().joinToString(", ")
                            if (genres.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(genres, color = SmoothColors.TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                    match?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Spacer(Modifier.height(SmoothDimens.SpaceMd))
                        Text(
                            text = overview,
                            color = SmoothColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceLg))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val resume = resumeSlot
                        DrivePrimaryButton(
                            label = when {
                                resume == null -> "No episodes"
                                historyByFileId[resume.primaryFileId]
                                    ?.let { !it.finished && it.positionMs > 0L } == true ->
                                    "Resume ${driveEpisodeLabel(resume.season, resume.episode)}"
                                else -> "Play ${driveEpisodeLabel(resume.season, resume.episode)}"
                            },
                            icon = SmoothIcons.Play,
                            enabled = resume != null,
                            onClick = {
                                if (resume != null) {
                                    // Playback season becomes the remembered one.
                                    selectSeason(resume.season)
                                    onPlayFile(
                                        resume.primaryFileId,
                                        title,
                                        driveEpisodeLabel(resume.season, resume.episode),
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        DriveSecondaryButton(
                            label = if (isSaved) "Saved" else "Save",
                            icon = if (isSaved) SmoothIcons.BookmarkFilled else SmoothIcons.Bookmark,
                            onClick = onToggleSaved,
                        )
                    }
                    val smartStore = remember(context) {
                        com.sunkensam.smoothplayer.data.drive.DriveGraph.get(context).smartDownloads
                    }
                    val smartEnabledGroups by smartStore.enabledGroups.collectAsStateWithLifecycle()
                    val smartEnabled = group.groupKey in smartEnabledGroups
                    var pendingDownloadIds by remember { mutableStateOf<List<String>?>(null) }
                    var pendingDownloadLabel by remember { mutableStateOf("") }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmoothChip(
                            label = if (allWatched) "Mark all unwatched" else "Mark all watched",
                            selected = allWatched,
                            onClick = { onMarkWatched(allPrimaryIds, !allWatched) },
                        )
                        SmoothChip(
                            label = "Download season",
                            selected = false,
                            onClick = {
                                val ids = seasonSlots.map { it.primaryFileId }
                                    .filter { downloads[it]?.isDownloaded != true }
                                if (ids.isNotEmpty()) {
                                    pendingDownloadLabel = "Season $season"
                                    pendingDownloadIds = ids
                                }
                            },
                        )
                        SmoothChip(
                            label = "Download next 5",
                            selected = false,
                            onClick = {
                                val orderedAll = group.seasons.toSortedMap()
                                    .filterKeys { it != 0 }.values.flatten()
                                    .map { it.primaryFileId }
                                val watchedSet = historyByFileId.filterValues { it.finished }.keys
                                val existingSet = downloads.keys
                                val picked = com.sunkensam.smoothplayer.data.drive.SmartDownloadPlanner
                                    .pickNextEpisodes(orderedAll, watchedSet, existingSet, limit = 5)
                                if (picked.isNotEmpty()) {
                                    pendingDownloadLabel = "Next ${picked.size} episodes"
                                    pendingDownloadIds = picked
                                }
                            },
                        )
                        SmoothChip(
                            label = if (smartEnabled) "Smart DL: On" else "Smart DL: Off",
                            selected = smartEnabled,
                            onClick = { smartStore.setEnabled(group.groupKey, !smartEnabled) },
                        )
                        SmoothChip(
                            label = "Re-match",
                            selected = false,
                            onClick = onReMatch,
                        )
                    }

                    pendingDownloadIds?.let { ids ->
                        val totalBytes = ids.sumOf { filesById[it]?.sizeBytes ?: 0L }
                        val freeBytes = remember(ids) {
                            com.sunkensam.smoothplayer.data.drive.DriveGraph.get(context).downloads.availableStorageBytes
                        }
                        val canFit = com.sunkensam.smoothplayer.data.drive.SmartDownloadPlanner
                            .canFitDownload(totalBytes, freeBytes)
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { pendingDownloadIds = null },
                            containerColor = SmoothColors.SheetBgSolid,
                            title = {
                                Text(
                                    "Download $pendingDownloadLabel?",
                                    color = SmoothColors.TextMain,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            text = {
                                Text(
                                    text = buildString {
                                        append("${ids.size} episode(s)")
                                        val sizeStr = MediaFormat.formatSize(totalBytes)
                                        if (sizeStr.isNotBlank()) append(" • $sizeStr")
                                        if (freeBytes > 0L && freeBytes != Long.MAX_VALUE) {
                                            append("\nFree space: ${MediaFormat.formatSize(freeBytes)}")
                                        }
                                        if (!canFit) {
                                            append("\n\nNot enough space (keeps 1 GB spare). Free up storage first.")
                                        }
                                    },
                                    color = if (canFit) SmoothColors.TextSecondary else SmoothColors.Danger,
                                    fontSize = 14.sp,
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(
                                    enabled = canFit,
                                    onClick = {
                                        onDownloadFiles(ids)
                                        pendingDownloadIds = null
                                    },
                                ) {
                                    Text(
                                        "Start",
                                        color = if (canFit) SmoothColors.Accent else SmoothColors.TextTertiary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { pendingDownloadIds = null }) {
                                    Text("Cancel", color = SmoothColors.TextSecondary)
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceLg))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SeriesTab.values().forEach { option ->
                            SmoothChip(
                                label = option.label,
                                selected = tab == option,
                                onClick = { tabName = option.name },
                            )
                        }
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                }
            }
        }

        when (tab) {
            SeriesTab.EPISODES -> {
                if (group.seasonNumbers.isNotEmpty()) {
                    item(key = "seasons") {
                        // Season dropdown pill (Compact List, 2026-12-29);
                        // opens on the remembered season.
                        var seasonMenuOpen by remember { mutableStateOf(false) }
                        Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                            SmoothChip(
                                label = (seasonMeta[season]?.name
                                    ?.takeIf { it.isNotBlank() }
                                    ?: if (season == 0) "Specials" else "Season $season") + "  ▾",
                                selected = true,
                                onClick = { seasonMenuOpen = true },
                            )
                            DropdownMenu(
                                expanded = seasonMenuOpen,
                                onDismissRequest = { seasonMenuOpen = false },
                                containerColor = SmoothColors.SheetBgSolid,
                            ) {
                                group.seasonNumbers.forEach { number ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                seasonMeta[number]?.name
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?: if (number == 0) "Specials"
                                                    else "Season $number",
                                                color = if (season == number) SmoothColors.Accent
                                                else SmoothColors.TextMain,
                                                fontWeight = if (season == number) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            selectSeason(number)
                                            seasonMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                        currentSeasonMeta?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                            Text(
                                text = overview,
                                color = SmoothColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(
                                    horizontal = SmoothDimens.SpaceLg,
                                    vertical = SmoothDimens.SpaceSm,
                                ),
                            )
                        }
                        Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    }
                }
                if (episodeNumbers.isEmpty()) {
                    item(key = "no-episodes") {
                        Text(
                            text = "No episodes found in the selected folders for this season.",
                            color = SmoothColors.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg),
                        )
                    }
                }
                items(seasonSlots, key = { "ep-${it.season}-${it.episode}-${it.primaryFileId}" }) { slot ->
                    Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                            EpisodeRow(
                                slot = slot,
                                episodeMeta = currentSeasonMeta?.episode(slot.episode),
                                posterPath = currentSeasonMeta?.posterPath ?: match?.posterPath,
                                file = filesById[slot.primaryFileId],
                                download = downloads[slot.primaryFileId],
                                history = historyByFileId[slot.primaryFileId],
                                onPlay = {
                                    // Playback season becomes the remembered one.
                                    selectSeason(slot.season)
                                    onPlayFile(
                                        slot.primaryFileId,
                                        title,
                                        driveEpisodeLabel(slot.season, slot.episode),
                                    )
                                },
                                onDownload = { onDownloadFiles(listOf(slot.primaryFileId)) },
                                onToggleWatched = { watched ->
                                    onMarkWatched(listOf(slot.primaryFileId), watched)
                                },
                            )
                    }
                }
                if (group.extraFileIds.isNotEmpty()) {
                    item(key = "extras-title") {
                        DriveSectionTitle(
                            "Extras",
                            modifier = Modifier.padding(
                                start = SmoothDimens.SpaceLg,
                                top = SmoothDimens.SpaceLg,
                                bottom = SmoothDimens.SpaceMd,
                            ),
                        )
                    }
                    items(group.extraFileIds, key = { "extra-$it" }) { fileId ->
                        Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                            ExtraFileRow(
                                fileId = fileId,
                                file = filesById[fileId],
                                download = downloads[fileId],
                                history = historyByFileId[fileId],
                                onPlay = { onPlayFile(fileId, title, "Extras") },
                                onDownload = { onDownloadFiles(listOf(fileId)) },
                            )
                        }
                    }
                }
                if (group.movieFileIds.isNotEmpty()) {
                    item(key = "movies-title") {
                        DriveSectionTitle(
                            "Movies",
                            modifier = Modifier.padding(
                                start = SmoothDimens.SpaceLg,
                                top = SmoothDimens.SpaceLg,
                                bottom = SmoothDimens.SpaceMd,
                            ),
                        )
                    }
                    items(group.movieFileIds, key = { "movie-$it" }) { fileId ->
                        Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                            ExtraFileRow(
                                fileId = fileId,
                                file = filesById[fileId],
                                download = downloads[fileId],
                                history = historyByFileId[fileId],
                                onPlay = { onPlayFile(fileId, title, "") },
                                onDownload = { onDownloadFiles(listOf(fileId)) },
                            )
                        }
                    }
                }
                if (group.unclassifiedFileIds.isNotEmpty()) {
                    item(key = "unclassified-title") {
                        DriveSectionTitle(
                            "Unclassified",
                            modifier = Modifier.padding(
                                start = SmoothDimens.SpaceLg,
                                top = SmoothDimens.SpaceLg,
                                bottom = SmoothDimens.SpaceMd,
                            ),
                        )
                    }
                    items(group.unclassifiedFileIds, key = { "unclassified-$it" }) { fileId ->
                        Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                            ExtraFileRow(
                                fileId = fileId,
                                file = filesById[fileId],
                                download = downloads[fileId],
                                history = historyByFileId[fileId],
                                onPlay = { onPlayFile(fileId, title, "") },
                                onDownload = { onDownloadFiles(listOf(fileId)) },
                            )
                        }
                    }
                }
            }
            SeriesTab.DETAILS -> {
                item(key = "details") {
                    SeriesDetails(group = group, match = match, filesById = filesById)
                }
            }
        }

        item(key = "bottom-spacer") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
    }
}

@Composable
private fun EpisodeRow(
    slot: EpisodeSlot,
    episodeMeta: TmdbEpisodeMeta?,
    posterPath: String?,
    file: DriveFileItem?,
    download: DownloadRecord?,
    history: DriveHistoryEntry?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onToggleWatched: (Boolean) -> Unit,
) {
    val watched = history?.finished == true
    // TMDB episode title when matched, Drive filename as fallback.
    val episodeTitle = episodeMeta?.title?.takeIf { it.isNotBlank() }
        ?: file?.name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        ?: "Episode ${slot.episode}"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onPlay)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            TmdbArtwork(
                url = TmdbImages.stillUrl(episodeMeta?.stillPath)
                    ?: TmdbImages.posterUrl(posterPath),
                title = episodeTitle,
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .border(0.75.dp, SmoothColors.GlassBorder, RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${driveEpisodeLabel(slot.season, slot.episode)}  •  $episodeTitle",
                    color = SmoothColors.TextMain,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaLine = driveMetaLine(
                    listOf(
                        episodeMeta?.airDate?.takeIf { it.isNotBlank() },
                        driveRatingText(episodeMeta?.rating)?.let { "TMDB $it" },
                        file?.durationMs?.takeIf { it > 0L }
                            ?.let { MediaFormat.formatDuration(it) }
                            ?: driveRuntimeText(episodeMeta?.runtimeMinutes),
                        file?.sizeBytes?.takeIf { it > 0L }
                            ?.let { MediaFormat.formatSize(it) },
                        if (download?.isDownloaded == true) "Offline" else null,
                    ),
                )
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        metaLine,
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                episodeMeta?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = overview,
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (slot.variantFileIds.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "+${slot.variantFileIds.size} duplicate " +
                            if (slot.variantFileIds.size == 1) "version" else "versions",
                        color = SmoothColors.TextTertiary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (watched) SmoothColors.Accent else SmoothColors.GlassFill)
                        .border(
                            1.dp,
                            if (watched) SmoothColors.Accent else SmoothColors.GlassBorder,
                            CircleShape,
                        )
                        .clickable { onToggleWatched(!watched) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SmoothIcons.Check,
                        contentDescription = if (watched) "Mark unwatched" else "Mark watched",
                        tint = if (watched) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                DownloadStateChip(download = download, onDownload = onDownload)
            }
        }
        if (history != null && !history.finished && history.positionMs > 0L) {
            Spacer(Modifier.height(10.dp))
            DriveProgressBar(history.progressFraction)
        }
        if (download?.state == DownloadState.DOWNLOADING) {
            Spacer(Modifier.height(10.dp))
            DriveProgressBar(download.progressFraction)
        }
    }
}

@Composable
internal fun DownloadStateChip(download: DownloadRecord?, onDownload: () -> Unit) {
    val active = download?.isDownloaded == true
    val downloading = download?.state == DownloadState.DOWNLOADING
    val clickable = download == null || download.state == DownloadState.FAILED
    Box(
        modifier = Modifier
            .size(38.dp)
            .frostedGlass(
                shape = CircleShape,
                accent = active || downloading,
                borderColor = when {
                    active -> SmoothColors.AccentBorder
                    download?.state == DownloadState.FAILED -> SmoothColors.Danger.copy(alpha = 0.5f)
                    else -> null
                },
            )
            .clickable(enabled = clickable) { onDownload() },
        contentAlignment = Alignment.Center,
    ) {
        when {
            downloading -> Text(
                text = "${((download?.progressFraction ?: 0f) * 100).toInt()}%",
                color = SmoothColors.Accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            active -> Icon(
                imageVector = SmoothIcons.Check,
                contentDescription = "Downloaded",
                tint = SmoothColors.Accent,
                modifier = Modifier.size(18.dp),
            )
            download?.state == DownloadState.FAILED -> Icon(
                imageVector = SmoothIcons.Refresh,
                contentDescription = "Retry download",
                tint = SmoothColors.Danger,
                modifier = Modifier.size(17.dp),
            )
            download?.state == DownloadState.QUEUED || download?.state == DownloadState.PAUSED -> Icon(
                imageVector = SmoothIcons.Pause,
                contentDescription = download.state.label,
                tint = SmoothColors.Accent,
                modifier = Modifier.size(16.dp),
            )
            else -> Icon(
                imageVector = SmoothIcons.Download,
                contentDescription = "Download",
                tint = SmoothColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ExtraFileRow(
    fileId: String,
    file: DriveFileItem?,
    download: DownloadRecord?,
    history: DriveHistoryEntry?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            SmoothIcons.Video,
            contentDescription = null,
            tint = SmoothColors.Accent,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file?.name?.takeIf { it.isNotBlank() } ?: fileId,
                color = SmoothColors.TextMain,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val metaLine = driveMetaLine(
                listOf(
                    file?.durationMs?.takeIf { it > 0L }?.let { MediaFormat.formatDuration(it) },
                    file?.sizeBytes?.takeIf { it > 0L }?.let { MediaFormat.formatSize(it) },
                    if (history?.finished == true) "Watched" else null,
                ),
            )
            if (metaLine.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(metaLine, color = SmoothColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        DownloadStateChip(download = download, onDownload = onDownload)
    }
}

@Composable
private fun SeriesDetails(
    group: ShowTitleGroup,
    match: TmdbMatch?,
    filesById: Map<String, DriveFileItem>,
) {
    val variantCount = group.seasons.values.sumOf { slots ->
        slots.sumOf { it.variantFileIds.size }
    }
    Column(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
        match?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            DriveSectionTitle("Overview")
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                    .padding(14.dp),
            ) {
                Text(overview, color = SmoothColors.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(SmoothDimens.SpaceLg))
        }
        DriveSectionTitle("Details")
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            DetailRow("Genres", match?.genres.orEmpty().joinToString(", "))
            DetailRow("Status", match?.status.orEmpty())
            DetailRow("First aired", match?.year?.toString().orEmpty())
            DetailRow(
                "TMDB rating",
                driveMetaLine(
                    listOf(
                        driveRatingText(match?.rating),
                        match?.voteCount?.takeIf { it > 0 }?.let { "$it votes" },
                    ),
                ),
            )
            DetailRow("Match", if (match?.tmdbId != null) "Matched on TMDB" else "No TMDB match")
        }
        Spacer(Modifier.height(SmoothDimens.SpaceLg))
        DriveSectionTitle("In your Drive")
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            DetailRow("Episodes", group.episodeCount.toString())
            DetailRow(
                "Seasons",
                group.seasonNumbers.joinToString(", ") { if (it == 0) "Specials" else it.toString() },
            )
            DetailRow("Total size", MediaFormat.formatSize(group.totalSizeBytes))
            DetailRow("Folder branch", group.branch)
            DetailRow("Duplicate versions", variantCount.toString())
            DetailRow("Extras", group.extraFileIds.size.toString())
            DetailRow("Movie files", group.movieFileIds.size.toString())
            DetailRow("Unclassified files", group.unclassifiedFileIds.size.toString())
            val knownFiles = libraryGroupFileIds(group).count { filesById.containsKey(it) }
            if (knownFiles > 0) DetailRow("Files indexed", knownFiles.toString())
        }
    }
}

@Composable
internal fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = SmoothColors.TextTertiary,
            fontSize = 13.sp,
            modifier = Modifier.weight(0.38f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            color = SmoothColors.TextMain,
            fontSize = 13.sp,
            modifier = Modifier.weight(0.62f),
        )
    }
}
