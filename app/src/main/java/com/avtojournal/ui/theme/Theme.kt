package com.avtojournal.ui.theme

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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.R

/** Фирменные цвета: белый, синий и голубой. С 4.36.0 — ярче («Чистый и светлый», холст V29–V30). */
val Blue = Color(0xFF1A66E0)
val BlueSoft = Color(0xFFE3EDFF)
val Paper = Color(0xFFF2F6FC)
val Line = Color(0xFFD9E3F1)
val Ink = Color(0xFF0F1B33)
val InkMuted = Color(0xFF55657B)

private val Light = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = BlueSoft,
    onPrimaryContainer = Color(0xFF1A56BE),
    secondary = Color(0xFF0277BD),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDFF),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFFC2410C),
    tertiaryContainer = Color(0xFFFFF1E0),
    onTertiaryContainer = Color(0xFF5C3200),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE6EDF7),
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF8A9BB3),
    outlineVariant = Line,
    error = Color(0xFFB42318),
    errorContainer = Color(0xFFFDEBEA),
    onErrorContainer = Color(0xFF7A1414),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FB0FF),
    onPrimary = Color(0xFF06142B),
    primaryContainer = Color(0xFF1B3763),
    onPrimaryContainer = Color(0xFFBBD6FF),
    secondary = Color(0xFF81D4FA),
    secondaryContainer = Color(0xFF1B3763),
    onSecondaryContainer = Color(0xFFDDE6F2),
    tertiary = Color(0xFFFFB37A),
    tertiaryContainer = Color(0xFF5C3200),
    onTertiaryContainer = Color(0xFFFFE3CC),
    background = Color(0xFF0D1420),
    onBackground = Color(0xFFE6EDF7),
    surface = Color(0xFF0D1420),
    onSurface = Color(0xFFE6EDF7),
    surfaceVariant = Color(0xFF223041),
    onSurfaceVariant = Color(0xFFAAB8CC),
    surfaceContainerLowest = Color(0xFF0A0F18),
    surfaceContainerLow = Color(0xFF151E2D),
    surfaceContainer = Color(0xFF182233),
    surfaceContainerHigh = Color(0xFF1C2739),
    surfaceContainerHighest = Color(0xFF212D41),
    outlineVariant = Color(0xFF2C3A50),
)

/** Inter — чёткие цифры и кириллица на любом телефоне (tools/fonts/make_inter.sh). Редкие знаки берутся из системного шрифта. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private val base = Typography()

// Inter шире системного шрифта: межбуквенный отступ убран, размер основного текста чуть меньше — строки занимают столько же
private fun TextStyle.inter(weight: FontWeight, size: TextUnit = fontSize, spacing: TextUnit = 0.sp) =
    copy(fontFamily = Inter, fontWeight = weight, fontSize = size, letterSpacing = spacing)

private val AppType = Typography(
    displayLarge = base.displayLarge.inter(FontWeight.Bold, spacing = (-1).sp),
    displayMedium = base.displayMedium.inter(FontWeight.Bold, spacing = (-1).sp),
    displaySmall = base.displaySmall.inter(FontWeight.Bold, spacing = (-0.8).sp),
    headlineLarge = base.headlineLarge.inter(FontWeight.Bold, spacing = (-0.6).sp),
    headlineMedium = base.headlineMedium.inter(FontWeight.Bold, spacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.inter(FontWeight.Bold, spacing = (-0.5).sp),
    titleLarge = base.titleLarge.inter(FontWeight.Bold, 20.sp, (-0.3).sp),
    titleMedium = base.titleMedium.inter(FontWeight.SemiBold, 15.5.sp, (-0.1).sp),
    titleSmall = base.titleSmall.inter(FontWeight.Bold),
    bodyLarge = base.bodyLarge.inter(FontWeight.Normal, 15.5.sp),
    bodyMedium = base.bodyMedium.inter(FontWeight.Normal, 13.5.sp),
    bodySmall = base.bodySmall.inter(FontWeight.Normal),
    labelLarge = base.labelLarge.inter(FontWeight.SemiBold),
    labelMedium = base.labelMedium.inter(FontWeight.Medium),
    labelSmall = base.labelSmall.inter(FontWeight.Medium),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun AvtoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, typography = AppType, shapes = AppShapes, content = content)
}
