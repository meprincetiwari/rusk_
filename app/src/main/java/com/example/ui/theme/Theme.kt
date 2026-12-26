package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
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
    accentStyle: String = "sage",
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val baseColors = when {
        themeMode == ThemeMode.AMOLED -> RuskAmoledColorScheme
        useDark -> RuskAmoledColorScheme
        else -> RuskLightColorScheme
    }
    val accent = ruskAccent(accentStyle, useDark)
    val onAccent = if (useDark) Color.Black else Color.White
    // Keep true black in dark mode and tint elevated surfaces, borders and controls.
    fun tint(color: Color, amount: Float): Color =
        androidx.compose.ui.graphics.lerp(color, accent, amount)
    val container = tint(baseColors.surface, if (useDark) 0.24f else 0.14f)
    val colors = baseColors.copy(
        primary = accent, onPrimary = onAccent,
        secondary = accent, onSecondary = onAccent,
        tertiary = accent, onTertiary = onAccent,
        primaryContainer = container, onPrimaryContainer = baseColors.onSurface,
        secondaryContainer = container, onSecondaryContainer = baseColors.onSurface,
        tertiaryContainer = container, onTertiaryContainer = baseColors.onSurface,
        background = if (useDark) baseColors.background else tint(baseColors.background, 0.025f),
        surface = tint(baseColors.surface, 0.035f),
        surfaceVariant = tint(baseColors.surfaceVariant, 0.08f),
        surfaceContainerLowest = tint(baseColors.surfaceContainerLowest, 0.02f),
        surfaceContainerLow = tint(baseColors.surfaceContainerLow, 0.035f),
        surfaceContainer = tint(baseColors.surfaceContainer, 0.05f),
        surfaceContainerHigh = tint(baseColors.surfaceContainerHigh, 0.07f),
        surfaceContainerHighest = tint(baseColors.surfaceContainerHighest, 0.09f),
        surfaceTint = accent,
        outline = tint(baseColors.outline, 0.10f),
        outlineVariant = tint(baseColors.outlineVariant, 0.07f),
        inversePrimary = ruskAccent(accentStyle, !useDark)
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalFolderColor provides ruskAccent(accentStyle, useDark)) {
        MaterialTheme(colorScheme = colors, typography = Typography, shapes = RuskShapes, content = content)
    }
}

// High-contrast accent pairs for light and dark backgrounds.
fun ruskAccent(style: String, dark: Boolean): Color = when (style) {
    "slate" -> if (dark) Color(0xFFB5C0CC) else Color(0xFF475569)
    "ocean" -> if (dark) Color(0xFF8CBDF0) else Color(0xFF235B92)
    "bronze" -> if (dark) Color(0xFFE4B382) else Color(0xFF855022)
    "iris" -> if (dark) Color(0xFFC2B2EE) else Color(0xFF665098)
    "rose" -> if (dark) Color(0xFFE9A6B6) else Color(0xFF923F59)
    else -> if (dark) RuskDarkAccent else RuskLightAccent
}

val LocalFolderColor = androidx.compose.runtime.staticCompositionLocalOf { Color(0xFF8F9BAA) }
