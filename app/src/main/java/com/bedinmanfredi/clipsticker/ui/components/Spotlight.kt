package com.bedinmanfredi.clipsticker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing

/**
 * One step of a guided tour: dims the screen, leaves [target] lit with a ring and shows a card
 * explaining it. [target] is in root coordinates (use `boundsInRoot()`), so place this composable
 * in a box that fills the whole screen.
 */
@Composable
fun SpotlightOverlay(
    target: Rect?,
    title: String,
    text: String,
    counter: String,
    nextLabel: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    skipLabel: String? = null,
    onSkip: () -> Unit = {},
) {
    val colors = ClipTheme.colors
    val density = LocalDensity.current
    val ringColor = colors.accent
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Swallow every touch: the screen below is not usable during the tour.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val inset = with(density) { 6.dp.toPx() }
        val radius = with(density) { 12.dp.toPx() }
        val ringWidth = with(density) { 3.dp.toPx() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha = 0.72f))
            if (target != null) {
                val lit = target.inflate(inset)
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(lit.left, lit.top),
                    size = Size(lit.width, lit.height),
                    cornerRadius = CornerRadius(radius),
                    blendMode = BlendMode.Clear,
                )
                drawRoundRect(
                    color = ringColor,
                    topLeft = Offset(lit.left, lit.top),
                    size = Size(lit.width, lit.height),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(ringWidth),
                )
            }
        }

        var cardHeight by remember { mutableIntStateOf(0) }
        val screenHeight = constraints.maxHeight
        val gap = with(density) { 20.dp.roundToPx() }
        val margin = with(density) { 48.dp.roundToPx() }
        val cardTop = when {
            target == null -> (screenHeight - cardHeight) / 2
            target.bottom + gap + cardHeight <= screenHeight - margin -> target.bottom.toInt() + gap
            else -> target.top.toInt() - gap - cardHeight
        }.coerceIn(margin, (screenHeight - cardHeight - margin).coerceAtLeast(margin))

        ClipCard(
            modifier = Modifier
                .padding(horizontal = Spacing.l)
                .offset { IntOffset(0, cardTop) }
                .onSizeChanged { cardHeight = it.height },
        ) {
            Text(title, style = ClipType.title, color = colors.onBackground)
            Text(text, style = ClipType.bodySmall, color = colors.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    counter,
                    style = ClipType.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (skipLabel != null) TextAction(text = skipLabel, onClick = onSkip)
                PrimaryButton(text = nextLabel, onClick = onNext, compact = true)
            }
        }
    }
}
