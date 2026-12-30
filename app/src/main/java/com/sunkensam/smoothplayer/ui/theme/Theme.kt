package com.sunkensam.smoothplayer.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Controls how translucent vs solid frosted glass surfaces appear app-wide.
 */
enum class GlassStyle(val id: String, val label: String, val subtitle: String, val alphaScale: Float, val rimAlpha: Float) {
    CLEAR("clear", "Clear", "Airy translucent glass", 0.72f, 0.24f),
    FROSTED("frosted", "Frosted", "Balanced smoked glass", 1.0f, 0.18f),
    SOLID("solid", "Solid", "High-contrast matte", 1.38f, 0.12f);

    companion object {
        fun fromId(id: String?): GlassStyle =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: FROSTED
    }
}

/**
 * 18 distinct dark frosted-glass color presets across neutral, warm, rose,
 * purple, blue, and green palettes.
 */
enum class ThemePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val accent: Color,
    val accentDeep: Color,
    val haze: Color,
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
    // Neutral / Glass
    WHITE("white", "White", "Smoked glass default", Color(0xFFFFFFFF), Color(0xFFD4D4D8), Color(0xFFE4E4E7), Color(0xFF07080B), Color(0xFFFFFFFF), Color(0xFF090A0E), Color(0x28D4D4D8), Color(0x1E71717A), Color(0x18FFFFFF), Color(0xFFFFFFFF), Color(0xFFD4D4D8), Color(0x7A2B2E36), Color(0x9C12141A)),
    GRAPHITE("graphite", "Graphite", "Silver frost & steel", Color(0xFFCBD5E1), Color(0xFF64748B), Color(0xFF94A3B8), Color(0xFF080B10), Color(0xFFF1F5F9), Color(0xFF0B1018), Color(0x3094A3B8), Color(0x22475569), Color(0x1CE2E8F0), Color(0xFFE2E8F0), Color(0xFF64748B), Color(0x7A232D3B), Color(0x9E10161F)),

    // Warm
    VYSE("vyse", "Vyse", "Amber light, violet haze", Color(0xFFFFA53A), Color(0xFFFF6A00), Color(0xFF7A5CFF), Color(0xFF0B0706), Color(0xFFFFC978), Color(0xFF1A0E02), Color(0x40FF6A00), Color(0x2A7A5CFF), Color(0x22FFA53A), Color(0xFFFFA53A), Color(0xFF7A5CFF), Color(0x7A362314), Color(0x9E191009)),
    SUNSET("sunset", "Sunset", "Coral flame & dusk", Color(0xFFFF7A59), Color(0xFFE11D48), Color(0xFFC026D3), Color(0xFF0C0609), Color(0xFFFDBA74), Color(0xFF1B0905), Color(0x42F97316), Color(0x2CC026D3), Color(0x26FB7185), Color(0xFFFF7A59), Color(0xFFC026D3), Color(0x7A381D1E), Color(0x9E190C11)),
    CRIMSON("crimson", "Crimson", "Cinema ruby", Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFFBE123C), Color(0xFF0C0508), Color(0xFFFDA4AF), Color(0xFF1C0509), Color(0x40E11D48), Color(0x20F43F5E), Color(0x1EC026D3), Color(0xFFFB7185), Color(0xFFF43F5E), Color(0x7A331820), Color(0x9E170A0E)),
    AMBER("amber", "Amber", "Warm honey gold", Color(0xFFFBBF24), Color(0xFFD97706), Color(0xFFF59E0B), Color(0xFF0B0804), Color(0xFFFDE68A), Color(0xFF1B1203), Color(0x3CD97706), Color(0x24EA580C), Color(0x1EFBBF24), Color(0xFFFCD34D), Color(0xFFF97316), Color(0x7A322713), Color(0x9E161008)),
    COPPER("copper", "Copper", "Espresso & champagne", Color(0xFFE09F6B), Color(0xFFB45309), Color(0xFF9A3412), Color(0xFF0C0806), Color(0xFFF3C89E), Color(0xFF1B0F07), Color(0x38B45309), Color(0x2292400E), Color(0x1FE09F6B), Color(0xFFE09F6B), Color(0xFF9A3412), Color(0x7A302218), Color(0x9E160F0A)),

    // Rose / Purple
    BLOOM("bloom", "Bloom", "Electric rose", Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFA855F7), Color(0xFF0C050A), Color(0xFFF9A8D4), Color(0xFF1A0410), Color(0x40BE185D), Color(0x28A855F7), Color(0x22EC4899), Color(0xFFEC4899), Color(0xFFE879F9), Color(0x7A331828), Color(0x9E180A14)),
    SAKURA("sakura", "Sakura", "Blossom & plum frost", Color(0xFFF4A8C4), Color(0xFFDB2777), Color(0xFF818CF8), Color(0xFF0B070E), Color(0xFFFBCFE8), Color(0xFF1B0812), Color(0x36F472B6), Color(0x26818CF8), Color(0x20FBCFE8), Color(0xFFF4A8C4), Color(0xFFA5B4FC), Color(0x7A312030), Color(0x9E170F18)),
    AMETHYST("amethyst", "Amethyst", "Orchid neon glass", Color(0xFFA78BFA), Color(0xFF7C3AED), Color(0xFFE879F9), Color(0xFF08060E), Color(0xFFDDD6FE), Color(0xFF0D0818), Color(0x407C3AED), Color(0x28E879F9), Color(0x2238BDF8), Color(0xFFA78BFA), Color(0xFFE879F9), Color(0x7A251D38), Color(0x9E110E1B)),
    VIOLET("violet", "Violet", "Deep indigo dusk", Color(0xFF818CF8), Color(0xFF4F46E5), Color(0xFF6366F1), Color(0xFF060711), Color(0xFFC7D2FE), Color(0xFF080A1A), Color(0x3E4F46E5), Color(0x263B82F6), Color(0x227C3AED), Color(0xFF818CF8), Color(0xFF6366F1), Color(0x7A1C2038), Color(0x9E0D0F1C)),

    // Blue / Arctic
    ABYSS("abyss", "Abyss", "Cobalt midnight", Color(0xFF60A5FA), Color(0xFF1D4ED8), Color(0xFF3B82F6), Color(0xFF040812), Color(0xFFBFDBFE), Color(0xFF041021), Color(0x401D4ED8), Color(0x266366F1), Color(0x2038BDF8), Color(0xFF60A5FA), Color(0xFF818CF8), Color(0x7A13223A), Color(0x9E09101E)),
    OCEAN("ocean", "Ocean", "Sky wave glass", Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF0EA5E9), Color(0xFF040A12), Color(0xFFBAE6FD), Color(0xFF03121E), Color(0x400EA5E9), Color(0x286366F1), Color(0x2222D3EE), Color(0xFF38BDF8), Color(0xFF6366F1), Color(0x7A122638), Color(0x9E08121E)),
    NORD("nord", "Nord", "Arctic slate frost", Color(0xFF88C0D0), Color(0xFF5E81AC), Color(0xFFB48EAD), Color(0xFF0A0E14), Color(0xFFBCE3EE), Color(0xFF0B151B), Color(0x325E81AC), Color(0x2488C0D0), Color(0x1EB48EAD), Color(0xFF88C0D0), Color(0xFF81A1C1), Color(0x7A1F2937), Color(0x9E10161F)),
    GLACIER("glacier", "Glacier", "Cyan ice prism", Color(0xFF22D3EE), Color(0xFF0891B2), Color(0xFF06B6D4), Color(0xFF030B0F), Color(0xFFA5F3FC), Color(0xFF02161C), Color(0x400891B2), Color(0x2638BDF8), Color(0x2222D3EE), Color(0xFF22D3EE), Color(0xFF38BDF8), Color(0x7A0E2A35), Color(0x9E06141A)),

    // Green
    EMERALD("emerald", "Emerald", "Teal mist glass", Color(0xFF34D399), Color(0xFF059669), Color(0xFF2DD4BF), Color(0xFF040C0A), Color(0xFFA7F3D0), Color(0xFF031710), Color(0x3C10B981), Color(0x2614B8A6), Color(0x2034D399), Color(0xFF34D399), Color(0xFF2DD4BF), Color(0x7A102A22), Color(0x9E081410)),
    CANOPY("canopy", "Canopy", "Forest sage", Color(0xFF4ADE80), Color(0xFF15803D), Color(0xFF22C55E), Color(0xFF050B06), Color(0xFFBBF7D0), Color(0xFF05180B), Color(0x3615803D), Color(0x220D9488), Color(0x1C4ADE80), Color(0xFF4ADE80), Color(0xFF10B981), Color(0x7A142919), Color(0x9E09130B)),
    MINT("mint", "Mint", "Cyber lime & aqua", Color(0xFFA3E635), Color(0xFF65A30D), Color(0xFF10B981), Color(0xFF060B06), Color(0xFFD9F99D), Color(0xFF0D1803), Color(0x3465A30D), Color(0x2606B6D4), Color(0x20A3E635), Color(0xFFA3E635), Color(0xFF2DD4BF), Color(0x7A1D2A14), Color(0x9E0C1308));

    companion object {
        fun fromId(id: String?): ThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: WHITE
    }
}

/**
 * Single source of truth for Smooth Player visual tokens.
 * Backed by Compose state so changing [uiStyle], [preset], [accentPreset],
 * [glassStyle], or [materialScheme] updates every screen instantly.
 */
object SmoothColors {
    var uiStyle: UiStyle by mutableStateOf(UiStyle.GLASS)
    var isDarkMode: Boolean by mutableStateOf(true)
    var materialScheme: ColorScheme by mutableStateOf(
        MaterialColorEngine.generate(CuratedPalette.AMBER.seed, CuratedPalette.AMBER.variant, isDark = true, curatedRef = CuratedPalette.AMBER),
    )

    var preset: ThemePreset by mutableStateOf(ThemePreset.WHITE)
    var accentPreset: ThemePreset by mutableStateOf(ThemePreset.WHITE)
    var glassStyle: GlassStyle by mutableStateOf(GlassStyle.FROSTED)

    val isMaterial: Boolean get() = uiStyle == UiStyle.MATERIAL

    private fun scaleAlpha(c: Color, factor: Float): Color =
        c.copy(alpha = (c.alpha * factor).coerceIn(0.10f, 0.96f))

    // UI, icon, button, progress and highlight colors
    val Accent: Color get() = if (isMaterial) materialScheme.primary else accentPreset.accent
    val AccentDeep: Color get() = if (isMaterial) materialScheme.primaryContainer else accentPreset.accentDeep
    val AccentSoft: Color get() = if (isMaterial) materialScheme.secondaryContainer else accentPreset.accent.copy(alpha = 0.16f)
    val AccentBright: Color get() = if (isMaterial) materialScheme.primary else accentPreset.accentBright
    val AccentGlow: Color get() = if (isMaterial) materialScheme.primary.copy(alpha = 0.22f) else accentPreset.accent.copy(alpha = 0.28f)
    val BarFrom: Color get() = if (isMaterial) materialScheme.primary else accentPreset.barFrom
    val BarTo: Color get() = if (isMaterial) materialScheme.primary else accentPreset.barTo
    val AccentBorder: Color get() = if (isMaterial) materialScheme.primary.copy(alpha = 0.55f) else accentPreset.accent.copy(alpha = 0.50f)
    val OnAccent: Color get() = if (isMaterial) materialScheme.onPrimary else accentPreset.accentInk
    val OnAccentSoft: Color get() = if (isMaterial) materialScheme.onSecondaryContainer else TextMain
    val Outline: Color get() = if (isMaterial) materialScheme.outline else accentPreset.accentBright.copy(alpha = 0.18f)
    val DrawerRowActive: Color get() = if (isMaterial) materialScheme.secondaryContainer else accentPreset.accent.copy(alpha = 0.16f)
    val GlassFillStrong: Color get() = if (isMaterial) materialScheme.surfaceContainerHighest else accentPreset.accent.copy(alpha = 0.22f)

    // Background, ambient glow and surface colors
    val Haze: Color get() = if (isMaterial) Color.Transparent else preset.haze
    val GlassTop: Color get() = if (isMaterial) materialScheme.surfaceContainer else scaleAlpha(preset.glassTop, glassStyle.alphaScale * 0.92f)
    val GlassBot: Color get() = if (isMaterial) materialScheme.surfaceContainer else scaleAlpha(preset.glassBot, glassStyle.alphaScale * 0.94f)
    val GlassElevatedTop: Color
        get() = if (isMaterial) materialScheme.surfaceContainerHigh else scaleAlpha(
            Color(
                red = (preset.glassTop.red * 0.86f + 0.14f).coerceIn(0f, 1f),
                green = (preset.glassTop.green * 0.86f + 0.14f).coerceIn(0f, 1f),
                blue = (preset.glassTop.blue * 0.86f + 0.14f).coerceIn(0f, 1f),
                alpha = (preset.glassTop.alpha + 0.08f).coerceIn(0f, 1f),
            ),
            glassStyle.alphaScale * 0.95f,
        )
    val GlassElevatedBot: Color
        get() = if (isMaterial) materialScheme.surfaceContainerHigh else scaleAlpha(preset.glassTop, glassStyle.alphaScale * 0.94f)

    val HomeBg: Color get() = if (isMaterial) materialScheme.surface else preset.canvas
    val PanelBg: Color get() = if (isMaterial) materialScheme.surfaceContainerLow else GlassBot
    val Card: Color get() = if (isMaterial) materialScheme.surfaceContainer else GlassBot
    val CardElevated: Color get() = if (isMaterial) materialScheme.surfaceContainerHigh else GlassTop
    val DrawerBg: Color get() = if (isMaterial) materialScheme.surfaceContainerHigh else GlassBot
    val DrawerSurface: Color get() = if (isMaterial) materialScheme.surfaceContainerHigh else GlassTop
    val SheetBg: Color get() = SheetBgSolid

    /** Opaque composited modal/sheet surface so content behind modals stays clean. */
    val SheetBgSolid: Color
        get() = if (isMaterial) {
            materialScheme.surfaceContainerHigh
        } else {
            val g = preset.glassBot
            val c = preset.canvas
            val a = g.alpha.coerceAtLeast(0.72f)
            Color(
                red = g.red * a + c.red * (1f - a),
                green = g.green * a + c.green * (1f - a),
                blue = g.blue * a + c.blue * (1f - a),
                alpha = 0.96f,
            )
        }

    val SheetTopSolid: Color
        get() = if (isMaterial) {
            materialScheme.surfaceContainerHigh
        } else {
            val g = preset.glassTop
            val c = preset.canvas
            val a = g.alpha.coerceAtLeast(0.58f)
            Color(
                red = g.red * a + c.red * (1f - a),
                green = g.green * a + c.green * (1f - a),
                blue = g.blue * a + c.blue * (1f - a),
                alpha = 0.97f,
            )
        }

    val RailBg: Color get() = if (isMaterial) materialScheme.surfaceContainer else Color.Transparent

    val Scrim: Color get() = if (isMaterial) materialScheme.scrim.copy(alpha = 0.56f) else Color(0xB8000000)
    val OverlayDim: Color get() = if (isMaterial) materialScheme.scrim.copy(alpha = 0.36f) else Color(0x52000000)
    val GradientDark: Color get() = HomeBg.copy(alpha = 0.93f)
    val GradientMid: Color get() = HomeBg.copy(alpha = 0.50f)
    val PlayerBarDark = Color(0xC205070C)

    // Dynamic text colors (getters so Light mode flips cleanly!)
    val TextMain: Color get() = if (isMaterial) materialScheme.onSurface else Color(0xFFF5F6F8)
    val TextSecondary: Color get() = if (isMaterial) materialScheme.onSurfaceVariant else Color(0xFFB0B4BC)
    val TextTertiary: Color get() = if (isMaterial) materialScheme.onSurfaceVariant.copy(alpha = 0.72f) else Color(0xFF7B808A)

    val GlassFill: Color get() = GlassTop
    val GlassBorder: Color get() = if (isMaterial) materialScheme.outlineVariant else Color.White.copy(alpha = (glassStyle.rimAlpha * 0.72f).coerceIn(0.07f, 0.24f))
    val GlassSpecularTop: Color get() = if (isMaterial) Color.Transparent else Color.White.copy(alpha = (glassStyle.rimAlpha * 0.90f).coerceIn(0.08f, 0.24f))
    val GlassSpecularBot: Color get() = if (isMaterial) Color.Transparent else Color.White.copy(alpha = (glassStyle.rimAlpha * 0.18f).coerceIn(0.02f, 0.07f))
    val Divider: Color get() = if (isMaterial) materialScheme.outlineVariant else Color.White.copy(alpha = 0.09f)
    val TrackBg: Color get() = if (isMaterial) materialScheme.surfaceVariant else Color(0x3DFFFFFF)
    val TrackBuffered: Color get() = if (isMaterial) materialScheme.onSurfaceVariant.copy(alpha = 0.42f) else Color(0x7AFFFFFF)
    val SpeedPillBorder: Color get() = Color.White.copy(alpha = 0.28f)
    val SpeedPillFill: Color get() = if (isMaterial) Color(0x88141418) else preset.glassTop.copy(alpha = 0.56f)
    val Danger: Color get() = if (isMaterial) materialScheme.error else Color(0xFFEF4444)
    val NavPillBg: Color get() = if (isMaterial) materialScheme.surfaceContainerHigh else SheetBgSolid.copy(alpha = 0.90f)
    val BadgeBg: Color get() = if (isMaterial) Color(0xCC0C0C10) else preset.canvas.copy(alpha = 0.78f)
    val SubtitleYellow = Color(0xFFFFE156)
    val SubtitleCyan = Color(0xFF5CE1E6)
    val SubtitleGreen = Color(0xFF7AE582)

    fun glassBrush(elevated: Boolean = false): Brush =
        if (isMaterial) {
            SolidColor(if (elevated) materialScheme.surfaceContainerHigh else materialScheme.surfaceContainer)
        } else {
            Brush.verticalGradient(
                colors = if (elevated) listOf(GlassElevatedTop, GlassElevatedBot) else listOf(GlassTop, GlassBot),
            )
        }

    fun sheetBrush(): Brush =
        if (isMaterial) {
            SolidColor(materialScheme.surfaceContainerHigh)
        } else {
            Brush.verticalGradient(colors = listOf(SheetTopSolid, SheetBgSolid))
        }

    fun rimBrush(accent: Boolean = false): Brush =
        if (isMaterial) {
            SolidColor(if (accent) materialScheme.primary else Color.Transparent)
        } else {
            Brush.verticalGradient(
                colors = if (accent) {
                    listOf(AccentBright.copy(alpha = 0.65f), Accent.copy(alpha = 0.28f))
                } else {
                    listOf(GlassSpecularTop, GlassSpecularBot)
                },
            )
        }

    fun progressBrush(): Brush =
        if (isMaterial) SolidColor(materialScheme.primary)
        else Brush.horizontalGradient(colors = listOf(BarFrom, BarTo))
}

/**
 * Shared container surface:
 * - Glass: translucent vertical gradient + crisp specular rim.
 * - Material You: solid tonal surfaceContainer/surfaceContainerHigh with zero rim.
 */
fun Modifier.frostedGlass(
    shape: Shape = RoundedCornerShape(SmoothDimens.CardRadius),
    elevated: Boolean = false,
    accent: Boolean = false,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
): Modifier {
    val isMat = SmoothColors.isMaterial
    return this
        .clip(shape)
        .background(SmoothColors.glassBrush(elevated), shape)
        .then(
            when {
                borderColor != null -> Modifier.border(borderWidth, borderColor, shape)
                isMat && accent -> Modifier.border(borderWidth, SmoothColors.Accent, shape)
                isMat -> Modifier
                else -> Modifier.border(borderWidth, SmoothColors.rimBrush(accent), shape)
            },
        )
}

/** Pill/chip surface: frosted rim in Glass, solid tonal container in Material You. */
fun Modifier.frostedPill(
    selected: Boolean = false,
    shape: Shape = CircleShape,
): Modifier {
    val isMat = SmoothColors.isMaterial
    return this
        .clip(shape)
        .then(
            if (selected) {
                Modifier
                    .background(SmoothColors.Accent, shape)
                    .then(
                        if (isMat) Modifier
                        else Modifier.border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), shape),
                    )
            } else {
                Modifier
                    .background(SmoothColors.glassBrush(elevated = false), shape)
                    .then(
                        if (isMat) Modifier.border(1.dp, SmoothColors.Divider, shape)
                        else Modifier.border(1.dp, SmoothColors.rimBrush(accent = false), shape),
                    )
            },
        )
}

/** Opaque modal/drawer backing: frosted top rim in Glass, clean tonal surfaceContainerHigh in Material You. */
fun Modifier.frostedSheet(
    shape: Shape = RoundedCornerShape(
        topStart = SmoothDimens.SheetRadius,
        topEnd = SmoothDimens.SheetRadius,
    ),
): Modifier {
    val isMat = SmoothColors.isMaterial
    return this
        .clip(shape)
        .background(SmoothColors.sheetBrush(), shape)
        .then(
            if (isMat) Modifier
            else Modifier.border(1.dp, SmoothColors.rimBrush(accent = false), shape),
        )
}

object SmoothDimens {
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp
    val Space2xl = 40.dp

    val CardRadius = 16.dp
    val GlassRadius = 16.dp
    val DrawerRadius = 22.dp
    val SheetRadius: Dp get() = if (SmoothColors.isMaterial) 28.dp else 24.dp
    val HeroRadius: Dp get() = if (SmoothColors.isMaterial) 28.dp else 22.dp
    val ChipRadius: Dp get() = if (SmoothColors.isMaterial) 8.dp else 999.dp
    val TouchTarget = 48.dp
}

/**
 * Ambient canvas:
 * - Glass: deep near-black left base with dimmed right-edge radial glows fading seamlessly left.
 * - Material You: clean flat `surface` color with zero glow.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (SmoothColors.isMaterial) {
        Box(modifier = modifier.fillMaxSize().background(SmoothColors.HomeBg)) {
            content()
        }
        return
    }
    val p = SmoothColors.preset
    val leftDark = Color(
        red = p.canvas.red * 0.42f,
        green = p.canvas.green * 0.42f,
        blue = p.canvas.blue * 0.42f,
        alpha = 1f,
    )
    Box(modifier = modifier.fillMaxSize().background(leftDark)) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val preset = SmoothColors.preset
                    val w = size.width
                    val h = size.height
                    val base = maxOf(w, h)

                    val g1Center = Offset(w * 0.96f, h * 0.20f)
                    val g1Radius = base * 0.58f
                    val g1Brush = Brush.radialGradient(
                        colors = listOf(preset.glow1.copy(alpha = preset.glow1.alpha * 0.55f), Color.Transparent),
                        center = g1Center,
                        radius = g1Radius,
                    )

                    val g2Center = Offset(w * 0.90f, h * 0.78f)
                    val g2Radius = base * 0.52f
                    val g2Brush = Brush.radialGradient(
                        colors = listOf(preset.glow2.copy(alpha = preset.glow2.alpha * 0.50f), Color.Transparent),
                        center = g2Center,
                        radius = g2Radius,
                    )

                    val g3Center = Offset(w * 0.78f, h * 0.48f)
                    val g3Radius = base * 0.44f
                    val g3Brush = Brush.radialGradient(
                        colors = listOf(preset.glow3.copy(alpha = preset.glow3.alpha * 0.42f), Color.Transparent),
                        center = g3Center,
                        radius = g3Radius,
                    )

                    val hazeCenter = Offset(w * 0.88f, h * 0.42f)
                    val hazeRadius = base * 0.46f
                    val hazeBrush = Brush.radialGradient(
                        colors = listOf(preset.haze.copy(alpha = 0.045f), Color.Transparent),
                        center = hazeCenter,
                        radius = hazeRadius,
                    )

                    // Seamless horizontal falloff into darkness on the left edge (under SmoothSideRail)
                    val leftFadeBrush = Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = 0.76f),
                        0.16f to Color.Black.copy(alpha = 0.56f),
                        0.38f to Color.Black.copy(alpha = 0.24f),
                        0.68f to Color.Transparent,
                    )

                    onDrawBehind {
                        drawCircle(brush = g1Brush, radius = g1Radius, center = g1Center)
                        drawCircle(brush = g2Brush, radius = g2Radius, center = g2Center)
                        drawCircle(brush = g3Brush, radius = g3Radius, center = g3Center)
                        drawCircle(brush = hazeBrush, radius = hazeRadius, center = hazeCenter)
                        drawRect(brush = leftFadeBrush)
                    }
                },
        )
        content()
    }
}

private fun smoothGlassColorScheme() = darkColorScheme(
    primary = SmoothColors.Accent,
    onPrimary = SmoothColors.OnAccent,
    secondary = SmoothColors.Accent,
    onSecondary = SmoothColors.OnAccent,
    background = SmoothColors.HomeBg,
    onBackground = SmoothColors.TextMain,
    surface = SmoothColors.SheetBgSolid,
    onSurface = SmoothColors.TextMain,
    surfaceVariant = SmoothColors.CardElevated,
    onSurfaceVariant = SmoothColors.TextSecondary,
    outline = SmoothColors.Outline,
    outlineVariant = SmoothColors.Divider,
    error = SmoothColors.Danger,
)

// No baked colors so Material3 LocalContentColor works in both Light and Dark modes.
val SmoothTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    ),
)

private val SmoothShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Root theme composable supporting both **Glass** (default) and **Material You**.
 * Set [forceDark] = true inside PlayerActivity so video playback stays dark even in Light mode.
 */
@Composable
fun SmoothPlayerTheme(
    preset: ThemePreset = SmoothColors.preset,
    accentPreset: ThemePreset = preset,
    glassStyle: GlassStyle = SmoothColors.glassStyle,
    uiScalePercent: Int = 100,
    uiStyle: UiStyle = UiStyle.GLASS,
    materialColorSource: MaterialColorSource = MaterialColorSource.CURATED,
    materialPaletteId: String = CuratedPalette.AMBER.id,
    materialSeedThemeId: String = ThemePreset.VYSE.id,
    materialCustomHex: String = "#FFA53A",
    materialVariant: MaterialVariant = MaterialVariant.TONAL_SPOT,
    materialMode: MaterialThemeMode = MaterialThemeMode.SYSTEM,
    materialAmoled: Boolean = false,
    materialContrast: MaterialContrast = MaterialContrast.STANDARD,
    forceDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when {
        forceDark -> true
        uiStyle == UiStyle.GLASS -> true
        materialMode == MaterialThemeMode.DARK -> true
        materialMode == MaterialThemeMode.LIGHT -> false
        else -> systemDark
    }

    val effectiveSource = MaterialColorSource.effectiveForSdk(materialColorSource, Build.VERSION.SDK_INT)

    val computedMaterialScheme = remember(
        uiStyle,
        effectiveSource,
        materialPaletteId,
        materialSeedThemeId,
        materialCustomHex,
        materialVariant,
        effectiveDark,
        materialAmoled,
        materialContrast,
    ) {
        if (uiStyle != UiStyle.MATERIAL) {
            SmoothColors.materialScheme
        } else if (effectiveSource == MaterialColorSource.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (effectiveDark && materialAmoled) {
                base.copy(
                    background = Color.Black,
                    surface = Color.Black,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF0A0A0C),
                    surfaceContainer = Color(0xFF111114),
                    surfaceContainerHigh = Color(0xFF18181C),
                    surfaceContainerHighest = Color(0xFF212126),
                )
            } else base
        } else {
            val curated = if (effectiveSource == MaterialColorSource.CURATED) {
                CuratedPalette.fromId(materialPaletteId)
            } else null
            val seed = when (effectiveSource) {
                MaterialColorSource.CURATED -> curated!!.seed
                MaterialColorSource.SMOOTH_THEME -> ThemePreset.fromId(materialSeedThemeId).accent
                MaterialColorSource.CUSTOM -> MaterialColorEngine.parseHexColor(materialCustomHex) ?: CuratedPalette.AMBER.seed
                MaterialColorSource.WALLPAPER -> CuratedPalette.AMBER.seed
            }
            val effectiveVariant = if (curated != null && materialVariant == MaterialVariant.TONAL_SPOT) {
                curated.variant
            } else {
                materialVariant
            }
            MaterialColorEngine.generate(
                seed = seed,
                variant = effectiveVariant,
                isDark = effectiveDark,
                amoled = materialAmoled && effectiveDark,
                contrast = materialContrast,
                curatedRef = curated,
            )
        }
    }

    if (SmoothColors.preset != preset) SmoothColors.preset = preset
    if (SmoothColors.accentPreset != accentPreset) SmoothColors.accentPreset = accentPreset
    if (SmoothColors.glassStyle != glassStyle) SmoothColors.glassStyle = glassStyle
    if (SmoothColors.uiStyle != uiStyle) SmoothColors.uiStyle = uiStyle
    if (SmoothColors.isDarkMode != effectiveDark) SmoothColors.isDarkMode = effectiveDark
    if (uiStyle == UiStyle.MATERIAL && SmoothColors.materialScheme != computedMaterialScheme) {
        SmoothColors.materialScheme = computedMaterialScheme
    }

    // Update status/navigation bar icon appearance so light mode turns icons dark.
    val view = LocalView.current
    if (!view.isInEditMode && !forceDark) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !effectiveDark
            controller.isAppearanceLightNavigationBars = !effectiveDark
        }
    }

    val activeScheme = if (uiStyle == UiStyle.MATERIAL) computedMaterialScheme else smoothGlassColorScheme()
    val density = LocalDensity.current
    val scale = (uiScalePercent.coerceIn(75, 130)) / 100f
    val scaledDensity = Density(
        density = density.density * scale,
        fontScale = density.fontScale,
    )
    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = activeScheme,
            typography = SmoothTypography,
            shapes = SmoothShapes,
            content = content,
        )
    }
}

