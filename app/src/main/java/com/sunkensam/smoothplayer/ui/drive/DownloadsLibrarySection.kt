package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.SmoothPlayerApp
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadClub
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.DriveHistory
import com.sunkensam.smoothplayer.data.drive.DriveParser
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.clubDownloads
import com.sunkensam.smoothplayer.data.drive.downloadMetaByFileId
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Downloaded" section for the Home page (Plan Phase 5):
 * - Placed above "Your Library" (right under Continue Watching).
 * - One card per series + season (movies alone), sorted by recent activity.
 * - Uses local poster sidecar first so posters appear offline after restart.
 * - Persists backfilled grouping metadata so records survive index changes.
 * - Shows watched progress, Play next, Delete season, and Change title.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsLibrarySection(
    sidePad: Dp,
    searchQuery: String = "",
    onPlayDriveFile: (fileId: String, title: String, episodeLabel: String, queueFileIds: List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as SmoothPlayerApp
    val graph = remember { DriveGraph.get(context) }
    val downloadsList by graph.downloads.downloads.collectAsStateWithLifecycle()
    val index by graph.library.index.collectAsStateWithLifecycle()
    val settings by graph.settingsStore.settings.collectAsStateWithLifecycle()
    val historyEntries by app.historyStore.entries.collectAsStateWithLifecycle()

    val hasDone = remember(downloadsList) {
        downloadsList.any { it.state == DownloadState.DONE }
    }
    if (!hasDone) return

    val historyByDriveId = remember(historyEntries) {
        val out = mutableMapOf<String, HistoryEntry>()
        historyEntries.forEach { entry ->
            DriveHistory.fileId(entry.uri)?.let { fid -> out[fid] = entry }
        }
        out
    }

    // Backfill & persist metadata for records missing group/backdrop info.
    var libraryMeta by remember {
        mutableStateOf<Map<String, DownloadGroupMeta>>(emptyMap())
    }
    var lastBackfillSig by remember { mutableStateOf("") }
    val missingIds = remember(downloadsList) {
        downloadsList.filter {
            it.state == DownloadState.DONE &&
                (it.groupKey.isBlank() || it.groupTitle.isBlank() || it.backdropPath == null)
        }.map { it.fileId }.sorted()
    }
    val backfillSig = remember(index.size, settings.selectedFolders.size, missingIds) {
        "${index.size}:${settings.selectedFolders.size}:${missingIds.joinToString(",")}"
    }
    LaunchedEffect(backfillSig) {
        if (missingIds.isEmpty() || index.isEmpty() || backfillSig == lastBackfillSig) return@LaunchedEffect
        lastBackfillSig = backfillSig
        val meta = withContext(Dispatchers.Default) {
            val parsed = DriveParser.parse(index, settings.selectedFolders, graph.overrides.all())
            val matches = graph.matcher.matchesFor(parsed.groups)
            downloadMetaByFileId(parsed.groups, matches)
        }
        libraryMeta = meta
        if (meta.isNotEmpty()) {
            graph.downloads.persistBackfill(meta)
        }
    }

    val clubs = remember(downloadsList, libraryMeta, searchQuery) {
        val all = clubDownloads(downloadsList, libraryMeta)
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) all else all.filter { it.title.lowercase().contains(q) }
    }
    if (clubs.isEmpty()) return

    var openClubKey by remember { mutableStateOf<String?>(null) }
    var renameClub by remember { mutableStateOf<DownloadClub?>(null) }
    var confirmDeleteClub by remember { mutableStateOf<DownloadClub?>(null) }
    val openClub = clubs.firstOrNull { it.clubKey == openClubKey }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad)
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Accent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Downloaded",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Offline",
                fontSize = 12.sp,
                color = SmoothColors.Accent,
                fontWeight = FontWeight.SemiBold,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = sidePad),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(clubs, key = { it.clubKey }) { club ->
                val watchedCount = club.items.count { historyByDriveId[it.record.fileId]?.finished == true }
                DownloadClubCard(
                    club = club,
                    watchedCount = watchedCount,
                    onClick = { openClubKey = club.clubKey },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    if (openClub != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val queue = openClub.items.map { it.record.fileId }
        val watchedCount = openClub.items.count { historyByDriveId[it.record.fileId]?.finished == true }
        val nextItem = openClub.items.firstOrNull { historyByDriveId[it.record.fileId]?.finished != true }
            ?: openClub.items.firstOrNull()

        ModalBottomSheet(
            onDismissRequest = { openClubKey = null },
            sheetState = sheetState,
            containerColor = SmoothColors.SheetBg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TmdbArtwork(
                        url = TmdbImages.posterUrl(openClub.posterPath),
                        localPath = openClub.localPosterPath,
                        title = openClub.title,
                        modifier = Modifier
                            .width(56.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = openClub.title,
                            color = SmoothColors.TextMain,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = listOfNotNull(
                                openClub.seasonLabel,
                                openClub.countLabel,
                                if (!openClub.isMovie && watchedCount > 0) "$watchedCount/${openClub.items.size} watched" else null,
                                MediaFormat.formatSize(openClub.totalSizeBytes).takeIf { it.isNotBlank() },
                            ).joinToString(" • "),
                            color = SmoothColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (!openClub.isMovie && openClub.items.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.TrackBg),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((watchedCount.toFloat() / openClub.items.size.toFloat()).coerceIn(0f, 1f))
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                // Action bar: Play next, Change title, Delete season
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (nextItem != null) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .clickable {
                                    openClubKey = null
                                    onPlayDriveFile(
                                        nextItem.record.fileId,
                                        openClub.title,
                                        nextItem.episodeLabel.orEmpty(),
                                        queue,
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(SmoothIcons.Play, null, tint = SmoothColors.TextMain, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (openClub.isMovie) "Play" else "Play next",
                                color = SmoothColors.TextMain,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SmoothColors.GlassFill)
                            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                            .clickable { renameClub = openClub }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(SmoothIcons.Edit, "Change title", tint = SmoothColors.TextMain, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Title", color = SmoothColors.TextMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.GlassFill)
                            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                            .clickable { confirmDeleteClub = openClub },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SmoothIcons.Delete,
                            contentDescription = if (openClub.isMovie) "Delete movie" else "Delete season",
                            tint = SmoothColors.Danger,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                openClub.items.forEach { item ->
                    val hist = historyByDriveId[item.record.fileId]
                    val epMeta = if (item.record.groupKey.isNotBlank() &&
                        item.record.season != null && item.record.episode != null
                    ) {
                        graph.matcher.episodeMeta(
                            item.record.groupKey,
                            item.record.season,
                            item.record.episode,
                        )
                    } else {
                        null
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
                            .background(SmoothColors.Card)
                            .clickable {
                                openClubKey = null
                                onPlayDriveFile(
                                    item.record.fileId,
                                    openClub.title,
                                    item.episodeLabel.orEmpty(),
                                    queue,
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // TMDB episode still when matched; play/check badge else.
                        if (epMeta?.stillPath != null) {
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp)),
                            ) {
                                TmdbArtwork(
                                    url = TmdbImages.stillUrl(epMeta.stillPath),
                                    title = epMeta.title,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (hist?.finished == true) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(SmoothColors.Accent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            SmoothIcons.Check,
                                            contentDescription = "Watched",
                                            tint = SmoothColors.OnAccent,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (hist?.finished == true) SmoothColors.AccentSoft else SmoothColors.Accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (hist?.finished == true) SmoothIcons.Check else SmoothIcons.Play,
                                    contentDescription = "Play offline",
                                    tint = if (hist?.finished == true) SmoothColors.Accent else SmoothColors.TextMain,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = listOfNotNull(
                                    item.episodeLabel,
                                    epMeta?.title?.takeIf { it.isNotBlank() },
                                ).joinToString("  •  ")
                                    .ifBlank { item.record.name },
                                color = SmoothColors.TextMain,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.episodeLabel != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = epMeta?.overview?.takeIf { it.isNotBlank() }
                                        ?: item.record.name,
                                    color = SmoothColors.TextTertiary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hist != null && hist.progressFraction > 0.02f && !hist.finished) {
                                Spacer(Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(SmoothColors.TrackBg),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(hist.progressFraction)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(SmoothColors.Accent),
                                    )
                                }
                            }
                        }
                        MediaFormat.formatSize(item.record.sizeBytes)
                            .takeIf { it.isNotBlank() }?.let { size ->
                                Spacer(Modifier.width(8.dp))
                                Text(size, color = SmoothColors.TextSecondary, fontSize = 12.sp)
                            }
                    }
                }
            }
        }
    }

    renameClub?.let { club ->
        var titleDraft by remember(club.clubKey) { mutableStateOf(club.title) }
        var seasonDraft by remember(club.clubKey) { mutableStateOf(club.season?.toString().orEmpty()) }
        AlertDialog(
            onDismissRequest = { renameClub = null },
            containerColor = SmoothColors.CardElevated,
            title = { Text("Change title", color = SmoothColors.TextMain, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        singleLine = true,
                        label = { Text("Title", color = SmoothColors.TextSecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = SmoothColors.TextMain,
                            unfocusedTextColor = SmoothColors.TextMain,
                            focusedBorderColor = SmoothColors.Accent,
                            unfocusedBorderColor = SmoothColors.GlassBorder,
                        ),
                    )
                    if (!club.isMovie) {
                        OutlinedTextField(
                            value = seasonDraft,
                            onValueChange = { s -> seasonDraft = s.filter { it.isDigit() } },
                            singleLine = true,
                            label = { Text("Season number (optional)", color = SmoothColors.TextSecondary) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = SmoothColors.TextMain,
                                unfocusedTextColor = SmoothColors.TextMain,
                                focusedBorderColor = SmoothColors.Accent,
                                unfocusedBorderColor = SmoothColors.GlassBorder,
                            ),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = titleDraft.trim()
                        if (trimmed.isNotEmpty()) {
                            graph.downloads.updateGroupMeta(
                                fileIds = club.items.map { it.record.fileId },
                                title = trimmed,
                                season = if (club.isMovie) null else seasonDraft.toIntOrNull(),
                                isMovie = club.isMovie,
                            )
                        }
                        renameClub = null
                    },
                ) {
                    Text("Save", color = SmoothColors.Accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameClub = null }) {
                    Text("Cancel", color = SmoothColors.TextSecondary)
                }
            },
        )
    }

    confirmDeleteClub?.let { club ->
        AlertDialog(
            onDismissRequest = { confirmDeleteClub = null },
            containerColor = SmoothColors.CardElevated,
            title = {
                Text(
                    text = "Delete ${if (club.isMovie) "movie" else "season"}?",
                    color = SmoothColors.TextMain,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = "Remove ${club.items.size} downloaded file(s) " +
                        "(${MediaFormat.formatSize(club.totalSizeBytes)}) from this device? " +
                        "They stay in Google Drive.",
                    color = SmoothColors.TextSecondary,
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        graph.downloads.deleteMany(club.items.map { it.record.fileId })
                        confirmDeleteClub = null
                        openClubKey = null
                    },
                ) {
                    Text("Delete", color = SmoothColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteClub = null }) {
                    Text("Keep", color = SmoothColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun DownloadClubCard(
    club: DownloadClub,
    watchedCount: Int,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box {
            TmdbArtwork(
                url = TmdbImages.posterUrl(club.posterPath),
                localPath = club.localPosterPath,
                title = club.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Accent)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = club.countLabel,
                    color = SmoothColors.TextMain,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            if (!club.isMovie && watchedCount > 0 && club.items.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SmoothColors.TrackBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((watchedCount.toFloat() / club.items.size.toFloat()).coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(SmoothColors.Accent),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = club.title,
            color = SmoothColors.TextMain,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = listOfNotNull(
                club.seasonLabel,
                if (!club.isMovie && watchedCount > 0) "$watchedCount/${club.items.size}" else null,
                MediaFormat.formatSize(club.totalSizeBytes).takeIf { it.isNotBlank() },
            ).joinToString(" • "),
            color = SmoothColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
