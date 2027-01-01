package com.sunkensam.smoothplayer.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DriveHistory
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.ui.drive.TmdbArtwork
import com.sunkensam.smoothplayer.ui.components.BitmapOrPlaceholder
import com.sunkensam.smoothplayer.ui.components.MultiSelectAction
import com.sunkensam.smoothplayer.ui.components.MultiSelectFloatingBar
import com.sunkensam.smoothplayer.ui.components.SelectionCheckBadge
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

private val RECENT_EP_REGEX = Regex("""(?i)\b(S\d{1,2}\s*E\d{1,3}(?:\s*[- ]?E\d{1,3})?)\b""")

private enum class RecentFilter(val label: String) {
    ALL("All"),
    PROGRESS("In Progress"),
    WATCHED("Watched"),
    DRIVE("Drive"),
    LOCAL("Local"),
}

private fun recentDisplayTitle(entry: HistoryEntry, art: DriveArtInfo?): String {
    val epTag = RECENT_EP_REGEX.find("${entry.folder} ${entry.title}")?.groupValues?.get(1)
        ?.replace(" ", "")?.uppercase()
    val base = art?.episodeTitle?.takeIf { it.isNotBlank() }
        ?: art?.title?.takeIf { it.isNotBlank() }
        ?: entry.cleanTitle
    return if (epTag != null && !base.contains(epTag, ignoreCase = true)) "$epTag · $base" else base
}

private fun recentSeriesKey(entry: HistoryEntry, art: DriveArtInfo?): String? {
    if (art != null && !art.isMovie && art.title.isNotBlank()) return art.title
    val epMatch = RECENT_EP_REGEX.find("${entry.folder} ${entry.title}") ?: return null
    val folderName = entry.folder.substringAfterLast('/').trim()
    if (folderName.isNotBlank() && !folderName.equals("Internal Storage", ignoreCase = true)) {
        return folderName
    }
    return entry.cleanTitle.substringBefore(epMatch.value).trim(' ', '-', '·', ':').ifBlank { null }
}

private fun recentStatusLabel(entry: HistoryEntry): String = when {
    entry.finished -> "Watched"
    entry.positionMs > 0L && entry.durationMs > 0L -> "${MediaFormat.formatDuration(entry.remainingMs)} left"
    entry.isExternal -> "Tap to resume"
    else -> "Not started"
}

/**
 * Redesigned Recent / History screen matching the HTML preview:
 * - Header + status/source filter pills + Grouped/List toggle
 * - Last Played spotlight card + Watch Pulse stats card
 * - Responsive In Progress horizontal cards (3-col on wide tablets)
 * - Smart collapsible Series Group (eliminates repeated cast thumbnails)
 * - Watched Earlier section
 *
 * 100% backed by SmoothColors & frostedGlass() so every Glass preset,
 * GlassStyle (Clear/Frosted/Solid), and Material You (Light/Dark/AMOLED)
 * renders with crisp contrast and zero reflected edges.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentHubScreen(
    history: List<HistoryEntry>,
    allItems: List<MediaItem>,
    driveArt: Map<String, DriveArtInfo>,
    viewModel: HomeViewModel,
    onPlayHistory: (HistoryEntry, Boolean) -> Unit,
    onMoreHistory: (HistoryEntry, MediaItem?) -> Unit,
    onPlayHistoryQueue: (List<HistoryEntry>) -> Unit = {},
    onOpenStream: () -> Unit,
) {
    var filterName by rememberSaveable { mutableStateOf(RecentFilter.ALL.name) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedUris.isNotEmpty()

    BackHandler(enabled = selectionMode) {
        selectedUris = emptySet()
    }

    fun toggleSelect(uri: String) {
        selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri
    }
    val activeFilter = RecentFilter.entries.firstOrNull { it.name == filterName } ?: RecentFilter.ALL
    var groupedMode by rememberSaveable { mutableStateOf(true) }
    var groupsExpanded by rememberSaveable { mutableStateOf(true) }

    val filtered = remember(history, activeFilter) {
        history.filter { entry ->
            val isDrive = entry.uri.startsWith("drive:")
            val isInProgress = !entry.finished && entry.positionMs > 0L
            when (activeFilter) {
                RecentFilter.ALL -> true
                RecentFilter.PROGRESS -> isInProgress
                RecentFilter.WATCHED -> entry.finished
                RecentFilter.DRIVE -> isDrive
                RecentFilter.LOCAL -> !isDrive
            }
        }
    }

    val activeCount = remember(history) { history.count { !it.finished && it.positionMs > 0L } }
    val watchedCount = remember(history) { history.count { it.finished } }
    val queuedCount = remember(history) { history.count { !it.finished && it.positionMs <= 0L } }
    val driveCount = remember(history) { history.count { it.uri.startsWith("drive:") } }
    val localCount = (history.size - driveCount).coerceAtLeast(0)
    val totalSafe = history.size.coerceAtLeast(1)

    val spotlight = remember(history) {
        history.firstOrNull { !it.finished && it.positionMs > 0L } ?: history.firstOrNull()
    }

    val inProgressItems = remember(filtered) {
        filtered.filter { !it.finished && it.positionMs > 0L }
    }
    val nonProgressItems = remember(filtered) {
        filtered.filter { it.finished || it.positionMs <= 0L }
    }

    val groupedSeries = remember(nonProgressItems, driveArt) {
        val map = linkedMapOf<String, MutableList<HistoryEntry>>()
        nonProgressItems.forEach { entry ->
            val art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] }
            val key = recentSeriesKey(entry, art)
            if (key != null) {
                map.getOrPut(key) { mutableListOf() }.add(entry)
            }
        }
        map.filter { it.value.size >= 2 }
    }
    val groupedUris = remember(groupedSeries) {
        groupedSeries.values.flatten().mapTo(hashSetOf()) { it.uri }
    }
    val standaloneEarlier = remember(nonProgressItems, groupedUris) {
        nonProgressItems.filter { it.uri !in groupedUris }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val isWide = maxWidth >= 680.dp
        val isLarge = maxWidth >= 1020.dp
        val sidePad = if (isLarge) 28.dp else 16.dp

        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = sidePad),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateCard(
                    icon = SmoothIcons.History,
                    title = "Nothing played yet",
                    subtitle = "Videos and streams you watch will appear here with resume progress.",
                    primaryLabel = "Open stream",
                    onPrimary = onOpenStream,
                    sidePad = 0.dp,
                )
            }
            return@BoxWithConstraints
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = sidePad,
                end = sidePad,
                top = 14.dp,
                bottom = if (selectionMode) 108.dp else 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Header + Filter Pills + Grouped/List Toggle
            item(key = "recent_header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Recent",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.TextMain,
                        )
                        Row(
                            modifier = Modifier
                                .frostedGlass(shape = CircleShape)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ModeToggleChip(
                                label = "Grouped",
                                selected = groupedMode,
                                onClick = { groupedMode = true },
                            )
                            ModeToggleChip(
                                label = "List",
                                selected = !groupedMode,
                                onClick = { groupedMode = false },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .frostedGlass(shape = CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RecentFilter.entries.forEach { chip ->
                            val selected = chip == activeFilter
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) SmoothColors.Accent else Color.Transparent)
                                    .clickable { filterName = chip.name }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = chip.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Top Bento Row: Last Played Spotlight + Watch Pulse
            if (spotlight != null) {
                item(key = "recent_top_bento") {
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            RecentSpotlightCard(
                                entry = spotlight,
                                art = DriveHistory.fileId(spotlight.uri)?.let { driveArt[it] },
                                onResume = { onPlayHistory(spotlight, false) },
                                modifier = Modifier.weight(1.7f),
                            )
                            RecentPulseCard(
                                total = history.size,
                                active = activeCount,
                                watched = watchedCount,
                                queued = queuedCount,
                                driveCount = driveCount,
                                localCount = localCount,
                                driveFraction = driveCount.toFloat() / totalSafe.toFloat(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            RecentSpotlightCard(
                                entry = spotlight,
                                art = DriveHistory.fileId(spotlight.uri)?.let { driveArt[it] },
                                onResume = { onPlayHistory(spotlight, false) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            RecentPulseCard(
                                total = history.size,
                                active = activeCount,
                                watched = watchedCount,
                                queued = queuedCount,
                                driveCount = driveCount,
                                localCount = localCount,
                                driveFraction = driveCount.toFloat() / totalSafe.toFloat(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 3. Body: Grouped Timeline OR Flat Chronological Feed
            if (filtered.isEmpty()) {
                item(key = "recent_empty_filter") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlass(shape = RoundedCornerShape(20.dp))
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No recent items match this filter.",
                            fontSize = 13.sp,
                            color = SmoothColors.TextSecondary,
                        )
                    }
                }
            } else if (!groupedMode) {
                item(key = "recent_flat_list") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlass(shape = RoundedCornerShape(22.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionBadgeHeader(
                            title = "Chronological Feed",
                            badge = "${filtered.size} shown",
                            dotColor = SmoothColors.Accent,
                        )
                        filtered.forEach { entry ->
                            val matched = allItems.firstOrNull { it.uriString == entry.uri }
                            RecentEntryRow(
                                entry = entry,
                                matched = matched,
                                art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] },
                                viewModel = viewModel,
                                selectionMode = selectionMode,
                                selected = entry.uri in selectedUris,
                                onClick = {
                                    if (selectionMode) toggleSelect(entry.uri)
                                    else onPlayHistory(entry, false)
                                },
                                onLongClick = { toggleSelect(entry.uri) },
                                onMore = { onMoreHistory(entry, matched) },
                            )
                        }
                    }
                }
            } else {
                // In Progress section (3-col on large tablets, 2-col on medium, 1-col on phones)
                if (inProgressItems.isNotEmpty()) {
                    item(key = "recent_in_progress") {
                        val cols = when {
                            isLarge -> 3
                            isWide -> 2
                            else -> 1
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlass(shape = RoundedCornerShape(22.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SectionBadgeHeader(
                                title = "In Progress",
                                badge = "${inProgressItems.size} active",
                                dotColor = SmoothColors.Accent,
                            )
                            inProgressItems.chunked(cols).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowItems.forEach { entry ->
                                        val matched = allItems.firstOrNull { it.uriString == entry.uri }
                                        RecentEntryRow(
                                            entry = entry,
                                            matched = matched,
                                            art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] },
                                            viewModel = viewModel,
                                            selectionMode = selectionMode,
                                            selected = entry.uri in selectedUris,
                                            onClick = {
                                                if (selectionMode) toggleSelect(entry.uri)
                                                else onPlayHistory(entry, false)
                                            },
                                            onLongClick = { toggleSelect(entry.uri) },
                                            onMore = { onMoreHistory(entry, matched) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(cols - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Smart Grouped Series Shelf (eliminates duplicate cast cards)
                groupedSeries.forEach { (seriesName, episodes) ->
                    item(key = "recent_group:$seriesName") {
                        val cols = if (isLarge) 3 else if (isWide) 2 else 1
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlass(shape = RoundedCornerShape(22.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { groupsExpanded = !groupsExpanded },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = seriesName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SmoothColors.TextMain,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${episodes.size} episodes grouped",
                                        fontSize = 11.sp,
                                        color = SmoothColors.TextSecondary,
                                    )
                                }
                                Text(
                                    text = if (groupsExpanded) "Collapse" else "Expand",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SmoothColors.Accent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(SmoothColors.AccentSoft)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }

                            AnimatedVisibility(visible = groupsExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    episodes.chunked(cols).forEach { rowEps ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            rowEps.forEach { ep ->
                                                val epArt = DriveHistory.fileId(ep.uri)?.let { driveArt[it] }
                                                val epSelected = ep.uri in selectedUris
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .frostedGlass(
                                                            shape = RoundedCornerShape(14.dp),
                                                            elevated = true,
                                                            borderColor = if (epSelected) SmoothColors.Accent else null,
                                                        )
                                                        .combinedClickable(
                                                            onClick = {
                                                                if (selectionMode) toggleSelect(ep.uri)
                                                                else onPlayHistory(ep, false)
                                                            },
                                                            onLongClick = { toggleSelect(ep.uri) },
                                                        )
                                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = recentDisplayTitle(ep, epArt),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = SmoothColors.TextMain,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = recentStatusLabel(ep),
                                                            fontSize = 11.sp,
                                                            color = if (ep.finished) SmoothColors.Accent else SmoothColors.TextSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    if (selectionMode) {
                                                        SelectionCheckBadge(selected = epSelected)
                                                    } else {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(30.dp)
                                                                .clip(CircleShape)
                                                                .background(SmoothColors.AccentSoft),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(
                                                                imageVector = SmoothIcons.Play,
                                                                contentDescription = "Play",
                                                                tint = SmoothColors.Accent,
                                                                modifier = Modifier.size(13.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            repeat(cols - rowEps.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Watched Earlier section
                if (standaloneEarlier.isNotEmpty()) {
                    item(key = "recent_watched_earlier") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlass(shape = RoundedCornerShape(22.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SectionBadgeHeader(
                                title = "Watched Earlier",
                                badge = "${standaloneEarlier.size} items",
                                dotColor = SmoothColors.Accent,
                            )
                            standaloneEarlier.forEach { entry ->
                                val matched = allItems.firstOrNull { it.uriString == entry.uri }
                                RecentEntryRow(
                                    entry = entry,
                                    matched = matched,
                                    art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] },
                                    viewModel = viewModel,
                                    selectionMode = selectionMode,
                                    selected = entry.uri in selectedUris,
                                    onClick = {
                                        if (selectionMode) toggleSelect(entry.uri)
                                        else onPlayHistory(entry, false)
                                    },
                                    onLongClick = { toggleSelect(entry.uri) },
                                    onMore = { onMoreHistory(entry, matched) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectionMode) {
            val pickedEntries = filtered.filter { it.uri in selectedUris }
            MultiSelectFloatingBar(
                visible = true,
                selectedCount = selectedUris.size,
                totalCount = filtered.size,
                onSelectAll = { selectedUris = filtered.map { it.uri }.toSet() },
                onClearSelection = { selectedUris = emptySet() },
                actions = buildList {
                    if (pickedEntries.isNotEmpty()) {
                        add(
                            MultiSelectAction(
                                label = "Queue",
                                icon = SmoothIcons.Queue,
                                accent = true,
                                onClick = {
                                    onPlayHistoryQueue(pickedEntries)
                                    selectedUris = emptySet()
                                },
                            ),
                        )
                        add(
                            MultiSelectAction(
                                label = "Watched",
                                icon = SmoothIcons.CheckCircle,
                                onClick = {
                                    viewModel.markWatchedBatch(pickedEntries.map { it.uri to it.durationMs }, watched = true)
                                    selectedUris = emptySet()
                                },
                            ),
                        )
                        add(
                            MultiSelectAction(
                                label = "Remove",
                                icon = SmoothIcons.Delete,
                                destructive = true,
                                onClick = {
                                    viewModel.removeFromHistoryBatch(pickedEntries.map { it.uri })
                                    selectedUris = emptySet()
                                },
                            ),
                        )
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun ModeToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) SmoothColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) SmoothColors.OnAccentSoft else SmoothColors.TextSecondary,
        )
    }
}

@Composable
private fun SectionBadgeHeader(
    title: String,
    badge: String,
    dotColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(15.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(dotColor),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
            )
        }
        Text(
            text = badge,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = SmoothColors.TextSecondary,
            modifier = Modifier
                .clip(CircleShape)
                .background(SmoothColors.AccentSoft)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RecentSpotlightCard(
    entry: HistoryEntry,
    art: DriveArtInfo?,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDrive = entry.uri.startsWith("drive:")
    val backdropUrl = TmdbImages.backdropUrl(art?.backdropPath)
        ?: TmdbImages.stillUrl(art?.episodeStillPath)
        ?: TmdbImages.posterUrl(art?.posterPath)
    val backdropLocal = art?.localBackdropPath?.takeIf { it.isNotBlank() }
        ?: art?.localPosterPath?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .frostedGlass(shape = RoundedCornerShape(SmoothDimens.HeroRadius))
            .height(176.dp),
    ) {
        if (isDrive && (backdropUrl != null || backdropLocal != null)) {
            TmdbArtwork(
                url = backdropUrl,
                localPath = backdropLocal,
                title = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                SmoothColors.HomeBg.copy(alpha = 0.58f),
                                SmoothColors.HomeBg.copy(alpha = 0.28f),
                                SmoothColors.HomeBg.copy(alpha = 0.04f),
                            ),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "LAST PLAYED",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.Accent,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SmoothColors.AccentSoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    if (isDrive) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SmoothColors.CardElevated)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(SmoothIcons.Cloud, null, tint = SmoothColors.Accent, modifier = Modifier.size(11.dp))
                            Text("Drive", fontSize = 10.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Text(
                    text = recentStatusLabel(entry),
                    fontSize = 11.sp,
                    color = SmoothColors.TextSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = recentDisplayTitle(entry, art),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.durationMs > 0L) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.TrackBg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(entry.progressFraction.coerceIn(0f, 1f))
                                    .clip(CircleShape)
                                    .background(SmoothColors.progressBrush()),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.Accent)
                        .clickable(onClick = onResume)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(SmoothIcons.Play, null, tint = SmoothColors.OnAccent, modifier = Modifier.size(14.dp))
                    Text(
                        text = if (entry.finished) "Watch again" else "Resume",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.OnAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentPulseCard(
    total: Int,
    active: Int,
    watched: Int,
    queued: Int,
    driveCount: Int,
    localCount: Int,
    driveFraction: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .frostedGlass(shape = RoundedCornerShape(22.dp))
            .height(176.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Watch Pulse", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
            Text(
                text = "$total items",
                fontSize = 11.sp,
                color = SmoothColors.TextSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SmoothColors.AccentSoft)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulseMetricTile("Active", active.toString(), SmoothColors.Accent, Modifier.weight(1f))
            PulseMetricTile("Watched", watched.toString(), SmoothColors.TextMain, Modifier.weight(1f))
            PulseMetricTile("Up Next", queued.toString(), SmoothColors.TextSecondary, Modifier.weight(1f))
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Source Split", fontSize = 11.sp, color = SmoothColors.TextSecondary)
                Text("$driveCount Drive • $localCount Local", fontSize = 11.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.TrackBg),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(driveFraction.coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(SmoothColors.progressBrush()),
                )
            }
        }
    }
}

@Composable
private fun PulseMetricTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .frostedGlass(shape = RoundedCornerShape(14.dp), elevated = true)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = SmoothColors.TextSecondary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentEntryRow(
    entry: HistoryEntry,
    matched: MediaItem?,
    art: DriveArtInfo?,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = onMore,
) {
    val isDrive = entry.uri.startsWith("drive:")
    var thumb by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri) {
        if (!isDrive) {
            thumb = if (matched != null) viewModel.loadCardThumb(matched)
            else viewModel.loadHeroFrame(Uri.parse(entry.uri), entry.positionMs, entry.durationMs, true)
        }
    }
    val remoteArtUrl = TmdbImages.stillUrl(art?.episodeStillPath)
        ?: TmdbImages.backdropUrl(art?.backdropPath)
        ?: TmdbImages.posterUrl(art?.posterPath)
    val localArtPath = art?.localBackdropPath?.takeIf { it.isNotBlank() }
        ?: art?.localPosterPath?.takeIf { it.isNotBlank() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .frostedGlass(
                shape = RoundedCornerShape(16.dp),
                elevated = true,
                borderColor = if (selected) SmoothColors.Accent else null,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectionMode) {
            SelectionCheckBadge(selected = selected)
        }
        Box(
            modifier = Modifier
                .width(92.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(SmoothColors.Card),
        ) {
            if (isDrive && (remoteArtUrl != null || localArtPath != null)) {
                TmdbArtwork(
                    url = remoteArtUrl,
                    localPath = localArtPath,
                    title = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BitmapOrPlaceholder(
                    bitmap = thumb,
                    fallbackIcon = SmoothIcons.History,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (entry.durationMs > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SmoothColors.TrackBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(entry.progressFraction.coerceIn(0f, 1f))
                            .background(SmoothColors.progressBrush()),
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isDrive) "Drive" else "Local",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = SmoothColors.Accent,
            )
            Text(
                text = recentDisplayTitle(entry, art),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SmoothColors.TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = recentStatusLabel(entry),
                fontSize = 11.sp,
                color = if (!entry.finished && entry.positionMs > 0L) SmoothColors.Accent else SmoothColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(SmoothColors.AccentSoft)
                .clickable(onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SmoothIcons.MoreVert, contentDescription = "More", tint = SmoothColors.OnAccentSoft, modifier = Modifier.size(15.dp))
        }
    }
}
