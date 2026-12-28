package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadClub
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveGraph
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
 * "Downloaded" section for the Home / Your Library page (Rahul,
 * 2026-12-28): completed downloads appear on the main page smartly
 * clubbed by series + season separately (Series A S1, Series B,
 * Series A S2 = three cards; movies single-title). Tapping a club
 * opens its downloaded episodes sorted by episode number; tapping an
 * episode plays the local file offline (PlayerActivity prefers the
 * downloaded file for a Drive id), queued with the rest of the club.
 * The separate Downloads screen (active progress/speed) is unchanged.
 *
 * Renders nothing when there are no completed downloads. Records
 * without persisted grouping metadata backfill from the cached Drive
 * index parsed here; filename parsing is the final fallback
 * (see DownloadGrouping.kt).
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
    val graph = remember { DriveGraph.get(context) }
    val downloadsList by graph.downloads.downloads.collectAsStateWithLifecycle()
    val index by graph.library.index.collectAsStateWithLifecycle()
    val settings by graph.settingsStore.settings.collectAsStateWithLifecycle()

    val hasDone = remember(downloadsList) {
        downloadsList.any { it.state == DownloadState.DONE }
    }
    if (!hasDone) return

    // Backfill metadata for pre-existing downloads from the cached
    // index. Skipped entirely when every record already carries its
    // stamped metadata, so Home never pays a parse it doesn't need.
    var libraryMeta by remember {
        mutableStateOf<Map<String, DownloadGroupMeta>>(emptyMap())
    }
    val needsBackfill = remember(downloadsList) {
        downloadsList.any {
            it.state == DownloadState.DONE && it.groupKey.isBlank() && it.groupTitle.isBlank()
        }
    }
    LaunchedEffect(index, settings.selectedFolders, needsBackfill) {
        if (!needsBackfill || index.isEmpty()) return@LaunchedEffect
        libraryMeta = withContext(Dispatchers.Default) {
            val parsed = DriveParser.parse(index, settings.selectedFolders, graph.overrides.all())
            val matches = graph.matcher.matchesFor(parsed.groups)
            downloadMetaByFileId(parsed.groups, matches)
        }
    }

    val clubs = remember(downloadsList, libraryMeta, searchQuery) {
        val all = clubDownloads(downloadsList, libraryMeta)
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) all else all.filter { it.title.lowercase().contains(q) }
    }
    if (clubs.isEmpty()) return

    var openClubKey by remember { mutableStateOf<String?>(null) }
    val openClub = clubs.firstOrNull { it.clubKey == openClubKey }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad)
                .padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Downloaded",
                fontSize = 18.sp,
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
                DownloadClubCard(club = club, onClick = { openClubKey = club.clubKey })
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    if (openClub != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { openClubKey = null },
            sheetState = sheetState,
            containerColor = SmoothColors.SheetBg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TmdbArtwork(
                        url = TmdbImages.posterUrl(openClub.posterPath),
                        title = openClub.title,
                        modifier = Modifier
                            .width(52.dp)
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
                            text = listOf(
                                openClub.seasonLabel,
                                openClub.countLabel,
                                MediaFormat.formatSize(openClub.totalSizeBytes)
                                    .takeIf { it.isNotBlank() },
                            ).filterNotNull().joinToString(" • "),
                            color = SmoothColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                val queue = openClub.items.map { it.record.fileId }
                openClub.items.forEach { item ->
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
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                SmoothIcons.Play,
                                contentDescription = "Play offline",
                                tint = SmoothColors.TextMain,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.episodeLabel ?: item.record.name,
                                color = SmoothColors.TextMain,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.episodeLabel != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.record.name,
                                    color = SmoothColors.TextTertiary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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
}

@Composable
private fun DownloadClubCard(club: DownloadClub, onClick: () -> Unit) {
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
            text = listOf(
                club.seasonLabel,
                MediaFormat.formatSize(club.totalSizeBytes).takeIf { it.isNotBlank() },
            ).filterNotNull().joinToString(" • "),
            color = SmoothColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
