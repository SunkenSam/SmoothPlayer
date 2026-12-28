package com.sunkensam.smoothplayer.ui.components

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import kotlinx.coroutines.launch

/**
 * Reusable collapsing header/footer scaffold (Plan 3, Phase 13):
 * - Top bar slides up and fades as you scroll down, returns immediately scrolling up.
 * - Solid background when returning mid-page; transparent at the very top.
 * - Stays pinned visible while search is open or TalkBack/touch exploration is enabled.
 * - Thin status bar scrim keeps clock legible.
 * - Optional phone bottom bar slides down/fades in sync.
 * - Resets visible whenever [resetKey] changes (e.g. tab switch).
 */
@Composable
fun CollapsingScaffold(
    resetKey: Any?,
    pinTopBar: Boolean = false,
    modifier: Modifier = Modifier,
    topBar: @Composable (solidBackground: Boolean) -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val talkBackEnabled = remember(context) {
        runCatching {
            val am = context.getSystemService(AccessibilityManager::class.java)
            am?.isEnabled == true && am.isTouchExplorationEnabled
        }.getOrDefault(false)
    }
    val pinned = pinTopBar || talkBackEnabled

    var topBarHeightPx by remember { mutableFloatStateOf(1f) }
    var bottomBarHeightPx by remember { mutableFloatStateOf(1f) }
    val collapseAnim = remember { Animatable(0f) } // 0 = visible, 1 = hidden
    var scrolledPastTop by remember { mutableStateOf(false) }
    var totalScrolledPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(resetKey, pinned) {
        collapseAnim.animateTo(0f, tween(220))
        if (resetKey != null) {
            totalScrolledPx = 0f
            scrolledPastTop = false
        }
    }

    val nestedScrollConnection = remember(pinned) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                totalScrolledPx = (totalScrolledPx - dy).coerceAtLeast(0f)
                scrolledPastTop = totalScrolledPx > 24f
                if (pinned || topBarHeightPx <= 1f) return Offset.Zero
                val deltaFrac = -dy / topBarHeightPx
                val next = (collapseAnim.value + deltaFrac).coerceIn(0f, 1f)
                if (next != collapseAnim.value) {
                    scope.launch { collapseAnim.snapTo(next) }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!pinned && collapseAnim.value in 0.01f..0.99f) {
                    val target = if (collapseAnim.value > 0.45f) 1f else 0f
                    collapseAnim.animateTo(target, tween(180))
                }
                return Velocity.Zero
            }
        }
    }

    val statusTopDp = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val frac = if (pinned) 0f else collapseAnim.value

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection),
    ) {
        content()

        // Thin status bar scrim so system icons/clock always stay legible
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusTopDp + 16.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(SmoothColors.HomeBg.copy(alpha = 0.85f), Color.Transparent),
                    ),
                ),
        )

        // Overlay top bar sliding & fading smoothly
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { if (it.height > 0) topBarHeightPx = it.height.toFloat() }
                .graphicsLayer {
                    translationY = -frac * topBarHeightPx
                    alpha = (1f - frac).coerceIn(0f, 1f)
                },
        ) {
            topBar(scrolledPastTop)
        }

        // Optional bottom bar sliding down & fading in sync
        if (bottomBar != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { if (it.height > 0) bottomBarHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        translationY = frac * (bottomBarHeightPx + 32f)
                        alpha = (1f - frac).coerceIn(0f, 1f)
                    },
            ) {
                bottomBar()
            }
        }
    }
}
