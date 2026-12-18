package com.bedinmanfredi.opensticker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing

/** Icon-only button with a 48 dp touch target. The description is read by screen readers. */
@Composable
fun IconAction(painter: Painter, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(Sizes.minTouchTarget)) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            modifier = Modifier.size(Sizes.icon),
            tint = AppTheme.colors.onBackground
        )
    }
}

/** Header of secondary screens: back arrow, title and optional actions on the right. */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {}
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconAction(
            painter = painterResource(R.drawable.ic_back),
            contentDescription = stringResource(R.string.common_back),
            onClick = onBack
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            title,
            style = AppType.headline.copy(fontSize = 24.sp),
            color = AppTheme.colors.onBackground,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

/** Mutually exclusive options in a single row. */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background, AppShapes.button)
            .padding(Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) colors.primary else colors.background)
                    .clickable(role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                    color = if (isSelected) colors.onPrimary else colors.onBackground
                )
            }
        }
    }
}

/** Progress for any wait longer than half a second. */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier.fillMaxWidth().height(4.dp),
        color = AppTheme.colors.primary,
        trackColor = AppTheme.colors.outline
    )
}

/**
 * "Select all" with its mark, on the right: the mark sits in the same column as the marks of the
 * items below, [markEndPadding] from the right edge. Tapped when everything is selected, it
 * selects nothing.
 */
@Composable
fun SelectAllRow(allSelected: Boolean, onClick: () -> Unit, markEndPadding: Dp, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = Sizes.minTouchTarget),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .clip(AppShapes.button)
                .toggleable(value = allSelected, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(start = Spacing.s, end = markEndPadding)
                .defaultMinSize(minHeight = Sizes.minTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s)
        ) {
            Text(
                stringResource(R.string.selection_all),
                style = AppType.label.copy(fontSize = 15.sp),
                color = AppTheme.colors.onSurfaceVariant
            )
            SelectionMark(allSelected)
        }
    }
}

/** Round mark of a selectable item: empty, or filled with a tick when selected. */
@Composable
fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Box(
        modifier
            .size(Sizes.icon)
            .background(if (selected) colors.primary else colors.surface, CircleShape)
            .border(Sizes.buttonBorder, if (selected) colors.primary else colors.outline, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.onPrimary
            )
        }
    }
}
