package com.sunkensam.smoothplayer.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.RememberScope
import com.sunkensam.smoothplayer.data.SubAssOverrideMode
import com.sunkensam.smoothplayer.ui.components.BitmapOrPlaceholder
import com.sunkensam.smoothplayer.ui.components.ResetActionButton
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.components.SmoothLogoBadge
import com.sunkensam.smoothplayer.ui.components.SmoothSeekBar
import com.sunkensam.smoothplayer.ui.components.SmoothToggle
import com.sunkensam.smoothplayer.ui.components.ThinDivider
import com.sunkensam.smoothplayer.ui.drive.TmdbArtwork
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

interface PlayerDrawerActions {
    fun onClose()
    fun onBack()
    fun onNavigate(page: DrawerPage)
    fun onSetSpeed(speed: Double)
    fun onSetHoldSpeed(speed: Double)
    fun onSelectAudioTrack(id: Int)
    fun onSetAudioDelay(sec: Double)
    fun onSetVolumeBoost(pct: Int)
    fun onSelectSubtitleTrack(id: Int?)
    fun onSetSubDelay(sec: Double)
    fun onLoadSubtitleFile()
    fun onSetSubFontSize(size: Int)
    fun onSetSubPos(pos: Int)
    fun onSetSubColor(hex: String)
    fun onSetSubAssOverride(mode: SubAssOverrideMode)
    fun onResetSubStyle()
    fun onSetRememberScope(scope: RememberScope)
    fun onSelectAspect(mode: AspectMode)
    fun onRotateScreen()
    fun onEnterPip()
    fun onToggleLock(locked: Boolean)
    fun onSetSleepTimer(minutes: Int?, endOfVideo: Boolean)
    fun onPlayQueueItem(item: MediaItem)
    fun onPlayQueueEntry(entry: PlayerQueueEntry) {}
    fun onToggleQueueEntryWatched(entry: PlayerQueueEntry) {}
    fun onJumpToChapter(timeSec: Double)
    fun onCycleAbLoop()
    fun onFrameStep(forward: Boolean)
    fun onTakeScreenshot()
    fun onFooterSeek(fraction: Float)
    fun onFooterSeekFinished()
    suspend fun loadThumb(item: MediaItem): Bitmap?
}

/**
 * Concept 2 responsive player drawer / sheet:
 * - Landscape: right-side drawer (40% width, min 320dp, max 420dp), slides in 250ms, swipe right to close.
 * - Portrait: bottom sheet (rounded top), slides up 250ms, swipe down to close.
 * - Fixed header + scrollable middle body + fixed seekable NOW PLAYING footer.
 * - Sub-pages animate inside the panel with back arrow (zero system dialogs!).
 * - Consumes background clicks so tapping empty drawer space never closes it (B8 / Item 7).
 */
@Composable
fun PlayerDrawerOverlay(
    state: PlayerUiState,
    actions: PlayerDrawerActions,
) {
    val openProgress by animateFloatAsState(
        targetValue = if (state.drawerOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "drawerOpen",
    )
    if (!state.drawerOpen && openProgress <= 0.01f) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val screenH = maxHeight
        val isPortraitSheet = !state.isLandscape || screenW < 600.dp

        val drawerWidth = (screenW * 0.40f).coerceIn(320.dp, 420.dp)
        val drawerWidthPx = with(density) { drawerWidth.toPx() }
        val sheetMaxHeight = (screenH * 0.72f).coerceAtLeast(360.dp)
        val sheetHeightPx = with(density) { sheetMaxHeight.toPx() }

        val dragOffsetX = remember { Animatable(0f) }
        val dragOffsetY = remember { Animatable(0f) }

        LaunchedEffect(state.drawerOpen) {
            if (state.drawerOpen) {
                dragOffsetX.snapTo(0f)
                dragOffsetY.snapTo(0f)
            }
        }

        val dismissFrac = if (isPortraitSheet) {
            (dragOffsetY.value / sheetHeightPx).coerceIn(0f, 1f)
        } else {
            (dragOffsetX.value / drawerWidthPx).coerceIn(0f, 1f)
        }
        val scrimAlpha = (openProgress * (1f - dismissFrac * 0.7f)).coerceIn(0f, 1f)

        // Dimmed backdrop scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha }
                .background(SmoothColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { actions.onClose() },
                ),
        )

        val panelShape = if (isPortraitSheet) {
            RoundedCornerShape(topStart = SmoothDimens.DrawerRadius, topEnd = SmoothDimens.DrawerRadius)
        } else {
            RoundedCornerShape(topStart = SmoothDimens.DrawerRadius, bottomStart = SmoothDimens.DrawerRadius)
        }

        val panelModifier = if (isPortraitSheet) {
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetMaxHeight)
                .offset {
                    val slideY = ((1f - openProgress) * sheetHeightPx).roundToInt()
                    IntOffset(0, slideY + dragOffsetY.value.roundToInt().coerceAtLeast(0))
                }
                .pointerInput(sheetHeightPx) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dragAmount ->
                            val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                            if (dragAmount > 0f || dragOffsetY.value > 0f) {
                                change.consume()
                                scope.launch { dragOffsetY.snapTo(next) }
                            }
                        },
                        onDragEnd = {
                            if (dragOffsetY.value > sheetHeightPx * 0.22f) {
                                actions.onClose()
                            } else {
                                scope.launch { dragOffsetY.animateTo(0f, tween(180)) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffsetY.animateTo(0f, tween(180)) }
                        },
                    )
                }
        } else {
            Modifier
                .align(Alignment.CenterEnd)
                .width(drawerWidth)
                .fillMaxHeight()
                .offset {
                    val slideX = ((1f - openProgress) * drawerWidthPx).roundToInt()
                    IntOffset(slideX + dragOffsetX.value.roundToInt().coerceAtLeast(0), 0)
                }
                .pointerInput(drawerWidthPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            val next = (dragOffsetX.value + dragAmount).coerceAtLeast(0f)
                            if (dragAmount > 0f || dragOffsetX.value > 0f) {
                                change.consume()
                                scope.launch { dragOffsetX.snapTo(next) }
                            }
                        },
                        onDragEnd = {
                            if (dragOffsetX.value > drawerWidthPx * 0.25f) {
                                actions.onClose()
                            } else {
                                scope.launch { dragOffsetX.animateTo(0f, tween(180)) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffsetX.animateTo(0f, tween(180)) }
                        },
                    )
                }
        }

        val isQueuePage = state.drawerPage == DrawerPage.UP_NEXT
        Column(
            modifier = panelModifier
                .clip(panelShape)
                .then(
                    if (isQueuePage && !isPortraitSheet) {
                        Modifier.background(
                            Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.72f),
                                0.35f to SmoothColors.SheetBgSolid.copy(alpha = 0.90f),
                                1f to SmoothColors.SheetBgSolid.copy(alpha = 0.96f),
                            ),
                            panelShape,
                        )
                    } else {
                        Modifier
                            .background(SmoothColors.sheetBrush(), panelShape)
                            .border(1.dp, SmoothColors.rimBrush(accent = false), panelShape)
                    },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .then(
                    if (isPortraitSheet) Modifier.navigationBarsPadding()
                    else Modifier.statusBarsPadding().navigationBarsPadding().displayCutoutPadding(),
                ),
        ) {
            if (isPortraitSheet) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.24f)),
                    )
                }
            }

            // Fixed header (Episodes / Queue gets dedicated large title + subtitle header)
            DrawerHeader(
                state = state,
                onBack = actions::onBack,
                onClose = actions::onClose,
            )
            if (!isQueuePage) ThinDivider()

            // Page body — UP_NEXT uses LazyColumn directly to avoid nested scroll crashes
            AnimatedContent(
                targetState = state.drawerPage,
                transitionSpec = {
                    if (targetState != DrawerPage.MAIN) {
                        (slideInHorizontally(tween(200)) { it / 4 } + fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(tween(200)) { -it / 4 } + fadeIn(tween(180))) togetherWith
                            (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(140)))
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "drawerPage",
            ) { page ->
                if (page == DrawerPage.UP_NEXT) {
                    DrawerUpNextPage(state, actions)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        when (page) {
                            DrawerPage.MAIN -> DrawerMainMenu(state, actions)
                            DrawerPage.SPEED -> DrawerSpeedPage(state, actions)
                            DrawerPage.AUDIO -> DrawerAudioPage(state, actions)
                            DrawerPage.SUBTITLES -> DrawerSubtitlesPage(state, actions)
                            DrawerPage.SUBTITLE_STYLE -> DrawerSubtitleStylePage(state, actions)
                            DrawerPage.ASPECT -> DrawerAspectPage(state, actions)
                            DrawerPage.SLEEP_TIMER -> DrawerSleepTimerPage(state, actions)
                            DrawerPage.UP_NEXT -> Unit
                            DrawerPage.FILE_INFO -> DrawerFileInfoPage(state)
                            DrawerPage.CHAPTERS -> DrawerChaptersPage(state, actions)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            // Fixed seekable NOW PLAYING footer (Plan 2C) — hidden on full-height Episodes view
            if (!isQueuePage) {
                ThinDivider()
                DrawerNowPlayingFooter(
                    positionSec = state.positionSec,
                    durationSec = state.durationSec,
                    bufferedSec = state.cacheSec,
                    onSeek = actions::onFooterSeek,
                    onSeekFinished = actions::onFooterSeekFinished,
                )
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    state: PlayerUiState,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.drawerPage == DrawerPage.MAIN) {
                SmoothLogoBadge(size = 30.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Smooth Player",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.TextMain,
                    modifier = Modifier.weight(1f),
                )
            } else if (state.drawerPage == DrawerPage.UP_NEXT) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.queueHeaderTitle.ifBlank { "Episodes" },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.queueHeaderSubtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = state.queueHeaderSubtitle,
                            fontSize = 13.sp,
                            color = SmoothColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SmoothIcons.ArrowBack, contentDescription = "Back", tint = SmoothColors.TextMain, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SmoothIcons.Close, contentDescription = "Close", tint = SmoothColors.TextMain, modifier = Modifier.size(17.dp))
                }
            } else {
                RoundIconAction(
                    icon = SmoothIcons.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 36.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = state.drawerPage.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.TextMain,
                    modifier = Modifier.weight(1f),
                )
                RoundIconAction(
                    icon = SmoothIcons.Close,
                    contentDescription = "Close drawer",
                    onClick = onClose,
                    size = 36.dp,
                    tint = SmoothColors.TextSecondary,
                )
            }
        }

        if (state.drawerPage == DrawerPage.MAIN) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SmoothColors.DrawerSurface.copy(alpha = 0.7f))
                    .border(0.75.dp, SmoothColors.GlassBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp)),
                ) {
                    BitmapOrPlaceholder(
                        bitmap = state.drawerThumb,
                        fallbackIcon = if (state.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (state.paused) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(SmoothIcons.Pause, "Paused", tint = SmoothColors.OnAccent, modifier = Modifier.size(11.dp))
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.cleanTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SmoothColors.TextMain,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.drawerMetaLine.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = state.drawerMetaLine,
                            fontSize = 12.sp,
                            color = SmoothColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerMainMenu(state: PlayerUiState, actions: PlayerDrawerActions) {
    // Item 12: Grouped under Playback, Audio and subtitles, Screen
    DrawerSectionHeading("PLAYBACK")
    DrawerMenuRow(
        icon = SmoothIcons.Speed,
        label = "Playback speed",
        value = MediaFormat.formatSpeed(state.speed),
        accentValue = true,
        onClick = { actions.onNavigate(DrawerPage.SPEED) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Bolt,
        label = "Hold-to-boost speed",
        value = MediaFormat.formatSpeedChip(state.holdSpeed),
        accentValue = true,
        onClick = { actions.onNavigate(DrawerPage.SPEED) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Timer,
        label = "Sleep timer",
        value = state.sleepTimerLabel,
        accentValue = state.sleepTimerRemainingSec != null || state.sleepAtEndOfVideo,
        onClick = { actions.onNavigate(DrawerPage.SLEEP_TIMER) },
    )
    if (state.queueEntries.isNotEmpty() || state.upNextItems.isNotEmpty()) {
        val count = if (state.queueEntries.isNotEmpty()) state.queueEntries.size else state.upNextItems.size
        val label = if (state.queueEntries.isNotEmpty()) state.queueHeaderTitle else "Up next"
        val unit = if (label.equals("Episodes", ignoreCase = true)) "episodes" else "items"
        ThinDivider()
        DrawerMenuRow(
            icon = SmoothIcons.Queue,
            label = label,
            value = "$count $unit",
            onClick = { actions.onNavigate(DrawerPage.UP_NEXT) },
        )
    }
    if (state.chapters.isNotEmpty()) {
        ThinDivider()
        DrawerMenuRow(
            icon = SmoothIcons.Chapters,
            label = "Chapters",
            value = "${state.chapters.size}",
            onClick = { actions.onNavigate(DrawerPage.CHAPTERS) },
        )
    }
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Repeat,
        label = "A-B repeat",
        value = state.abLoopLabel,
        accentValue = state.abLoopASec != null,
        showChevron = false,
        onClick = actions::onCycleAbLoop,
    )

    DrawerSectionHeading("AUDIO AND SUBTITLES")
    DrawerMenuRow(
        icon = SmoothIcons.VolumeUp,
        label = "Audio track",
        value = state.activeAudioLabel,
        onClick = { actions.onNavigate(DrawerPage.AUDIO) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Delay,
        label = "Audio delay",
        value = if (abs(state.audioDelaySec) > 0.005) String.format("%+.2fs", state.audioDelaySec) else "0.00s",
        accentValue = abs(state.audioDelaySec) > 0.005,
        onClick = { actions.onNavigate(DrawerPage.AUDIO) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Subtitles,
        label = "Subtitles",
        value = state.activeSubtitleLabel,
        onClick = { actions.onNavigate(DrawerPage.SUBTITLES) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.TextStyle,
        label = "Subtitle size & style",
        value = "${state.subFontSize}",
        onClick = { actions.onNavigate(DrawerPage.SUBTITLE_STYLE) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Delay,
        label = "Subtitle delay",
        value = if (abs(state.subDelaySec) > 0.005) String.format("%+.2fs", state.subDelaySec) else "0.00s",
        accentValue = abs(state.subDelaySec) > 0.005,
        onClick = { actions.onNavigate(DrawerPage.SUBTITLES) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.FileOpen,
        label = "Load subtitle file",
        value = "",
        showChevron = false,
        onClick = actions::onLoadSubtitleFile,
    )

    DrawerSectionHeading("SCREEN")
    DrawerMenuRow(
        icon = SmoothIcons.AspectRatio,
        label = "Aspect ratio",
        value = state.aspectMode.label,
        accentValue = state.aspectMode != AspectMode.FIT,
        onClick = { actions.onNavigate(DrawerPage.ASPECT) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Rotate,
        label = "Rotate screen",
        value = if (state.isLandscape) "Landscape" else "Portrait",
        showChevron = false,
        onClick = actions::onRotateScreen,
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Pip,
        label = "Picture-in-picture",
        value = "",
        showChevron = false,
        onClick = actions::onEnterPip,
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.StepForward,
        label = "Frame step forward",
        value = "",
        showChevron = false,
        onClick = { actions.onFrameStep(true) },
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Camera,
        label = "Take screenshot",
        value = "",
        showChevron = false,
        onClick = actions::onTakeScreenshot,
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.Info,
        label = "File info",
        value = state.fileInfo.resolutionBadge.orEmpty(),
        onClick = { actions.onNavigate(DrawerPage.FILE_INFO) },
    )
    ThinDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SmoothIcons.Lock, null, tint = SmoothColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text("Lock controls", fontSize = 14.sp, color = SmoothColors.TextMain, modifier = Modifier.weight(1f))
        SmoothToggle(checked = state.locked, onCheckedChange = actions::onToggleLock)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrawerSpeedPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text("Current speed", fontSize = 12.sp, color = SmoothColors.TextSecondary)
            Text(
                MediaFormat.formatSpeed(state.speed),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.Accent,
            )
        }
        ResetActionButton(onClick = { actions.onSetSpeed(1.0) })
    }
    Spacer(Modifier.height(14.dp))
    // Item 11: Chips (0.75, 1, 1.25, 1.5, 2) + fine slider
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.75, 1.0, 1.25, 1.5, 2.0).forEach { spd ->
            SmoothChip(
                label = MediaFormat.formatSpeedChip(spd),
                selected = abs(state.speed - spd) < 0.015,
                onClick = { actions.onSetSpeed(spd) },
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Fine adjustment", fontSize = 13.sp, color = SmoothColors.TextSecondary)
        Text("0.25x – 4.00x", fontSize = 12.sp, color = SmoothColors.TextTertiary)
    }
    Spacer(Modifier.height(4.dp))
    val sliderFrac = ((state.speed - 0.25) / 3.75).toFloat().coerceIn(0f, 1f)
    SmoothSeekBar(
        value = sliderFrac,
        onValueChange = { f ->
            val raw = 0.25 + f * 3.75
            actions.onSetSpeed((raw * 20.0).roundToInt() / 20.0)
        },
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SmoothChip("− 0.10x", false, { actions.onSetSpeed(state.speed - 0.10) }, Modifier.weight(1f))
        SmoothChip("+ 0.10x", false, { actions.onSetSpeed(state.speed + 0.10) }, Modifier.weight(1f))
    }

    Spacer(Modifier.height(18.dp))
    ThinDivider()
    DrawerSectionHeading("HOLD-TO-BOOST SPEED")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0).forEach { spd ->
            SmoothChip(
                label = MediaFormat.formatSpeedChip(spd),
                selected = abs(state.holdSpeed - spd) < 0.015,
                onClick = { actions.onSetHoldSpeed(spd) },
            )
        }
    }

    Spacer(Modifier.height(18.dp))
    ThinDivider()
    RememberScopeSection(state.rememberScope, actions::onSetRememberScope)
}

@Composable
private fun DrawerAudioPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    DrawerSectionHeading("AUDIO TRACKS")
    if (state.audioTracks.isEmpty()) {
        Text("No audio tracks detected.", fontSize = 13.sp, color = SmoothColors.TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
    } else {
        state.audioTracks.forEach { track ->
            DrawerChoiceRow(
                title = track.displayName,
                subtitle = track.detailLabel,
                selected = track.selected,
                onClick = { actions.onSelectAudioTrack(track.id) },
            )
            ThinDivider()
        }
    }

    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text("AUDIO DELAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = SmoothColors.Accent)
            Text(String.format("%+.2f s", state.audioDelaySec), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
        }
        ResetActionButton(onClick = { actions.onSetAudioDelay(0.0) })
    }
    Spacer(Modifier.height(6.dp))
    SmoothSeekBar(
        value = ((state.audioDelaySec + 5.0) / 10.0).toFloat().coerceIn(0f, 1f),
        onValueChange = { f -> actions.onSetAudioDelay(((f * 10.0 - 5.0) * 20.0).roundToInt() / 20.0) },
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmoothChip("− 0.1s", false, { actions.onSetAudioDelay(state.audioDelaySec - 0.1) }, Modifier.weight(1f))
        SmoothChip("+ 0.1s", false, { actions.onSetAudioDelay(state.audioDelaySec + 0.1) }, Modifier.weight(1f))
    }

    Spacer(Modifier.height(18.dp))
    ThinDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("VOLUME BOOST", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = SmoothColors.Accent)
        Text("${state.volumeBoostPct}%", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
    }
    SmoothSeekBar(
        value = (state.volumeBoostPct / 200f).coerceIn(0f, 1f),
        onValueChange = { f -> actions.onSetVolumeBoost((f * 200f).roundToInt()) },
    )

    Spacer(Modifier.height(14.dp))
    ThinDivider()
    RememberScopeSection(state.rememberScope, actions::onSetRememberScope)
}

@Composable
private fun DrawerSubtitlesPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    DrawerSectionHeading("SUBTITLE TRACKS")
    val offSelected = state.subtitleTracks.none { it.selected }
    DrawerChoiceRow(
        title = "Off",
        subtitle = "Hide subtitles",
        selected = offSelected,
        onClick = { actions.onSelectSubtitleTrack(null) },
    )
    ThinDivider()
    state.subtitleTracks.forEach { track ->
        DrawerChoiceRow(
            title = track.displayName,
            subtitle = track.detailLabel,
            selected = track.selected,
            onClick = { actions.onSelectSubtitleTrack(track.id) },
        )
        ThinDivider()
    }

    Spacer(Modifier.height(10.dp))
    DrawerMenuRow(
        icon = SmoothIcons.FileOpen,
        label = "Load subtitle file",
        value = "SRT / ASS",
        accentValue = true,
        showChevron = false,
        onClick = actions::onLoadSubtitleFile,
    )
    ThinDivider()
    DrawerMenuRow(
        icon = SmoothIcons.TextStyle,
        label = "Subtitle size & style",
        value = "Size ${state.subFontSize}",
        onClick = { actions.onNavigate(DrawerPage.SUBTITLE_STYLE) },
    )

    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text("SUBTITLE DELAY", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = SmoothColors.Accent)
            Text(String.format("%+.2f s", state.subDelaySec), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
        }
        ResetActionButton(onClick = { actions.onSetSubDelay(0.0) })
    }
    Spacer(Modifier.height(6.dp))
    SmoothSeekBar(
        value = ((state.subDelaySec + 5.0) / 10.0).toFloat().coerceIn(0f, 1f),
        onValueChange = { f -> actions.onSetSubDelay(((f * 10.0 - 5.0) * 20.0).roundToInt() / 20.0) },
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmoothChip("− 0.1s", false, { actions.onSetSubDelay(state.subDelaySec - 0.1) }, Modifier.weight(1f))
        SmoothChip("+ 0.1s", false, { actions.onSetSubDelay(state.subDelaySec + 0.1) }, Modifier.weight(1f))
    }

    Spacer(Modifier.height(14.dp))
    ThinDivider()
    RememberScopeSection(state.rememberScope, actions::onSetRememberScope)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrawerSubtitleStylePage(state: PlayerUiState, actions: PlayerDrawerActions) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("APPEARANCE", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = SmoothColors.Accent)
        ResetActionButton(onClick = actions::onResetSubStyle)
    }

    Spacer(Modifier.height(14.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Font size", fontSize = 14.sp, color = SmoothColors.TextMain)
        Text("${state.subFontSize}", fontSize = 13.sp, color = SmoothColors.Accent, fontWeight = FontWeight.Bold)
    }
    SmoothSeekBar(
        value = ((state.subFontSize - 24f) / 86f).coerceIn(0f, 1f),
        onValueChange = { f -> actions.onSetSubFontSize((24f + f * 86f).roundToInt()) },
    )

    Spacer(Modifier.height(12.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Vertical position", fontSize = 14.sp, color = SmoothColors.TextMain)
        Text("${state.subPos}%", fontSize = 13.sp, color = SmoothColors.Accent, fontWeight = FontWeight.Bold)
    }
    SmoothSeekBar(
        value = ((state.subPos - 50f) / 50f).coerceIn(0f, 1f),
        onValueChange = { f -> actions.onSetSubPos((50f + f * 50f).roundToInt()) },
    )

    Spacer(Modifier.height(14.dp))
    Text("Text colour", fontSize = 14.sp, color = SmoothColors.TextMain, modifier = Modifier.padding(bottom = 8.dp))
    val colors = listOf(
        "#FFFFFFFF" to SmoothColors.TextMain,
        "#FFFFE156" to SmoothColors.SubtitleYellow,
        "#FF5CE1E6" to SmoothColors.SubtitleCyan,
        "#FF7AE582" to SmoothColors.SubtitleGreen,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        colors.forEach { (hex, col) ->
            val selected = state.subColor.equals(hex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(col)
                    .border(
                        if (selected) 2.5.dp else 1.dp,
                        if (selected) SmoothColors.Accent else SmoothColors.GlassBorder,
                        CircleShape,
                    )
                    .clickable { actions.onSetSubColor(hex) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = SmoothIcons.Check,
                        contentDescription = "Selected",
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(18.dp))
    Text("Styled ASS subtitles", fontSize = 14.sp, color = SmoothColors.TextMain, modifier = Modifier.padding(bottom = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubAssOverrideMode.entries.forEach { mode ->
            SmoothChip(mode.label, state.subAssOverride == mode, { actions.onSetSubAssOverride(mode) })
        }
    }
}

@Composable
private fun DrawerAspectPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    AspectMode.entries.forEach { mode ->
        DrawerChoiceRow(
            title = mode.label,
            subtitle = when (mode) {
                AspectMode.FIT -> "Show whole frame with no crop"
                AspectMode.FILL -> "Fill screen by cropping edges"
                AspectMode.STRETCH -> "Stretch to match display"
                AspectMode.RATIO_16_9 -> "Lock to 16:9 widescreen"
                AspectMode.RATIO_4_3 -> "Lock to 4:3 classic"
            },
            selected = state.aspectMode == mode,
            onClick = { actions.onSelectAspect(mode) }, // Item 8: keeps drawer open!
        )
        ThinDivider()
    }
}

@Composable
private fun DrawerSleepTimerPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    val activeMin = state.sleepTimerRemainingSec?.let { (it + 59) / 60 }
    DrawerChoiceRow(
        title = "Off",
        subtitle = "Keep playing normally",
        selected = state.sleepTimerRemainingSec == null && !state.sleepAtEndOfVideo,
        onClick = { actions.onSetSleepTimer(null, false) },
    )
    ThinDivider()
    listOf(15, 30, 45, 60, 90).forEach { min ->
        DrawerChoiceRow(
            title = "$min minutes",
            subtitle = "Pause playback automatically",
            selected = activeMin != null && !state.sleepAtEndOfVideo && abs(activeMin - min) <= 1,
            onClick = { actions.onSetSleepTimer(min, false) },
        )
        ThinDivider()
    }
    DrawerChoiceRow(
        title = "End of video",
        subtitle = "Stop when this file finishes",
        selected = state.sleepAtEndOfVideo,
        onClick = { actions.onSetSleepTimer(null, true) },
    )
}

@Composable
private fun DrawerUpNextPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    val entries = remember(state.queueEntries, state.upNextItems, state.uriString) {
        if (state.queueEntries.isNotEmpty()) {
            state.queueEntries
        } else {
            state.upNextItems.mapIndexed { idx, item ->
                PlayerQueueEntry(
                    id = item.uriString,
                    isDrive = false,
                    mediaItem = item,
                    title = item.cleanTitle,
                    metaLine = listOfNotNull(
                        if (state.upNextItems.size > 1) "#${idx + 1}" else null,
                        MediaFormat.formatDuration(item.durationMs).takeIf { item.durationMs > 0L },
                    ).joinToString(" · "),
                    durationMs = item.durationMs,
                    isCurrent = item.uriString == state.uriString,
                )
            }
        }
    }

    if (entries.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    SmoothIcons.Clapperboard,
                    contentDescription = null,
                    tint = SmoothColors.TextTertiary,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "No other episodes or files in this queue.",
                    fontSize = 13.sp,
                    color = SmoothColors.TextSecondary,
                )
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val currentIdx = entries.indexOfFirst { it.isCurrent }
    LaunchedEffect(entries.size, currentIdx) {
        if (currentIdx > 0) {
            listState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(
            items = entries,
            key = { _, e -> e.id },
        ) { _, entry ->
            val cardShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(
                        if (entry.isCurrent) SmoothColors.Accent.copy(alpha = 0.14f)
                        else Color.White.copy(alpha = 0.04f),
                        cardShape,
                    )
                    .border(
                        width = if (entry.isCurrent) 1.5.dp else 0.75.dp,
                        color = if (entry.isCurrent) SmoothColors.Accent.copy(alpha = 0.85f)
                        else Color.White.copy(alpha = 0.07f),
                        shape = cardShape,
                    )
                    .clickable { actions.onPlayQueueEntry(entry) }
                    .padding(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // 16:9 Thumbnail with equalizer bars when active or clapperboard fallback
                Box(
                    modifier = Modifier
                        .width(108.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF23262C)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (entry.isDrive && (!entry.stillUrl.isNullOrBlank() || !entry.localThumbPath.isNullOrBlank())) {
                        TmdbArtwork(
                            url = entry.stillUrl,
                            localPath = entry.localThumbPath,
                            title = entry.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (!entry.isDrive && entry.mediaItem != null) {
                        val thumbState = androidx.compose.runtime.produceState<Bitmap?>(null, entry.id) {
                            value = actions.loadThumb(entry.mediaItem)
                        }
                        if (thumbState.value != null) {
                            BitmapOrPlaceholder(
                                bitmap = thumbState.value,
                                fallbackIcon = SmoothIcons.Clapperboard,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                SmoothIcons.Clapperboard,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    } else {
                        Icon(
                            SmoothIcons.Clapperboard,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    if (entry.isCurrent) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            NowPlayingBars()
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = entry.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SmoothColors.TextMain,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { actions.onToggleQueueEntryWatched(entry) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = SmoothIcons.CheckCircle,
                                contentDescription = if (entry.watched) "Mark unwatched" else "Mark watched",
                                tint = if (entry.watched) SmoothColors.Accent else Color.White.copy(alpha = 0.30f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = if (entry.isCurrent) "Now playing" else entry.metaLine.ifBlank { "Ready to play" },
                        fontSize = 12.sp,
                        fontWeight = if (entry.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (entry.isCurrent) SmoothColors.Accent else SmoothColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.overview.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = entry.overview,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = SmoothColors.TextSecondary.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (!entry.isDrive) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (entry.watched) "Watched" else "In queue",
                            fontSize = 11.sp,
                            color = SmoothColors.TextTertiary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingBars() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(18.dp),
    ) {
        listOf(10.dp, 16.dp, 12.dp).forEach { barH ->
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(barH)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun DrawerFileInfoPage(state: PlayerUiState) {
    val info = state.fileInfo
    InfoRow("Title", state.cleanTitle)
    InfoRow("Filename", state.rawFileName.ifBlank { "—" })
    InfoRow("Resolution", info.resolutionText)
    InfoRow("Frame rate", if (info.fps > 0.1) String.format("%.2f fps", info.fps) else "—")
    InfoRow("Dynamic range", if (info.isHdr) "HDR" else "SDR")
    InfoRow("Video codec", info.videoCodec.ifBlank { "—" })
    InfoRow("Decoder", info.decoderLabel)
    InfoRow("Audio codec", info.audioCodec.uppercase().ifBlank { "—" })
    InfoRow(
        "Audio format",
        listOfNotNull(
            info.audioChannels.takeIf { it > 0 }?.let { "$it ch" },
            info.audioSampleRate.takeIf { it > 0 }?.let { "${it / 1000.0} kHz" },
        ).joinToString(" • ").ifBlank { "—" },
    )
    InfoRow("Container", info.fileFormat.ifBlank { "—" })
    InfoRow("File size", MediaFormat.formatSize(info.fileSizeBytes).ifBlank { "—" })
    InfoRow("Video bitrate", if (info.videoBitrate > 0) "${info.videoBitrate / 1000} kbps" else "—")
    InfoRow("Cache buffer", String.format("%.1f s", info.cacheDurationSec))
    InfoRow("Dropped frames", info.droppedFrames.toString())
}

@Composable
private fun DrawerChaptersPage(state: PlayerUiState, actions: PlayerDrawerActions) {
    state.chapters.forEach { ch ->
        DrawerChoiceRow(
            title = ch.title,
            subtitle = MediaFormat.formatSeconds(ch.timeSec),
            selected = false,
            onClick = { actions.onJumpToChapter(ch.timeSec) },
        )
        ThinDivider()
    }
}

@Composable
private fun DrawerNowPlayingFooter(
    positionSec: Double,
    durationSec: Double,
    bufferedSec: Double,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = "NOW PLAYING",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.0.sp,
            color = SmoothColors.Accent,
        )
        SmoothSeekBar(
            value = if (durationSec > 0) (positionSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f,
            buffered = if (durationSec > 0) (bufferedSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f,
            onValueChange = onSeek,
            onValueChangeFinished = onSeekFinished,
            trackHeight = 3.5.dp,
            thumbRadius = 6.5.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(MediaFormat.formatSeconds(positionSec), fontSize = 11.sp, color = SmoothColors.TextSecondary)
            Text(MediaFormat.formatSeconds(durationSec), fontSize = 11.sp, color = SmoothColors.TextSecondary)
        }
    }
}

@Composable
private fun DrawerSectionHeading(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        color = SmoothColors.Accent,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp),
    )
}

@Composable
private fun DrawerMenuRow(
    icon: ImageVector,
    label: String,
    value: String,
    accentValue: Boolean = false,
    showChevron: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = SmoothColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            color = SmoothColors.TextMain,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (value.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = if (accentValue) FontWeight.SemiBold else FontWeight.Normal,
                color = if (accentValue) SmoothColors.Accent else SmoothColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = SmoothIcons.ChevronRight,
                contentDescription = null,
                tint = SmoothColors.TextTertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun DrawerChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SmoothColors.DrawerRowActive else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) SmoothColors.Accent else SmoothColors.TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 12.sp, color = SmoothColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            Icon(SmoothIcons.Check, "Selected", tint = SmoothColors.Accent, modifier = Modifier.size(19.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RememberScopeSection(
    current: RememberScope,
    onSelect: (RememberScope) -> Unit,
) {
    DrawerSectionHeading("REMEMBER CHOICE FOR")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RememberScope.entries.forEach { scope ->
            SmoothChip(scope.label, current == scope, { onSelect(scope) })
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.sp, color = SmoothColors.TextSecondary)
        Spacer(Modifier.width(14.dp))
        Text(value, fontSize = 13.sp, color = SmoothColors.TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    ThinDivider()
}
