package com.bedinmanfredi.opensticker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import com.bedinmanfredi.opensticker.ui.theme.ClipShapes
import com.bedinmanfredi.opensticker.ui.theme.ClipTheme
import com.bedinmanfredi.opensticker.ui.theme.ClipType
import com.bedinmanfredi.opensticker.ui.theme.Spacing

/**
 * Pop-up with a title, a short text, one main action and a way out. With [secondaryLabel] the
 * actions are stacked, so long labels fit.
 */
@Composable
fun ClipDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {}
) {
    val colors = ClipTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        ClipCard(contentPadding = Spacing.l) {
            Text(title, style = ClipType.title, color = colors.onBackground)
            Text(text, style = ClipType.bodySmall, color = colors.onSurfaceVariant)
            if (secondaryLabel == null) {
                DialogActions(confirmLabel, onConfirm, dismissLabel, onDismiss)
            } else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PrimaryButton(text = confirmLabel, onClick = onConfirm)
                    TextAction(text = secondaryLabel, onClick = onSecondary)
                    TextAction(text = dismissLabel, onClick = onDismiss)
                }
            }
        }
    }
}

/** Pop-up that asks for one short line of text. The confirm action is disabled while it is blank. */
@Composable
fun TextFieldDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    maxLength: Int,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit
) {
    val colors = ClipTheme.colors
    var value by remember { mutableStateOf(initialValue) }
    Dialog(onDismissRequest = onDismiss) {
        ClipCard(contentPadding = Spacing.l) {
            Text(title, style = ClipType.title, color = colors.onBackground)
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(maxLength) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = ClipType.body,
                placeholder = { Text(placeholder, style = ClipType.body, color = colors.onSurfaceVariant) },
                shape = ClipShapes.button,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.outline,
                    cursorColor = colors.accent,
                    focusedTextColor = colors.onBackground,
                    unfocusedTextColor = colors.onBackground
                )
            )
            DialogActions(confirmLabel, { onConfirm(value.trim()) }, dismissLabel, onDismiss, value.isNotBlank())
        }
    }
}

@Composable
private fun DialogActions(
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextAction(text = dismissLabel, onClick = onDismiss)
        PrimaryButton(text = confirmLabel, onClick = onConfirm, enabled = confirmEnabled, compact = true)
    }
}
