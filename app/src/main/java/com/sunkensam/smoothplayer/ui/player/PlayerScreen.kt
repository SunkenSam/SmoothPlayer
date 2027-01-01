package com.sunkensam.smoothplayer.ui.player

import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothSeekBar
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import kotlin.math.abs

interface PlayerScreenCallbacks {
    fun onSurfaceViewReady(surfaceView: SurfaceView)
    fun onBack()
    fun onToggleControls()
    fun onTogglePause()
    fun onSeekBy(deltaSec: Double)
    fun onSeekBarChange(fraction: Float)
    fun onSeekBarFinished()
    fun onSwipeSeekStart(): Double
    fun onSwipeSeekUpdate(targetSec: Double, deltaSec: Double)
    fun onSwipeSeekPreviewCommit(targetSec: Double)
    fun onSwipeSeekEnd(targetSec: Double)
    fun onDoubleTapSeek(isForward: Boolean)
    fun onHoldBoostStart()
    fun onHoldBoostEnd()
    fun onAdjustBrightness(deltaFraction: Float, startFraction: Float): Float
    fun onGetBrightness(): Float
    fun onAdjustVolume(deltaFraction: Float, startVolume: Int): Int
    fun onGetVolume(): Int
    fun onScaleZoom(factor: Float)
    fun onSetSpeed(speed: Double)
    fun onToggleLock()
    fun onEnterPip()
    fun onToggleOrientation()
    fun onCycleAspect()
    fun onOpenDrawerPage(page: DrawerPage)
    fun onPlayNextNow()
    fun onCancelAutoPlay()
    fun onSkipIntro() {}
    fun onContinueWatching() {}
    fun onStopWatching() {}
    fun onPrevInQueue() {}
    fun onNextInQueue() {}
    fun onDismissError()
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    callbacks: PlayerScreenCallbacks,
    drawerActions: PlayerDrawerActions,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // Gesture state holder remembered across recompositions
    val gestureState = remember {
        object {
            var downX = 0f
            var downY = 0f
            var startBrightness = 0.5f
            var startVolume = 0
            var swipeStartSec = 0.0
            var lastPreviewTarget = 0.0
            var lastPreviewMs = 0L
            var mode = 0 // 0 none, 1 brightness, 2 volume, 3 horizontal seek
            var edgeBlocked = false
            var holdBoosting = false
            var pinchedThisGesture = false
            var viewWidth = 1f
            var viewHeight = 1f
            var latestState: PlayerUiState = state
        }
    }
    gestureState.latestState = state

    val touchSlopPx = with(density) { 18.dp.toPx() }
    val edgeGuardPx = with(density) { 28.dp.toPx() }

    val scaleDetector = remember {
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val s = gestureState.latestState
                    if (s.locked || s.drawerOpen || s.isHoldBoosting || gestureState.holdBoosting) return false
                    callbacks.onScaleZoom(detector.scaleFactor)
                    return true
                }
            },
        )
    }

    val tapDetector = remember {
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    val s = gestureState.latestState
                    if (!s.locked && !s.drawerOpen) callbacks.onToggleControls()
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val s = gestureState.latestState
                    if (s.locked || s.drawerOpen) return true
                    val forward = e.x >= gestureState.viewWidth / 2f
                    callbacks.onDoubleTapSeek(forward)
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    val s = gestureState.latestState
                    if (s.locked || s.drawerOpen || gestureState.mode != 0 || gestureState.pinchedThisGesture) return
                    gestureState.holdBoosting = true
                    callbacks.onHoldBoostStart()
                }
            },
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val isTablet = maxWidth >= 900.dp
        val sidePad = if (isTablet) 28.dp else 14.dp
        gestureState.viewWidth = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        gestureState.viewHeight = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // Underlying MPV SurfaceView
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).also { callbacks.onSurfaceViewReady(it) }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Fullscreen gesture layer (horizontal swipe-to-seek + vertical brightness/volume + double-tap + hold boost + pinch)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInteropFilter { event ->
                    val s = gestureState.latestState
                    if (s.drawerOpen) {
                        if (gestureState.holdBoosting || s.isHoldBoosting) {
                            gestureState.holdBoosting = false
                            callbacks.onHoldBoostEnd()
                        }
                        return@pointerInteropFilter false
                    }

                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        gestureState.downX = event.x
                        gestureState.downY = event.y
                        gestureState.mode = 0
                        gestureState.pinchedThisGesture = false
                        gestureState.edgeBlocked = event.x < edgeGuardPx || event.x > gestureState.viewWidth - edgeGuardPx
                        gestureState.lastPreviewMs = 0L
                    }

                    scaleDetector.onTouchEvent(event)
                    tapDetector.onTouchEvent(event)

                    when (event.actionMasked) {
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            gestureState.pinchedThisGesture = true
                            // Two+ fingers down disables swipe-to-seek and hold-boost cleanly
                            if (gestureState.mode == 3) {
                                callbacks.onSwipeSeekEnd(gestureState.swipeStartSec)
                            }
                            if (gestureState.holdBoosting || s.isHoldBoosting) {
                                gestureState.holdBoosting = false
                                callbacks.onHoldBoostEnd()
                            }
                            gestureState.mode = 0
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val disabled = s.locked || s.isHoldBoosting || gestureState.holdBoosting ||
                                s.drawerOpen || gestureState.pinchedThisGesture || event.pointerCount > 1
                            if (!disabled && !gestureState.edgeBlocked) {
                                val dx = event.x - gestureState.downX
                                val dy = event.y - gestureState.downY
                                if (gestureState.mode == 0) {
                                    when {
                                        abs(dx) > touchSlopPx && abs(dx) > abs(dy) * 1.25f -> {
                                            gestureState.swipeStartSec = callbacks.onSwipeSeekStart()
                                            gestureState.lastPreviewTarget = gestureState.swipeStartSec
                                            gestureState.mode = 3 // horizontal swipe-to-seek lock
                                        }
                                        abs(dy) > touchSlopPx && abs(dy) > abs(dx) * 1.35f -> {
                                            if (gestureState.downX < gestureState.viewWidth / 2f) {
                                                gestureState.startBrightness = callbacks.onGetBrightness()
                                                gestureState.mode = 1
                                            } else {
                                                gestureState.startVolume = callbacks.onGetVolume()
                                                gestureState.mode = 2
                                            }
                                        }
                                    }
                                }
                                when (gestureState.mode) {
                                    1 -> callbacks.onAdjustBrightness(-dy / gestureState.viewHeight.coerceAtLeast(1f), gestureState.startBrightness)
                                    2 -> callbacks.onAdjustVolume(-dy / gestureState.viewHeight.coerceAtLeast(1f), gestureState.startVolume)
                                    3 -> {
                                        val dur = s.durationSec
                                        val fullWidthSec = s.swipeSeekSeconds.toDouble().coerceAtLeast(15.0)
                                        val rawDelta = (dx / gestureState.viewWidth.coerceAtLeast(1f)) * fullWidthSec
                                        val target = if (dur > 0.0) {
                                            (gestureState.swipeStartSec + rawDelta).coerceIn(0.0, dur)
                                        } else {
                                            (gestureState.swipeStartSec + rawDelta).coerceAtLeast(0.0)
                                        }
                                        val delta = target - gestureState.swipeStartSec
                                        gestureState.lastPreviewTarget = target
                                        callbacks.onSwipeSeekUpdate(target, delta)
                                        val isRemote = s.uriString.startsWith("http://") || s.uriString.startsWith("https://")
                                        if (!isRemote) {
                                            val now = SystemClock.uptimeMillis()
                                            if (now - gestureState.lastPreviewMs >= 260L) {
                                                gestureState.lastPreviewMs = now
                                                callbacks.onSwipeSeekPreviewCommit(target)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (gestureState.mode == 3) {
                                callbacks.onSwipeSeekEnd(gestureState.lastPreviewTarget)
                            }
                            if (gestureState.holdBoosting || s.isHoldBoosting) {
                                gestureState.holdBoosting = false
                                callbacks.onHoldBoostEnd()
                            }
                            gestureState.mode = 0
                            gestureState.pinchedThisGesture = false
                        }
                    }
                    true
                },
        )

        // Concept 1 overlay: subtle whole-screen dim + top/bottom gradients, 180ms fade
        AnimatedVisibility(
            visible = state.controlsVisible && !state.locked && !state.drawerOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize().background(SmoothColors.OverlayDim)) {
                // Top bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(SmoothColors.PlayerBarDark, Color.Transparent)),
                        )
                        .displayCutoutPadding()
                        .padding(horizontal = sidePad, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconAction(
                        icon = SmoothIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = callbacks::onBack,
                        size = 44.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    // B6: Two separate Text views so filename line always shows cleanly!
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.cleanTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.rawFileName.isNotBlank() && state.rawFileName != state.cleanTitle) {
                            Text(
                                text = state.rawFileName,
                                fontSize = 12.sp,
                                color = SmoothColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    RoundIconAction(
                        icon = SmoothIcons.Lock,
                        contentDescription = "Lock controls",
                        onClick = callbacks::onToggleLock,
                    )
                    RoundIconAction(
                        icon = SmoothIcons.Pip,
                        contentDescription = "Picture in picture",
                        onClick = callbacks::onEnterPip,
                    )
                    RoundIconAction(
                        icon = SmoothIcons.MoreVert,
                        contentDescription = "Menu",
                        onClick = { callbacks.onOpenDrawerPage(DrawerPage.MAIN) },
                    )
                }

                // Centre transport: custom bracketed double-triangle icons + 88dp/76dp play circle
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTablet) 44.dp else 28.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable { callbacks.onSeekBy(-state.skipSeconds.toDouble()) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = SmoothIcons.SkipBack,
                            contentDescription = "Rewind ${state.skipSeconds}s",
                            tint = SmoothColors.TextMain,
                            modifier = Modifier.size(38.dp),
                        )
                    }

                    val playSize = if (isTablet) 88.dp else 74.dp
                    Box(
                        modifier = Modifier
                            .size(playSize)
                            .clip(CircleShape)
                            .background(SmoothColors.TextMain)
                            .clickable(onClick = callbacks::onTogglePause),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (state.paused) SmoothIcons.Play else SmoothIcons.Pause,
                            contentDescription = if (state.paused) "Play" else "Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(if (isTablet) 42.dp else 36.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable { callbacks.onSeekBy(state.skipSeconds.toDouble()) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = SmoothIcons.SkipForward,
                            contentDescription = "Forward ${state.skipSeconds}s",
                            tint = SmoothColors.TextMain,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }

                // Bottom bar: full-width seek bar + times BELOW + icon row + transparent speed pill
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, SmoothColors.PlayerBarDark)),
                        )
                        .displayCutoutPadding()
                        .padding(horizontal = sidePad, vertical = 12.dp),
                ) {
                    val chapterMarks = remember(state.chapters, state.durationSec) {
                        if (state.durationSec > 0.0) {
                            state.chapters.map { (it.timeSec / state.durationSec).toFloat().coerceIn(0f, 1f) }
                        } else emptyList()
                    }
                    SmoothSeekBar(
                        value = if (state.durationSec > 0) (state.positionSec / state.durationSec).toFloat().coerceIn(0f, 1f) else 0f,
                        buffered = if (state.durationSec > 0) (state.cacheSec / state.durationSec).toFloat().coerceIn(0f, 1f) else 0f,
                        chapterMarks = chapterMarks,
                        onValueChange = callbacks::onSeekBarChange,
                        onValueChangeFinished = callbacks::onSeekBarFinished,
                    )
                    // Times BELOW the seek bar (current left, "/ total" right) — Plan 2B
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = MediaFormat.formatSeconds(state.positionSec),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = SmoothColors.TextMain,
                        )
                        Text(
                            text = "/ ${MediaFormat.formatSeconds(state.durationSec)}",
                            fontSize = 13.sp,
                            color = SmoothColors.TextSecondary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val iconSize = if (isTablet) 46.dp else 40.dp
                        val compactBar = !isTablet && !state.isLandscape
                        RoundIconAction(
                            icon = SmoothIcons.Rotate,
                            contentDescription = "Rotate screen",
                            onClick = callbacks::onToggleOrientation,
                            size = iconSize,
                        )
                        RoundIconAction(
                            icon = SmoothIcons.AspectRatio,
                            contentDescription = "Aspect ratio",
                            onClick = callbacks::onCycleAspect,
                            size = iconSize,
                        )
                        // Item 14: CC opens Subtitles page directly!
                        RoundIconAction(
                            icon = SmoothIcons.Subtitles,
                            contentDescription = "Subtitles",
                            onClick = { callbacks.onOpenDrawerPage(DrawerPage.SUBTITLES) },
                            size = iconSize,
                        )
                        // Item 14: Speaker opens Audio page directly!
                        RoundIconAction(
                            icon = SmoothIcons.VolumeUp,
                            contentDescription = "Audio",
                            onClick = { callbacks.onOpenDrawerPage(DrawerPage.AUDIO) },
                            size = iconSize,
                        )
                        Spacer(Modifier.weight(1f))
                        // Episode/file jump & queue buttons next to speed controller, matching player icon pattern
                        val canPrev = state.hasPrevInQueue
                        val canNext = state.hasNextInQueue
                        RoundIconAction(
                            icon = SmoothIcons.PrevTrack,
                            contentDescription = "Previous episode",
                            onClick = { if (canPrev) callbacks.onPrevInQueue() },
                            size = iconSize,
                            tint = if (canPrev) SmoothColors.TextMain else SmoothColors.TextMain.copy(alpha = 0.32f),
                        )
                        RoundIconAction(
                            icon = SmoothIcons.NextTrack,
                            contentDescription = "Next episode",
                            onClick = { if (canNext) callbacks.onNextInQueue() },
                            size = iconSize,
                            tint = if (canNext) SmoothColors.TextMain else SmoothColors.TextMain.copy(alpha = 0.32f),
                        )
                        RoundIconAction(
                            icon = SmoothIcons.Queue,
                            contentDescription = "Episodes and queue",
                            onClick = { callbacks.onOpenDrawerPage(DrawerPage.UP_NEXT) },
                            size = iconSize,
                            tint = if (state.hasQueue) SmoothColors.TextMain else SmoothColors.TextMain.copy(alpha = 0.55f),
                        )
                        Spacer(Modifier.width(if (compactBar) 4.dp else 8.dp))
                        // Permanent speed pill: transparent fill + thin white border
                        Row(
                            modifier = Modifier
                                .height(if (compactBar) 40.dp else 46.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.SpeedPillFill)
                                .border(1.dp, SmoothColors.SpeedPillBorder, CircleShape)
                                .padding(horizontal = if (compactBar) 2.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RoundIconAction(
                                icon = SmoothIcons.Minus,
                                contentDescription = "Slower",
                                onClick = { callbacks.onSetSpeed(state.speed - 0.10) },
                                size = if (compactBar) 32.dp else 38.dp,
                            )
                            // Item 14: Tapping speed value opens Speed page directly!
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { callbacks.onOpenDrawerPage(DrawerPage.SPEED) }
                                    .padding(horizontal = if (compactBar) 6.dp else 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = MediaFormat.formatSpeed(state.speed),
                                    fontSize = if (compactBar) 13.sp else 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SmoothColors.TextMain,
                                )
                            }
                            RoundIconAction(
                                icon = SmoothIcons.Plus,
                                contentDescription = "Faster",
                                onClick = { callbacks.onSetSpeed(state.speed + 0.10) },
                                size = if (compactBar) 32.dp else 38.dp,
                            )
                        }
                    }
                }
            }
        }

        // Double-tap seek feedback ripple pill (F9: +10 / +20 / +30)
        state.doubleTapFeedback?.let { fb ->
            Box(
                modifier = Modifier
                    .align(if (fb.isForward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 48.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.BadgeBg)
                    .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (fb.isForward) "+${fb.totalDeltaSec}s" else "-${fb.totalDeltaSec}s",
                    color = SmoothColors.TextMain,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Scrub preview viewer: appears BOTH when dragging the seek bar and when swiping on the player screen
        state.swipeSeekPreview?.let { preview ->
            val alignPos = if (preview.fromBar) Alignment.BottomCenter else Alignment.Center
            val bottomPad = if (preview.fromBar) 108.dp else 0.dp
            Column(
                modifier = Modifier
                    .align(alignPos)
                    .padding(bottom = bottomPad)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xD90A0C12))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                preview.frame?.takeIf { !it.isRecycled }?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(204.dp)
                            .height(115.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = MediaFormat.formatSeconds(preview.targetSec),
                        fontSize = if (preview.frame != null) 18.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "(${MediaFormat.formatSignedDelta(preview.deltaSec)})",
                        fontSize = if (preview.frame != null) 14.sp else 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SmoothColors.Accent,
                    )
                }
                preview.chapterTitle?.let { ch ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ch,
                        fontSize = 11.sp,
                        color = SmoothColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 204.dp),
                    )
                }
            }
        }

        // P9: Persistent hold-to-boost pill pinned at top center while holding
        if (state.isHoldBoosting) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(top = 24.dp)
                    .frostedGlass(CircleShape, accent = true, borderColor = SmoothColors.AccentBorder)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Bolt, null, tint = SmoothColors.Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${MediaFormat.formatSpeedChip(state.holdSpeed)} Boost",
                    color = SmoothColors.TextMain,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else if (state.hudMessage != null && state.swipeSeekPreview == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .frostedGlass(RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(state.hudMessage, color = SmoothColors.TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // P5: Buffering spinner
        if (state.buffering && state.errorMessage == null) {
            CircularProgressIndicator(
                color = SmoothColors.Accent,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
            )
        }

        // P5: Playback error banner
        state.errorMessage?.let { msg ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .frostedGlass(RoundedCornerShape(SmoothDimens.GlassRadius), elevated = true)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Couldn't play this video", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 13.sp, color = SmoothColors.TextSecondary)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SmoothColors.Accent)
                            .clickable(onClick = callbacks::onBack)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("Go back", color = SmoothColors.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .frostedGlass(CircleShape)
                            .clickable(onClick = callbacks::onDismissError)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("Dismiss", color = SmoothColors.TextMain, fontSize = 14.sp)
                    }
                }
            }
        }

        val promptTitle = state.upNextPromptTitle ?: state.autoPlayNextItem?.cleanTitle
        val promptSub = state.upNextPromptSubtitle
        val promptCountdown = state.upNextPromptCountdownSec ?: state.autoPlayCountdownSec
        val showUpNext = promptTitle != null && !state.showStillWatching
        val upNextBottom = if (state.controlsVisible) 128.dp else 32.dp
        val skipIntroBottom = when {
            showUpNext && state.controlsVisible -> 208.dp
            showUpNext -> 112.dp
            state.controlsVisible -> 128.dp
            else -> 36.dp
        }

        // Skip intro pill (stacked cleanly above Up next & bottom controls)
        if (state.skipIntroEndSec != null && !state.locked && !state.drawerOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = sidePad, bottom = skipIntroBottom)
                    .frostedGlass(CircleShape, elevated = true, borderColor = SmoothColors.Accent)
                    .clickable(onClick = callbacks::onSkipIntro)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "Skip intro",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.Accent,
                )
            }
        }

        // Up next card (phone-safe width, never overlaps bottom controls)
        if (showUpNext && promptTitle != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(start = sidePad, end = sidePad, bottom = upNextBottom)
                    .frostedGlass(RoundedCornerShape(SmoothDimens.GlassRadius), elevated = true, borderColor = SmoothColors.AccentBorder)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f, fill = false).widthIn(min = 120.dp, max = 210.dp)) {
                    Text(
                        text = if (promptCountdown != null) "UP NEXT IN ${promptCountdown}s" else "UP NEXT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = SmoothColors.Accent,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(promptTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!promptSub.isNullOrBlank()) {
                        Text(promptSub, fontSize = 11.sp, color = SmoothColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .frostedGlass(CircleShape)
                        .clickable(onClick = callbacks::onCancelAutoPlay)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Cancel", fontSize = 12.sp, color = SmoothColors.TextSecondary)
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.Accent)
                        .clickable(onClick = callbacks::onPlayNextNow)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("Play now", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SmoothColors.OnAccent)
                }
            }
        }

        // Still watching? prompt after 3 consecutive auto-plays with no touch
        if (state.showStillWatching) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .frostedGlass(RoundedCornerShape(SmoothDimens.GlassRadius), elevated = true)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Still watching?", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
                Spacer(Modifier.height(6.dp))
                Text("3 episodes played in a row without activity.", fontSize = 13.sp, color = SmoothColors.TextSecondary)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SmoothColors.Accent)
                            .clickable(onClick = callbacks::onContinueWatching)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("Continue", color = SmoothColors.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .frostedGlass(CircleShape)
                            .clickable(onClick = callbacks::onStopWatching)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("Exit", color = SmoothColors.TextMain, fontSize = 14.sp)
                    }
                }
            }
        }

        // Lock floating unlock button
        if (state.locked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .displayCutoutPadding()
                    .padding(20.dp)
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.BadgeBg)
                    .border(1.dp, SmoothColors.AccentBorder, CircleShape)
                    .clickable(onClick = callbacks::onToggleLock),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SmoothIcons.LockOpen, "Unlock controls", tint = SmoothColors.Accent, modifier = Modifier.size(22.dp))
            }
        }

        // Concept 2 responsive drawer / bottom sheet
        PlayerDrawerOverlay(
            state = state,
            actions = drawerActions,
        )
    }
}
