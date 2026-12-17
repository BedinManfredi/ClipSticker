package com.bedinmanfredi.clipsticker.preview

import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.sticker.StickerMaker
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.UiText
import kotlinx.coroutines.delay

@Composable
private fun seconds(ms: Long): String = stringResource(R.string.format_seconds, ms / 1000f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(onBack: () -> Unit, viewModel: PreviewViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var videoView by remember { mutableStateOf<VideoView?>(null) }

    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            viewModel.onWhatsAppResult(result.resultCode, result.data)
        }

    // In sticker mode playback loops only over the chosen section.
    LaunchedEffect(state.stickerMode, state.startMs, state.windowMs, videoView) {
        val view = videoView ?: return@LaunchedEffect
        if (!state.stickerMode) return@LaunchedEffect
        val start = state.startMs.toInt()
        view.seekTo(start)
        view.start()
        while (true) {
            delay(100)
            val position = view.currentPosition
            if (position >= start + state.windowMs || position < start - 300) view.seekTo(start)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.preview_title)) }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = { viewContext ->
                        VideoView(viewContext).apply {
                            setVideoPath(viewModel.file.path)
                            setOnPreparedListener { player ->
                                player.isLooping = true
                                player.setVolume(0f, 0f)
                                start()
                            }
                            videoView = this
                        }
                    },
                    onRelease = { it.stopPlayback() },
                )
            }
            Text(
                stringResource(R.string.preview_duration, seconds(state.durationMs)),
                style = MaterialTheme.typography.bodyMedium,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !state.busy, onClick = viewModel::saveVideo) {
                    Text(stringResource(R.string.preview_save_video))
                }
                OutlinedButton(enabled = !state.busy, onClick = viewModel::enterStickerMode) {
                    Text(stringResource(R.string.preview_create_sticker))
                }
            }

            if (state.stickerMode) {
                Text(
                    stringResource(R.string.preview_sticker_range_title, seconds(StickerMaker.MAX_DURATION_MS)),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.maxStartMs > 0) {
                    Slider(
                        value = state.startMs.toFloat(),
                        onValueChange = { viewModel.setStart(it.toLong()) },
                        valueRange = 0f..state.maxStartMs.toFloat(),
                        enabled = !state.busy,
                    )
                }
                Text(
                    stringResource(
                        R.string.preview_sticker_range,
                        seconds(state.startMs),
                        seconds(state.startMs + state.windowMs),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(enabled = !state.busy, onClick = viewModel::generateSticker) {
                    Text(stringResource(R.string.preview_generate_sticker))
                }
            }

            if (state.busy) {
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
            state.message?.let { Text(it.resolve(), style = MaterialTheme.typography.bodyMedium) }

            state.packToAdd?.let { pack ->
                Button(onClick = {
                    val intent = WhatsApp.addPackIntent(context, pack)
                    if (intent == null) {
                        viewModel.showMessage(UiText(R.string.common_whatsapp_not_installed))
                    } else {
                        try {
                            whatsAppLauncher.launch(intent)
                        } catch (_: Exception) {
                            viewModel.showMessage(UiText(R.string.common_whatsapp_open_failed))
                        }
                    }
                }) { Text(stringResource(R.string.common_add_to_whatsapp)) }
            }

            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.preview_close)) }
        }
    }
}
