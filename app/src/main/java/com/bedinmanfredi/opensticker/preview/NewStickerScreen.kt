package com.bedinmanfredi.opensticker.preview

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.ScreenHeader
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing

/** The preview before there is anything in it: the place for the video or picture, and for the sound. */
@Composable
fun NewStickerScreen(loading: Boolean, failed: Boolean, onPicked: (Uri) -> Unit, onBack: () -> Unit) {
    val colors = AppTheme.colors
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    Scaffold(containerColor = colors.background) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l)
        ) {
            ScreenHeader(title = stringResource(R.string.new_sticker_title), onBack = onBack)
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(AppShapes.card)
                    .border(Sizes.buttonBorder, colors.outline, AppShapes.card)
                    .clickable(enabled = !loading, role = Role.Button) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                verticalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_photo),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = colors.accent
                )
                Text(
                    stringResource(if (loading) R.string.new_sticker_loading else R.string.new_sticker_pick),
                    style = AppType.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.accent
                )
                Text(
                    stringResource(R.string.new_sticker_pick_detail),
                    style = AppType.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            // The sound comes after: its length and place depend on the video or the picture.
            Box(
                Modifier
                    .fillMaxWidth()
                    .border(Sizes.buttonBorder, colors.outline, AppShapes.button)
                    .padding(Spacing.m),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.preview_sound_add),
                    style = AppType.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurfaceVariant
                )
            }
            Text(
                stringResource(R.string.new_sticker_hint),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
            if (failed) {
                AppCard {
                    Text(
                        stringResource(R.string.new_sticker_failed),
                        style = AppType.bodySmall,
                        color = colors.onBackground
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            PrimaryButton(text = stringResource(R.string.preview_create_sticker), onClick = {}, enabled = false)
        }
    }
}
