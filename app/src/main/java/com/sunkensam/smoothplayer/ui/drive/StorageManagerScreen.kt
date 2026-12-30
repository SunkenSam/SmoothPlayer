package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.WatchState
import com.sunkensam.smoothplayer.data.drive.DownloadClub
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.clubDownloads
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.ThinDivider
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

/**
 * Storage Manager opened from Downloads (Plan 2, Phase 9):
 * - Shows space per show and season, largest first.
 * - Offers "Delete watched" with a preview list before confirming.
 */
@Composable
fun StorageManagerScreen(
    downloads: List<DownloadRecord>,
    libraryMeta: Map<String, DownloadGroupMeta> = emptyMap(),
    watchStates: Map<String, WatchState> = emptyMap(),
    keepFileIds: Set<String> = emptySet(),
    availableBytes: Long = -1L,
    onBack: () -> Unit,
    onDeleteMany: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clubs = remember(downloads, libraryMeta) {
        clubDownloads(downloads, libraryMeta).sortedByDescending { it.totalSizeBytes }
    }
    val totalUsed = remember(clubs) { clubs.sumOf { it.totalSizeBytes } }
    val watchedRecords = remember(clubs, watchStates, keepFileIds) {
        clubs.flatMap { it.items }
            .filter { watchStates[it.record.fileId]?.watched == true && it.record.fileId !in keepFileIds }
            .map { it.record }
    }
    val watchedBytes = remember(watchedRecords) { watchedRecords.sumOf { it.sizeBytes } }
    var confirmDeleteWatched by remember { mutableStateOf(false) }
    var confirmDeleteClub by remember { mutableStateOf<DownloadClub?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(SmoothColors.SheetBgSolid.copy(alpha = 0.88f), SmoothColors.GlassBot.copy(alpha = 0.65f)),
                    ),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = SmoothDimens.SpaceLg, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconAction(
                    icon = SmoothIcons.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    modifier = Modifier.frostedGlass(CircleShape),
                )
                Spacer(Modifier.width(SmoothDimens.SpaceMd))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Storage",
                        color = SmoothColors.TextMain,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val meta = driveMetaLine(
                        listOf(
                            "${MediaFormat.formatSize(totalUsed).ifBlank { "0 B" }} used",
                            if (availableBytes > 0L && availableBytes != Long.MAX_VALUE) {
                                "${MediaFormat.formatSize(availableBytes)} free"
                            } else null,
                        ),
                    )
                    Text(meta, color = SmoothColors.TextSecondary, fontSize = 12.sp)
                }
            }
            ThinDivider()
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = SmoothDimens.SpaceLg),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = SmoothDimens.SpaceMd),
        ) {
            if (watchedRecords.isNotEmpty()) {
                item(key = "watched-banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = SmoothDimens.SpaceLg)
                            .frostedGlass(
                                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                                borderColor = SmoothColors.Danger.copy(alpha = 0.35f),
                            )
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Delete watched",
                                color = SmoothColors.TextMain,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${watchedRecords.size} watched file(s) • ${MediaFormat.formatSize(watchedBytes)}",
                                color = SmoothColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SmoothColors.Danger.copy(alpha = 0.16f))
                                .border(1.dp, SmoothColors.Danger.copy(alpha = 0.55f), CircleShape)
                                .clickable { confirmDeleteWatched = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Review",
                                color = SmoothColors.Danger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (clubs.isEmpty()) {
                item(key = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp)
                            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No downloaded files using storage yet.",
                            color = SmoothColors.TextSecondary,
                            fontSize = 14.sp,
                        )
                    }
                }
            } else {
                items(clubs, key = { it.clubKey }) { club ->
                    val share = if (totalUsed > 0L) (club.totalSizeBytes.toFloat() / totalUsed.toFloat()).coerceIn(0f, 1f) else 0f
                    val watchedInClub = club.items.count {
                        watchStates[it.record.fileId]?.watched == true && it.record.fileId !in keepFileIds
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = club.title,
                                    color = SmoothColors.TextMain,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = driveMetaLine(
                                        listOf(
                                            club.seasonLabel,
                                            club.countLabel,
                                            if (watchedInClub > 0) "$watchedInClub watched" else null,
                                        ),
                                    ),
                                    color = SmoothColors.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = MediaFormat.formatSize(club.totalSizeBytes).ifBlank { "0 B" },
                                color = SmoothColors.Accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .frostedGlass(CircleShape)
                                    .clickable { confirmDeleteClub = club },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(SmoothIcons.Delete, "Delete", tint = SmoothColors.Danger, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        DriveProgressBar(share)
                    }
                }
            }
            item(key = "pad") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
        }
    }

    if (confirmDeleteWatched) {
        AlertDialog(
            onDismissRequest = { confirmDeleteWatched = false },
            containerColor = SmoothColors.SheetBgSolid,
            title = { Text("Delete watched downloads?", color = SmoothColors.TextMain, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "These ${watchedRecords.size} file(s) (${MediaFormat.formatSize(watchedBytes)}) will be removed from this device (Kept files are protected):",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    watchedRecords.take(8).forEach { r ->
                        Text("• ${r.name}", color = SmoothColors.TextMain, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (watchedRecords.size > 8) {
                        Text("…and ${watchedRecords.size - 8} more", color = SmoothColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMany(watchedRecords.map { it.fileId })
                        confirmDeleteWatched = false
                    },
                ) { Text("Delete", color = SmoothColors.Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteWatched = false }) {
                    Text("Cancel", color = SmoothColors.TextSecondary)
                }
            },
        )
    }

    confirmDeleteClub?.let { club ->
        AlertDialog(
            onDismissRequest = { confirmDeleteClub = null },
            containerColor = SmoothColors.SheetBgSolid,
            title = { Text("Delete ${club.title}?", color = SmoothColors.TextMain, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove ${club.items.size} file(s) (${MediaFormat.formatSize(club.totalSizeBytes)}) from this device?",
                    color = SmoothColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMany(club.items.map { it.record.fileId })
                        confirmDeleteClub = null
                    },
                ) { Text("Delete", color = SmoothColors.Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteClub = null }) {
                    Text("Keep", color = SmoothColors.TextSecondary)
                }
            },
        )
    }
}
