package com.bedinmanfredi.opensticker.ui.components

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
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing

/** Card: surface colour, thin border, no shadow. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.m,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.card,
        color = colors.surface,
        contentColor = colors.onBackground,
        border = BorderStroke(Sizes.border, colors.outline)
    ) {
        Column(
            modifier = (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** Section or card title, with an optional detail on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = AppType.title, color = AppTheme.colors.onBackground)
        if (trailing != null) {
            Text(
                trailing,
                style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = AppTheme.colors.onSurfaceVariant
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
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = AppType.body.copy(fontWeight = FontWeight.Bold), color = AppTheme.colors.onBackground)
            Text(detail, style = AppType.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}
