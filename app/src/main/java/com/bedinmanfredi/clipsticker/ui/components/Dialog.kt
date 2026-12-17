package com.bedinmanfredi.clipsticker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing

/** Pop-up with a title, a short text, one main action and an optional way out. */
@Composable
fun ClipDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit
) {
    val colors = ClipTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        ClipCard(contentPadding = Spacing.l) {
            Text(title, style = ClipType.title, color = colors.onBackground)
            Text(text, style = ClipType.bodySmall, color = colors.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextAction(text = dismissLabel, onClick = onDismiss)
                PrimaryButton(text = confirmLabel, onClick = onConfirm, compact = true)
            }
        }
    }
}
