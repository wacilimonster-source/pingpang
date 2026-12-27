package com.pingpang.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * 「球馆精密风 v2」设计系统色板 Token：
 * - 灵感来自国际大赛蓝色球台、40+ 橙白赛球、正反手胶皮与精密运动仪表盘（Whoop / Linear / Apple Fitness）
 * - 深色模式采用三阶深黑曜石层次（#090C12 → #121722 → #1B2231），保证球馆弱光与强光下的高辨识度
 */
object PingPangColors {
    // 品牌主色：大赛球台蓝（高对比白字可读）
    val TableBlue = Color(0xFF1557A0)
    val TableBlueDark = Color(0xFF0C3463)
    val TableBlueVivid = Color(0xFF3B8BF5)
    val TableBlueLight = Color(0xFF60A5FA)

    // 强调色：赛球橙 / 正手胶皮红橙
    val BallOrange = Color(0xFFE85D2A)
    val BallOrangeLight = Color(0xFFFF7A45)

    // 正向色：松石青绿（达标 / 获胜 / 胶皮健康）
    val JadeGreen = Color(0xFF0D9488)
    val JadeGreenLight = Color(0xFF2DD4BF)

    // 浅色瓷白阶梯
    val LightBg = Color(0xFFF3F5F9)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceSub = Color(0xFFE9EEF5)
    val LightOutline = Color(0xFFDCE3EE)
    val LightTextPrimary = Color(0xFF0F172A)
    val LightTextSecondary = Color(0xFF64748B)

    // 深色黑曜石阶梯
    val DarkBg = Color(0xFF090C12)
    val DarkSurface = Color(0xFF121722)
    val DarkSurfaceSub = Color(0xFF1B2231)
    val DarkOutline = Color(0xFF283246)
    val DarkTextPrimary = Color(0xFFF8FAFC)
    val DarkTextSecondary = Color(0xFF94A3B8)
}

private val LightColors = lightColorScheme(
    primary = PingPangColors.TableBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFC),
    onPrimaryContainer = Color(0xFF0A2E57),
    secondary = PingPangColors.JadeGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2F4EE),
    onSecondaryContainer = Color(0xFF06433D),
    tertiary = PingPangColors.BallOrange,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEE5D9),
    onTertiaryContainer = Color(0xFF7C270B),
    background = PingPangColors.LightBg,
    onBackground = PingPangColors.LightTextPrimary,
    surface = PingPangColors.LightSurface,
    onSurface = PingPangColors.LightTextPrimary,
    surfaceVariant = PingPangColors.LightSurfaceSub,
    onSurfaceVariant = PingPangColors.LightTextSecondary,
    outline = PingPangColors.LightOutline,
    outlineVariant = Color(0xFFE4E9F1),
)

private val DarkColors = darkColorScheme(
    primary = PingPangColors.TableBlueVivid,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF163254),
    onPrimaryContainer = Color(0xFFDCEBFF),
    secondary = PingPangColors.JadeGreenLight,
    onSecondary = Color(0xFF042F2B),
    secondaryContainer = Color(0xFF0F3B36),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = PingPangColors.BallOrangeLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF4A1E0E),
    onTertiaryContainer = Color(0xFFFFDDD0),
    background = PingPangColors.DarkBg,
    onBackground = PingPangColors.DarkTextPrimary,
    surface = PingPangColors.DarkSurface,
    onSurface = PingPangColors.DarkTextPrimary,
    surfaceVariant = PingPangColors.DarkSurfaceSub,
    onSurfaceVariant = PingPangColors.DarkTextSecondary,
    outline = PingPangColors.DarkOutline,
    outlineVariant = Color(0xFF222B3C),
)

private val PingPangTypography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
)

@Composable
fun PingPangTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PingPangTypography,
        content = content,
    )
}
