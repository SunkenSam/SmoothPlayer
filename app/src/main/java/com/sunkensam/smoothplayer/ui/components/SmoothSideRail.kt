package com.sunkensam.smoothplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors

/**
 * Clean Minimal navigation (locked 2026-12-29): icon-only slim vertical
 * rail on the left edge of every main screen. Logo at the top, section
 * icons below it (active = white rounded square), then search / downloads /
 * bell / profile pinned to the bottom. Replaces the old top pill bar and
 * the phone bottom nav; every callback the top bar carried is preserved
 * here so no action is lost in the move.
 */
@Composable
fun SmoothSideRail(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    onSearchClick: () -> Unit,
    onBellClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBellBadge: Boolean = false,
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    onDownloadsClick: (() -> Unit)? = null,
    searchActive: Boolean = false,
) {
    Column(
        modifier = modifier
            .width(68.dp)
            .fillMaxHeight()
            .background(androidx.compose.ui.graphics.Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Logo doubles as Home, same as tapping the wordmark did nothing
        // before; harmless and discoverable.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable { onSelectTab(HomeTab.HOME) },
        ) {
            SmoothLogoBadge(size = 40.dp)
        }
        Spacer(Modifier.size(14.dp))

        RailTab(HomeTab.HOME, SmoothIcons.Home, selectedTab, onSelectTab)
        RailTab(HomeTab.VIDEOS, SmoothIcons.Clapperboard, selectedTab, onSelectTab)
        RailTab(HomeTab.AUDIO, SmoothIcons.Audio, selectedTab, onSelectTab)
        RailTab(HomeTab.FOLDERS, SmoothIcons.Folder, selectedTab, onSelectTab)
        RailTab(HomeTab.RECENT, SmoothIcons.History, selectedTab, onSelectTab)
        RailTab(HomeTab.DRIVE, SmoothIcons.Cloud, selectedTab, onSelectTab)

        Spacer(Modifier.weight(1f))

        RailAction(
            icon = SmoothIcons.Search,
            contentDescription = "Search",
            active = searchActive,
            onClick = onSearchClick,
        )
        if (onDownloadsClick != null) {
            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                RailAction(
                    icon = SmoothIcons.Download,
                    contentDescription = "Downloads",
                    active = false,
                    onClick = onDownloadsClick,
                )
                if (activeDownloadCount > 0) {
                    Canvas(modifier = Modifier.size(44.dp)) {
                        val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        val inset = 2.dp.toPx()
                        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                        val topLeft = Offset(inset, inset)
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
        Box {
            RailAction(
                icon = SmoothIcons.Bell,
                contentDescription = "New files",
                active = false,
                onClick = onBellClick,
            )
            if (showBellBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = 7.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.Accent),
                )
            }
        }
        RailAction(
            icon = SmoothIcons.Person,
            contentDescription = "Settings and About",
            active = false,
            onClick = onSettingsClick,
        )
    }
}

@Composable
private fun RailTab(
    tab: HomeTab,
    icon: ImageVector,
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
) {
    val selected = selectedTab == tab
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) SmoothColors.Accent else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { onSelectTab(tab) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tab.label,
            tint = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RailAction(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) SmoothColors.AccentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) SmoothColors.Accent else SmoothColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}
