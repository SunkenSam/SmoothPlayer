package com.sunkensam.smoothplayer.ui.theme

import androidx.compose.foundation.Canvas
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
    // Frosted theme tokens (Media Hub HTML logic): tinted canvas,
    // 3 radial glows, glass surface gradient, progress bar gradient.
    val canvas: Color,
    val accentBright: Color,
    val accentInk: Color,
    val glow1: Color,
    val glow2: Color,
    val glow3: Color,
    val barFrom: Color,
    val barTo: Color,
    val glassTop: Color,
    val glassBot: Color,
) {
    // White is the Clean Minimal default (locked 2026-12-29): white
    // accent/progress/active on flat black. Cyan lives only in the
    // White Pill app-icon dot. All other themes remain selectable.
    WHITE("white", "White", "Clean Minimal default", Color(0xFFFFFFFF), Color(0xFFD4D4D4), Color(0xFFFFFFFF), Color(0xFF07070A), Color(0xFFFFFFFF), Color(0xFF0A0A0F), Color(0x24A1A1AA), Color(0x1A71717A), Color(0x14FFFFFF), Color(0xFFFFFFFF), Color(0xFFD4D4D8), Color(0x8F27272A), Color(0xA8111113)),
    VYSE("vyse", "Vyse", "Amber light, violet haze", Color(0xFFFFA53A), Color(0xFFFF6A00), Color(0xFF7A5CFF), Color(0xFF0B0705), Color(0xFFFFC46B), Color(0xFF1A0E02), Color(0x3DFF6A00), Color(0x247A5CFF), Color(0x24FFA53A), Color(0xFFFFA53A), Color(0xFF7A5CFF), Color(0x8F332211), Color(0xA81A1008)),
    CRIMSON("crimson", "Crimson", "Cinema red", Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFFFB7185), Color(0xFF0C0608), Color(0xFFFDA4AF), Color(0xFF1A060A), Color(0x3BE11D48), Color(0x1FF97316), Color(0x1FC026D3), Color(0xFFFB7185), Color(0xFFFB923C), Color(0x8F2A161C), Color(0xA8140A0E)),
    ABYSS("abyss", "Abyss", "Deep navy", Color(0xFF3B82F6), Color(0xFF1D4ED8), Color(0xFF3B82F6), Color(0xFF050812), Color(0xFF93C5FD), Color(0xFF04101F), Color(0x3D1D4ED8), Color(0x246366F1), Color(0x1F38BDF8), Color(0xFF3B82F6), Color(0xFF818CF8), Color(0x8F121E33), Color(0xA8080E1C)),
    AMBER("amber", "Amber", "Warm gold", Color(0xFFFBBF24), Color(0xFFD97706), Color(0xFFFBBF24), Color(0xFF0A0805), Color(0xFFFCD34D), Color(0xFF1A1204), Color(0x38D97706), Color(0x21EA580C), Color(0x1AFBBF24), Color(0xFFFBBF24), Color(0xFFF97316), Color(0x8F282014), Color(0xA8120E09)),
    BLOOM("bloom", "Bloom", "Dark rose", Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFEC4899), Color(0xFF0C0509), Color(0xFFF9A8D4), Color(0xFF1A0410), Color(0x3DBE185D), Color(0x24A855F7), Color(0x24EC4899), Color(0xFFEC4899), Color(0xFFE879F9), Color(0x8F2E1622), Color(0xA8170A12)),
    CANOPY("canopy", "Canopy", "Emerald mist", Color(0xFF34D399), Color(0xFF047857), Color(0xFF34D399), Color(0xFF050C0A), Color(0xFF6EE7B7), Color(0xFF03150E), Color(0x38059669), Color(0x2414B8A6), Color(0x1F34D399), Color(0xFF34D399), Color(0xFF2DD4BF), Color(0x8F10241E), Color(0xA808120F)),
    GLACIER("glacier", "Glacier", "Cyan frost", Color(0xFF06B6D4), Color(0xFF0E7490), Color(0xFF06B6D4), Color(0xFF040B0E), Color(0xFF67E8F9), Color(0xFF02141A), Color(0x3D0891B2), Color(0x2438BDF8), Color(0x1F22D3EE), Color(0xFF06B6D4), Color(0xFF38BDF8), Color(0x8F0E2630), Color(0xA806141A)),
    VIOLET("violet", "Violet", "Purple dusk", Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFF8B5CF6), Color(0xFF07070C), Color(0xFFC4B5FD), Color(0xFF0A0A0F), Color(0x3D7C3AED), Color(0x2438BDF8), Color(0x24A78BFA), Color(0xFF8B5CF6), Color(0xFFE879F9), Color(0x8F1E1C2C), Color(0xA30E0E16)),
    AMETHYST("amethyst", "Amethyst", "Media Hub violet", Color(0xFFA78BFA), Color(0xFF7C3AED), Color(0xFFA78BFA), Color(0xFF07070C), Color(0xFFC4B5FD), Color(0xFF0A0A0F), Color(0x3D7C3AED), Color(0x2438BDF8), Color(0x24A78BFA), Color(0xFFA78BFA), Color(0xFFE879F9), Color(0x8F1E1C2C), Color(0xA30E0E16)),
    OCEAN("ocean", "Ocean", "Media Hub sky", Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFF050A12), Color(0xFF7DD3FC), Color(0xFF04101C), Color(0x3D0EA5E9), Color(0x296366F1), Color(0x1F22D3EE), Color(0xFF38BDF8), Color(0xFF818CF8), Color(0x8F122030), Color(0xA809101C)),
    EMERALD("emerald", "Emerald", "Media Hub emerald", Color(0xFF34D399), Color(0xFF059669), Color(0xFF34D399), Color(0xFF050C0A), Color(0xFF6EE7B7), Color(0xFF03150E), Color(0x3810B981), Color(0x2414B8A6), Color(0x1F34D399), Color(0xFF34D399), Color(0xFF2DD4BF), Color(0x8F10241E), Color(0xA808120F));

    companion object {
        fun fromId(id: String?): ThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: WHITE
    }
}

/**
 * Single source of truth for Smooth Player visual tokens (Plan 3, Phase 12).
 * Backed by Compose state so changing [preset] updates every screen instantly.
 */
object SmoothColors {
    var preset: ThemePreset by mutableStateOf(ThemePreset.WHITE)

    val Accent: Color get() = preset.accent
    val AccentDeep: Color get() = preset.accentDeep
    val Haze: Color get() = preset.haze
    val AccentSoft: Color get() = preset.accent.copy(alpha = 0.16f)
    val AccentBright: Color get() = preset.accentBright
    val AccentGlow: Color get() = preset.accent.copy(alpha = 0.30f)
    val BarFrom: Color get() = preset.barFrom
    val BarTo: Color get() = preset.barTo
    val GlassTop: Color get() = preset.glassTop
    val GlassBot: Color get() = preset.glassBot
    val AccentBorder: Color get() = preset.accent.copy(alpha = 0.42f)
    val OnAccent: Color get() = preset.accentInk

    // Base dark tokens from FTPTest Theme.swift
    val HomeBg: Color get() = preset.canvas
    val Card: Color get() = preset.glassBot
    val CardElevated: Color get() = preset.glassTop
    val Outline: Color get() = preset.accentBright.copy(alpha = 0.18f)
    val DrawerBg: Color get() = preset.glassBot
    val DrawerRowActive: Color get() = preset.accent.copy(alpha = 0.16f)
    val DrawerSurface: Color get() = preset.glassTop
    val SheetBg: Color get() = preset.glassBot
    // Opaque frosted sheet (v3.2.2 Settings fix): glassBot composited
    // over the theme canvas, alpha forced to 1 so content behind a
    // sheet can never show through.
    val SheetBgSolid: Color
        get() {
            val g = preset.glassBot
            val c = preset.canvas
            val a = g.alpha
            return Color(
                red = g.red * a + c.red * (1f - a),
                green = g.green * a + c.green * (1f - a),
                blue = g.blue * a + c.blue * (1f - a),
                alpha = 1f,
            )
        }
    val Scrim = Color(0xB8000000)
    val OverlayDim = Color(0x52000000)
    val GradientDark = Color(0xEB050505)
    val GradientMid = Color(0x7A050505)
    val PlayerBarDark = Color(0xCC05060B)

    val TextMain = Color(0xFFF5F5F5)
    val TextSecondary = Color(0xFFA3A3A3)
    val TextTertiary = Color(0xFF737373)

    val GlassFill: Color get() = preset.glassTop
    val GlassFillStrong: Color get() = preset.accent.copy(alpha = 0.22f)
    val GlassBorder: Color get() = Color.White.copy(alpha = 0.11f)
    val Divider: Color get() = Color.White.copy(alpha = 0.08f)
    val TrackBg = Color(0x47FFFFFF)
    val TrackBuffered = Color(0x80FFFFFF)
    val SpeedPillBorder = Color(0x99FFFFFF)
    val SpeedPillFill = Color(0x33000000)
    val Danger = Color(0xFFEF4444)
    val NavPillBg = Color(0xEB101010)
    val BadgeBg = Color(0xD4050505)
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

    val CardRadius = 14.dp
    val GlassRadius = 14.dp
    val DrawerRadius = 20.dp
    val SheetRadius = 22.dp
    val TouchTarget = 48.dp
}

/**
 * Frosted background (Media Hub HTML): tinted canvas + 3 radial
 * glows (65%x45% at 22%/8%, 50%x42% at 88%/18%, 55%x48% at 62%/86%),
 * colors tailored per theme preset. Glass surfaces use
 * SmoothColors.GlassTop/GlassBot over this.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val p = SmoothColors.preset
    Box(modifier = modifier.fillMaxSize().background(p.canvas)) {
        Canvas(Modifier.fillMaxSize()) {
            fun glow(color: Color, cx: Float, cy: Float, rx: Float) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = Offset(size.width * cx, size.height * cy),
                        radius = size.width * rx,
                    ),
                    radius = size.width * rx,
                    center = Offset(size.width * cx, size.height * cy),
                )
            }
            glow(p.glow1, 0.22f, 0.08f, 0.65f)
            glow(p.glow2, 0.88f, 0.18f, 0.50f)
            glow(p.glow3, 0.62f, 0.86f, 0.55f)
        }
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
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.4).sp,
        color = SmoothColors.TextMain,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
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
