package com.bedinmanfredi.opensticker.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.components.ListRow
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.LightColors
import com.bedinmanfredi.opensticker.ui.theme.Spacing

// The illustration mimics the real overlay, which always uses the light palette.
private val OverlayBar = Color(0xFF111111)
private val FakeVideo = Color(0xFF2B2B33)

/** Tour step that explains the selection frame on a fake capture, inside the app. */
@Composable
fun FrameDemoScreen(counter: String, onNext: () -> Unit, onSkip: () -> Unit) {
    val colors = AppTheme.colors
    DemoStep(
        counter = counter,
        title = stringResource(R.string.tour_frame_title),
        illustration = { FakeCapture() },
        onNext = onNext,
        onSkip = onSkip
    ) {
        Explanation(
            icon = { ChipIcon(R.drawable.ic_move) },
            title = stringResource(R.string.tour_frame_move_title),
            text = stringResource(R.string.tour_frame_move_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_resize) },
            title = stringResource(R.string.tour_frame_resize_title),
            text = stringResource(R.string.tour_frame_resize_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_auto) },
            title = stringResource(R.string.tour_frame_auto_title),
            text = stringResource(R.string.tour_frame_auto_text)
        )
        Explanation(
            icon = { ChipIcon(R.drawable.ic_photo) },
            title = stringResource(R.string.tour_frame_photo_title),
            text = stringResource(R.string.tour_frame_photo_text)
        )
        Explanation(
            icon = { Box(Modifier.size(16.dp).background(colors.recording, AppShapes.round)) },
            title = stringResource(R.string.tour_frame_record_title),
            text = stringResource(R.string.tour_frame_record_text)
        )
    }
}

/**
 * Full-screen tour step: a drawing of a part of the app that cannot be shown for real during the
 * tour, with what each control does listed under it.
 */
@Composable
internal fun DemoStep(
    counter: String,
    title: String,
    illustration: @Composable () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    explanations: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    Scaffold(containerColor = colors.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(Spacing.l)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.l)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(
                        stringResource(R.string.tour_label, counter),
                        style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurfaceVariant
                    )
                    Text(title, style = AppType.headline, color = colors.onBackground)
                }
                illustration()
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) { explanations() }
            }
            Spacer(Modifier.height(Spacing.m))
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PrimaryButton(text = stringResource(R.string.tour_next), onClick = onNext)
                TextAction(text = stringResource(R.string.tour_skip), onClick = onSkip)
            }
        }
    }
}

@Composable
internal fun Explanation(icon: @Composable () -> Unit, title: String, text: String) {
    ListRow(
        title = title,
        detail = text,
        leading = {
            Box(
                Modifier.size(40.dp).background(AppTheme.colors.primaryContainer, AppShapes.button),
                contentAlignment = Alignment.Center
            ) { icon() }
        }
    )
}

@Composable
internal fun ChipIcon(@DrawableRes icon: Int) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(22.dp),
        tint = AppTheme.colors.accent
    )
}

/** A drawing of the overlay on top of another app: toolbar, frame and resize handle. */
@Composable
private fun FakeCapture() {
    val colors = AppTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .background(colors.outline, AppShapes.card),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 260.dp, height = 220.dp)) {
            // Toolbar
            Row(
                Modifier.background(OverlayBar, AppShapes.button),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BarSlot { BarIcon(R.drawable.ic_move) }
                BarSlot { BarIcon(R.drawable.ic_auto) }
                BarSlot { BarIcon(R.drawable.ic_photo) }
                BarSlot { Box(Modifier.size(16.dp).background(LightColors.recording, AppShapes.round)) }
                BarSlot { BarIcon(R.drawable.ic_close) }
            }
            // Fake video with the frame around it
            Box(
                Modifier
                    .offset(y = 52.dp)
                    .size(width = 244.dp, height = 150.dp)
                    .background(FakeVideo)
                    .border(3.dp, LightColors.primary)
            )
            // Resize handle on the bottom-right corner
            Box(
                Modifier
                    .offset(x = 228.dp, y = 186.dp)
                    .size(32.dp)
                    .background(Color.White, AppShapes.round)
                    .border(1.dp, LightColors.outline, AppShapes.round),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_resize),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = OverlayBar
                )
            }
        }
    }
}

@Composable
private fun BarSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun BarIcon(@DrawableRes icon: Int) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(22.dp),
        tint = Color.White
    )
}
