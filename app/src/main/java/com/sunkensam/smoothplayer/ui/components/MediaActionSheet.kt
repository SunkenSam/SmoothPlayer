package com.sunkensam.smoothplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import android.os.Build
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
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
import com.sunkensam.smoothplayer.ui.theme.CuratedPalette
import com.sunkensam.smoothplayer.ui.theme.GlassStyle
import com.sunkensam.smoothplayer.ui.theme.GlideAppIcon
import com.sunkensam.smoothplayer.ui.theme.MaterialColorEngine
import com.sunkensam.smoothplayer.ui.theme.MaterialColorSource
import com.sunkensam.smoothplayer.ui.theme.MaterialContrast
import com.sunkensam.smoothplayer.ui.theme.MaterialThemeMode
import com.sunkensam.smoothplayer.ui.theme.MaterialVariant
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.ThemePreset
import com.sunkensam.smoothplayer.ui.theme.UiStyle
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmoothSheetContainer(
    onDismiss: () -> Unit,
    containerColor: Color = SmoothColors.SheetBgSolid,
    content: @Composable () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetShape = RoundedCornerShape(topStart = SmoothDimens.SheetRadius, topEnd = SmoothDimens.SheetRadius)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = containerColor,
        contentColor = SmoothColors.TextMain,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(if (SmoothColors.isMaterial) 36.dp else 40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.TextTertiary.copy(alpha = 0.45f)),
            )
        },
        shape = sheetShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (SmoothColors.isMaterial) Modifier
                    else Modifier.background(
                        Brush.verticalGradient(
                            listOf(
                                SmoothColors.SheetTopSolid.copy(alpha = 0.45f),
                                Color.Transparent,
                            ),
                        ),
                    ),
                )
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
        ) {
            content()
        }
    }
}

/**
 * Bottom sheet with thumbnail & title on top, then Play, Play from start,
 * Watch Later, Details, Share, and Delete. Scroll-safe on landscape phones.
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
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(12.dp)),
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
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    selected: Boolean = false,
    accent: Boolean = false,
    tint: Color = SmoothColors.TextMain,
    maxLines: Int = 1,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (selected) SmoothColors.DrawerRowActive else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (accent || selected) SmoothColors.Accent else tint.copy(alpha = 0.88f),
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (accent || selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (tint == SmoothColors.Danger) SmoothColors.Danger else SmoothColors.TextMain,
            modifier = Modifier.weight(1f),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                color = SmoothColors.Accent,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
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
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                DetailRow("Folder", item.folderDisplay)
                DetailRow("Duration", MediaFormat.formatDuration(item.durationMs).ifBlank { "—" })
                DetailRow("Resolution", if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "—")
                DetailRow("Size", MediaFormat.formatSize(item.sizeBytes).ifBlank { "—" })
                DetailRow("Type", item.mime.ifBlank { if (item.isVideo) "Video" else "Audio" })
                DetailRow("Added", date, showDivider = false)
            }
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
                Text("Play now", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SmoothColors.OnAccent)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, showDivider: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = SmoothColors.TextSecondary)
        Spacer(Modifier.width(16.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = SmoothColors.TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
    if (showDivider) ThinDivider()
}

@Composable
fun SortBottomSheet(
    current: SortMode,
    onSelect: (SortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    SmoothSheetContainer(onDismiss = onDismiss) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
}

@Composable
fun OpenStreamBottomSheet(
    onPlayUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    SmoothSheetContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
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
                    focusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
                    unfocusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
                    cursorColor = SmoothColors.Accent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            val enabled = url.isNotBlank()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(if (enabled) SmoothColors.Accent else SmoothColors.GlassFill)
                    .border(
                        1.dp,
                        if (enabled) SmoothColors.AccentBright.copy(alpha = 0.6f) else SmoothColors.GlassBorder,
                        CircleShape,
                    )
                    .clickable(enabled = enabled) { onPlayUrl(url.trim()); onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Play stream",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                )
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
    onAccentPreset: (String) -> Unit = {},
    onGlassStyle: (String) -> Unit = {},
    onGlassBlurDp: (Int) -> Unit = {},
    onGlassTintPercent: (Int) -> Unit = {},
    onGlassGlowPercent: (Int) -> Unit = {},
    onAppIcon: (String) -> Unit = {},
    onUiScale: (Int) -> Unit = {},
    onUiStyle: (String) -> Unit = {},
    onMaterialColorSource: (String) -> Unit = {},
    onMaterialPalette: (String) -> Unit = {},
    onMaterialSeedTheme: (String) -> Unit = {},
    onMaterialCustomHex: (String) -> Unit = {},
    onMaterialVariant: (String) -> Unit = {},
    onMaterialMode: (String) -> Unit = {},
    onMaterialAmoled: (Boolean) -> Unit = {},
    onMaterialContrast: (String) -> Unit = {},
) {
    var category by remember { mutableStateOf("Appearance") }
    val categories = listOf(
        "Appearance", "Playback & Gestures", "Quick Actions", "Library",
        "Drive & TMDB", "Downloads", "About",
    )
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxPaneHeight = (screenHeightDp * 0.78f).coerceIn(280.dp, 620.dp)

    val renderContent: @Composable () -> Unit = {
        SettingsCategoryContent(
            category = category,
            quick = {
                SettingsHeading("QUICK ACTIONS")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionPill(SmoothIcons.FileOpen, "Open file", Modifier.weight(1f)) { onDismiss(); onOpenFile() }
                    QuickActionPill(SmoothIcons.Link, "Stream", Modifier.weight(1f)) { onDismiss(); onOpenStream() }
                    QuickActionPill(SmoothIcons.Refresh, "Rescan", Modifier.weight(1f)) { onDismiss(); onRescan() }
                }
            },
            appearance = {
                val activeStyle = UiStyle.fromId(settings.uiStyleId)
                SettingsHeading("APP ICON")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                ) {
                    GlideAppIcon.entries.forEach { icon ->
                        val selected = settings.appIconId.equals(icon.id, ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .frostedGlass(
                                    shape = RoundedCornerShape(14.dp),
                                    elevated = selected,
                                    accent = selected,
                                    borderWidth = if (selected) 1.5.dp else 0.dp,
                                )
                                .clickable { onAppIcon(icon.id) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SmoothLogoBadge(size = 42.dp, iconId = icon.id)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = icon.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) SmoothColors.Accent else SmoothColors.TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                SettingsHeading("INTERFACE STYLE")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(SmoothColors.GlassTop, CircleShape)
                        .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    UiStyle.entries.forEach { style ->
                        val selected = activeStyle == style
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(CircleShape)
                                .background(if (selected) SmoothColors.Accent else Color.Transparent, CircleShape)
                                .clickable { onUiStyle(style.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = style.label,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (activeStyle == UiStyle.GLASS) {
                    SettingsHeading("GLASS STYLE")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassStyle.entries.forEach { style ->
                            val selected = settings.glassStyleId.equals(style.id, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .frostedGlass(
                                        shape = RoundedCornerShape(14.dp),
                                        elevated = selected,
                                        accent = selected,
                                        borderWidth = if (selected) 1.5.dp else 1.dp,
                                    )
                                    .clickable { onGlassStyle(style.id) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = style.label,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) SmoothColors.Accent else SmoothColors.TextMain,
                                    maxLines = 1,
                                )
                                Text(
                                    text = when (style) {
                                        GlassStyle.CLEAR -> "Airy"
                                        GlassStyle.FROSTED -> "Balanced"
                                        GlassStyle.SOLID -> "Matte"
                                    },
                                    fontSize = 10.sp,
                                    color = SmoothColors.TextTertiary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlass(RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Background Glow", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
                            Text("${settings.glassGlowPercent}%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.Accent)
                        }
                        Slider(
                            value = settings.glassGlowPercent.toFloat(),
                            onValueChange = { onGlassGlowPercent(it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = SmoothColors.Accent,
                                activeTrackColor = SmoothColors.Accent,
                                inactiveTrackColor = SmoothColors.TrackBg,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Blur Intensity", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
                            Text("${settings.glassBlurDp} dp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.Accent)
                        }
                        Slider(
                            value = settings.glassBlurDp.toFloat(),
                            onValueChange = { onGlassBlurDp(it.toInt()) },
                            valueRange = 0f..40f,
                            colors = SliderDefaults.colors(
                                thumbColor = SmoothColors.Accent,
                                activeTrackColor = SmoothColors.Accent,
                                inactiveTrackColor = SmoothColors.TrackBg,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Surface Tint", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
                            Text("${settings.glassTintPercent}%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.Accent)
                        }
                        Slider(
                            value = settings.glassTintPercent.toFloat(),
                            onValueChange = { onGlassTintPercent(it.toInt()) },
                            valueRange = 4f..78f,
                            colors = SliderDefaults.colors(
                                thumbColor = SmoothColors.Accent,
                                activeTrackColor = SmoothColors.Accent,
                                inactiveTrackColor = SmoothColors.TrackBg,
                            ),
                        )
                    }

                    SettingsHeading("BACKGROUND THEME (${ThemePreset.entries.size})")
                    Text(
                        text = "Sets only the ambient right-side glow and frosted glass tint.",
                        fontSize = 11.sp,
                        color = SmoothColors.TextTertiary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemePreset.entries.forEach { preset ->
                            val selected = settings.themePresetId.equals(preset.id, ignoreCase = true)
                            ThemeSwatchCard(
                                preset = preset,
                                selected = selected,
                                onClick = { onThemePreset(preset.id) },
                            )
                        }
                    }

                    SettingsHeading("UI & ICON ACCENT (${ThemePreset.entries.size})")
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Applies independently to buttons, icons and progress.",
                            fontSize = 11.sp,
                            color = SmoothColors.TextTertiary,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        SmoothChip(
                            label = "Match bg",
                            selected = settings.accentPresetId.equals(settings.themePresetId, ignoreCase = true),
                            onClick = { onAccentPreset(settings.themePresetId) },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemePreset.entries.forEach { preset ->
                            val selected = settings.accentPresetId.equals(preset.id, ignoreCase = true)
                            AccentSwatchChip(
                                preset = preset,
                                selected = selected,
                                onClick = { onAccentPreset(preset.id) },
                            )
                        }
                    }
                } else {
                    val requestedSource = MaterialColorSource.fromId(settings.materialColorSourceId)
                    val effectiveSource = MaterialColorSource.effectiveForSdk(requestedSource, Build.VERSION.SDK_INT)
                    val sources = MaterialColorSource.entries.filter {
                        it != MaterialColorSource.WALLPAPER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    }

                    SettingsHeading("COLOR SOURCE")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sources.forEach { src ->
                            SmoothChip(
                                label = src.label,
                                selected = effectiveSource == src,
                                onClick = { onMaterialColorSource(src.id) },
                            )
                        }
                    }

                    when (effectiveSource) {
                        MaterialColorSource.WALLPAPER -> {
                            Text(
                                text = "Follows your Android 12+ wallpaper colors automatically.",
                                fontSize = 12.sp,
                                color = SmoothColors.TextSecondary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        MaterialColorSource.CURATED -> {
                            SettingsHeading("CURATED PALETTES (${CuratedPalette.entries.size})")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CuratedPalette.entries.forEach { pal ->
                                    val selected = settings.materialPaletteId.equals(pal.id, ignoreCase = true)
                                    CuratedPaletteChip(
                                        palette = pal,
                                        selected = selected,
                                        onClick = { onMaterialPalette(pal.id) },
                                    )
                                }
                            }
                        }
                        MaterialColorSource.SMOOTH_THEME -> {
                            SettingsHeading("SEED FROM GLIDE THEMES")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ThemePreset.entries.forEach { preset ->
                                    val selected = settings.materialSeedThemeId.equals(preset.id, ignoreCase = true)
                                    AccentSwatchChip(
                                        preset = preset,
                                        selected = selected,
                                        onClick = { onMaterialSeedTheme(preset.id) },
                                    )
                                }
                            }
                        }
                        MaterialColorSource.CUSTOM -> {
                            SettingsHeading("CUSTOM SEED COLOR")
                            var hexInput by remember(settings.materialCustomHex) { mutableStateOf(settings.materialCustomHex) }
                            val parsed = MaterialColorEngine.parseHexColor(hexInput)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(parsed ?: SmoothColors.Accent)
                                        .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(10.dp)),
                                )
                                BasicTextField(
                                    value = hexInput,
                                    onValueChange = { raw ->
                                        hexInput = raw.take(9)
                                        val valid = MaterialColorEngine.parseHexColor(hexInput)
                                        if (valid != null) onMaterialCustomHex(MaterialColorEngine.formatHex(valid))
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = SmoothColors.TextMain, fontSize = 14.sp),
                                    cursorBrush = SolidColor(SmoothColors.Accent),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(SmoothColors.Card)
                                        .border(
                                            1.dp,
                                            if (parsed != null) SmoothColors.GlassBorder else SmoothColors.Danger,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("#FFA53A", "#0284C7", "#15803D", "#EC4899", "#7C3AED", "#E11D48", "#22D3EE", "#64748B").forEach { hex ->
                                    val c = MaterialColorEngine.parseHexColor(hex) ?: SmoothColors.Accent
                                    val selected = settings.materialCustomHex.equals(hex, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .border(if (selected) 2.5.dp else 1.dp, if (selected) SmoothColors.TextMain else SmoothColors.GlassBorder, CircleShape)
                                            .clickable {
                                                hexInput = hex
                                                onMaterialCustomHex(hex)
                                            },
                                    )
                                }
                            }
                        }
                    }

                    if (effectiveSource != MaterialColorSource.WALLPAPER) {
                        SettingsHeading("PALETTE VARIANT")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MaterialVariant.entries.forEach { variant ->
                                SmoothChip(
                                    label = variant.label,
                                    selected = settings.materialVariantId.equals(variant.id, ignoreCase = true),
                                    onClick = { onMaterialVariant(variant.id) },
                                )
                            }
                        }
                    }

                    SettingsHeading("MODE & DISPLAY")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MaterialThemeMode.entries.forEach { mode ->
                            SmoothChip(
                                label = mode.label,
                                selected = settings.materialModeId.equals(mode.id, ignoreCase = true),
                                onClick = { onMaterialMode(mode.id) },
                            )
                        }
                    }
                    if (effectiveSource != MaterialColorSource.WALLPAPER) {
                        Spacer(Modifier.height(10.dp))
                        SettingLabelValue("Contrast", MaterialContrast.fromId(settings.materialContrastId).label)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MaterialContrast.entries.forEach { c ->
                                SmoothChip(
                                    label = c.label,
                                    selected = settings.materialContrastId.equals(c.id, ignoreCase = true),
                                    onClick = { onMaterialContrast(c.id) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        SettingsToggleRow("AMOLED true black (dark mode)", settings.materialAmoled, onMaterialAmoled)
                    }
                }

                Spacer(Modifier.height(14.dp))
                SettingLabelValue("UI size", "${settings.uiScalePercent}%")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(75, 85, 100, 115, 130).forEach { pct ->
                        SmoothChip("${pct}%", settings.uiScalePercent == pct, { onUiScale(pct) })
                    }
                }
            },
            playback = {
                SettingsHeading("GESTURES & PLAYBACK")
                SettingLabelValue("Double-tap skip", "${settings.skipSeconds}s")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { sec ->
                        SmoothChip("${sec}s", settings.skipSeconds == sec, { onSkipSeconds(sec) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                SettingLabelValue("Swipe-to-seek (full width)", "${settings.swipeSeekSeconds}s")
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
                SettingLabelValue("Remember track & speed", settings.rememberScope.label)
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    SettingsToggleRow("Auto-play next in folder", settings.autoPlayNext, onAutoPlayNext)
                    ThinDivider()
                    SettingsToggleRow("Background audio playback", settings.backgroundAudio, onBackgroundAudio)
                }
            },
            library = {
                SettingsHeading("LIBRARY")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    SettingsToggleRow("Show WhatsApp folders", settings.showWhatsAppFolders, onShowWhatsApp)
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(14.dp))
                        .clickable { onDismiss(); onRescan() }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(SmoothIcons.Refresh, contentDescription = null, tint = SmoothColors.Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Rescan library", fontSize = 14.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(14.dp), borderColor = SmoothColors.Danger.copy(alpha = 0.30f))
                        .clickable { onClearHistory() }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(SmoothIcons.Delete, contentDescription = null, tint = SmoothColors.Danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Clear watch history", fontSize = 14.sp, color = SmoothColors.Danger, fontWeight = FontWeight.Medium)
                }
            },
            about = {
                SettingsHeading("ABOUT")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
                        .padding(16.dp),
                ) {
                    Text(
                        text = "Glide v${BuildConfig.VERSION_NAME}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Personal open-source player powered by libmpv + FFmpeg (dev.jdtech.mpv:libmpv:0.5.1), licensed under GNU GPL v3.0. HTTPS streams verified with bundled CA certificates. Not affiliated with VLC / VideoLAN or MPV.",
                        fontSize = 12.sp,
                        color = SmoothColors.TextSecondary,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
            },
        )
    }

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
                    Text(
                        "v${BuildConfig.VERSION_NAME} • ${SmoothColors.preset.label} • ${SmoothColors.glassStyle.label}",
                        fontSize = 12.sp,
                        color = SmoothColors.TextSecondary,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            ThinDivider()

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val twoPane = maxWidth >= 600.dp
                if (twoPane) {
                    Row(modifier = Modifier.fillMaxWidth().heightIn(max = maxPaneHeight)) {
                        Column(
                            modifier = Modifier
                                .width(190.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 8.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            categories.forEach { name ->
                                val selected = category == name
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (selected) {
                                                Modifier
                                                    .background(SmoothColors.AccentSoft)
                                                    .border(1.dp, SmoothColors.AccentBorder, RoundedCornerShape(12.dp))
                                            } else Modifier,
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
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) SmoothColors.Accent else SmoothColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                                .padding(start = 18.dp, bottom = 14.dp),
                        ) {
                            renderContent()
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPaneHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 14.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        ) {
                            categories.forEach { name ->
                                SmoothChip(name, category == name, { category = name })
                            }
                        }
                        renderContent()
                    }
                }
            }
        }
    }
}

/** Mini frosted canvas preview card for picking themes visually. */
@Composable
private fun ThemeSwatchCard(
    preset: ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(preset.glassTop, preset.glassBot)),
                shape,
            )
            .border(
                width = if (selected) 1.6.dp else 1.dp,
                color = if (selected) preset.accent else SmoothColors.GlassBorder,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(1.dp, preset.accentBright.copy(alpha = 0.55f), CircleShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(preset.canvas)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(preset.glow1.copy(alpha = 0.85f), Color.Transparent),
                        center = Offset(size.width * 0.90f, size.height * 0.25f),
                        radius = size.minDimension * 0.95f,
                    ),
                    radius = size.minDimension * 0.95f,
                    center = Offset(size.width * 0.90f, size.height * 0.25f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(preset.glow2.copy(alpha = 0.72f), Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.80f),
                        radius = size.minDimension * 0.80f,
                    ),
                    radius = size.minDimension * 0.80f,
                    center = Offset(size.width * 0.82f, size.height * 0.80f),
                )
            }
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = preset.label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) SmoothColors.TextMain else SmoothColors.TextSecondary,
            maxLines = 1,
        )
        if (selected) {
            Spacer(Modifier.width(4.dp))
            Icon(
                SmoothIcons.Check,
                contentDescription = "Selected",
                tint = SmoothColors.Accent,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun AccentSwatchChip(
    preset: ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) preset.accent.copy(alpha = 0.18f) else SmoothColors.GlassTop.copy(alpha = 0.45f),
                shape,
            )
            .border(
                width = if (selected) 1.6.dp else 1.dp,
                color = if (selected) preset.accent else SmoothColors.GlassBorder,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(start = 7.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(preset.accent)
                .border(1.dp, preset.accentBright.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    SmoothIcons.Check,
                    contentDescription = "Selected",
                    tint = preset.accentInk,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = preset.label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) preset.accentBright else SmoothColors.TextMain,
            maxLines = 1,
        )
    }
}

@Composable
private fun CuratedPaletteChip(
    palette: CuratedPalette,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) SmoothColors.AccentSoft else SmoothColors.Card,
                shape,
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) SmoothColors.Accent else SmoothColors.GlassBorder,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 3-tone preview circle matching primary / container / surface
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(1.dp, SmoothColors.GlassBorder, CircleShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(palette.refDarkSurface)
                drawArc(
                    color = palette.refDarkPrimary,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                )
                drawArc(
                    color = palette.refDarkContainer,
                    startAngle = 0f,
                    sweepAngle = 90f,
                    useCenter = true,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = palette.label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) SmoothColors.OnAccentSoft else SmoothColors.TextMain,
                maxLines = 1,
            )
            Text(
                text = palette.subtitle,
                fontSize = 10.sp,
                color = SmoothColors.TextTertiary,
                maxLines = 1,
            )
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
            .frostedGlass(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = SmoothColors.Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            fontSize = 12.sp,
            color = SmoothColors.TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
        Text(label, fontSize = 14.sp, color = SmoothColors.TextMain, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, fontSize = 13.sp, color = SmoothColors.Accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
        Spacer(Modifier.width(12.dp))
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
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
}

/**
 * Notification center (bell): Drive scan status + recently added files.
 * Scroll-safe and allows multi-line Drive status/error messages.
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
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                    accent = scanState.phase == com.sunkensam.smoothplayer.data.drive.DriveScanPhase.SCANNING,
                    tint = if (scanState.phase == com.sunkensam.smoothplayer.data.drive.DriveScanPhase.ERROR) {
                        SmoothColors.Danger
                    } else {
                        SmoothColors.TextMain
                    },
                    maxLines = 3,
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
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = SmoothColors.Accent,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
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
}

