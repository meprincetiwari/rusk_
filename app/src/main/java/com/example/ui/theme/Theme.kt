package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.core.ThemeMode

private val RuskDarkColorScheme = darkColorScheme(
    primary = RuskDarkAccent,
    onPrimary = RuskDarkOnAccent,
    primaryContainer = RuskDarkAccentContainer,
    onPrimaryContainer = RuskDarkTextPrimary,
    secondary = RuskDarkAccent,
    onSecondary = RuskDarkOnAccent,
    secondaryContainer = RuskDarkElevated,
    onSecondaryContainer = RuskDarkTextPrimary,
    background = RuskDarkBackground,
    onBackground = RuskDarkTextPrimary,
    surface = RuskDarkSurface,
    onSurface = RuskDarkTextPrimary,
    surfaceVariant = RuskDarkElevated,
    onSurfaceVariant = RuskDarkTextSecondary,
    surfaceContainerLowest = RuskDarkBackground,
    surfaceContainerLow = RuskDarkSurface,
    surfaceContainer = RuskDarkSurface,
    surfaceContainerHigh = RuskDarkElevated,
    surfaceContainerHighest = RuskDarkElevated,
    outline = RuskDarkBorder,
    outlineVariant = RuskDarkBorder,
    error = RuskDarkError,
    onError = RuskDarkOnError,
    errorContainer = RuskDarkErrorContainer,
    onErrorContainer = RuskDarkTextPrimary
)

private val RuskAmoledColorScheme = RuskDarkColorScheme.copy(
    background = RuskAmoledBackground,
    surface = RuskAmoledSurface,
    surfaceVariant = RuskAmoledElevated,
    surfaceContainerLowest = RuskAmoledBackground,
    surfaceContainerLow = RuskAmoledSurface,
    surfaceContainer = RuskAmoledSurface,
    surfaceContainerHigh = RuskAmoledElevated,
    surfaceContainerHighest = RuskAmoledElevated,
    outline = RuskAmoledBorder,
    outlineVariant = RuskAmoledBorder
)

private val RuskLightColorScheme = lightColorScheme(
    primary = RuskLightAccent,
    onPrimary = RuskLightOnAccent,
    primaryContainer = RuskLightAccentContainer,
    onPrimaryContainer = RuskLightTextPrimary,
    secondary = RuskLightAccent,
    onSecondary = RuskLightOnAccent,
    secondaryContainer = RuskLightElevated,
    onSecondaryContainer = RuskLightTextPrimary,
    background = RuskLightBackground,
    onBackground = RuskLightTextPrimary,
    surface = RuskLightSurface,
    onSurface = RuskLightTextPrimary,
    surfaceVariant = RuskLightElevated,
    onSurfaceVariant = RuskLightTextSecondary,
    surfaceContainerLowest = RuskLightSurface,
    surfaceContainerLow = RuskLightBackground,
    surfaceContainer = RuskLightSurface,
    surfaceContainerHigh = RuskLightElevated,
    surfaceContainerHighest = RuskLightElevated,
    outline = RuskLightBorder,
    outlineVariant = RuskLightBorder,
    error = RuskLightError,
    onError = RuskLightOnError,
    errorContainer = RuskLightErrorContainer,
    onErrorContainer = RuskLightTextPrimary
)

// Crisp, low-radius utilitarian shapes (no overly rounded AI cards)
val RuskShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp)
)

@Composable
fun RuskTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val colors = when {
        themeMode == ThemeMode.AMOLED -> RuskAmoledColorScheme
        useDark -> RuskDarkColorScheme
        else -> RuskLightColorScheme
    }
    MaterialTheme(
        colorScheme = colors,
        typography = Typography,
        shapes = RuskShapes,
        content = content
    )
}
