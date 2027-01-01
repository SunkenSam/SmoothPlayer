package com.sunkensam.smoothplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

data class MultiSelectAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val accent: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Floating contextual multi-select action bar shared across Home, Videos, Audio,
 * Folders, Recent, Continue Watching, and Drive screens.
 */
@Composable
fun MultiSelectFloatingBar(
    visible: Boolean,
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    actions: List<MultiSelectAction>,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible && selectedCount > 0,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .frostedGlass(
                    shape = CircleShape,
                    elevated = true,
                    borderColor = SmoothColors.AccentBorder,
                )
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Close / exit selection
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.CardElevated)
                    .clickable(onClick = onClearSelection),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SmoothIcons.Close,
                    contentDescription = "Cancel selection",
                    tint = SmoothColors.TextMain,
                    modifier = Modifier.size(16.dp),
                )
            }

            // Selected count badge
            Text(
                text = "$selectedCount selected",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
                modifier = Modifier.padding(horizontal = 4.dp),
                maxLines = 1,
            )

            // Select All / Deselect All toggle
            if (totalCount > 0) {
                val allSelected = selectedCount >= totalCount
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.AccentSoft)
                        .clickable {
                            if (allSelected) onClearSelection() else onSelectAll()
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (allSelected) "None" else "All",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SmoothColors.AccentBright,
                        maxLines = 1,
                    )
                }
            }

            // Screen-specific contextual actions
            actions.forEach { act ->
                val bg = when {
                    act.destructive -> SmoothColors.Danger.copy(alpha = 0.20f)
                    act.accent -> SmoothColors.Accent
                    else -> SmoothColors.CardElevated
                }
                val fg = when {
                    act.destructive -> SmoothColors.Danger
                    act.accent -> SmoothColors.OnAccent
                    else -> SmoothColors.TextMain
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .then(
                            if (act.destructive) {
                                Modifier.border(1.dp, SmoothColors.Danger.copy(alpha = 0.45f), CircleShape)
                            } else Modifier,
                        )
                        .clickable(onClick = act.onClick)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(act.icon, contentDescription = act.label, tint = fg, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = act.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Circular check indicator shown on cards/rows when multi-select mode is active. */
@Composable
fun SelectionCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) SmoothColors.Accent else Color.Black.copy(alpha = 0.58f))
            .border(
                width = 1.5.dp,
                color = if (selected) SmoothColors.AccentBright else Color.White.copy(alpha = 0.78f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                SmoothIcons.Check,
                contentDescription = "Selected",
                tint = SmoothColors.OnAccent,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
