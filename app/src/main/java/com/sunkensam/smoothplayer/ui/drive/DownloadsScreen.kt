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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.label
import com.sunkensam.smoothplayer.data.drive.progressFraction
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import java.util.Locale

/**
 * Separate Downloads screen (Rahul, 2026-12-28): every in-progress item
 * with progress bar + live speed, and every downloaded item, playable
 * offline from here.
 *
 * Engine contract (Asterion): [downloads] is the engine StateFlow's list;
 * each record carries rolling `speedBytesPerSec` and `etaSeconds` added
 * engine-side in the same integration round (see PATCH.md). Speed/ETA
 * are shown only while actually downloading and only when positive, so
 * queued/paused/failed rows never show stale numbers.
 *
 * [titleByFileId]/[posterByFileId] are host-joined library context
 * (group title + TMDB title cover); both optional per file.
 */
@Composable
fun DownloadsScreen(
    downloads: List<DownloadRecord>,
    titleByFileId: Map<String, String> = emptyMap(),
    posterByFileId: Map<String, String?> = emptyMap(),
    onBack: () -> Unit,
    onPlay: (DownloadRecord) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = remember(downloads) {
        downloads.filter { it.state != DownloadState.DONE }
            .sortedWith(
                compareBy<DownloadRecord> { activeRank(it.state) }
                    .thenByDescending { it.updatedAtMs },
            )
    }
    val completed = remember(downloads) {
        downloads.filter { it.state == DownloadState.DONE }
            .sortedByDescending { it.updatedAtMs }
    }
    val completedBytes = remember(completed) { completed.sumOf { it.sizeBytes } }
    var confirmCancel by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SmoothColors.HomeBg)
            .padding(horizontal = SmoothDimens.SpaceLg),
    ) {
        item(key = "header") {
            Column {
                Spacer(Modifier.height(SmoothDimens.SpaceMd))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIconAction(
                        icon = SmoothIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        background = SmoothColors.GlassFill,
                    )
                    Spacer(Modifier.width(SmoothDimens.SpaceMd))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Downloads",
                            color = SmoothColors.TextMain,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val summary = driveMetaLine(
                            listOf(
                                active.size.takeIf { it > 0 }
                                    ?.let { if (it == 1) "1 active" else "$it active" },
                                completed.size.takeIf { it > 0 }?.let {
                                    if (it == 1) "1 downloaded" else "$it downloaded"
                                },
                                MediaFormat.formatSize(completedBytes)
                                    .takeIf { it.isNotBlank() },
                            ),
                        )
                        if (summary.isNotBlank()) {
                            Text(summary, color = SmoothColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(SmoothDimens.SpaceLg))
            }
        }

        if (downloads.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = SmoothDimens.Space2xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SmoothIcons.Queue,
                        contentDescription = null,
                        tint = SmoothColors.TextTertiary,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Text(
                        text = "Nothing downloaded yet",
                        color = SmoothColors.TextMain,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Downloads you start from the Drive library will show up here.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        if (active.isNotEmpty()) {
            item(key = "active-title") {
                DriveSectionTitle(
                    "Downloading",
                    modifier = Modifier.padding(bottom = SmoothDimens.SpaceMd),
                )
            }
            items(active, key = { "active-${it.fileId}" }) { record ->
                ActiveDownloadRow(
                    record = record,
                    groupTitle = titleByFileId[record.fileId],
                    posterPath = posterByFileId[record.fileId],
                    onPause = { onPause(record.fileId) },
                    onResume = { onResume(record.fileId) },
                    onRetry = { onRetry(record.fileId) },
                    onCancel = { confirmCancel = record },
                )
            }
        }

        if (completed.isNotEmpty()) {
            item(key = "completed-title") {
                DriveSectionTitle(
                    "Downloaded",
                    modifier = Modifier.padding(
                        top = if (active.isNotEmpty()) SmoothDimens.SpaceLg else 0.dp,
                        bottom = SmoothDimens.SpaceMd,
                    ),
                )
            }
            items(completed, key = { "done-${it.fileId}" }) { record ->
                CompletedDownloadRow(
                    record = record,
                    groupTitle = titleByFileId[record.fileId],
                    posterPath = posterByFileId[record.fileId],
                    onPlay = { onPlay(record) },
                    onDelete = { confirmDelete = record },
                )
            }
        }

        item(key = "bottom-spacer") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
    }

    confirmCancel?.let { record ->
        ConfirmDialog(
            title = "Cancel download?",
            body = "“${record.name}” will stop downloading and the partial file will be removed.",
            confirmLabel = "Cancel download",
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
}

private fun activeRank(state: DownloadState): Int = when (state) {
    DownloadState.DOWNLOADING -> 0
    DownloadState.QUEUED -> 1
    DownloadState.PAUSED -> 2
    DownloadState.FAILED -> 3
    DownloadState.DONE -> 4
}

@Composable
private fun ActiveDownloadRow(
    record: DownloadRecord,
    groupTitle: String?,
    posterPath: String?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            DownloadArtwork(posterPath = posterPath, title = groupTitle ?: record.name)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                DownloadTitles(groupTitle = groupTitle, fileName = record.name)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DriveBadge(
                        record.state.label,
                        accent = record.state == DownloadState.DOWNLOADING,
                    )
                    val percent = (record.progressFraction * 100).toInt()
                    Text(
                        text = "  $percent%",
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val detail = driveMetaLine(
                    listOf(
                        downloadSizeLine(record),
                        // Live speed + ETA from the engine's rolling
                        // estimate; only while actually downloading.
                        if (record.state == DownloadState.DOWNLOADING) {
                            formatSpeed(record.speedBytesPerSec)
                        } else {
                            null
                        },
                        if (record.state == DownloadState.DOWNLOADING) {
                            formatEta(record.etaSeconds)
                        } else {
                            null
                        },
                        if (record.wifiOnly) "Wi-Fi only" else null,
                    ),
                )
                if (detail.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(detail, color = SmoothColors.TextSecondary, fontSize = 12.sp)
                }
                if (record.state == DownloadState.FAILED) {
                    record.error?.takeIf { it.isNotBlank() }?.let { error ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = error,
                            color = SmoothColors.Danger,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (record.state) {
                    DownloadState.DOWNLOADING, DownloadState.QUEUED ->
                        DownloadAction(SmoothIcons.Pause, "Pause", onPause)
                    DownloadState.PAUSED ->
                        DownloadAction(SmoothIcons.Play, "Resume", onResume)
                    DownloadState.FAILED ->
                        DownloadAction(SmoothIcons.Refresh, "Retry", onRetry)
                    DownloadState.DONE -> Unit
                }
                DownloadAction(SmoothIcons.Close, "Cancel download", onCancel)
            }
        }
        Spacer(Modifier.height(10.dp))
        DriveProgressBar(record.progressFraction)
    }
}

@Composable
private fun CompletedDownloadRow(
    record: DownloadRecord,
    groupTitle: String?,
    posterPath: String?,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DownloadArtwork(posterPath = posterPath, title = groupTitle ?: record.name)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            DownloadTitles(groupTitle = groupTitle, fileName = record.name)
            val detail = driveMetaLine(
                listOf(
                    MediaFormat.formatSize(record.sizeBytes).takeIf { it.isNotBlank() },
                    "Available offline",
                ),
            )
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(detail, color = SmoothColors.TextSecondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        DownloadAction(SmoothIcons.Play, "Play offline", onPlay)
        Spacer(Modifier.width(8.dp))
        DownloadAction(SmoothIcons.Delete, "Delete download", onDelete)
    }
}

@Composable
private fun DownloadArtwork(posterPath: String?, title: String) {
    TmdbArtwork(
        url = TmdbImages.posterUrl(posterPath),
        title = title,
        modifier = Modifier
            .width(52.dp)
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
            .clip(CircleShape)
            .background(SmoothColors.GlassFill)
            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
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
        containerColor = SmoothColors.CardElevated,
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
