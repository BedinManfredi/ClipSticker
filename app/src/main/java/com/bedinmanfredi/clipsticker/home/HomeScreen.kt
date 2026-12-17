package com.bedinmanfredi.clipsticker.home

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
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.preview.PreviewActivity
import com.bedinmanfredi.clipsticker.recording.ProjectionRequestActivity
import com.bedinmanfredi.clipsticker.settings.SettingsActivity
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.IconAction
import com.bedinmanfredi.clipsticker.ui.components.PrimaryButton
import com.bedinmanfredi.clipsticker.ui.components.SectionHeader
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import java.io.File

/**
 * The "Record" section: one action, starting a recording. [recordButtonModifier] lets the main
 * screen observe the button for the tour.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    loadThumbnail: (File) -> Bitmap?,
    onRequestNotifications: () -> Unit,
    recordButtonModifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    Column(Modifier.fillMaxSize().padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(colors.primary, ClipShapes.button))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.app_name),
                style = ClipType.headline.copy(fontSize = 24.sp),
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
                    style = ClipType.display,
                    color = colors.onBackground
                )
                Text(stringResource(R.string.home_headline_second), style = ClipType.display, color = colors.accent)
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
                style = ClipType.bodySmall,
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
            ClipCard(onClick = open) {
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
    ClipCard {
        Text(text, style = ClipType.bodySmall, color = ClipTheme.colors.onSurfaceVariant)
        TextAction(text = action, onClick = onClick)
    }
}
