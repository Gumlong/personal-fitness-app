package com.personalfitness.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightPalette = lightColorScheme(
    primary = Color(0xFF204BB8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE8FF),
    onPrimaryContainer = Color(0xFF183370),
    inversePrimary = Color(0xFFADC4FF),
    secondary = Color(0xFF425C79),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE1EBF8),
    onSecondaryContainer = Color(0xFF233C58),
    tertiary = Color(0xFF216754),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8F1E7),
    onTertiaryContainer = Color(0xFF154B3D),
    background = Color(0xFFF1F5FA),
    onBackground = Color(0xFF15233A),
    surface = Color(0xFFF9FBFF),
    onSurface = Color(0xFF15233A),
    surfaceVariant = Color(0xFFE6EDF7),
    onSurfaceVariant = Color(0xFF465874),
    surfaceTint = Color(0xFF204BB8),
    surfaceBright = Color(0xFFF9FBFF),
    surfaceDim = Color(0xFFD9E2EF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F7FC),
    surfaceContainer = Color(0xFFEAF0F8),
    surfaceContainerHigh = Color(0xFFE5ECF6),
    surfaceContainerHighest = Color(0xFFDDE7F3),
    inverseSurface = Color(0xFF22334E),
    inverseOnSurface = Color(0xFFEFF5FF),
    outline = Color(0xFF657793),
    outlineVariant = Color(0xFFC9D5E6),
    error = Color(0xFFA62942),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE3E8),
    onErrorContainer = Color(0xFF65172A),
)

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFADC4FF),
    onPrimary = Color(0xFF112D64),
    primaryContainer = Color(0xFF213D78),
    onPrimaryContainer = Color(0xFFDEE8FF),
    inversePrimary = Color(0xFF204BB8),
    secondary = Color(0xFFB7C9E1),
    onSecondary = Color(0xFF20364F),
    secondaryContainer = Color(0xFF2A3E59),
    onSecondaryContainer = Color(0xFFDCE9FA),
    tertiary = Color(0xFF9ADAC5),
    onTertiary = Color(0xFF113D31),
    tertiaryContainer = Color(0xFF244A40),
    onTertiaryContainer = Color(0xFFBEF0DE),
    background = Color(0xFF101826),
    onBackground = Color(0xFFE9F0FB),
    surface = Color(0xFF171F2E),
    onSurface = Color(0xFFE9F0FB),
    surfaceVariant = Color(0xFF26364D),
    onSurfaceVariant = Color(0xFFB4C2D8),
    surfaceTint = Color(0xFFADC4FF),
    surfaceBright = Color(0xFF324159),
    surfaceDim = Color(0xFF101826),
    surfaceContainerLowest = Color(0xFF0C1421),
    surfaceContainerLow = Color(0xFF171F2E),
    surfaceContainer = Color(0xFF1D293B),
    surfaceContainerHigh = Color(0xFF253247),
    surfaceContainerHighest = Color(0xFF2E3C53),
    inverseSurface = Color(0xFFE6EFFC),
    inverseOnSurface = Color(0xFF23324B),
    outline = Color(0xFF8295B0),
    outlineVariant = Color(0xFF40526B),
    error = Color(0xFFFFB5C1),
    onError = Color(0xFF621A2A),
    errorContainer = Color(0xFF702337),
    onErrorContainer = Color(0xFFFFDBE2),
)

private val FitnessTypography = Typography(
    displayMedium = textStyle(46, 54, FontWeight.Bold),
    displaySmall = textStyle(40, 48, FontWeight.Bold),
    headlineLarge = textStyle(32, 40, FontWeight.Bold),
    headlineMedium = textStyle(27, 35, FontWeight.Bold),
    headlineSmall = textStyle(23, 30, FontWeight.SemiBold),
    titleLarge = textStyle(21, 28, FontWeight.SemiBold),
    titleMedium = textStyle(17, 24, FontWeight.SemiBold),
    titleSmall = textStyle(15, 22, FontWeight.SemiBold),
    bodyLarge = textStyle(16, 24, FontWeight.Normal),
    bodyMedium = textStyle(14, 21, FontWeight.Normal),
    bodySmall = textStyle(12, 18, FontWeight.Normal),
    labelLarge = textStyle(14, 20, FontWeight.SemiBold),
    labelMedium = textStyle(12, 17, FontWeight.Medium),
    labelSmall = textStyle(11, 16, FontWeight.Medium),
)

private fun textStyle(size: Int, lineHeight: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
)

private val FitnessShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
internal fun FitnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        typography = FitnessTypography,
        shapes = FitnessShapes,
        content = content,
    )
}
