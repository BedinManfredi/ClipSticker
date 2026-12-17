package com.bedinmanfredi.clipsticker.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Spacing on an 8 dp grid (4 dp only for tiny gaps). */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
}

object ClipShapes {
    /** Cards, sheets, illustrations. */
    val card = RoundedCornerShape(12.dp)

    /** Buttons, small thumbnails, the overlay toolbar. */
    val button = RoundedCornerShape(8.dp)

    /** Dots and handles. */
    val round = CircleShape
}

object Sizes {
    val border = 1.dp
    val buttonBorder = 2.dp
    val icon = 24.dp
    val minTouchTarget = 48.dp
}

internal val MaterialShapes = Shapes(
    extraSmall = ClipShapes.button,
    small = ClipShapes.button,
    medium = ClipShapes.card,
    large = ClipShapes.card,
    extraLarge = ClipShapes.card,
)
