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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
        intro = stringResource(R.string.tour_frame_intro),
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
            icon = { ChipIcon(R.drawable.ic_add) },
            title = stringResource(R.string.tour_frame_more_title),
            text = stringResource(R.string.tour_frame_more_text)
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
    intro: String,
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
                    Text(intro, style = AppType.body, color = colors.onSurfaceVariant)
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

/**
 * A drawing of the overlay on top of another app: two pictures, the frame on the first with its
 * move and resize handles, the second already taken with its ✕, the rest of the page darkened,
 * and the bar apart at the bottom saying that two areas go together.
 */
@Composable
private fun FakeCapture() {
    val colors = AppTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(270.dp)
            .background(colors.outline, AppShapes.card)
            .clip(AppShapes.card),
        contentAlignment = Alignment.Center
    ) {
        // Darkened page
        Box(Modifier.fillMaxSize().background(OverlayBar.copy(alpha = 0.45f)))
        Box(Modifier.size(width = 296.dp, height = 240.dp)) {
            // Move handle, on the frame's top-left corner
            Box(
                Modifier
                    .offset(y = 4.dp)
                    .size(32.dp)
                    .background(OverlayBar, AppShapes.button),
                contentAlignment = Alignment.Center
            ) {
                BarIcon(R.drawable.ic_move)
            }
            // First picture, under the frame
            Box(
                Modifier
                    .offset(y = 40.dp)
                    .size(120.dp)
                    .background(FakeVideo)
                    .border(3.dp, LightColors.primary)
            )
            // Second picture, already taken, with its ✕
            Box(
                Modifier
                    .offset(x = 160.dp, y = 40.dp)
                    .size(120.dp)
                    .background(FakeVideo)
                    .background(LightColors.primary.copy(alpha = 0.22f))
                    .border(3.dp, LightColors.primary)
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .background(LightColors.primary, AppShapes.round),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = Color.White
                    )
                }
            }
            // Resize handle on the bottom-right corner of the frame
            Box(
                Modifier
                    .offset(x = 104.dp, y = 144.dp)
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
            // The bar, apart at the bottom
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .background(OverlayBar, AppShapes.button)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    pluralStringResource(R.plurals.overlay_areas_count, 2, 2),
                    style = AppType.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = OverlayBar,
                    modifier = Modifier
                        .padding(start = 6.dp, end = 4.dp)
                        .background(Color.White, AppShapes.button)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
                BarSlot { BarIcon(R.drawable.ic_auto) }
                BarSlot { BarIcon(R.drawable.ic_add) }
                BarSlot { BarIcon(R.drawable.ic_photo) }
                BarSlot { Box(Modifier.size(16.dp).background(LightColors.recording, AppShapes.round)) }
                BarSlot { BarIcon(R.drawable.ic_close) }
            }
        }
    }
}

@Composable
private fun BarSlot(content: @Composable () -> Unit) {
    Box(Modifier.size(width = 36.dp, height = 44.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun BarIcon(@DrawableRes icon: Int) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = Color.White
    )
}
