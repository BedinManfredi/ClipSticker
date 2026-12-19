package com.bedinmanfredi.opensticker.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing

/** The main action of a screen: use only one per screen. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showRecordingDot: Boolean = false,
    compact: Boolean = false
) {
    val colors = AppTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = if (compact) {
            modifier.defaultMinSize(minHeight = Sizes.minTouchTarget)
        } else {
            modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
        },
        shape = AppShapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.outline,
            disabledContentColor = colors.onSurfaceVariant
        ),
        contentPadding = if (compact) PaddingValues(horizontal = 20.dp, vertical = 10.dp) else PaddingValues(Spacing.m)
    ) {
        if (showRecordingDot) {
            RecordingDot()
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = if (compact) AppType.label.copy(fontSize = 15.sp) else AppType.label)
    }
}

/** Alternative actions, outlined. [discard] paints it for throwing away what is on screen. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    discard: Boolean = false
) {
    val colors = AppTheme.colors
    val tint = if (discard) colors.danger else colors.accent
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = Sizes.minTouchTarget),
        shape = AppShapes.button,
        border = BorderStroke(Sizes.buttonBorder, if (enabled) tint else colors.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = tint,
            disabledContentColor = colors.onSurfaceVariant
        ),
        contentPadding = PaddingValues(12.dp)
    ) {
        Text(text, style = AppType.label.copy(fontSize = 16.sp))
    }
}

/** Minor actions, text only. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = Sizes.minTouchTarget),
        shape = AppShapes.button,
        colors = ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.accent)
    ) {
        Text(text, style = AppType.label.copy(fontSize = 15.sp))
    }
}

/** Red dot with a white ring: marks the action that starts a recording. */
@Composable
fun RecordingDot(modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Box(
        modifier = modifier.size(18.dp).background(colors.onPrimary, AppShapes.round),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(12.dp).background(colors.recording, AppShapes.round))
    }
}
