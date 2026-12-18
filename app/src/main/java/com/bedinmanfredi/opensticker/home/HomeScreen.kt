package com.bedinmanfredi.opensticker.home

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.preview.NewStickerActivity
import com.bedinmanfredi.opensticker.preview.PreviewActivity
import com.bedinmanfredi.opensticker.recording.ProjectionRequestActivity
import com.bedinmanfredi.opensticker.settings.SettingsActivity
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.IconAction
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.SecondaryButton
import com.bedinmanfredi.opensticker.ui.components.SectionHeader
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Spacing
import java.io.File

/**
 * The "Record" section: starting a recording, or a sticker from a file. [recordButtonModifier] and
 * [galleryButtonModifier] let the main screen observe the two buttons for the tour.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    loadThumbnail: (File) -> Bitmap?,
    onRequestNotifications: () -> Unit,
    recordButtonModifier: Modifier = Modifier,
    galleryButtonModifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    Column(Modifier.fillMaxSize().padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(colors.primary, AppShapes.button))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.app_name),
                style = AppType.headline.copy(fontSize = 24.sp),
                color = colors.onBackground,
                modifier = Modifier.weight(1f)
            )
            IconAction(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.home_settings),
                onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }
            )
        }

        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Spacing.l, Alignment.CenterVertically)
        ) {
            Column {
                Text(
                    stringResource(R.string.home_headline_first),
                    style = AppType.display,
                    color = colors.onBackground
                )
                Text(stringResource(R.string.home_headline_second), style = AppType.display, color = colors.accent)
            }
            PrimaryButton(
                text = stringResource(R.string.home_record_area),
                onClick = { context.startActivity(Intent(context, ProjectionRequestActivity::class.java)) },
                modifier = recordButtonModifier,
                enabled = state.overlayGranted,
                showRecordingDot = state.overlayGranted
            )
            Text(
                stringResource(R.string.home_tile_hint),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
            SecondaryButton(
                text = stringResource(R.string.home_from_gallery),
                onClick = { context.startActivity(Intent(context, NewStickerActivity::class.java)) },
                modifier = galleryButtonModifier
            )
            Text(
                stringResource(R.string.home_from_gallery_hint),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        if (!state.overlayGranted) {
            SetupCard(
                text = stringResource(R.string.home_overlay_permission_text),
                action = stringResource(R.string.common_grant),
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    )
                }
            )
        }
        if (!state.notificationsGranted) {
            SetupCard(
                text = stringResource(R.string.home_notifications_text),
                action = stringResource(R.string.common_allow),
                onClick = onRequestNotifications
            )
        }

        state.lastRecording?.let { recording ->
            val open = {
                context.startActivity(
                    Intent(context, PreviewActivity::class.java)
                        .putExtra(PreviewActivity.EXTRA_PATH, recording.file.path)
                )
            }
            AppCard(onClick = open) {
                SectionHeader(title = stringResource(R.string.home_last_recording))
                RecordingRow(recording, loadThumbnail) {
                    TextAction(text = stringResource(R.string.common_open), onClick = open)
                }
            }
        }
    }
}

@Composable
private fun SetupCard(text: String, action: String, onClick: () -> Unit) {
    AppCard {
        Text(text, style = AppType.bodySmall, color = AppTheme.colors.onSurfaceVariant)
        TextAction(text = action, onClick = onClick)
    }
}
