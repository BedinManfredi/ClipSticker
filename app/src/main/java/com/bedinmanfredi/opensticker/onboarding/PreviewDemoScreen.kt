package com.bedinmanfredi.opensticker.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Spacing

private val FakeFrameDark = Color(0xFF2B2B33)
private val FakeFrameLight = Color(0xFF3A3A44)

/** Loudness of the fake sound track, bar by bar. */
private val FakeWaveform = listOf(
    0.3f, 0.5f, 0.8f, 0.4f, 0.6f, 1f, 0.7f, 0.35f, 0.55f, 0.9f, 0.45f, 0.65f,
    0.3f, 0.75f, 0.5f, 0.85f, 0.4f, 0.6f, 0.95f, 0.5f, 0.3f, 0.7f, 0.45f, 0.6f
)

/** Tour step that explains the preview: framing, section, one round, sound, several in a row, the buttons. */
@Composable
fun PreviewDemoScreen(counter: String, onNext: () -> Unit, onSkip: () -> Unit) {
    DemoStep(
        counter = counter,
        title = stringResource(R.string.tour_preview_title),
        intro = stringResource(R.string.tour_preview_intro),
        illustration = { FakePreview() },
        onNext = onNext,
        onSkip = onSkip
    ) {
        Explanation(
            icon = { ChipIcon(R.drawable.ic_zoom) },
            title = stringResource(R.string.tour_preview_frame_title),
            text = stringResource(R.string.tour_preview_frame_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_resize) },
            title = stringResource(R.string.tour_preview_range_title),
            text = stringResource(R.string.tour_preview_range_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_loop) },
            title = stringResource(R.string.tour_preview_loop_title),
            text = stringResource(R.string.tour_preview_loop_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_sound_on) },
            title = stringResource(R.string.tour_preview_sound_title),
            text = stringResource(R.string.tour_preview_sound_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_layers) },
            title = stringResource(R.string.tour_preview_batch_title),
            text = stringResource(R.string.tour_preview_batch_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_check) },
            title = stringResource(R.string.tour_preview_actions_title),
            text = stringResource(R.string.tour_preview_actions_text)
        )
    }
}

/**
 * A drawing of the preview: the row of areas taken together, the square of the sticker, the strip
 * with the section, the sound track with "Change sound", the main button.
 */
@Composable
private fun FakePreview() {
    val colors = AppTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface, AppShapes.card)
            .border(1.dp, colors.outline, AppShapes.card)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Areas taken together
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(32.dp).border(2.dp, colors.primary, AppShapes.button).padding(2.dp)
                    .background(FakeFrameDark, AppShapes.button)
            )
            Box(Modifier.size(32.dp).background(FakeFrameLight, AppShapes.button))
            Box(Modifier.weight(1f))
            Text(
                stringResource(R.string.preview_batch_position, 1, 2) + " · " +
                    stringResource(R.string.preview_batch_skip),
                style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurfaceVariant
            )
        }
        // The square of the sticker, with the video zoomed in it
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(130.dp)
                .clip(AppShapes.button)
                .background(colors.outline)
        ) {
            Box(Modifier.fillMaxSize().padding(top = 12.dp).background(FakeFrameDark))
            Box(Modifier.fillMaxSize().border(3.dp, colors.primary, AppShapes.button))
        }
        // Strip of frames with the section of the sticker
        Box(Modifier.fillMaxWidth().height(44.dp).clip(AppShapes.button)) {
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                repeat(8) { index ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (index % 2 == 0) FakeFrameDark else FakeFrameLight)
                    )
                }
            }
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                Box(Modifier.weight(2f).fillMaxHeight().background(colors.background.copy(alpha = 0.65f)))
                Row(
                    Modifier.weight(4f).fillMaxHeight().border(3.dp, colors.primary, AppShapes.button),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FakeHandle()
                    FakeHandle()
                }
                Box(Modifier.weight(2f).fillMaxHeight().background(colors.background.copy(alpha = 0.65f)))
            }
        }
        // Sound track
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(36.dp).background(colors.primary, AppShapes.button),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sound_on),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onPrimary
                )
            }
            Row(
                Modifier.weight(1f).height(28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                FakeWaveform.forEachIndexed { index, level ->
                    val inside = index in 6..17
                    Box(
                        Modifier
                            .weight(1f)
                            .height((28 * level).dp)
                            .background(if (inside) colors.primary else colors.outline, AppShapes.round)
                    )
                }
            }
        }
        // Change sound
        Text(
            stringResource(R.string.preview_sound_change),
            style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = colors.accent,
            modifier = Modifier
                .border(2.dp, colors.accent, AppShapes.button)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        // Main button
        Box(
            Modifier.fillMaxWidth().background(colors.primary, AppShapes.button).padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.preview_create_sticker),
                style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onPrimary
            )
        }
    }
}

@Composable
private fun FakeHandle() {
    val colors = AppTheme.colors
    Box(
        Modifier.width(12.dp).fillMaxHeight().background(colors.primary, AppShapes.button),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(2.dp).height(14.dp).background(colors.onPrimary, AppShapes.button))
    }
}
