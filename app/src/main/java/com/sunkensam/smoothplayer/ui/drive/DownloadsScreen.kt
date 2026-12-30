package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadClub
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.clubDownloads
import com.sunkensam.smoothplayer.data.drive.label
import com.sunkensam.smoothplayer.data.drive.progressFraction
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothSideRail
import com.sunkensam.smoothplayer.ui.components.ThinDivider
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import java.util.Locale

/**
 * Top-level Downloads hub reachable from the side rail on every tab and from
 * the download notification (Plan Phase 4):
 * - Header line with live total speed and free storage.
 * - Section 1: Downloading (Queued / Downloading / Verifying / Paused) + Pause all.
 * - Section 2: Needs attention (Failed / Waiting) with reason + Retry / Remove.
 * - Section 3: Downloaded grouped by show + season (movies alone), Play / Delete episode or season.
 */
@Composable
fun DownloadsScreen(
    downloads: List<DownloadRecord>,
    titleByFileId: Map<String, String> = emptyMap(),
    posterByFileId: Map<String, String?> = emptyMap(),
    libraryMeta: Map<String, DownloadGroupMeta> = emptyMap(),
    availableBytes: Long = -1L,
    onBack: () -> Unit,
    onPlay: (DownloadRecord) -> Unit,
    onPlayClub: ((club: DownloadClub, fileId: String) -> Unit)? = null,
    onPause: (String) -> Unit,
    onPauseAll: () -> Unit = {},
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteMany: (List<String>) -> Unit = { ids -> ids.forEach(onDelete) },
    onOpenStorage: () -> Unit = {},
    selectedTab: HomeTab = HomeTab.HOME,
    onSelectTab: ((HomeTab) -> Unit)? = null,
    onSearchClick: () -> Unit = {},
    onBellClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    showBellBadge: Boolean = false,
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val active = remember(downloads) {
        downloads.filter {
            it.state == DownloadState.DOWNLOADING ||
                it.state == DownloadState.VERIFYING ||
                it.state == DownloadState.QUEUED ||
                it.state == DownloadState.PAUSED
        }.sortedWith(
            compareBy<DownloadRecord> { activeRank(it.state) }
                .thenBy { it.queueOrder }
                .thenByDescending { it.updatedAtMs },
        )
    }
    val attention = remember(downloads) {
        downloads.filter {
            it.state == DownloadState.FAILED || it.state == DownloadState.WAITING
        }.sortedByDescending { it.updatedAtMs }
    }
    val clubs = remember(downloads, libraryMeta) {
        clubDownloads(downloads, libraryMeta)
    }
    val hasPausable = remember(active) {
        active.any {
            it.state == DownloadState.DOWNLOADING ||
                it.state == DownloadState.QUEUED ||
                it.state == DownloadState.VERIFYING
        }
    }
    val totalSpeed = remember(active) {
        active.filter { it.state == DownloadState.DOWNLOADING }.sumOf { it.speedBytesPerSec }
    }
    val completedBytes = remember(downloads) {
        downloads.filter { it.state == DownloadState.DONE }.sumOf { it.sizeBytes }
    }

    var expandedClubKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmCancel by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmDelete by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmDeleteClub by remember { mutableStateOf<DownloadClub?>(null) }

    val summary = driveMetaLine(
        listOf(
            if (totalSpeed > 0L) formatSpeed(totalSpeed) else null,
            if (completedBytes > 0L) "${MediaFormat.formatSize(completedBytes)} used" else null,
            if (availableBytes > 0L && availableBytes != Long.MAX_VALUE) {
                "${MediaFormat.formatSize(availableBytes)} free"
            } else null,
        ),
    )

    Row(modifier = modifier.fillMaxSize()) {
        if (onSelectTab != null) {
            SmoothSideRail(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                onSearchClick = onSearchClick,
                onBellClick = onBellClick,
                onSettingsClick = onSettingsClick,
                showBellBadge = showBellBadge,
                activeDownloadCount = activeDownloadCount,
                downloadProgress = downloadProgress,
                onDownloadsClick = {},
            )
        }
        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Downloads",
                            color = SmoothColors.TextMain,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (summary.isNotBlank()) {
                            Text(summary, color = SmoothColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .frostedGlass(CircleShape)
                            .clickable(onClick = onOpenStorage)
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Storage",
                            color = SmoothColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                ThinDivider()
            }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = SmoothDimens.SpaceLg),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = SmoothDimens.SpaceMd),
        ) {
        if (downloads.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = SmoothDimens.Space2xl)
                        .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SmoothIcons.Download,
                        contentDescription = null,
                        tint = SmoothColors.Accent.copy(alpha = 0.75f),
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Text(
                        text = "Nothing downloaded yet",
                        color = SmoothColors.TextMain,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Downloads you start from the Drive library will show up here.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        if (active.isNotEmpty()) {
            item(key = "active-title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = SmoothDimens.SpaceMd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DriveSectionTitle("Downloading", modifier = Modifier.weight(1f))
                    if (hasPausable) {
                        Row(
                            modifier = Modifier
                                .frostedGlass(CircleShape)
                                .clickable(onClick = onPauseAll)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                SmoothIcons.Pause,
                                contentDescription = null,
                                tint = SmoothColors.Accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Pause all",
                                color = SmoothColors.TextMain,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            items(active, key = { "active-${it.fileId}" }) { record ->
                ActiveDownloadRow(
                    record = record,
                    groupTitle = record.groupTitle.ifBlank { titleByFileId[record.fileId].orEmpty() }
                        .takeIf { it.isNotBlank() },
                    posterPath = record.posterPath ?: posterByFileId[record.fileId],
                    localPosterPath = record.localPosterPath,
                    onPause = { onPause(record.fileId) },
                    onResume = { onResume(record.fileId) },
                    onRetry = { onRetry(record.fileId) },
                    onCancel = { confirmCancel = record },
                )
            }
        }

        if (attention.isNotEmpty()) {
            item(key = "attention-title") {
                DriveSectionTitle(
                    "Needs attention",
                    modifier = Modifier.padding(
                        top = if (active.isNotEmpty()) SmoothDimens.SpaceLg else 0.dp,
                        bottom = SmoothDimens.SpaceMd,
                    ),
                )
            }
            items(attention, key = { "attn-${it.fileId}" }) { record ->
                ActiveDownloadRow(
                    record = record,
                    groupTitle = record.groupTitle.ifBlank { titleByFileId[record.fileId].orEmpty() }
                        .takeIf { it.isNotBlank() },
                    posterPath = record.posterPath ?: posterByFileId[record.fileId],
                    localPosterPath = record.localPosterPath,
                    onPause = { onPause(record.fileId) },
                    onResume = { onResume(record.fileId) },
                    onRetry = { onRetry(record.fileId) },
                    onCancel = { confirmCancel = record },
                )
            }
        }

        if (clubs.isNotEmpty()) {
            item(key = "completed-title") {
                DriveSectionTitle(
                    "Downloaded",
                    modifier = Modifier.padding(
                        top = if (active.isNotEmpty() || attention.isNotEmpty()) SmoothDimens.SpaceLg else 0.dp,
                        bottom = SmoothDimens.SpaceMd,
                    ),
                )
            }
            items(clubs, key = { "club-${it.clubKey}" }) { club ->
                val expanded = club.clubKey in expandedClubKeys
                val isSingleMovie = club.isMovie && club.items.size == 1
                DownloadedClubBlock(
                    club = club,
                    expanded = expanded,
                    onToggleExpand = {
                        if (isSingleMovie) {
                            val item = club.items.first()
                            if (onPlayClub != null) onPlayClub(club, item.record.fileId)
                            else onPlay(item.record)
                        } else {
                            expandedClubKeys = if (expanded) expandedClubKeys - club.clubKey
                            else expandedClubKeys + club.clubKey
                        }
                    },
                    onPlayItem = { item ->
                        if (onPlayClub != null) onPlayClub(club, item.record.fileId)
                        else onPlay(item.record)
                    },
                    onDeleteItem = { item -> confirmDelete = item.record },
                    onDeleteClub = { confirmDeleteClub = club },
                )
            }
        }

        if (downloads.isNotEmpty()) {
            item(key = "storage-footer") {
                Text(
                    text = summary.ifBlank { "Storage" },
                    color = SmoothColors.TextTertiary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = SmoothDimens.SpaceLg),
                )
            }
        }
        item(key = "bottom-spacer") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
        } // LazyColumn
        } // Column
    } // Row (rail + content)

    confirmCancel?.let { record ->
        ConfirmDialog(
            title = if (record.state == DownloadState.FAILED || record.state == DownloadState.WAITING) {
                "Remove download?"
            } else {
                "Cancel download?"
            },
            body = "“${record.name}” will stop downloading and any partial file will be removed.",
            confirmLabel = "Remove",
            onConfirm = { onCancel(record.fileId); confirmCancel = null },
            onDismiss = { confirmCancel = null },
        )
    }
    confirmDelete?.let { record ->
        ConfirmDialog(
            title = "Delete download?",
            body = "“${record.name}” will be removed from this device. " +
                "It stays in your Drive library and can be downloaded again.",
            confirmLabel = "Delete",
            onConfirm = { onDelete(record.fileId); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
    confirmDeleteClub?.let { club ->
        val label = if (club.isMovie) club.title else "${club.title} • ${club.seasonLabel}"
        ConfirmDialog(
            title = "Delete ${if (club.isMovie) "movie" else "season"}?",
            body = "All ${club.items.size} downloaded file(s) in “$label” " +
                "(${MediaFormat.formatSize(club.totalSizeBytes)}) will be removed from this device.",
            confirmLabel = "Delete all",
            onConfirm = {
                onDeleteMany(club.items.map { it.record.fileId })
                confirmDeleteClub = null
            },
            onDismiss = { confirmDeleteClub = null },
        )
    }
}

private fun activeRank(state: DownloadState): Int = when (state) {
    DownloadState.DOWNLOADING -> 0
    DownloadState.VERIFYING -> 1
    DownloadState.QUEUED -> 2
    DownloadState.PAUSED -> 3
    DownloadState.WAITING -> 4
    DownloadState.FAILED -> 5
    DownloadState.DONE -> 6
}

@Composable
private fun ActiveDownloadRow(
    record: DownloadRecord,
    groupTitle: String?,
    posterPath: String?,
    localPosterPath: String?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val epLabel = if (record.season != null && record.episode != null) {
        String.format(Locale.US, "S%02dE%02d", record.season, record.episode)
    } else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            DownloadArtwork(
                posterPath = posterPath,
                localPosterPath = localPosterPath,
                title = groupTitle ?: record.name,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                DownloadTitles(
                    groupTitle = groupTitle,
                    fileName = if (epLabel != null) "$epLabel • ${record.name}" else record.name,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DriveBadge(
                        record.state.label,
                        accent = record.state == DownloadState.DOWNLOADING ||
                            record.state == DownloadState.VERIFYING,
                    )
                    val percent = (record.progressFraction * 100).toInt()
                    Text(
                        text = if (record.state == DownloadState.VERIFYING) "  Checking…" else "  $percent%",
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val detail = driveMetaLine(
                    listOf(
                        downloadSizeLine(record),
                        if (record.state == DownloadState.DOWNLOADING) {
                            formatSpeed(record.speedBytesPerSec)
                        } else null,
                        if (record.state == DownloadState.DOWNLOADING) {
                            formatEta(record.etaSeconds)
                        } else null,
                        if (record.wifiOnly) "Wi-Fi only" else null,
                    ),
                )
                if (detail.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(detail, color = SmoothColors.TextSecondary, fontSize = 12.sp)
                }
                if (record.state == DownloadState.FAILED || record.state == DownloadState.WAITING) {
                    record.error?.takeIf { it.isNotBlank() }?.let { reason ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = reason,
                            color = if (record.state == DownloadState.FAILED) SmoothColors.Danger
                            else SmoothColors.Accent,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (record.state) {
                    DownloadState.DOWNLOADING, DownloadState.QUEUED, DownloadState.VERIFYING ->
                        DownloadAction(SmoothIcons.Pause, "Pause", onPause)
                    DownloadState.PAUSED ->
                        DownloadAction(SmoothIcons.Play, "Resume", onResume)
                    DownloadState.FAILED, DownloadState.WAITING ->
                        DownloadAction(SmoothIcons.Refresh, "Retry", onRetry)
                    DownloadState.DONE -> Unit
                }
                DownloadAction(SmoothIcons.Close, "Cancel download", onCancel)
            }
        }
        Spacer(Modifier.height(6.dp))
        DriveProgressBar(record.progressFraction)
    }
}

@Composable
private fun DownloadedClubBlock(
    club: DownloadClub,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayItem: (com.sunkensam.smoothplayer.data.drive.DownloadedItem) -> Unit,
    onDeleteItem: (com.sunkensam.smoothplayer.data.drive.DownloadedItem) -> Unit,
    onDeleteClub: () -> Unit,
) {
    val isSingleMovie = club.isMovie && club.items.size == 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DownloadArtwork(
                posterPath = club.posterPath,
                localPosterPath = club.localPosterPath,
                title = club.title,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = club.title,
                    color = SmoothColors.TextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val detail = driveMetaLine(
                    listOf(
                        club.seasonLabel,
                        club.countLabel,
                        MediaFormat.formatSize(club.totalSizeBytes).takeIf { it.isNotBlank() },
                    ),
                )
                if (detail.isNotBlank()) {
                    Text(detail, color = SmoothColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            if (isSingleMovie) {
                DownloadAction(SmoothIcons.Play, "Play offline", onToggleExpand)
                Spacer(Modifier.width(8.dp))
            }
            DownloadAction(
                SmoothIcons.Delete,
                if (club.isMovie) "Delete movie" else "Delete season",
                onDeleteClub,
            )
        }
        if (expanded && !isSingleMovie) {
            Spacer(Modifier.height(10.dp))
            club.items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SmoothColors.CardElevated)
                        .clickable { onPlayItem(item) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        SmoothIcons.Play,
                        contentDescription = null,
                        tint = SmoothColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.episodeLabel ?: item.record.name,
                            color = SmoothColors.TextMain,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.episodeLabel != null) {
                            Text(
                                text = item.record.name,
                                color = SmoothColors.TextTertiary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    MediaFormat.formatSize(item.record.sizeBytes).takeIf { it.isNotBlank() }?.let {
                        Text(it, color = SmoothColors.TextSecondary, fontSize = 11.sp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { onDeleteItem(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SmoothIcons.Delete,
                            contentDescription = "Delete episode",
                            tint = SmoothColors.TextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadArtwork(posterPath: String?, localPosterPath: String?, title: String) {
    TmdbArtwork(
        url = TmdbImages.posterUrl(posterPath),
        localPath = localPosterPath,
        title = title,
        modifier = Modifier
            .width(40.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(8.dp)),
    )
}

@Composable
private fun DownloadTitles(groupTitle: String?, fileName: String) {
    val primary = groupTitle?.takeIf { it.isNotBlank() }
    Text(
        text = primary ?: fileName,
        color = SmoothColors.TextMain,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (primary != null) {
        Spacer(Modifier.height(2.dp))
        Text(
            text = fileName,
            color = SmoothColors.TextTertiary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DownloadAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .frostedGlass(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = SmoothColors.TextMain,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SmoothColors.SheetBgSolid,
        title = { Text(title, color = SmoothColors.TextMain, fontWeight = FontWeight.Bold) },
        text = { Text(body, color = SmoothColors.TextSecondary, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = SmoothColors.Danger, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Keep", color = SmoothColors.TextSecondary)
            }
        },
    )
}

private fun downloadSizeLine(record: DownloadRecord): String? {
    val downloaded = MediaFormat.formatSize(record.downloadedBytes)
    val total = MediaFormat.formatSize(record.sizeBytes)
    return when {
        downloaded.isNotBlank() && total.isNotBlank() -> "$downloaded of $total"
        total.isNotBlank() -> total
        downloaded.isNotBlank() -> downloaded
        else -> null
    }
}

/** Rolling engine speed; null when unknown/idle so no stale figure shows. */
private fun formatSpeed(bytesPerSec: Long): String? {
    if (bytesPerSec <= 0L) return null
    return when {
        bytesPerSec >= 1_000_000_000L ->
            String.format(Locale.US, "%.2f GB/s", bytesPerSec / 1_000_000_000.0)
        bytesPerSec >= 1_000_000L ->
            String.format(Locale.US, "%.1f MB/s", bytesPerSec / 1_000_000.0)
        bytesPerSec >= 1_000L ->
            String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1_000.0)
        else -> "$bytesPerSec B/s"
    }
}

/** Engine ETA; null when unknown. */
private fun formatEta(etaSeconds: Long?): String? {
    val seconds = etaSeconds?.takeIf { it > 0L } ?: return null
    return when {
        seconds < 60L -> "${seconds}s left"
        seconds < 3_600L -> "${seconds / 60L}m ${seconds % 60L}s left"
        else -> "${seconds / 3_600L}h ${(seconds % 3_600L) / 60L}m left"
    }
}
