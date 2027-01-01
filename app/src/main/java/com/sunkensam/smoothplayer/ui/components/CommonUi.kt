package com.sunkensam.smoothplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors

@Composable
fun SmoothLogoBadge(size: Dp = 40.dp, iconId: String = SmoothColors.appIconId) {
    // Glide vector brand mark supporting all 4 selectable icons: prism, ribbon, chevron, gplay.
    val isLightMaterial = SmoothColors.isMaterial && !SmoothColors.isDarkMode
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 256f
        val r = 56f * s
        when (iconId.lowercase()) {
            "ribbon" -> {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1A1718), Color(0xFF09090B)),
                        center = Offset(128f * s, 128f * s),
                        radius = 168f * s,
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                val leftBack = Path().apply {
                    moveTo(64f * s, 78f * s)
                    cubicTo(64f * s, 52f * s, 88f * s, 42f * s, 112f * s, 56f * s)
                    lineTo(112f * s, 72f * s)
                    cubicTo(92f * s, 64f * s, 82f * s, 72f * s, 82f * s, 88f * s)
                    lineTo(82f * s, 168f * s)
                    cubicTo(82f * s, 184f * s, 92f * s, 192f * s, 112f * s, 184f * s)
                    lineTo(112f * s, 200f * s)
                    cubicTo(88f * s, 214f * s, 64f * s, 204f * s, 64f * s, 178f * s)
                    close()
                }
                drawPath(leftBack, Brush.verticalGradient(listOf(Color(0xB8E89A8B), Color(0x73B86B60), Color(0xC7F29A86))))
                val bottomFold = Path().apply {
                    moveTo(66f * s, 176f * s)
                    cubicTo(66f * s, 204f * s, 94f * s, 214f * s, 122f * s, 198f * s)
                    lineTo(194f * s, 156f * s)
                    cubicTo(214f * s, 144f * s, 214f * s, 114f * s, 194f * s, 102f * s)
                    lineTo(176f * s, 112f * s)
                    cubicTo(192f * s, 122f * s, 192f * s, 138f * s, 174f * s, 148f * s)
                    lineTo(112f * s, 184f * s)
                    cubicTo(92f * s, 196f * s, 78f * s, 188f * s, 78f * s, 172f * s)
                    close()
                }
                drawPath(bottomFold, Brush.linearGradient(listOf(Color(0xFFF59A86), Color(0xB8E58574), Color(0xFFFFE1B8)), Offset(66f * s, 204f * s), Offset(208f * s, 104f * s)))
                val topFold = Path().apply {
                    moveTo(66f * s, 80f * s)
                    cubicTo(66f * s, 52f * s, 94f * s, 42f * s, 122f * s, 58f * s)
                    lineTo(194f * s, 100f * s)
                    cubicTo(214f * s, 112f * s, 214f * s, 142f * s, 194f * s, 154f * s)
                    cubicTo(178f * s, 164f * s, 162f * s, 158f * s, 146f * s, 150f * s)
                    cubicTo(164f * s, 148f * s, 182f * s, 140f * s, 184f * s, 128f * s)
                    cubicTo(186f * s, 118f * s, 172f * s, 108f * s, 152f * s, 96f * s)
                    lineTo(112f * s, 72f * s)
                    cubicTo(92f * s, 60f * s, 78f * s, 68f * s, 78f * s, 84f * s)
                    close()
                }
                drawPath(topFold, Brush.linearGradient(listOf(Color(0xFFFFD2BE), Color(0xFFF39884), Color(0xFFFFC38F)), Offset(66f * s, 48f * s), Offset(208f * s, 154f * s)))
            }
            "chevron" -> {
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(Color(0xFF2C313A), Color(0xFF1D2128), Color(0xFF12151A)), Offset.Zero, Offset(256f * s, 256f * s)),
                    cornerRadius = CornerRadius(r, r),
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0x6638BDF8), Color.Transparent), Offset(118f * s, 128f * s), 92f * s),
                    radius = 92f * s,
                    center = Offset(118f * s, 128f * s),
                )
                val upperBlade = Path().apply {
                    moveTo(76f * s, 80f * s)
                    cubicTo(73f * s, 75f * s, 78f * s, 70f * s, 84f * s, 73f * s)
                    lineTo(148f * s, 119f * s); lineTo(142f * s, 128f * s)
                    lineTo(98f * s, 117f * s)
                    cubicTo(92f * s, 115f * s, 88f * s, 110f * s, 85f * s, 104f * s)
                    close()
                }
                val lowerBlade = Path().apply {
                    moveTo(76f * s, 176f * s)
                    cubicTo(73f * s, 181f * s, 78f * s, 186f * s, 84f * s, 183f * s)
                    lineTo(148f * s, 137f * s); lineTo(142f * s, 128f * s)
                    lineTo(98f * s, 139f * s)
                    cubicTo(92f * s, 141f * s, 88f * s, 146f * s, 85f * s, 152f * s)
                    close()
                }
                val blueBrush = Brush.linearGradient(listOf(Color(0xEB67E8F9), Color(0xC738BDF8), Color(0xE01D4ED8)), Offset(74f * s, 72f * s), Offset(148f * s, 184f * s))
                drawPath(upperBlade, blueBrush)
                drawPath(lowerBlade, blueBrush)
                val wing = Path().apply {
                    moveTo(88f * s, 60f * s)
                    cubicTo(84f * s, 56f * s, 78f * s, 60f * s, 81f * s, 66f * s)
                    lineTo(142f * s, 124f * s)
                    cubicTo(146f * s, 127f * s, 146f * s, 129f * s, 142f * s, 132f * s)
                    lineTo(81f * s, 190f * s)
                    cubicTo(78f * s, 196f * s, 84f * s, 200f * s, 88f * s, 196f * s)
                    lineTo(194f * s, 136f * s)
                    cubicTo(202f * s, 131f * s, 202f * s, 125f * s, 194f * s, 120f * s)
                    close()
                }
                drawPath(wing, Brush.linearGradient(listOf(Color.White, Color(0xFFCBD5E1), Color(0xFFF1F5F9)), Offset(80f * s, 58f * s), Offset(200f * s, 196f * s)))
            }
            "gplay" -> {
                drawRoundRect(color = Color(0xFF0C0908), cornerRadius = CornerRadius(r, r))
                val gBrush = Brush.linearGradient(
                    colors = listOf(Color(0xFFE85842), Color(0xFFF2845C), Color(0xFFFFCCA0)),
                    start = Offset(40f * s, 40f * s),
                    end = Offset(216f * s, 216f * s),
                )
                // Clean bold G ring + integrated play triangle
                drawArc(
                    brush = gBrush,
                    startAngle = 36f,
                    sweepAngle = 282f,
                    useCenter = false,
                    topLeft = Offset(52f * s, 52f * s),
                    size = Size(152f * s, 152f * s),
                    style = Stroke(width = 24f * s, cap = StrokeCap.Round),
                )
                val wedge = Path().apply {
                    moveTo(116f * s, 92f * s)
                    lineTo(186f * s, 128f * s)
                    lineTo(116f * s, 164f * s)
                    close()
                }
                drawPath(wedge, gBrush)
            }
            else -> {
                // Default: Liquid Glass Prism
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = if (isLightMaterial) {
                            listOf(Color(0xFF283142), Color(0xFF131926))
                        } else {
                            listOf(Color(0xFF1F2738), Color(0xFF0D121A))
                        },
                        center = Offset(128f * s, 118f * s),
                        radius = 165f * s,
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                val bevel = Path().apply {
                    moveTo(126f * s, 54f * s)
                    cubicTo(135f * s, 40f * s, 152f * s, 40f * s, 160f * s, 54f * s)
                    lineTo(208f * s, 144f * s)
                    cubicTo(216f * s, 158f * s, 206f * s, 178f * s, 190f * s, 180f * s)
                    lineTo(84f * s, 192f * s)
                    cubicTo(68f * s, 194f * s, 56f * s, 178f * s, 64f * s, 162f * s)
                    close()
                }
                drawPath(bevel, Color(0x8C475569))
                val prism = Path().apply {
                    moveTo(116f * s, 58f * s)
                    cubicTo(124f * s, 44f * s, 142f * s, 44f * s, 150f * s, 58f * s)
                    lineTo(198f * s, 146f * s)
                    cubicTo(206f * s, 160f * s, 196f * s, 178f * s, 180f * s, 180f * s)
                    lineTo(76f * s, 190f * s)
                    cubicTo(60f * s, 192f * s, 50f * s, 176f * s, 58f * s, 162f * s)
                    close()
                }
                drawPath(prism, Brush.linearGradient(listOf(Color(0xB8CBD5E1), Color(0x7A94A3B8), Color(0x9464748B)), Offset(52f * s, 44f * s), Offset(202f * s, 192f * s)))
                drawPath(prism, Brush.radialGradient(listOf(Color(0xE0FDBA74), Color(0x58F472B6), Color.Transparent), Offset(98f * s, 122f * s), 104f * s))
                drawPath(prism, Brush.radialGradient(listOf(Color(0xD1C084FC), Color.Transparent), Offset(142f * s, 134f * s), 108f * s))
                drawPath(prism, Brush.radialGradient(listOf(Color(0xD938BDF8), Color.Transparent), Offset(174f * s, 158f * s), 96f * s))
                val wave = Path().apply {
                    moveTo(22f * s, 126f * s)
                    cubicTo(62f * s, 84f * s, 102f * s, 108f * s, 140f * s, 130f * s)
                    cubicTo(176f * s, 150f * s, 206f * s, 138f * s, 238f * s, 106f * s)
                    lineTo(238f * s, 128f * s)
                    cubicTo(204f * s, 160f * s, 174f * s, 172f * s, 138f * s, 152f * s)
                    cubicTo(100f * s, 130f * s, 62f * s, 106f * s, 22f * s, 148f * s)
                    close()
                }
                drawPath(wave, Brush.horizontalGradient(listOf(Color.Transparent, Color(0x70E2E8F0), Color(0x9EF8FAFC), Color(0x78BAE6FD), Color.Transparent), 22f * s, 238f * s))
                val waveTop = Path().apply {
                    moveTo(22f * s, 126f * s)
                    cubicTo(62f * s, 84f * s, 102f * s, 108f * s, 140f * s, 130f * s)
                    cubicTo(176f * s, 150f * s, 206f * s, 138f * s, 238f * s, 106f * s)
                }
                drawPath(waveTop, Color(0xADFFFFFF), style = Stroke(width = 3.2f * s, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun SmoothToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (SmoothColors.isMaterial) {
        val scheme = SmoothColors.materialScheme
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.outline,
                uncheckedTrackColor = scheme.surfaceContainerHighest,
                uncheckedBorderColor = scheme.outline,
            ),
        )
        return
    }
    val trackColor by animateColorAsState(
        targetValue = if (checked) SmoothColors.Accent else SmoothColors.GlassFillStrong,
        animationSpec = tween(180),
        label = "toggleTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = tween(180),
        label = "toggleThumb",
    )
    Box(
        modifier = modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, if (checked) SmoothColors.Accent else SmoothColors.GlassBorder, CircleShape)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) SmoothColors.OnAccent else SmoothColors.TextMain),
        )
    }
}

/**
 * Custom Concept 1 seek/value slider: thin 4dp track, optional buffered track
 * and chapter markers, large crisp white thumb with accent ring.
 */
@Composable
fun SmoothSeekBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    buffered: Float = 0f,
    chapterMarks: List<Float> = emptyList(),
    trackHeight: Dp = 4.dp,
    thumbRadius: Dp = 8.dp,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val padPx = with(density) { thumbRadius.toPx() }
    val latestOnChange = androidx.compose.runtime.rememberUpdatedState(onValueChange)
    val latestOnFinished = androidx.compose.runtime.rememberUpdatedState(onValueChangeFinished)
    var widthPx by remember { mutableStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }

    fun fracAt(x: Float): Float {
        val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
        return ((x - padPx) / usable).coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(padPx) {
                detectTapGestures { offset ->
                    latestOnChange.value(fracAt(offset.x))
                    latestOnFinished.value()
                }
            }
            .pointerInput(padPx) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        latestOnChange.value(fracAt(offset.x))
                    },
                    onDragEnd = {
                        dragging = false
                        latestOnFinished.value()
                    },
                    onDragCancel = {
                        dragging = false
                        latestOnFinished.value()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        latestOnChange.value(fracAt(change.position.x))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val h = trackHeight.toPx()
            val pad = thumbRadius.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = SmoothColors.TrackBg,
                topLeft = Offset(pad, cy - h / 2f),
                size = Size(usableW, h),
                cornerRadius = corner,
            )
            if (buffered > 0f) {
                drawRoundRect(
                    color = SmoothColors.TrackBuffered,
                    topLeft = Offset(pad, cy - h / 2f),
                    size = Size(usableW * buffered.coerceIn(0f, 1f), h),
                    cornerRadius = corner,
                )
            }
            val clamped = value.coerceIn(0f, 1f)
            drawRoundRect(
                brush = SmoothColors.progressBrush(),
                topLeft = Offset(pad, cy - h / 2f),
                size = Size(usableW * clamped, h),
                cornerRadius = corner,
            )
            chapterMarks.forEach { mark ->
                val mx = pad + usableW * mark.coerceIn(0f, 1f)
                drawRect(
                    color = SmoothColors.TextMain.copy(alpha = 0.85f),
                    topLeft = Offset(mx - 1.dp.toPx(), cy - h * 0.9f),
                    size = Size(2.dp.toPx(), h * 1.8f),
                )
            }
            val tx = pad + usableW * clamped
            val r = thumbRadius.toPx() * if (dragging) 1.18f else 1f
            drawCircle(
                color = SmoothColors.Accent,
                radius = r,
                center = Offset(tx, cy),
            )
            drawCircle(
                color = SmoothColors.TextMain,
                radius = (r - 2.6.dp.toPx()).coerceAtLeast(2f),
                center = Offset(tx, cy),
            )
        }
    }
}

@Composable
fun SmoothChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMaterial = SmoothColors.isMaterial
    if (isMaterial) {
        val shape = RoundedCornerShape(8.dp)
        val txt = if (selected) SmoothColors.OnAccentSoft else SmoothColors.TextSecondary
        Row(
            modifier = modifier
                .height(36.dp)
                .clip(shape)
                .background(if (selected) SmoothColors.AccentSoft else Color.Transparent, shape)
                .then(
                    if (selected) Modifier
                    else Modifier.border(1.dp, SmoothColors.Outline.copy(alpha = 0.7f), shape),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = if (selected) 10.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = SmoothIcons.Check,
                    contentDescription = null,
                    tint = txt,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = txt,
                maxLines = 1,
            )
        }
        return
    }
    val txt = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier
                        .background(SmoothColors.Accent, CircleShape)
                        .border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), CircleShape)
                } else {
                    Modifier
                        .background(SmoothColors.glassBrush(elevated = false), CircleShape)
                        .border(1.dp, SmoothColors.rimBrush(accent = false), CircleShape)
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = txt,
            maxLines = 1,
        )
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(SmoothColors.Divider),
    )
}

@Composable
fun BitmapOrPlaceholder(
    bitmap: Bitmap?,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier.background(SmoothColors.CardElevated),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = contentDescription,
                tint = SmoothColors.Accent.copy(alpha = 0.72f),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
fun ResetActionButton(onClick: () -> Unit) {
    val isMaterial = SmoothColors.isMaterial
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isMaterial) SmoothColors.AccentSoft else Color.Transparent, CircleShape)
            .then(
                if (isMaterial) Modifier
                else Modifier
                    .background(SmoothColors.glassBrush(elevated = false), CircleShape)
                    .border(1.dp, SmoothColors.rimBrush(accent = false), CircleShape),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val ink = if (isMaterial) SmoothColors.OnAccentSoft else SmoothColors.Accent
        Icon(
            imageVector = SmoothIcons.Reset,
            contentDescription = "Reset",
            tint = ink,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "Reset",
            color = ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun RoundIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = SmoothColors.TextMain,
    background: Color = Color.Transparent,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}
