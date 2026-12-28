package com.sunkensam.smoothplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors

/**
 * Shared app top interface line: Smooth logo + wordmark, centered pill
 * navigation (tablet), and search / bell / profile actions. Extracted
 * verbatim from HomeScreen's private HomeHeader so Home and the Drive
 * Library render the exact same top bar; HomeHeader now delegates here.
 */
@Composable
fun SmoothTopBar(
    selectedTab: HomeTab,
    isTablet: Boolean,
    sidePad: Dp,
    hasHeroBehind: Boolean,
    searchExpanded: Boolean,
    searchQuery: String,
    onSelectTab: (HomeTab) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onBellClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    searchPlaceholder: String = "Search videos, audio, folders…",
    showBellBadge: Boolean = false,
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    onDownloadsClick: (() -> Unit)? = null,
    solidBackground: Boolean = false,
) {
    val bgBrush = when {
        solidBackground -> Brush.verticalGradient(listOf(SmoothColors.HomeBg, SmoothColors.HomeBg.copy(alpha = 0.96f)))
        hasHeroBehind -> Brush.verticalGradient(listOf(SmoothColors.GradientDark.copy(alpha = 0.78f), Color.Transparent))
        else -> Brush.verticalGradient(listOf(SmoothColors.HomeBg.copy(alpha = 0.65f), Color.Transparent))
    }
    Row(
        modifier = modifier
            .background(bgBrush)
            .statusBarsPadding()
            .padding(horizontal = sidePad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmoothLogoBadge(size = 38.dp)
        if (!searchExpanded) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Smooth",
                fontSize = 20.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
            )
            if (isTablet) {
                Spacer(Modifier.weight(1f))
                // Centered pill tabs shown on wide screens (bottom bar hidden there)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.NavPillBg.copy(alpha = 0.84f))
                        .border(1.dp, SmoothColors.Outline, CircleShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    HomeTab.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) SmoothColors.Accent else Color.Transparent)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            RoundIconAction(
                icon = SmoothIcons.Search,
                contentDescription = "Search",
                onClick = { onToggleSearch(true) },
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
            if (onDownloadsClick != null) {
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.size(40.dp)) {
                    RoundIconAction(
                        icon = SmoothIcons.Download,
                        contentDescription = "Downloads",
                        onClick = onDownloadsClick,
                        background = SmoothColors.GlassFill,
                        size = 40.dp,
                    )
                    if (activeDownloadCount > 0) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 2.5.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                            val inset = 2.dp.toPx()
                            val arcSize = androidx.compose.ui.geometry.Size(
                                size.width - inset * 2,
                                size.height - inset * 2,
                            )
                            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                            drawArc(
                                color = SmoothColors.Accent.copy(alpha = 0.28f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke,
                            )
                            drawArc(
                                color = SmoothColors.Accent,
                                startAngle = -90f,
                                sweepAngle = (downloadProgress.coerceIn(0f, 1f) * 360f).coerceAtLeast(18f),
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = if (activeDownloadCount > 99) "99+" else activeDownloadCount.toString(),
                                color = SmoothColors.OnAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                RoundIconAction(
                    icon = SmoothIcons.Bell,
                    contentDescription = "New files",
                    onClick = onBellClick,
                    background = SmoothColors.GlassFill,
                    size = 40.dp,
                )
                if (showBellBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.Accent),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            RoundIconAction(
                icon = SmoothIcons.Person,
                contentDescription = "Settings and About",
                onClick = onSettingsClick,
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
        } else {
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Card.copy(alpha = 0.94f))
                    .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Search, null, tint = SmoothColors.TextSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(searchPlaceholder, color = SmoothColors.TextTertiary, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = SmoothColors.TextMain, fontSize = 14.sp),
                        cursorBrush = SolidColor(SmoothColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                RoundIconAction(
                    icon = SmoothIcons.Close,
                    contentDescription = "Close search",
                    onClick = { onToggleSearch(false) },
                    size = 32.dp,
                )
            }
        }
    }
}
