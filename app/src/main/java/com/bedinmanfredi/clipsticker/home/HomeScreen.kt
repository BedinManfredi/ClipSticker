package com.bedinmanfredi.clipsticker.home

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.preview.PreviewActivity
import com.bedinmanfredi.clipsticker.recording.ClipTileService
import com.bedinmanfredi.clipsticker.recording.ProjectionRequestActivity
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            WhatsApp.validationError(result.resultCode, result.data)?.let { reason ->
                toast(context, context.getString(R.string.common_whatsapp_rejected, reason))
            }
        }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.overlayGranted) {
                item {
                    SetupCard(
                        text = stringResource(R.string.home_overlay_permission_text),
                        action = stringResource(R.string.home_overlay_permission_action),
                    ) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    }
                }
            }
            if (!state.notificationsGranted) {
                item {
                    SetupCard(
                        text = stringResource(R.string.home_notifications_text),
                        action = stringResource(R.string.home_notifications_action),
                    ) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            item {
                Button(
                    onClick = { context.startActivity(Intent(context, ProjectionRequestActivity::class.java)) },
                    enabled = state.overlayGranted,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.home_start_recording)) }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                item {
                    OutlinedButton(onClick = { requestTile(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.home_add_tile))
                    }
                }
            } else {
                item {
                    Text(stringResource(R.string.home_add_tile_hint), style = MaterialTheme.typography.bodySmall)
                }
            }

            item { SectionTitle(stringResource(R.string.home_stickers_title)) }
            if (state.packs.isEmpty()) {
                item {
                    Text(stringResource(R.string.home_stickers_empty), style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(state.packs, key = { it.pack.id }) { packItem ->
                PackCard(packItem) {
                    val intent = WhatsApp.addPackIntent(context, packItem.pack)
                    if (intent == null) {
                        toast(context, context.getString(R.string.common_whatsapp_not_installed))
                    } else {
                        try {
                            whatsAppLauncher.launch(intent)
                        } catch (_: Exception) {
                            toast(context, context.getString(R.string.common_whatsapp_open_failed))
                        }
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.home_recordings_title)) }
            if (state.recordings.isEmpty()) {
                item {
                    Text(stringResource(R.string.home_recordings_empty), style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(state.recordings, key = { it.file.path }) { recording ->
                RecordingRow(
                    recording = recording,
                    onOpen = {
                        context.startActivity(
                            Intent(context, PreviewActivity::class.java)
                                .putExtra(PreviewActivity.EXTRA_PATH, recording.file.path),
                        )
                    },
                    onDelete = { viewModel.deleteRecording(recording.file) },
                )
            }
        }
    }
}

@Composable
private fun SetupCard(text: String, action: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun PackCard(item: PackItem, onAddToWhatsApp: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.pack.name, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.home_pack_count, item.count, StickerPackRepository.MAX_PER_PACK),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (item.count < StickerPackRepository.MIN_PER_PACK) {
                Text(
                    stringResource(
                        R.string.home_pack_missing,
                        StickerPackRepository.MIN_PER_PACK,
                        StickerPackRepository.MIN_PER_PACK - item.count,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(enabled = item.canAddToWhatsApp, onClick = onAddToWhatsApp) {
                Text(stringResource(R.string.common_add_to_whatsapp))
            }
        }
    }
}

@Composable
private fun RecordingRow(recording: RecordingItem, onOpen: () -> Unit, onDelete: () -> Unit) {
    val date = remember(recording.lastModified) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(recording.lastModified))
    }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(date, style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.format_megabytes, recording.sizeBytes / 1_048_576f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.home_recording_delete)) }
        }
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}

private fun requestTile(context: Context) {
    if (Build.VERSION.SDK_INT < 33) return
    val statusBarManager = context.getSystemService(StatusBarManager::class.java)
    statusBarManager.requestAddTileService(
        ComponentName(context, ClipTileService::class.java),
        context.getString(R.string.app_name),
        Icon.createWithResource(context, R.drawable.ic_tile),
        context.mainExecutor,
    ) { result ->
        val message = when (result) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.home_tile_added
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.home_tile_already_added
            else -> null
        }
        message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
}
