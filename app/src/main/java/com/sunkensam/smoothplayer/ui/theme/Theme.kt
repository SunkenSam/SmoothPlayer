package com.sunkensam.smoothplayer.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 8 dark color presets ported from FTPTest's Theme.swift (Plan 3, Phase 12).
 */
enum class ThemePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val accent: Color,
    val accentDeep: Color,
    val haze: Color,
) {
    VYSE("vyse", "Vyse", "Amber light, violet haze", Color(0xFFFFA53A), Color(0xFFFF6A00), Color(0xFF7A5CFF)),
    CRIMSON("crimson", "Crimson", "Cinema red", Color(0xFFE5383B), Color(0xFFB91C1C), Color(0xFFE5383B)),
    ABYSS("abyss", "Abyss", "Deep navy", Color(0xFF3B82F6), Color(0xFF1D4ED8), Color(0xFF3B82F6)),
    AMBER("amber", "Amber", "Warm gold", Color(0xFFF59E0B), Color(0xFFD97706), Color(0xFFF59E0B)),
    BLOOM("bloom", "Bloom", "Dark rose", Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFEC4899)),
    CANOPY("canopy", "Canopy", "Emerald mist", Color(0xFF10B981), Color(0xFF047857), Color(0xFF10B981)),
    GLACIER("glacier", "Glacier", "Cyan frost", Color(0xFF06B6D4), Color(0xFF0E7490), Color(0xFF06B6D4)),
    VIOLET("violet", "Violet", "Purple dusk", Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFF8B5CF6));

    companion object {
        fun fromId(id: String?): ThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: VYSE
    }
}

/**
 * Single source of truth for Smooth Player visual tokens (Plan 3, Phase 12).
 * Backed by Compose state so changing [preset] updates every screen instantly.
 */
object SmoothColors {
    var preset: ThemePreset by mutableStateOf(ThemePreset.VYSE)

    val Accent: Color get() = preset.accent
    val AccentDeep: Color get() = preset.accentDeep
    val Haze: Color get() = preset.haze
    val AccentSoft: Color get() = preset.accent.copy(alpha = 0.18f)
    val AccentBorder: Color get() = preset.accent.copy(alpha = 0.42f)
    val OnAccent: Color = Color(0xFF07080F)

    // Base dark tokens from FTPTest Theme.swift
    val HomeBg = Color(0xFF07080F)
    val Card = Color(0xFF0E1020)
    val CardElevated = Color(0xFF171A2E)
    val Outline = Color(0xFF252A42)
    val DrawerBg = Color(0xFF0E1020)
    val DrawerRowActive = Color(0xFF171A2E)
    val DrawerSurface = Color(0xFF171A2E)
    val SheetBg = Color(0xFF171A2E)
    val Scrim = Color(0xB8000000)
    val OverlayDim = Color(0x52000000)
    val GradientDark = Color(0xEB07080F)
    val GradientMid = Color(0x7A07080F)
    val PlayerBarDark = Color(0xCC05060B)

    val TextMain = Color(0xFFF5F6FA)
    val TextSecondary = Color(0xFF9CA3BD)
    val TextTertiary = Color(0xFF6B728E)

    val GlassFill = Color(0x17FFFFFF)
    val GlassFillStrong = Color(0x24FFFFFF)
    val GlassBorder = Color(0xFF252A42)
    val Divider = Color(0xFF252A42)
    val TrackBg = Color(0x47FFFFFF)
    val TrackBuffered = Color(0x80FFFFFF)
    val SpeedPillBorder = Color(0x99FFFFFF)
    val SpeedPillFill = Color(0x33000000)
    val Danger = Color(0xFFEF4444)
    val NavPillBg = Color(0xEB0E1020)
    val BadgeBg = Color(0xD407080F)
    val SubtitleYellow = Color(0xFFFFE156)
    val SubtitleCyan = Color(0xFF5CE1E6)
    val SubtitleGreen = Color(0xFF7AE582)
}

object SmoothDimens {
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp
    val Space2xl = 40.dp

    val CardRadius = 18.dp
    val GlassRadius = 18.dp
    val DrawerRadius = 20.dp
    val SheetRadius = 22.dp
    val TouchTarget = 48.dp
}

/**
 * Ambient radial glow behind every non-player screen (haze 24% -> 8% -> clear).
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haze = SmoothColors.Haze
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SmoothColors.HomeBg)
            .drawBehind {
                val radius = maxOf(size.width, size.height) * 0.82f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to haze.copy(alpha = 0.24f),
                            0.42f to haze.copy(alpha = 0.08f),
                            1.0f to Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, -size.height * 0.05f),
                        radius = radius,
                    ),
                )
            },
    ) {
        content()
    }
}

private fun smoothColorScheme() = darkColorScheme(
    primary = SmoothColors.Accent,
    onPrimary = SmoothColors.OnAccent,
    secondary = SmoothColors.Accent,
    onSecondary = SmoothColors.OnAccent,
    background = SmoothColors.HomeBg,
    onBackground = SmoothColors.TextMain,
    surface = SmoothColors.Card,
    onSurface = SmoothColors.TextMain,
    surfaceVariant = SmoothColors.CardElevated,
    onSurfaceVariant = SmoothColors.TextSecondary,
    outline = SmoothColors.Outline,
    error = SmoothColors.Danger,
)

val SmoothTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.4).sp,
        color = SmoothColors.TextMain,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        color = SmoothColors.TextMain,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = SmoothColors.TextMain,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = SmoothColors.TextMain,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = SmoothColors.TextMain,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = SmoothColors.TextSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
        color = SmoothColors.TextSecondary,
    ),
)

private val SmoothShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun SmoothPlayerTheme(
    preset: ThemePreset = SmoothColors.preset,
    uiScalePercent: Int = 100,
    content: @Composable () -> Unit,
) {
    if (SmoothColors.preset != preset) {
        SmoothColors.preset = preset
    }
    val density = LocalDensity.current
    val scale = (uiScalePercent.coerceIn(75, 130)) / 100f
    val scaledDensity = Density(
        density = density.density * scale,
        fontScale = density.fontScale,
    )
    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = smoothColorScheme(),
            typography = SmoothTypography,
            shapes = SmoothShapes,
            content = content,
        )
    }
}
