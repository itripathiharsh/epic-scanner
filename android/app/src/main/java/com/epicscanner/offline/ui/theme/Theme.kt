package com.epicscanner.offline.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object EpicColors {
    val NavyPrimary = Color(0xFF0D3B66)
    val NavyDark = Color(0xFF072542)
    val SurfaceBackground = Color(0xFFF4F6F9)
    val CardWhite = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val BorderLight = Color(0xFFD6DEE8)

    // High-contrast accessible status palettes (Color + Icon + Label)
    val FoundGreenBg = Color(0xFF0F6B43)
    val FoundGreenDark = Color(0xFF094B2E)
    val FoundGreenSurface = Color(0xFFECFDF3)

    val NotFoundRedBg = Color(0xFFB42318)
    val NotFoundRedDark = Color(0xFF7A1710)
    val NotFoundRedSurface = Color(0xFFFEF3F2)

    val VerifyAmberBg = Color(0xFFB45309)
    val VerifyAmberDark = Color(0xFF78350F)
    val VerifyAmberSurface = Color(0xFFFFFBEB)
    val VerifyAmberBorder = Color(0xFFF59E0B)
}

private val LightColors = lightColorScheme(
    primary = EpicColors.NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8F5),
    onPrimaryContainer = EpicColors.NavyDark,
    secondary = Color(0xFF1D4E89),
    onSecondary = Color.White,
    background = EpicColors.SurfaceBackground,
    onBackground = EpicColors.TextPrimary,
    surface = EpicColors.CardWhite,
    onSurface = EpicColors.TextPrimary,
    surfaceVariant = Color(0xFFE7EDF4),
    onSurfaceVariant = EpicColors.TextSecondary,
    error = EpicColors.NotFoundRedBg,
    onError = Color.White,
    outline = EpicColors.BorderLight,
)

private val EpicTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
)

@Composable
fun EpicScannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = EpicTypography,
        content = content,
    )
}
