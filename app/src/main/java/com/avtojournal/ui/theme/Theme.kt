package com.avtojournal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Фирменный цвет приложения (тёмная бирюза из макета B). */
val Teal = Color(0xFF0E5C55)
val TealSoft = Color(0xFFD9EFEC)
val Sand = Color(0xFFF6F5F1)
val SandLine = Color(0xFFE7E4DD)
val Ink = Color(0xFF1C2B2A)
val InkMuted = Color(0xFF5B6664)

private val Light = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = Color(0xFF00332E),
    secondary = InkMuted,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFEDE7),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFFC2410C),
    tertiaryContainer = Color(0xFFFFF1E0),
    onTertiaryContainer = Color(0xFF5C3200),
    background = Sand,
    onBackground = Ink,
    surface = Sand,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFEDE7),
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF9AA5A3),
    outlineVariant = SandLine,
    errorContainer = Color(0xFFFDE9E7),
    onErrorContainer = Color(0xFF7A1414),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FD3C8),
    onPrimary = Color(0xFF00332E),
    primaryContainer = Color(0xFF0E5C55),
    onPrimaryContainer = Color(0xFFD9EFEC),
    secondary = Color(0xFFB6C2C0),
    secondaryContainer = Color(0xFF26302F),
    onSecondaryContainer = Color(0xFFE3E9E7),
    tertiary = Color(0xFFFFB37A),
    tertiaryContainer = Color(0xFF5C3200),
    onTertiaryContainer = Color(0xFFFFE3CC),
    background = Color(0xFF111615),
    onBackground = Color(0xFFE3E9E7),
    surface = Color(0xFF111615),
    onSurface = Color(0xFFE3E9E7),
    surfaceVariant = Color(0xFF26302F),
    onSurfaceVariant = Color(0xFFAEB9B7),
    surfaceContainerLowest = Color(0xFF0C100F),
    surfaceContainerLow = Color(0xFF181F1E),
    surfaceContainer = Color(0xFF1B2221),
    surfaceContainerHigh = Color(0xFF1F2726),
    surfaceContainerHighest = Color(0xFF232C2B),
    outlineVariant = Color(0xFF2F3A39),
)

@Composable
fun AvtoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
