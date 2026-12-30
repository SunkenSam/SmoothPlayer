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

/**
 * Frosted glass navigation rail on the left edge of every main screen.
 * Scrolls safely on short landscape viewports and reflects the active theme
 * and glass style with a subtle vertical tint gradient and right hairline edge.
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
    Box(
        modifier = modifier
            .width(66.dp)
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        SmoothColors.RailBg,
                        SmoothColors.GlassBot.copy(alpha = (SmoothColors.RailBg.alpha * 0.92f).coerceIn(0.28f, 0.94f)),
                    ),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(65.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectTab(HomeTab.HOME) }
                    .padding(2.dp),
            ) {
                SmoothLogoBadge(size = 38.dp)
            }
            Spacer(Modifier.size(10.dp))

            RailTab(HomeTab.HOME, SmoothIcons.Home, selectedTab, onSelectTab)
            RailTab(HomeTab.VIDEOS, SmoothIcons.Clapperboard, selectedTab, onSelectTab)
            RailTab(HomeTab.AUDIO, SmoothIcons.Audio, selectedTab, onSelectTab)
            RailTab(HomeTab.FOLDERS, SmoothIcons.Folder, selectedTab, onSelectTab)
            RailTab(HomeTab.RECENT, SmoothIcons.History, selectedTab, onSelectTab)
            RailTab(HomeTab.DRIVE, SmoothIcons.Cloud, selectedTab, onSelectTab)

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
                icon = SmoothIcons.Person,
                contentDescription = "Settings and About",
                active = false,
                onClick = onSettingsClick,
            )
        }
        // Subtle specular right edge separating the rail from ambient content
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(1.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            SmoothColors.GlassSpecularTop,
                            SmoothColors.GlassBorder,
                            SmoothColors.GlassSpecularBot,
                        ),
                    ),
                ),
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

@Composable
private fun RailAction(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .then(
                if (active) {
                    Modifier
                        .background(SmoothColors.AccentSoft, shape)
                        .border(1.dp, SmoothColors.AccentBorder, shape)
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
            tint = if (active) SmoothColors.Accent else SmoothColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

