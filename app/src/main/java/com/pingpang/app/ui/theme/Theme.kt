package com.pingpang.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 「球馆精密风」色板 Token */
object PingPangColors {
    val TableBlue = Color(0xFF124E8A)
    val TableBlueDark = Color(0xFF0C3866)
    val TableBlueLight = Color(0xFF5AA0E8)
    val BallOrange = Color(0xFFE85D2A)
    val BallOrangeLight = Color(0xFFFF7849)
    val JadeGreen = Color(0xFF0F766E)
    val JadeGreenLight = Color(0xFF34D399)

    val LightBg = Color(0xFFF5F7FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceSub = Color(0xFFEDF1F7)
    val LightOutline = Color(0xFFE2E8F0)
    val LightTextPrimary = Color(0xFF111827)
    val LightTextSecondary = Color(0xFF6B7280)

    val DarkBg = Color(0xFF0E1117)
    val DarkSurface = Color(0xFF171C26)
    val DarkSurfaceSub = Color(0xFF202736)
    val DarkOutline = Color(0xFF2A3444)
    val DarkTextPrimary = Color(0xFFF3F4F6)
    val DarkTextSecondary = Color(0xFF9CA3AF)
}

private val LightColors = lightColorScheme(
    primary = PingPangColors.TableBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDEAF8),
    onPrimaryContainer = Color(0xFF0B2F54),
    secondary = PingPangColors.JadeGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F1EC),
    onSecondaryContainer = Color(0xFF08423D),
    tertiary = PingPangColors.BallOrange,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFDE6DC),
    onTertiaryContainer = Color(0xFF7D2A0D),
    background = PingPangColors.LightBg,
    onBackground = PingPangColors.LightTextPrimary,
    surface = PingPangColors.LightSurface,
    onSurface = PingPangColors.LightTextPrimary,
    surfaceVariant = PingPangColors.LightSurfaceSub,
    onSurfaceVariant = PingPangColors.LightTextSecondary,
    outline = PingPangColors.LightOutline,
    outlineVariant = Color(0xFFE8EDF3),
)

private val DarkColors = darkColorScheme(
    primary = PingPangColors.TableBlueLight,
    onPrimary = Color(0xFF08203A),
    primaryContainer = Color(0xFF163556),
    onPrimaryContainer = Color(0xFFD6E8FA),
    secondary = PingPangColors.JadeGreenLight,
    onSecondary = Color(0xFF052E22),
    secondaryContainer = Color(0xFF123D34),
    onSecondaryContainer = Color(0xFFC5F4E6),
    tertiary = PingPangColors.BallOrangeLight,
    onTertiary = Color(0xFF3E1203),
    tertiaryContainer = Color(0xFF532211),
    onTertiaryContainer = Color(0xFFFFD8C9),
    background = PingPangColors.DarkBg,
    onBackground = PingPangColors.DarkTextPrimary,
    surface = PingPangColors.DarkSurface,
    onSurface = PingPangColors.DarkTextPrimary,
    surfaceVariant = PingPangColors.DarkSurfaceSub,
    onSurfaceVariant = PingPangColors.DarkTextSecondary,
    outline = PingPangColors.DarkOutline,
    outlineVariant = Color(0xFF232C3B),
)

private val PingPangTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun PingPangTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PingPangTypography,
        content = content,
    )
}
