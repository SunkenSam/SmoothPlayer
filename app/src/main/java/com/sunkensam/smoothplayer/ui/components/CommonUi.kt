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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
fun SmoothLogoBadge(size: Dp = 40.dp) {
    // Media Hub icon: crisp speech bubble, play triangle, dot.
    // Uses primary/onPrimary in Material You so it stays visible in Light mode too.
    val bubbleColor = if (SmoothColors.isMaterial) SmoothColors.Accent else Color.White
    val glyphColor = if (SmoothColors.isMaterial) SmoothColors.OnAccent else Color.Black
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 28f
        val bubble = Path().apply {
            moveTo(14f * s, 4f * s)
            cubicTo(8.477f * s, 4f * s, 4f * s, 8.029f * s, 4f * s, 13f * s)
            cubicTo(4f * s, 15.65f * s, 5.28f * s, 18.03f * s, 7.31f * s, 19.67f * s)
            lineTo(6.5f * s, 24f * s); lineTo(11.05f * s, 21.72f * s)
            cubicTo(11.99f * s, 21.9f * s, 12.98f * s, 22f * s, 14f * s, 22f * s)
            cubicTo(19.523f * s, 22f * s, 24f * s, 17.971f * s, 24f * s, 13f * s)
            cubicTo(24f * s, 8.029f * s, 19.523f * s, 4f * s, 14f * s, 4f * s)
            close()
        }
        drawPath(bubble, bubbleColor)
        val play = Path().apply {
            moveTo(12.2f * s, 10.2f * s); lineTo(17.4f * s, 13f * s); lineTo(12.2f * s, 15.8f * s); close()
        }
        drawPath(play, glyphColor)
        drawCircle(glyphColor, radius = 1.4f * s, center = Offset(19.5f * s, 9.5f * s))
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
