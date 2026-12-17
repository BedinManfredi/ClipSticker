package com.bedinmanfredi.clipsticker.preview

import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.sticker.StickerMaker
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.UiText
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.IconAction
import com.bedinmanfredi.clipsticker.ui.components.PrimaryButton
import com.bedinmanfredi.clipsticker.ui.components.ProgressBar
import com.bedinmanfredi.clipsticker.ui.components.ScreenHeader
import com.bedinmanfredi.clipsticker.ui.components.SecondaryButton
import com.bedinmanfredi.clipsticker.ui.components.SectionHeader
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import kotlinx.coroutines.delay

@Composable
private fun seconds(ms: Long): String = stringResource(R.string.format_seconds, ms / 1000f)

@Composable
fun PreviewScreen(onBack: () -> Unit, viewModel: PreviewViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var videoView by remember { mutableStateOf<VideoView?>(null) }

    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            viewModel.onWhatsAppResult(result.resultCode, result.data)
        }

    // Playback loops over the section chosen for the sticker.
    LaunchedEffect(state.startMs, state.windowMs, videoView) {
        val view = videoView ?: return@LaunchedEffect
        val start = state.startMs.toInt()
        view.seekTo(start)
        view.start()
        while (true) {
            delay(100)
            val position = view.currentPosition
            if (position >= start + state.windowMs || position < start - 300) view.seekTo(start)
        }
    }

    Scaffold(containerColor = colors.background) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            ScreenHeader(title = stringResource(R.string.preview_title), onBack = onBack) {
                IconAction(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.preview_delete),
                    onClick = {
                        viewModel.deleteRecording()
                        onBack()
                    },
                )
            }

            Box(
                Modifier.fillMaxWidth().height(300.dp).clip(ClipShapes.card).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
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

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = stringResource(R.string.preview_range_title),
                    trailing = stringResource(R.string.preview_range_max, seconds(StickerMaker.MAX_DURATION_MS)),
                )
                RangeStrip(
                    durationMs = state.durationMs,
                    windowMs = state.windowMs,
                    startMs = state.startMs,
                    enabled = !state.busy && state.maxStartMs > 0,
                    onStartChange = viewModel::setStart,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(
                            R.string.preview_range,
                            seconds(state.startMs),
                            seconds(state.startMs + state.windowMs),
                        ),
                        style = ClipType.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.preview_recording_length, seconds(state.durationMs)),
                        style = ClipType.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(
                        if (state.maxStartMs > 0) R.string.preview_range_hint else R.string.preview_range_whole,
                    ),
                    style = ClipType.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            if (state.busy) ProgressBar(progress = state.progress)

            state.message?.let { message ->
                ClipCard {
                    Text(message.resolve(), style = ClipType.bodySmall, color = colors.onBackground)
                    state.packToAdd?.let { pack ->
                        TextAction(
                            text = stringResource(R.string.common_add_to_whatsapp),
                            onClick = {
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
                            },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PrimaryButton(
                    text = stringResource(R.string.preview_create_sticker),
                    onClick = viewModel::generateSticker,
                    enabled = !state.busy,
                )
                SecondaryButton(
                    text = stringResource(R.string.preview_save_video),
                    onClick = viewModel::saveVideo,
                    enabled = !state.busy,
                )
            }
        }
    }
}

/** The recording as a strip, with a draggable window marking the section used for the sticker. */
@Composable
private fun RangeStrip(
    durationMs: Long,
    windowMs: Long,
    startMs: Long,
    enabled: Boolean,
    onStartChange: (Long) -> Unit,
) {
    val colors = ClipTheme.colors
    val currentStart by rememberUpdatedState(startMs)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(56.dp).clip(ClipShapes.button).background(colors.outline),
    ) {
        if (durationMs <= 0L) return@BoxWithConstraints
        val widthPx = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val windowWidth = with(density) { (widthPx * windowMs / durationMs).toDp() }
        val windowOffset = with(density) { (widthPx * startMs / durationMs).toDp() }
        Box(
            Modifier
                .offset(x = windowOffset)
                .width(windowWidth)
                .fillMaxHeight()
                .background(colors.primary.copy(alpha = 0.18f), ClipShapes.button)
                .border(3.dp, colors.primary, ClipShapes.button),
        )
        if (enabled) {
            Box(
                Modifier.fillMaxSize().pointerInput(durationMs, widthPx) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        onStartChange(currentStart + (dragAmount / widthPx * durationMs).toLong())
                    }
                },
            )
        }
    }
}
