package com.bedinmanfredi.clipsticker.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Sizes
import com.bedinmanfredi.clipsticker.ui.theme.Spacing

/** Card: surface colour, thin border, no shadow. */
@Composable
fun ClipCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.m,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ClipTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ClipShapes.card,
        color = colors.surface,
        contentColor = colors.onBackground,
        border = BorderStroke(Sizes.border, colors.outline),
    ) {
        Column(
            modifier = (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}


/** Section or card title, with an optional detail on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = ClipType.title, color = ClipTheme.colors.onBackground)
        if (trailing != null) {
            Text(
                trailing,
                style = ClipType.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = ClipTheme.colors.onSurfaceVariant,
            )
        }
    }
}

/** List row: optional thumbnail, title with detail, trailing content. */
@Composable
fun ListRow(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = ClipType.body.copy(fontWeight = FontWeight.Bold), color = ClipTheme.colors.onBackground)
            Text(detail, style = ClipType.bodySmall, color = ClipTheme.colors.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}
