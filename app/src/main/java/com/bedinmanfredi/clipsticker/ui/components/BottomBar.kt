package com.bedinmanfredi.clipsticker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Sizes
import com.bedinmanfredi.clipsticker.ui.theme.Spacing

/** One section of the bottom bar. [modifier] lets the caller observe the item (e.g. for the tour). */
class BottomBarItem(
    @DrawableRes val icon: Int,
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    val modifier: Modifier = Modifier
)

/** Bottom bar that switches between the main sections of the app. */
@Composable
fun BottomBar(items: List<BottomBarItem>, modifier: Modifier = Modifier) {
    val colors = ClipTheme.colors
    Column(modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(color = colors.outline)
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            items.forEach { item ->
                val tint = if (item.selected) colors.accent else colors.onSurfaceVariant
                Column(
                    modifier = item.modifier
                        .weight(1f)
                        .clickable(role = Role.Tab, onClick = item.onClick)
                        .padding(top = 10.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    Icon(
                        painter = painterResource(item.icon),
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.icon),
                        tint = tint
                    )
                    Text(
                        item.label,
                        style = ClipType.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                        color = tint
                    )
                }
            }
        }
    }
}
