package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.isDownloaded
import com.sunkensam.smoothplayer.data.drive.label
import com.sunkensam.smoothplayer.data.drive.progressFraction
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveFileItem
import com.sunkensam.smoothplayer.data.drive.DriveHistoryEntry
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

@Composable
fun MovieDetailScreen(
    group: MovieLibraryGroup,
    match: TmdbMatch?,
    filesById: Map<String, DriveFileItem>,
    downloads: Map<String, DownloadRecord>,
    historyByFileId: Map<String, DriveHistoryEntry>,
    isSaved: Boolean,
    onBack: () -> Unit,
    onPlayFile: (String, String, String) -> Unit,
    onDownloadFiles: (List<String>) -> Unit,
    onToggleSaved: () -> Unit,
    onReMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = driveDisplayTitle(group, match)
    val parts = group.fileIdsInPlayOrder
    val resumeIndex = remember(parts, historyByFileId) {
        val inProgress = parts.indexOfFirst { fileId ->
            val entry = historyByFileId[fileId]
            entry != null && !entry.finished && entry.positionMs > 0L
        }
        if (inProgress >= 0) {
            inProgress
        } else {
            parts.indexOfFirst { historyByFileId[it]?.finished != true }
                .takeIf { it >= 0 } ?: 0
        }
    }
    val resumeFileId = parts.getOrNull(resumeIndex)
    val resumeEntry = resumeFileId?.let { historyByFileId[it] }
    val isResume = resumeEntry != null && !resumeEntry.finished && resumeEntry.positionMs > 0L
    val allDownloaded = parts.isNotEmpty() &&
        parts.all { downloads[it]?.isDownloaded == true }
    val anyDownloading = parts.any { downloads[it]?.state == DownloadState.DOWNLOADING }
    val totalRuntimeMs = remember(parts, filesById) {
        parts.sumOf { (filesById[it]?.durationMs ?: 0L).coerceAtLeast(0L) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "header") {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp),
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
                                .width(104.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(SmoothDimens.CardRadius)),
                        )
                        Spacer(Modifier.width(SmoothDimens.SpaceMd))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = SmoothColors.TextMain,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            DriveBadge("Movie", accent = true)
                            val meta = driveMetaLine(
                                listOf(
                                    (match?.year ?: group.year)?.toString(),
                                    driveRuntimeText(match?.runtimeMinutes)
                                        ?: totalRuntimeMs.takeIf { it > 0L }
                                            ?.let { MediaFormat.formatDuration(it) },
                                    driveRatingText(match?.rating)?.let { "TMDB $it" },
                                    if (parts.size > 1) "${parts.size} parts" else null,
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
                            group.collectionHint?.takeIf { it.isNotBlank() }?.let { hint ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = hint,
                                    color = SmoothColors.TextTertiary,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                    match?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Spacer(Modifier.height(SmoothDimens.SpaceMd))
                        Text(
                            text = overview,
                            color = SmoothColors.TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceLg))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DrivePrimaryButton(
                            label = when {
                                resumeFileId == null -> "No file"
                                isResume && parts.size > 1 -> "Resume Part ${resumeIndex + 1}"
                                isResume -> "Resume"
                                parts.size > 1 && resumeIndex > 0 -> "Play Part ${resumeIndex + 1}"
                                else -> "Play"
                            },
                            icon = SmoothIcons.Play,
                            enabled = resumeFileId != null,
                            onClick = {
                                if (resumeFileId != null) {
                                    onPlayFile(
                                        resumeFileId,
                                        title,
                                        if (parts.size > 1) "Part ${resumeIndex + 1}" else "",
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
                    if (isResume && resumeEntry != null) {
                        Spacer(Modifier.height(10.dp))
                        DriveProgressBar(resumeEntry.progressFraction)
                        val remaining = MediaFormat.formatDuration(resumeEntry.remainingMs)
                        if (remaining.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "$remaining left",
                                color = SmoothColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmoothChip(
                            label = when {
                                allDownloaded -> "Downloaded"
                                anyDownloading -> "Downloading…"
                                parts.size > 1 -> "Download all parts"
                                else -> "Download"
                            },
                            selected = allDownloaded,
                            onClick = { if (!allDownloaded) onDownloadFiles(parts) },
                        )
                        SmoothChip(
                            label = "Re-match",
                            selected = false,
                            onClick = onReMatch,
                        )
                    }
                }
            }
        }

        if (parts.size > 1) {
            item(key = "parts-title") {
                DriveSectionTitle(
                    "Parts",
                    modifier = Modifier.padding(
                        start = SmoothDimens.SpaceLg,
                        top = SmoothDimens.SpaceLg,
                        bottom = SmoothDimens.SpaceMd,
                    ),
                )
            }
            itemsIndexed(parts, key = { _, fileId -> "part-$fileId" }) { index, fileId ->
                Box(modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg)) {
                    MoviePartRow(
                        index = index,
                        file = filesById[fileId],
                        download = downloads[fileId],
                        history = historyByFileId[fileId],
                        onPlay = { onPlayFile(fileId, title, "Part ${index + 1}") },
                        onDownload = { onDownloadFiles(listOf(fileId)) },
                    )
                }
            }
        }

        item(key = "details") {
            Column(
                modifier = Modifier.padding(
                    start = SmoothDimens.SpaceLg,
                    end = SmoothDimens.SpaceLg,
                    top = SmoothDimens.SpaceLg,
                ),
            ) {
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
                    DetailRow("Year", (match?.year ?: group.year)?.toString().orEmpty())
                    DetailRow(
                        "Runtime",
                        driveRuntimeText(match?.runtimeMinutes)
                            ?: totalRuntimeMs.takeIf { it > 0L }
                                ?.let { MediaFormat.formatDuration(it) }
                            ?: "",
                    )
                    DetailRow(
                        "TMDB rating",
                        driveMetaLine(
                            listOf(
                                driveRatingText(match?.rating),
                                match?.voteCount?.takeIf { it > 0 }?.let { "$it votes" },
                            ),
                        ),
                    )
                    DetailRow("Collection", group.collectionHint.orEmpty())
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
                    DetailRow("Files", parts.size.toString())
                    DetailRow("Total size", MediaFormat.formatSize(group.totalSizeBytes))
                    DetailRow("Folder branch", group.branch)
                    DetailRow("Duplicate versions", group.variantFileIds.size.toString())
                    parts.forEachIndexed { index, fileId ->
                        val file = filesById[fileId] ?: return@forEachIndexed
                        val label = if (parts.size > 1) "Part ${index + 1} file" else "File"
                        DetailRow(label, file.name)
                        val resolution = if ((file.width ?: 0) > 0 && (file.height ?: 0) > 0) {
                            "${file.width}×${file.height}"
                        } else {
                            ""
                        }
                        DetailRow(
                            if (parts.size > 1) "Part ${index + 1} quality" else "Quality",
                            driveMetaLine(
                                listOf(
                                    resolution.takeIf { it.isNotBlank() },
                                    file.sizeBytes.takeIf { it > 0L }
                                        ?.let { MediaFormat.formatSize(it) },
                                    file.durationMs?.takeIf { it > 0L }
                                        ?.let { MediaFormat.formatDuration(it) },
                                ),
                            ),
                        )
                    }
                }
            }
        }

        item(key = "bottom-spacer") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
    }
}

@Composable
private fun MoviePartRow(
    index: Int,
    file: DriveFileItem?,
    download: DownloadRecord?,
    history: DriveHistoryEntry?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onPlay)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SmoothColors.AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SmoothIcons.Play,
                    contentDescription = "Play part ${index + 1}",
                    tint = SmoothColors.Accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Part ${index + 1}",
                    color = SmoothColors.TextMain,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                val metaLine = driveMetaLine(
                    listOf(
                        file?.name?.takeIf { it.isNotBlank() },
                        file?.durationMs?.takeIf { it > 0L }
                            ?.let { MediaFormat.formatDuration(it) },
                        file?.sizeBytes?.takeIf { it > 0L }
                            ?.let { MediaFormat.formatSize(it) },
                        if (history?.finished == true) "Watched" else null,
                    ),
                )
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = metaLine,
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            DownloadStateChip(download = download, onDownload = onDownload)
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
