package com.sunkensam.smoothplayer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveFileItem
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.components.ThinDivider
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

private enum class SearchScope(val label: String) {
    ALL("All"), DOWNLOADED("Downloaded"), DRIVE("Drive"), DEVICE("Device"),
}

/**
 * Unified offline search screen with frosted pinned header, scope filter chips,
 * keyboard-safe imePadding, and frosted result cards.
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
    var scope by remember { mutableStateOf(SearchScope.ALL) }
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

    val showDl = (scope == SearchScope.ALL || scope == SearchScope.DOWNLOADED) && downloadedDone.isNotEmpty()
    val showDrv = (scope == SearchScope.ALL || scope == SearchScope.DRIVE) && driveMatches.isNotEmpty()
    val showDev = (scope == SearchScope.ALL || scope == SearchScope.DEVICE) && deviceMatches.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        // Frosted pinned header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(SmoothColors.SheetBgSolid.copy(alpha = 0.88f), SmoothColors.GlassBot.copy(alpha = 0.68f)),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = SmoothDimens.SpaceLg, vertical = SmoothDimens.SpaceMd),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconAction(
                    icon = SmoothIcons.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    modifier = Modifier.frostedGlass(CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .frostedGlass(CircleShape, elevated = true)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(SmoothIcons.Search, null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Search downloads, Drive, device…", color = SmoothColors.TextTertiary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            size = 32.dp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchScope.entries.forEach { s ->
                    SmoothChip(label = s.label, selected = scope == s, onClick = { scope = s })
                }
            }
        }
        ThinDivider()

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = SmoothDimens.SpaceLg, vertical = SmoothDimens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (q.isEmpty()) {
                item {
                    SearchEmptyHint(
                        icon = SmoothIcons.Search,
                        title = "Find anything offline",
                        subtitle = "Search across Downloaded files, your Drive index, and local media on this device.",
                    )
                }
            } else if (!showDl && !showDrv && !showDev) {
                item {
                    SearchEmptyHint(
                        icon = SmoothIcons.Search,
                        title = "No matches found",
                        subtitle = "Try another keyword or switch filter scope for \"$query\".",
                    )
                }
            }

            if (showDl) {
                item { SearchSectionHeader("Downloaded", downloadedDone.size) }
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

            if (showDrv) {
                item { SearchSectionHeader("Drive", driveMatches.size) }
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

            if (showDev) {
                item { SearchSectionHeader("On this device", deviceMatches.size) }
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
private fun SearchEmptyHint(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(SmoothColors.AccentSoft)
                .border(1.dp, SmoothColors.AccentBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = SmoothColors.Accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = SmoothColors.TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = SmoothColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SearchSectionHeader(label: String, count: Int) {
    Row(
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(15.dp)
                .clip(CircleShape)
                .background(SmoothColors.Accent),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = SmoothColors.TextMain,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$count",
            fontSize = 12.sp,
            color = SmoothColors.TextTertiary,
            fontWeight = FontWeight.Medium,
        )
    }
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
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SmoothColors.AccentSoft)
                .border(1.dp, SmoothColors.AccentBorder.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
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
                    .border(1.dp, SmoothColors.AccentBorder.copy(alpha = 0.5f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(badge, color = SmoothColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
        }
    }
}

