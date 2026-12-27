package com.sunkensam.smoothplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Single source of truth for all Smooth Player visual tokens (Plan 4.2).
 */
object SmoothColors {
    val Accent = Color(0xFFFF6A13)
    val AccentSoft = Color(0x2EFF6A13)
    val AccentBorder = Color(0x66FF6A13)

    val HomeBg = Color(0xFF0D131B)
    val Card = Color(0xFF1A2029)
    val CardElevated = Color(0xFF222A36)
    val DrawerBg = Color(0xFF15171A)
    val DrawerRowActive = Color(0xFF23272E)
    val DrawerSurface = Color(0xFF1D2025)
    val SheetBg = Color(0xFF15171A)
    val Scrim = Color(0xAA000000)
    val OverlayDim = Color(0x47000000)
    val GradientDark = Color(0xEB0D131B)
    val GradientMid = Color(0x730D131B)
    val PlayerBarDark = Color(0xCC05080C)

    val TextMain = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA7AFBA)
    val TextTertiary = Color(0xFF6F7886)

    val GlassFill = Color(0x1AFFFFFF)       // white 10%
    val GlassFillStrong = Color(0x26FFFFFF) // white 15%
    val GlassBorder = Color(0x1FFFFFFF)     // white 12%
    val Divider = Color(0x17FFFFFF)         // subtle thin divider
    val TrackBg = Color(0x4DFFFFFF)
    val TrackBuffered = Color(0x80FFFFFF)
    val SpeedPillBorder = Color(0x99FFFFFF)
    val SpeedPillFill = Color(0x33000000)
    val Danger = Color(0xFFEF4444)
    val NavPillBg = Color(0xEB131922)
    val BadgeBg = Color(0xCC000000)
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
    val GlassRadius = 18.dp
    val DrawerRadius = 20.dp
    val SheetRadius = 22.dp
    val TouchTarget = 48.dp
}

private val SmoothColorScheme = darkColorScheme(
    primary = SmoothColors.Accent,
    onPrimary = SmoothColors.TextMain,
    secondary = SmoothColors.Accent,
    onSecondary = SmoothColors.TextMain,
    background = SmoothColors.HomeBg,
    onBackground = SmoothColors.TextMain,
    surface = SmoothColors.Card,
    onSurface = SmoothColors.TextMain,
    surfaceVariant = SmoothColors.DrawerRowActive,
    onSurfaceVariant = SmoothColors.TextSecondary,
    error = SmoothColors.Danger,
)

val SmoothTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.5).sp,
        color = SmoothColors.TextMain,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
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
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun SmoothPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SmoothColorScheme,
        typography = SmoothTypography,
        shapes = SmoothShapes,
        content = content,
    )
}
