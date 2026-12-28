package com.sunkensam.smoothplayer.ui.home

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveFileItem
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens

/**
 * One unified offline search screen (Plan 2, Phase 10):
 * Groups results into Downloaded, Drive, and On this device.
 * A downloaded Drive file appears ONCE (under Downloaded with badge).
 */
@Composable
fun UnifiedSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    downloads: List<DownloadRecord>,
    driveFiles: List<DriveFileItem>,
    localItems: List<MediaItem>,
    onBack: () -> Unit,
    onPlayDriveFile: (fileId: String, title: String) -> Unit,
    onPlayLocal: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val q = query.trim().lowercase()
    val downloadedDone = remember(downloads, q) {
        val all = downloads.filter { it.state == DownloadState.DONE }
        if (q.isEmpty()) emptyList()
        else all.filter {
            it.name.lowercase().contains(q) || it.groupTitle.lowercase().contains(q)
        }
    }
    val downloadedIds = remember(downloads) {
        downloads.filter { it.state == DownloadState.DONE }.map { it.fileId }.toSet()
    }
    val driveMatches = remember(driveFiles, downloadedIds, q) {
        if (q.isEmpty()) emptyList()
        else driveFiles.filter { f ->
            (f.isVideo || f.isAudio) &&
                f.fileId !in downloadedIds &&
                (f.name.lowercase().contains(q) || f.ancestorSegments.any { it.lowercase().contains(q) })
        }.take(60)
    }
    val deviceMatches = remember(localItems, q) {
        if (q.isEmpty()) emptyList()
        else localItems.filter {
            it.cleanTitle.lowercase().contains(q) ||
                it.title.lowercase().contains(q) ||
                it.folderDisplay.lowercase().contains(q)
        }.take(60)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = SmoothDimens.SpaceLg),
    ) {
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIconAction(
                icon = SmoothIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                background = SmoothColors.GlassFill,
            )
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Card)
                    .border(1.dp, SmoothColors.Outline, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Search, null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search downloads, Drive, device…", color = SmoothColors.TextTertiary, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = SmoothColors.TextMain, fontSize = 14.sp),
                        cursorBrush = SolidColor(SmoothColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    RoundIconAction(
                        icon = SmoothIcons.Close,
                        contentDescription = "Clear search",
                        onClick = { onQueryChange("") },
                        size = 30.dp,
                    )
                }
            }
        }
        Spacer(Modifier.height(SmoothDimens.SpaceLg))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (q.isEmpty()) {
                item {
                    Text(
                        text = "Search across Downloaded, Drive index, and local files — works offline.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            } else if (downloadedDone.isEmpty() && driveMatches.isEmpty() && deviceMatches.isEmpty()) {
                item {
                    Text(
                        text = "No matches for \"$query\".",
                        color = SmoothColors.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }

            if (downloadedDone.isNotEmpty()) {
                item { SearchSectionHeader("Downloaded") }
                items(downloadedDone, key = { "dl:${it.fileId}" }) { rec ->
                    SearchResultRow(
                        icon = SmoothIcons.Download,
                        title = rec.groupTitle.ifBlank { MediaFormat.cleanTitle(rec.name) },
                        subtitle = rec.name,
                        badge = "Offline",
                        onClick = { onPlayDriveFile(rec.fileId, rec.groupTitle.ifBlank { rec.name }) },
                    )
                }
            }

            if (driveMatches.isNotEmpty()) {
                item { SearchSectionHeader("Drive") }
                items(driveMatches, key = { "drv:${it.fileId}" }) { file ->
                    SearchResultRow(
                        icon = SmoothIcons.Cloud,
                        title = MediaFormat.cleanTitle(file.name),
                        subtitle = file.ancestorSegments.lastOrNull().orEmpty(),
                        badge = MediaFormat.formatSize(file.sizeBytes).takeIf { it.isNotBlank() },
                        onClick = { onPlayDriveFile(file.fileId, MediaFormat.cleanTitle(file.name)) },
                    )
                }
            }

            if (deviceMatches.isNotEmpty()) {
                item { SearchSectionHeader("On this device") }
                items(deviceMatches, key = { "loc:${it.uriString}" }) { item ->
                    SearchResultRow(
                        icon = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                        title = item.cleanTitle,
                        subtitle = item.folderDisplay,
                        badge = MediaFormat.formatDuration(item.durationMs).takeIf { it.isNotBlank() },
                        onClick = { onPlayLocal(item) },
                    )
                }
            }
            item { Spacer(Modifier.height(SmoothDimens.SpaceXl)) }
        }
    }
}

@Composable
private fun SearchSectionHeader(label: String) {
    Text(
        text = label,
        fontFamily = FontFamily.Serif,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = SmoothColors.TextMain,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun SearchResultRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .border(1.dp, SmoothColors.Outline, RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SmoothColors.CardElevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SmoothColors.TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = SmoothColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SmoothColors.AccentSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(badge, color = SmoothColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
