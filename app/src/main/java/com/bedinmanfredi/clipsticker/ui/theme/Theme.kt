package com.bedinmanfredi.clipsticker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * App theme: fixed palette (no Android dynamic colours), light and dark.
 * Screens read colours from [ClipTheme.colors]; Material components get the same palette
 * through the Material colour scheme.
 */
@Composable
fun ClipTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkClipColors else LightClipColors
    CompositionLocalProvider(LocalClipColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toMaterialScheme(darkTheme),
            typography = MaterialTypography,
            shapes = MaterialShapes,
            content = content,
        )
    }
}

object ClipTheme {
    val colors: ClipColors
        @Composable
        @ReadOnlyComposable
        get() = LocalClipColors.current
}

private fun ClipColors.toMaterialScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = accent,
        secondary = accent,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = accent,
        tertiary = accent,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surface,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        outline = outline,
        outlineVariant = outline,
        error = onBackground,
        onError = background,
    )
}
