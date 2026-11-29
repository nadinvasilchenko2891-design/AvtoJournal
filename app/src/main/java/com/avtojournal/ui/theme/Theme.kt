package com.avtojournal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Фирменные цвета: белый, синий и голубой (как в первой версии). */
val Blue = Color(0xFF1565C0)
val BlueSoft = Color(0xFFDCE8FB)
val Paper = Color(0xFFF5F8FC)
val Line = Color(0xFFE3E8F0)
val Ink = Color(0xFF14213D)
val InkMuted = Color(0xFF526071)

private val Light = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = BlueSoft,
    onPrimaryContainer = Color(0xFF0A3470),
    secondary = Color(0xFF0288D1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6F2FB),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFFC2410C),
    tertiaryContainer = Color(0xFFFFF1E0),
    onTertiaryContainer = Color(0xFF5C3200),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEAF0F7),
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF9AA8BA),
    outlineVariant = Line,
    errorContainer = Color(0xFFFDE9E7),
    onErrorContainer = Color(0xFF7A1414),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9CC4FF),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0D47A1),
    onPrimaryContainer = Color(0xFFDCE8FB),
    secondary = Color(0xFF81D4FA),
    secondaryContainer = Color(0xFF1C2A3A),
    onSecondaryContainer = Color(0xFFDDE6F2),
    tertiary = Color(0xFFFFB37A),
    tertiaryContainer = Color(0xFF5C3200),
    onTertiaryContainer = Color(0xFFFFE3CC),
    background = Color(0xFF10151C),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF10151C),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF223041),
    onSurfaceVariant = Color(0xFFAAB6C5),
    surfaceContainerLowest = Color(0xFF0B0F14),
    surfaceContainerLow = Color(0xFF161C25),
    surfaceContainer = Color(0xFF19202A),
    surfaceContainerHigh = Color(0xFF1D2530),
    surfaceContainerHighest = Color(0xFF212A36),
    outlineVariant = Color(0xFF2C3846),
)

@Composable
fun AvtoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
