package com.sunkensam.smoothplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.BuildConfig
import com.sunkensam.smoothplayer.data.AppSettings
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.HwDecoderMode
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.RememberScope
import com.sunkensam.smoothplayer.data.SortMode
import com.sunkensam.smoothplayer.data.SubAssOverrideMode
import com.sunkensam.smoothplayer.ui.drive.DriveSettingsPart
import com.sunkensam.smoothplayer.ui.drive.DriveSettingsSection
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmoothSheetContainer(
    onDismiss: () -> Unit,
    containerColor: Color = SmoothColors.SheetBg,
    content: @Composable () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = containerColor,
        contentColor = SmoothColors.TextMain,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.GlassFillStrong),
            )
        },
        shape = RoundedCornerShape(topStart = SmoothDimens.SheetRadius, topEnd = SmoothDimens.SheetRadius),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            content()
        }
    }
}

/**
 * Item 5: Bottom sheet with thumbnail & title on top, then Play, Play from start,
 * Watch Later, Details, Share, and Delete. Used by both long-press and card ⋯ button.
 */
@Composable
fun MediaActionBottomSheet(
    item: MediaItem,
    thumbnail: Bitmap?,
    isWatchLater: Boolean,
    hasSavedProgress: Boolean,
    onPlay: () -> Unit,
    onPlayFromStart: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onDetails: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    SmoothSheetContainer(onDismiss = onDismiss) {
        // Header with thumbnail and title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BitmapOrPlaceholder(
                bitmap = thumbnail,
                fallbackIcon = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.cleanTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.TextMain,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = listOfNotNull(
                        MediaFormat.formatDuration(item.durationMs).takeIf { it.isNotBlank() },
                        item.resolutionLabel,
                        MediaFormat.formatSize(item.sizeBytes).takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                    fontSize = 12.sp,
                    color = SmoothColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ThinDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp))

        SheetActionRow(
            icon = SmoothIcons.Play,
            label = if (hasSavedProgress) "Resume playback" else "Play",
            accent = true,
            onClick = { onDismiss(); onPlay() },
        )
        SheetActionRow(
            icon = SmoothIcons.Replay,
            label = "Play from start",
            onClick = { onDismiss(); onPlayFromStart() },
        )
        SheetActionRow(
            icon = if (isWatchLater) SmoothIcons.BookmarkFilled else SmoothIcons.Bookmark,
            label = if (isWatchLater) "Remove from Watch Later" else "Add to Watch Later",
            onClick = { onToggleWatchLater(); onDismiss() },
        )
        SheetActionRow(
            icon = SmoothIcons.Info,
            label = "Details",
            onClick = { onDismiss(); onDetails() },
        )
        SheetActionRow(
            icon = SmoothIcons.Share,
            label = "Share",
            onClick = { onDismiss(); onShare() },
        )
        ThinDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        SheetActionRow(
            icon = SmoothIcons.Delete,
            label = "Delete",
            tint = SmoothColors.Danger,
            onClick = { onDismiss(); onDelete() },
        )
    }
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    selected: Boolean = false,
    accent: Boolean = false,
    tint: Color = SmoothColors.TextMain,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .background(if (selected) SmoothColors.DrawerRowActive else Color.Transparent)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (accent || selected) SmoothColors.Accent else tint.copy(alpha = 0.85f),
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (accent || selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (tint == SmoothColors.Danger) SmoothColors.Danger else SmoothColors.TextMain,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                fontSize = 13.sp,
                color = SmoothColors.Accent,
                fontWeight = FontWeight.Medium,
            )
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = SmoothIcons.Check,
                contentDescription = "Selected",
                tint = SmoothColors.Accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun MediaDetailsBottomSheet(
    item: MediaItem,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val date = remember(item.dateAddedSec) {
        if (item.dateAddedSec > 0L) {
            SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault()).format(Date(item.dateAddedSec * 1000L))
        } else "—"
    }
    SmoothSheetContainer(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = item.cleanTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.title,
                fontSize = 12.sp,
                color = SmoothColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            ThinDivider()
            DetailRow("Folder", item.folderDisplay)
            DetailRow("Duration", MediaFormat.formatDuration(item.durationMs).ifBlank { "—" })
            DetailRow("Resolution", if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "—")
            DetailRow("Size", MediaFormat.formatSize(item.sizeBytes).ifBlank { "—" })
            DetailRow("Type", item.mime.ifBlank { if (item.isVideo) "Video" else "Audio" })
            DetailRow("Added", date)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Accent)
                    .clickable { onDismiss(); onPlay() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Play now", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.sp, color = SmoothColors.TextSecondary)
        Spacer(Modifier.width(12.dp))
        Text(value, fontSize = 13.sp, color = SmoothColors.TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    ThinDivider()
}

@Composable
fun SortBottomSheet(
    current: SortMode,
    onSelect: (SortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    SmoothSheetContainer(onDismiss = onDismiss) {
        Text(
            text = "Sort by",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = SmoothColors.TextMain,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
        ThinDivider(Modifier.padding(horizontal = 20.dp))
        SortMode.entries.forEach { mode ->
            SheetActionRow(
                icon = SmoothIcons.Sort,
                label = mode.label,
                selected = mode == current,
                onClick = { onSelect(mode); onDismiss() },
            )
        }
    }
}

@Composable
fun OpenStreamBottomSheet(
    onPlayUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    SmoothSheetContainer(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Open stream URL", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
            Spacer(Modifier.height(4.dp))
            Text("Supports HTTP, HTTPS, HLS (.m3u8), MKV, MP4 and direct links.", fontSize = 13.sp, color = SmoothColors.TextSecondary)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                placeholder = { Text("https://.../video.mkv", color = SmoothColors.TextTertiary) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = SmoothColors.TextMain,
                    unfocusedTextColor = SmoothColors.TextMain,
                    focusedBorderColor = SmoothColors.Accent,
                    unfocusedBorderColor = SmoothColors.GlassBorder,
                    cursorColor = SmoothColors.Accent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(if (url.isNotBlank()) SmoothColors.Accent else SmoothColors.GlassFillStrong)
                    .clickable(enabled = url.isNotBlank()) { onPlayUrl(url.trim()); onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Play stream", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndAboutBottomSheet(
    settings: AppSettings,
    onSkipSeconds: (Int) -> Unit,
    onHoldSpeed: (Double) -> Unit,
    onSwipeSeekSeconds: (Int) -> Unit,
    onDefaultAspect: (AspectMode) -> Unit,
    onHwDecoder: (HwDecoderMode) -> Unit,
    onSubAssOverride: (SubAssOverrideMode) -> Unit,
    onRememberScope: (RememberScope) -> Unit,
    onShowWhatsApp: (Boolean) -> Unit,
    onAutoPlayNext: (Boolean) -> Unit,
    onBackgroundAudio: (Boolean) -> Unit,
    onOpenFile: () -> Unit,
    onOpenStream: () -> Unit,
    onRescan: () -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
    onThemePreset: (String) -> Unit = {},
    onUiScale: (Int) -> Unit = {},
) {
    // Two-Pane Settings (locked 2026-12-29): categories left, detail
    // right on wide screens; single column with category chips on
    // phone portrait. All existing settings preserved, grouped.
    var category by remember { mutableStateOf("Appearance") }
    val categories = listOf(
        "Quick Actions", "Appearance", "Playback & Gestures", "Library",
        "Drive & TMDB", "Downloads", "About",
    )
    SmoothSheetContainer(onDismiss = onDismiss, containerColor = SmoothColors.SheetBgSolid) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                SmoothLogoBadge(size = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Settings & Tools",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                    )
                    Text("Smooth Player v${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = SmoothColors.TextSecondary)
                }
            }
            Spacer(Modifier.height(6.dp))
            ThinDivider()

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val twoPane = maxWidth >= 600.dp
                if (twoPane) {
                    Row(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                        Column(
                            modifier = Modifier
                                .width(190.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(end = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            categories.forEach { name ->
                                val selected = category == name
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) SmoothColors.AccentSoft
                                            else Color.Transparent,
                                        )
                                        .clickable { category = name }
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(16.dp)
                                                .clip(CircleShape)
                                                .background(SmoothColors.Accent),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        name,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold
                                        else FontWeight.Medium,
                                        color = if (selected) SmoothColors.Accent
                                        else SmoothColors.TextSecondary,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(SmoothColors.Divider),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 18.dp, bottom = 12.dp),
                        ) {
                            SettingsCategoryContent(
                                category = category,
                                quick = { // Quick actions
            SettingsHeading("QUICK ACTIONS")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                QuickActionPill(SmoothIcons.FileOpen, "Open file", Modifier.weight(1f)) { onDismiss(); onOpenFile() }
                QuickActionPill(SmoothIcons.Link, "Stream URL", Modifier.weight(1f)) { onDismiss(); onOpenStream() }
                QuickActionPill(SmoothIcons.Refresh, "Rescan", Modifier.weight(1f)) { onDismiss(); onRescan() }
            } },
                                appearance = { SettingsHeading("THEME & UI SIZE")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.sunkensam.smoothplayer.ui.theme.ThemePreset.entries.forEach { preset ->
                    val selected = settings.themePresetId.equals(preset.id, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) SmoothColors.CardElevated else SmoothColors.Card)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) preset.accent else SmoothColors.Outline,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { onThemePreset(preset.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(preset.accent),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = preset.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = SmoothColors.TextMain,
                        )
                        if (selected) {
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                SmoothIcons.Check,
                                contentDescription = "Selected",
                                tint = preset.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("UI size", "${settings.uiScalePercent}%")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(75, 85, 100, 115, 130).forEach { pct ->
                    SmoothChip("${pct}%", settings.uiScalePercent == pct, { onUiScale(pct) })
                }
            } },
                                playback = { SettingsHeading("GESTURES & PLAYBACK")
            SettingLabelValue("Double-tap skip", "${settings.skipSeconds}s")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { sec ->
                    SmoothChip("${sec}s", settings.skipSeconds == sec, { onSkipSeconds(sec) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Swipe-to-seek sensitivity (full width)", "${settings.swipeSeekSeconds}s")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 90, 120, 180, 300).forEach { sec ->
                    SmoothChip("${sec}s", settings.swipeSeekSeconds == sec, { onSwipeSeekSeconds(sec) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Hold-to-boost speed", MediaFormat.formatSpeedChip(settings.holdSpeed))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.25, 1.5, 1.75, 2.0, 2.5, 3.0).forEach { spd ->
                    SmoothChip(MediaFormat.formatSpeedChip(spd), kotlin.math.abs(settings.holdSpeed - spd) < 0.01, { onHoldSpeed(spd) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Default aspect ratio", settings.defaultAspect.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.defaultAspect == mode, { onDefaultAspect(mode) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Remember speed / audio / subtitles", settings.rememberScope.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RememberScope.entries.forEach { scope ->
                    SmoothChip(scope.label, settings.rememberScope == scope, { onRememberScope(scope) })
                }
            }

            SettingsHeading("ENGINE & SUBTITLES")
            SettingLabelValue("Video decoder", settings.hwDecoder.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HwDecoderMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.hwDecoder == mode, { onHwDecoder(mode) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("ASS subtitle styling", settings.subAssOverride.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SubAssOverrideMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.subAssOverride == mode, { onSubAssOverride(mode) })
                }
            }

            Spacer(Modifier.height(10.dp))
            SettingsToggleRow("Auto-play next in folder", settings.autoPlayNext, onAutoPlayNext)
            ThinDivider()
            SettingsToggleRow("Background audio playback", settings.backgroundAudio, onBackgroundAudio)
            ThinDivider() },
                                library = { SettingsHeading("LIBRARY")
            SettingsToggleRow("Show WhatsApp folders", settings.showWhatsAppFolders, onShowWhatsApp)
            ThinDivider()
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SmoothColors.GlassFill)
                    .clickable { onClearHistory() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Delete, contentDescription = null, tint = SmoothColors.Danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Clear watch history", fontSize = 14.sp, color = SmoothColors.Danger, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SmoothColors.GlassFill)
                    .clickable { onDismiss(); onRescan() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Refresh, contentDescription = null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Rescan library", fontSize = 14.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
            } },
                                about = { SettingsHeading("ABOUT")
            Text(
                text = "Personal open-source player powered by libmpv + FFmpeg (dev.jdtech.mpv:libmpv:0.5.1), licensed under GNU GPL v3.0. HTTPS streams verified with bundled CA certificates. Not affiliated with VLC / VideoLAN or MPV.",
                fontSize = 12.sp,
                color = SmoothColors.TextSecondary,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(12.dp)) },
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 560.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 12.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 10.dp),
                        ) {
                            categories.forEach { name ->
                                SmoothChip(name, category == name, { category = name })
                            }
                        }
                        SettingsCategoryContent(
                            category = category,
                            quick = { // Quick actions
            SettingsHeading("QUICK ACTIONS")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                QuickActionPill(SmoothIcons.FileOpen, "Open file", Modifier.weight(1f)) { onDismiss(); onOpenFile() }
                QuickActionPill(SmoothIcons.Link, "Stream URL", Modifier.weight(1f)) { onDismiss(); onOpenStream() }
                QuickActionPill(SmoothIcons.Refresh, "Rescan", Modifier.weight(1f)) { onDismiss(); onRescan() }
            } },
                            appearance = { SettingsHeading("THEME & UI SIZE")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.sunkensam.smoothplayer.ui.theme.ThemePreset.entries.forEach { preset ->
                    val selected = settings.themePresetId.equals(preset.id, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) SmoothColors.CardElevated else SmoothColors.Card)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) preset.accent else SmoothColors.Outline,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { onThemePreset(preset.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(preset.accent),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = preset.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = SmoothColors.TextMain,
                        )
                        if (selected) {
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                SmoothIcons.Check,
                                contentDescription = "Selected",
                                tint = preset.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("UI size", "${settings.uiScalePercent}%")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(75, 85, 100, 115, 130).forEach { pct ->
                    SmoothChip("${pct}%", settings.uiScalePercent == pct, { onUiScale(pct) })
                }
            } },
                            playback = { SettingsHeading("GESTURES & PLAYBACK")
            SettingLabelValue("Double-tap skip", "${settings.skipSeconds}s")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { sec ->
                    SmoothChip("${sec}s", settings.skipSeconds == sec, { onSkipSeconds(sec) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Swipe-to-seek sensitivity (full width)", "${settings.swipeSeekSeconds}s")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 90, 120, 180, 300).forEach { sec ->
                    SmoothChip("${sec}s", settings.swipeSeekSeconds == sec, { onSwipeSeekSeconds(sec) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Hold-to-boost speed", MediaFormat.formatSpeedChip(settings.holdSpeed))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.25, 1.5, 1.75, 2.0, 2.5, 3.0).forEach { spd ->
                    SmoothChip(MediaFormat.formatSpeedChip(spd), kotlin.math.abs(settings.holdSpeed - spd) < 0.01, { onHoldSpeed(spd) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Default aspect ratio", settings.defaultAspect.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.defaultAspect == mode, { onDefaultAspect(mode) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("Remember speed / audio / subtitles", settings.rememberScope.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RememberScope.entries.forEach { scope ->
                    SmoothChip(scope.label, settings.rememberScope == scope, { onRememberScope(scope) })
                }
            }

            SettingsHeading("ENGINE & SUBTITLES")
            SettingLabelValue("Video decoder", settings.hwDecoder.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HwDecoderMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.hwDecoder == mode, { onHwDecoder(mode) })
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingLabelValue("ASS subtitle styling", settings.subAssOverride.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SubAssOverrideMode.entries.forEach { mode ->
                    SmoothChip(mode.label, settings.subAssOverride == mode, { onSubAssOverride(mode) })
                }
            }

            Spacer(Modifier.height(10.dp))
            SettingsToggleRow("Auto-play next in folder", settings.autoPlayNext, onAutoPlayNext)
            ThinDivider()
            SettingsToggleRow("Background audio playback", settings.backgroundAudio, onBackgroundAudio)
            ThinDivider() },
                            library = { SettingsHeading("LIBRARY")
            SettingsToggleRow("Show WhatsApp folders", settings.showWhatsAppFolders, onShowWhatsApp)
            ThinDivider()
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SmoothColors.GlassFill)
                    .clickable { onClearHistory() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Delete, contentDescription = null, tint = SmoothColors.Danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Clear watch history", fontSize = 14.sp, color = SmoothColors.Danger, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SmoothColors.GlassFill)
                    .clickable { onDismiss(); onRescan() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Refresh, contentDescription = null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Rescan library", fontSize = 14.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
            } },
                            about = { SettingsHeading("ABOUT")
            Text(
                text = "Personal open-source player powered by libmpv + FFmpeg (dev.jdtech.mpv:libmpv:0.5.1), licensed under GNU GPL v3.0. HTTPS streams verified with bundled CA certificates. Not affiliated with VLC / VideoLAN or MPV.",
                fontSize = 12.sp,
                color = SmoothColors.TextSecondary,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(12.dp)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryContent(
    category: String,
    quick: @Composable () -> Unit,
    appearance: @Composable () -> Unit,
    playback: @Composable () -> Unit,
    library: @Composable () -> Unit,
    about: @Composable () -> Unit,
) {
    when (category) {
        "Quick Actions" -> quick()
        "Appearance" -> appearance()
        "Playback & Gestures" -> playback()
        "Library" -> library()
        "Drive & TMDB" -> DriveSettingsSection(part = DriveSettingsPart.DRIVE_TMDB)
        "Downloads" -> DriveSettingsSection(part = DriveSettingsPart.DOWNLOADS)
        else -> about()
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(SmoothColors.DrawerSurface)
            .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = SmoothColors.Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, color = SmoothColors.TextMain, maxLines = 1)
    }
}

@Composable
private fun SettingsHeading(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = SmoothColors.Accent,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingLabelValue(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 14.sp, color = SmoothColors.TextMain)
        Text(value, fontSize = 13.sp, color = SmoothColors.Accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = SmoothColors.TextMain, modifier = Modifier.weight(1f))
        SmoothToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun NewFilesBottomSheet(
    items: List<MediaItem>,
    onPlay: (MediaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    SmoothSheetContainer(onDismiss = onDismiss) {
        Text(
            text = "Recently added",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = SmoothColors.TextMain,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
        ThinDivider(Modifier.padding(horizontal = 20.dp))
        if (items.isEmpty()) {
            Text(
                text = "You're all caught up — no new files since your last visit.",
                fontSize = 14.sp,
                color = SmoothColors.TextSecondary,
                modifier = Modifier.padding(20.dp),
            )
        } else {
            items.take(10).forEach { item ->
                SheetActionRow(
                    icon = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                    label = item.cleanTitle,
                    value = MediaFormat.formatDuration(item.durationMs),
                    onClick = { onDismiss(); onPlay(item) },
                )
            }
        }
    }
}

/**
 * Notification center (locked 2026-12-29): Drive scan status lives here
 * (bell) instead of an in-page banner, alongside recently added files.
 */
@Composable
fun NotificationCenterBottomSheet(
    items: List<MediaItem>,
    scanState: com.sunkensam.smoothplayer.data.drive.DriveScanState,
    onPlay: (MediaItem) -> Unit,
    onOpenDrive: () -> Unit,
    onDismiss: () -> Unit,
) {
    SmoothSheetContainer(onDismiss = onDismiss) {
        Text(
            text = "Notifications",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = SmoothColors.TextMain,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
        ThinDivider(Modifier.padding(horizontal = 20.dp))
        val scanText = when (scanState.phase) {
            com.sunkensam.smoothplayer.data.drive.DriveScanPhase.SCANNING ->
                "Scanning Drive… ${scanState.foldersScanned} folders, ${scanState.filesFound} files found"
            com.sunkensam.smoothplayer.data.drive.DriveScanPhase.DONE ->
                "Drive scan complete — ${scanState.filesFound} files in your library"
            com.sunkensam.smoothplayer.data.drive.DriveScanPhase.ERROR ->
                scanState.error ?: "Drive scan failed"
            com.sunkensam.smoothplayer.data.drive.DriveScanPhase.IDLE -> null
        }
        if (scanText != null) {
            SheetActionRow(
                icon = SmoothIcons.Cloud,
                label = scanText,
                accent = scanState.phase ==
                    com.sunkensam.smoothplayer.data.drive.DriveScanPhase.SCANNING,
                tint = if (scanState.phase ==
                    com.sunkensam.smoothplayer.data.drive.DriveScanPhase.ERROR
                ) SmoothColors.Danger else SmoothColors.TextMain,
                onClick = { onDismiss(); onOpenDrive() },
            )
            ThinDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        if (items.isEmpty()) {
            if (scanText == null) {
                Text(
                    text = "You're all caught up — no new files since your last visit.",
                    fontSize = 14.sp,
                    color = SmoothColors.TextSecondary,
                    modifier = Modifier.padding(20.dp),
                )
            }
        } else {
            Text(
                text = "Recently added",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.Accent,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            items.take(10).forEach { item ->
                SheetActionRow(
                    icon = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                    label = item.cleanTitle,
                    value = MediaFormat.formatDuration(item.durationMs),
                    onClick = { onDismiss(); onPlay(item) },
                )
            }
        }
    }
}
