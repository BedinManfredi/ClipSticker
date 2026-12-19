package com.bedinmanfredi.opensticker.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** App palette. Values come from docs/design/DESIGN_TOKENS.md: never hard-code colours in screens. */
@Immutable
data class AppColors(
    /** Fill of the main button and of solid elements. */
    val primary: Color,
    val onPrimary: Color,
    /** Blue for text, links, icons and outlines (lighter in the dark theme for legibility). */
    val accent: Color,
    val primaryContainer: Color,
    val background: Color,
    val surface: Color,
    val outline: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    /** Recording state only: dot, frame, counter. */
    val recording: Color,
    /** Actions that throw something away for good ("Discard"). */
    val danger: Color
)

val LightColors = AppColors(
    primary = Color(0xFF2347FF),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF2347FF),
    primaryContainer = Color(0xFFEEF1FF),
    background = Color(0xFFFAFAF7),
    surface = Color(0xFFFFFFFF),
    outline = Color(0xFFE4E4DE),
    onBackground = Color(0xFF111111),
    onSurfaceVariant = Color(0xFF45453F),
    recording = Color(0xFFFF5A5F),
    danger = Color(0xFFC62828)
)

val DarkColors = AppColors(
    primary = Color(0xFF3D5CFF),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF8FA3FF),
    primaryContainer = Color(0xFF1B2348),
    background = Color(0xFF0F1014),
    surface = Color(0xFF181A20),
    outline = Color(0xFF2A2D36),
    onBackground = Color(0xFFF4F4F1),
    onSurfaceVariant = Color(0xFFA9ABB3),
    recording = Color(0xFFFF5A5F),
    danger = Color(0xFFFF8A80)
)

val LocalAppColors = staticCompositionLocalOf { LightColors }
