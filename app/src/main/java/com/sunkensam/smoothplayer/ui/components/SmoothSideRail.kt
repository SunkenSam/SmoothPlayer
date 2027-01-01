package com.sunkensam.smoothplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

/**
 * Adaptive navigation rail on the left edge of every main screen:
 * - Glass: seamless 66dp transparent rail sitting directly over the dark left fade.
 * - Material You: 80dp solid `surfaceContainer` rail with M3 pill indicator and labels.
 * Scrolls safely on short landscape viewports.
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
    val isMaterial = SmoothColors.isMaterial
    val railWidth = if (isMaterial) 80.dp else 72.dp
    Box(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .then(
                if (isMaterial) {
                    Modifier.background(SmoothColors.RailBg)
                } else {
                    Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
                        .frostedGlass(RoundedCornerShape(22.dp))
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (isMaterial) railWidth else 64.dp)
                .then(if (isMaterial) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isMaterial) 8.dp else 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectTab(HomeTab.HOME) }
                    .padding(2.dp),
            ) {
                SmoothLogoBadge(size = 38.dp)
            }
            Spacer(Modifier.size(8.dp))

            RailTab(HomeTab.HOME, SmoothIcons.Home, SmoothIcons.HomeFilled, selectedTab, onSelectTab)
            RailTab(HomeTab.VIDEOS, SmoothIcons.Clapperboard, SmoothIcons.ClapperboardFilled, selectedTab, onSelectTab)
            RailTab(HomeTab.AUDIO, SmoothIcons.Audio, SmoothIcons.Audio, selectedTab, onSelectTab)
            RailTab(HomeTab.FOLDERS, SmoothIcons.Folder, SmoothIcons.FolderFilled, selectedTab, onSelectTab)
            RailTab(HomeTab.RECENT, SmoothIcons.History, SmoothIcons.History, selectedTab, onSelectTab)
            RailTab(HomeTab.DRIVE, SmoothIcons.Cloud, SmoothIcons.CloudFilled, selectedTab, onSelectTab)

            Spacer(Modifier.weight(1f, fill = true))
            Spacer(Modifier.size(8.dp))

            RailAction(
                icon = SmoothIcons.Search,
                contentDescription = "Search",
                active = searchActive,
                onClick = onSearchClick,
            )
            if (onDownloadsClick != null) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    RailAction(
                        icon = SmoothIcons.Download,
                        contentDescription = "Downloads",
                        active = activeDownloadCount > 0,
                        onClick = onDownloadsClick,
                    )
                    if (activeDownloadCount > 0) {
                        Canvas(modifier = Modifier.size(44.dp)) {
                            val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            val inset = 2.dp.toPx()
                            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                            val topLeft = Offset(inset, inset)
                            drawArc(
                                color = SmoothColors.Accent.copy(alpha = 0.25f),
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
                                .offset(x = 2.dp, y = (-2).dp)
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
                    contentDescription = "Notifications",
                    active = false,
                    onClick = onBellClick,
                )
                if (showBellBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.Accent)
                            .border(1.dp, SmoothColors.HomeBg, CircleShape),
                    )
                }
            }
            RailAction(
                icon = if (isMaterial) SmoothIcons.Settings else SmoothIcons.Person,
                contentDescription = "Settings and About",
                active = false,
                onClick = onSettingsClick,
            )
        }
    }
}

@Composable
private fun RailTab(
    tab: HomeTab,
    icon: ImageVector,
    selectedIcon: ImageVector,
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
) {
    val isMaterial = SmoothColors.isMaterial
    val selected = selectedTab == tab
    if (isMaterial) {
        Column(
            modifier = Modifier
                .width(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onSelectTab(tab) }
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(if (selected) SmoothColors.AccentSoft else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (selected) selectedIcon else icon,
                    contentDescription = tab.label,
                    tint = if (selected) SmoothColors.OnAccentSoft else SmoothColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.size(2.dp))
            Text(
                text = tab.label,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) SmoothColors.TextMain else SmoothColors.TextSecondary,
                maxLines = 1,
            )
        }
    } else {
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(shape)
                .then(
                    if (selected) {
                        Modifier
                            .background(SmoothColors.Accent, shape)
                            .border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), shape)
                    } else {
                        Modifier.background(Color.Transparent)
                    },
                )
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
}

@Composable
private fun RailAction(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val isMaterial = SmoothColors.isMaterial
    val shape = if (isMaterial) CircleShape else RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .then(
                if (active) {
                    Modifier
                        .background(SmoothColors.AccentSoft, shape)
                        .then(
                            if (isMaterial) Modifier
                            else Modifier.border(1.dp, SmoothColors.AccentBorder, shape),
                        )
                } else {
                    Modifier.background(Color.Transparent)
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) (if (isMaterial) SmoothColors.OnAccentSoft else SmoothColors.Accent) else SmoothColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

