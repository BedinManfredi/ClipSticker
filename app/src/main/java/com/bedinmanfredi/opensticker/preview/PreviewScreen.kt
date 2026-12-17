package com.bedinmanfredi.opensticker.preview

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.packs.PackActivity
import com.bedinmanfredi.opensticker.recordings.DeleteRecordingDialog
import com.bedinmanfredi.opensticker.sticker.StickerMaker
import com.bedinmanfredi.opensticker.sticker.StickerPackRepository
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.FileImage
import com.bedinmanfredi.opensticker.ui.components.IconAction
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.ProgressBar
import com.bedinmanfredi.opensticker.ui.components.ScreenHeader
import com.bedinmanfredi.opensticker.ui.components.SecondaryButton
import com.bedinmanfredi.opensticker.ui.components.SectionHeader
import com.bedinmanfredi.opensticker.ui.components.SegmentedControl
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.components.TextFieldDialog
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
private fun seconds(ms: Long): String = stringResource(R.string.format_seconds, ms / 1000f)

@Composable
fun PreviewScreen(onBack: () -> Unit, viewModel: PreviewViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var videoView by remember { mutableStateOf<VideoView?>(null) }

    // Where the playback is, for the cursor on the strip.
    var positionMs by remember { mutableLongStateOf(0L) }
    var confirmDelete by remember { mutableStateOf(false) }
    var namingPack by remember { mutableStateOf(false) }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    // Once the sticker exists there is nothing left to do here: on to the pack that holds it.
    LaunchedEffect(state.createdIn) {
        val pack = state.createdIn ?: return@LaunchedEffect
        val added = if (state.soundLost) R.string.preview_sticker_added_silent else R.string.preview_sticker_added
        Toast.makeText(context, context.getString(added, pack.name), Toast.LENGTH_LONG).show()
        context.startActivity(Intent(context, PackActivity::class.java).putExtra(PackActivity.EXTRA_PACK_ID, pack.id))
        onBack()
    }

    // Playback loops over the section chosen for the sticker.
    LaunchedEffect(state.startMs, state.windowMs, videoView) {
        val view = videoView ?: return@LaunchedEffect
        val start = state.startMs.toInt()
        view.seekTo(start)
        view.start()
        while (true) {
            delay(50)
            val position = view.currentPosition
            positionMs = position.toLong()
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
            verticalArrangement = Arrangement.spacedBy(Spacing.l)
        ) {
            ScreenHeader(title = stringResource(R.string.preview_title), onBack = onBack) {
                IconAction(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.preview_delete),
                    onClick = { confirmDelete = true }
                )
            }

            if (state.isPhoto) {
                FileImage(
                    file = viewModel.file,
                    loader = viewModel::photo,
                    modifier = Modifier.fillMaxWidth().height(300.dp)
                )
            } else {
                PreviewVideo(viewModel.file.path, audible = state.waveform != null && state.soundOn) { videoView = it }
            }

            if (!state.isPhoto) {
                SectionRange(state, viewModel, positionMs)
            }

            if (state.busy) ProgressBar(progress = state.progress)

            state.message?.let { message ->
                AppCard { Text(message.resolve(), style = AppType.bodySmall, color = colors.onBackground) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PrimaryButton(
                    text = stringResource(R.string.preview_create_sticker),
                    onClick = viewModel::choosePack,
                    enabled = !state.busy
                )
                SecondaryButton(
                    text = stringResource(
                        if (state.isPhoto) R.string.preview_save_photo else R.string.preview_save_video
                    ),
                    onClick = viewModel::saveVideo,
                    enabled = !state.busy
                )
            }
        }
    }

    if (confirmDelete) {
        DeleteRecordingDialog(
            hasGalleryCopy = remember { viewModel.hasGalleryCopy() },
            onDelete = { alsoFromGallery ->
                confirmDelete = false
                viewModel.deleteRecording(alsoFromGallery)
            },
            onDismiss = { confirmDelete = false }
        )
    }

    val choices = state.packChoices
    if (choices != null && !namingPack) {
        PackChooserSheet(
            choices = choices,
            selectedId = state.selectedPackId,
            onSelect = viewModel::selectPack,
            onNewPack = { namingPack = true },
            onConfirm = viewModel::generateSticker,
            onDismiss = viewModel::dismissPackChoice
        )
    }
    if (namingPack) {
        TextFieldDialog(
            title = stringResource(R.string.packs_new),
            initialValue = "",
            placeholder = stringResource(R.string.packs_name_hint),
            maxLength = StickerPackRepository.MAX_NAME_LENGTH,
            confirmLabel = stringResource(R.string.packs_create),
            onConfirm = { name ->
                viewModel.createPack(name)
                namingPack = false
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { namingPack = false }
        )
    }
}

@Composable
private fun PreviewVideo(path: String, audible: Boolean, onReady: (VideoView) -> Unit) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    val currentAudible by rememberUpdatedState(audible)
    // The preview sounds like the sticker will: silent when its sound is off.
    LaunchedEffect(audible, player) {
        try {
            player?.setVolume(if (audible) 1f else 0f, if (audible) 1f else 0f)
        } catch (_: IllegalStateException) {
            // The player was released in the meantime.
        }
    }
    Box(
        Modifier.fillMaxWidth().height(300.dp).clip(AppShapes.card).background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { viewContext ->
                VideoView(viewContext).apply {
                    setVideoPath(path)
                    setOnPreparedListener { prepared ->
                        prepared.isLooping = true
                        val volume = if (currentAudible) 1f else 0f
                        prepared.setVolume(volume, volume)
                        player = prepared
                        start()
                    }
                    onReady(this)
                }
            },
            onRelease = {
                player = null
                it.stopPlayback()
            }
        )
    }
}

/** The section of the recording used for the sticker: mode, strip and explanations. */
@Composable
private fun SectionRange(state: PreviewUiState, viewModel: PreviewViewModel, positionMs: Long) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = stringResource(R.string.preview_range_title),
            trailing = stringResource(R.string.preview_range_max, seconds(StickerMaker.MAX_DURATION_MS))
        )
        val loopMs = state.loopMs
        if (loopMs != null) {
            SegmentedControl(
                options = listOf(
                    RangeMode.ONE_LOOP to stringResource(R.string.preview_mode_loop),
                    RangeMode.FREE to stringResource(R.string.preview_mode_free)
                ),
                selected = state.mode,
                onSelect = viewModel::setMode
            )
        }
        RangeStrip(
            durationMs = state.durationMs,
            windowMs = state.windowMs,
            startMs = state.startMs,
            positionMs = positionMs,
            frames = state.stripFrames,
            enabled = !state.busy,
            onRangeChange = viewModel::setRange
        )
        val waveform = state.waveform
        if (waveform != null) {
            SoundTrack(
                waveform = waveform,
                soundOn = state.soundOn,
                startFraction = state.startMs.toFloat() / state.durationMs.coerceAtLeast(1L),
                endFraction = (state.startMs + state.windowMs).toFloat() / state.durationMs.coerceAtLeast(1L),
                enabled = !state.busy,
                onToggle = viewModel::toggleSound
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(
                    R.string.preview_range,
                    seconds(state.startMs),
                    seconds(state.startMs + state.windowMs)
                ),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
            Text(
                stringResource(R.string.preview_recording_length, seconds(state.durationMs)),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        Text(
            if (loopMs != null && state.mode == RangeMode.ONE_LOOP) {
                stringResource(R.string.preview_loop_hint, seconds(loopMs))
            } else {
                stringResource(
                    if (state.maxStartMs > 0) R.string.preview_range_hint else R.string.preview_range_whole
                )
            },
            style = AppType.bodySmall,
            color = colors.onSurfaceVariant
        )
    }
}

/** Bottom sheet asking which pack receives the new sticker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackChooserSheet(
    choices: List<PackChoice>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onNewPack: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = AppShapes.card,
        containerColor = colors.surface,
        contentColor = colors.onBackground,
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.s)
        ) {
            SectionHeader(title = stringResource(R.string.chooser_title))
            if (choices.none { !it.full }) {
                Text(
                    stringResource(R.string.chooser_none),
                    style = AppType.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            choices.forEach { choice ->
                val selected = choice.pack.id == selectedId
                val border = if (selected) colors.accent else colors.outline
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(AppShapes.button)
                        .border(if (selected) 2.dp else 1.dp, border, AppShapes.button)
                        .clickable(enabled = !choice.full) { onSelect(choice.pack.id) }
                        .padding(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            choice.pack.name,
                            style = AppType.title,
                            color = if (choice.full) colors.onSurfaceVariant else colors.onBackground
                        )
                        Text(
                            if (choice.full) {
                                stringResource(R.string.chooser_full)
                            } else {
                                stringResource(
                                    R.string.chooser_count,
                                    choice.count,
                                    StickerPackRepository.MAX_PER_PACK
                                )
                            },
                            style = AppType.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Box(
                        Modifier.size(20.dp).border(2.dp, border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Box(Modifier.size(10.dp).background(colors.accent, CircleShape))
                    }
                }
            }
            TextAction(text = stringResource(R.string.packs_new), onClick = onNewPack)
            PrimaryButton(
                text = stringResource(R.string.preview_create_sticker),
                onClick = onConfirm,
                enabled = selectedId != null
            )
        }
    }
}

/**
 * The recording as a strip of frames, with a window marking the section used for the sticker.
 * The window is dragged to move it, and stretched from the two handles on its sides. A cursor
 * shows where the playback is.
 */
@Composable
private fun RangeStrip(
    durationMs: Long,
    windowMs: Long,
    startMs: Long,
    positionMs: Long,
    frames: List<Bitmap>,
    enabled: Boolean,
    onRangeChange: (startMs: Long, endMs: Long) -> Unit
) {
    val colors = AppTheme.colors
    val currentStart by rememberUpdatedState(startMs)
    val currentWindow by rememberUpdatedState(windowMs)
    val handleWidth = 16.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(64.dp).clip(AppShapes.button).background(colors.outline)
    ) {
        if (durationMs <= 0L) return@BoxWithConstraints
        val widthPx = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val windowWidth = with(density) { (widthPx * windowMs / durationMs).toDp() }
        val windowOffset = with(density) { (widthPx * startMs / durationMs).toDp() }
        val handleReachPx = with(density) { 28.dp.toPx() }

        Row(Modifier.fillMaxSize()) {
            frames.forEach { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        // What is left out of the sticker is dimmed.
        Box(Modifier.width(windowOffset).fillMaxHeight().background(colors.background.copy(alpha = 0.65f)))
        Box(
            Modifier
                .offset(x = windowOffset + windowWidth)
                .fillMaxSize()
                .background(colors.background.copy(alpha = 0.65f))
        )
        Box(
            Modifier
                .offset(x = windowOffset)
                .width(windowWidth)
                .fillMaxHeight()
                .border(3.dp, colors.primary, AppShapes.button)
        ) {
            if (enabled) {
                RangeHandle(Modifier.align(Alignment.CenterStart).width(handleWidth))
                RangeHandle(Modifier.align(Alignment.CenterEnd).width(handleWidth))
            }
        }
        // Playback cursor: the same blue as the handles, with a light edge so it shows on any frame.
        val cursorMs = positionMs.coerceIn(startMs, startMs + windowMs)
        val cursorOffset = with(density) { (widthPx * cursorMs / durationMs).toDp() }
        Box(
            Modifier
                .offset(x = cursorOffset - 2.5.dp)
                .width(5.dp)
                .fillMaxHeight()
                .background(colors.primary)
                .border(1.dp, colors.onPrimary)
        )
        if (enabled) {
            Box(
                Modifier.fillMaxSize().pointerInput(durationMs, widthPx) {
                    var grabbed = RangeGrab.MOVE
                    detectHorizontalDragGestures(
                        onDragStart = { position ->
                            val left = widthPx * currentStart / durationMs
                            val right = widthPx * (currentStart + currentWindow) / durationMs
                            val toLeft = abs(position.x - left)
                            val toRight = abs(position.x - right)
                            grabbed = when {
                                toLeft <= handleReachPx && toLeft <= toRight -> RangeGrab.START
                                toRight <= handleReachPx -> RangeGrab.END
                                else -> RangeGrab.MOVE
                            }
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val deltaMs = (dragAmount / widthPx * durationMs).toLong()
                        val start = currentStart
                        val end = currentStart + currentWindow
                        when (grabbed) {
                            RangeGrab.START -> onRangeChange((start + deltaMs).coerceAtLeast(0L), end)
                            RangeGrab.END -> onRangeChange(start, (end + deltaMs).coerceAtMost(durationMs))
                            RangeGrab.MOVE -> {
                                val moved = (start + deltaMs).coerceIn(
                                    0L,
                                    (durationMs - currentWindow).coerceAtLeast(0L)
                                )
                                onRangeChange(moved, moved + currentWindow)
                            }
                        }
                    }
                }
            )
        }
    }
}

private enum class RangeGrab { START, END, MOVE }

/**
 * Sound of the recording under the strip: a button that turns the sticker sound on and off, and
 * the loudness along the recording, blue where it falls inside the section of the sticker.
 */
@Composable
private fun SoundTrack(
    waveform: List<Float>,
    soundOn: Boolean,
    startFraction: Float,
    endFraction: Float,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(Sizes.minTouchTarget)
                    .clip(AppShapes.button)
                    .background(if (soundOn) colors.primary else colors.outline)
                    .clickable(
                        enabled = enabled,
                        role = Role.Switch,
                        onClickLabel = stringResource(
                            if (soundOn) R.string.preview_sound_turn_off else R.string.preview_sound_turn_on
                        ),
                        onClick = onToggle
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(if (soundOn) R.drawable.ic_sound_on else R.drawable.ic_sound_off),
                    contentDescription = stringResource(
                        if (soundOn) R.string.preview_sound_turn_off else R.string.preview_sound_turn_on
                    ),
                    modifier = Modifier.size(Sizes.icon),
                    tint = if (soundOn) colors.onPrimary else colors.onSurfaceVariant
                )
            }
            Canvas(Modifier.weight(1f).height(36.dp)) {
                val slot = size.width / waveform.size
                val barWidth = slot * 0.6f
                val smallest = 3.dp.toPx()
                waveform.forEachIndexed { index, level ->
                    val middle = (index + 0.5f) / waveform.size
                    val inside = middle >= startFraction && middle <= endFraction
                    val barHeight = (size.height * level).coerceAtLeast(smallest)
                    drawRoundRect(
                        color = if (soundOn && inside) colors.primary else colors.outline,
                        topLeft = Offset(index * slot + (slot - barWidth) / 2, (size.height - barHeight) / 2),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2)
                    )
                }
            }
        }
        Text(
            stringResource(if (soundOn) R.string.preview_sound_on_hint else R.string.preview_sound_off_hint),
            style = AppType.bodySmall,
            color = colors.onSurfaceVariant
        )
    }
}

/** Side handle of the section: a filled bar with a grip line, to show it can be pulled. */
@Composable
private fun RangeHandle(modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Box(modifier.fillMaxHeight().background(colors.primary, AppShapes.button), contentAlignment = Alignment.Center) {
        Box(Modifier.width(3.dp).height(20.dp).background(colors.onPrimary, AppShapes.button))
    }
}
