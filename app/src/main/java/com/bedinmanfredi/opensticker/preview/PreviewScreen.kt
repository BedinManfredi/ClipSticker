package com.bedinmanfredi.opensticker.preview

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.packs.PackActivity
import com.bedinmanfredi.opensticker.recordings.DeleteRecordingDialog
import com.bedinmanfredi.opensticker.sticker.Framing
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
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
internal fun seconds(ms: Long): String = stringResource(R.string.format_seconds, ms / 1000f)

@Composable
fun PreviewScreen(onBack: () -> Unit, viewModel: PreviewViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var videoView by remember { mutableStateOf<VideoPlayback?>(null) }

    // Where the playback is, for the cursor on the strip.
    var positionMs by remember { mutableLongStateOf(0L) }
    var confirmDelete by remember { mutableStateOf(false) }
    var namingPack by remember { mutableStateOf(false) }

    // A black capture being thrown away, and the one made together with it to show next, if any.
    var discarding by remember { mutableStateOf(false) }
    var afterDiscard by remember { mutableStateOf<File?>(null) }

    /** Shows another of the recordings made together, in place of this one. */
    fun openInBatch(file: File) {
        val remaining = state.batch.filter { it.exists() }.map { it.path }.toTypedArray()
        context.startActivity(
            Intent(context, PreviewActivity::class.java)
                .putExtra(PreviewActivity.EXTRA_PATH, file.path)
                .putExtra(PreviewActivity.EXTRA_BATCH, remaining)
                .putExtra(PreviewActivity.EXTRA_FRESH, true)
        )
        onBack()
    }

    LaunchedEffect(state.deleted) {
        if (!state.deleted) return@LaunchedEffect
        // A recording deleted from a batch: the others made with it still have to be seen,
        // the next one first, otherwise the closest one before it.
        val target = if (discarding) {
            afterDiscard
        } else {
            val index = state.batch.indexOf(viewModel.file)
            state.batch.drop(index + 1).firstOrNull { it.exists() }
                ?: state.batch.take(index.coerceAtLeast(0)).lastOrNull { it.exists() }
        }
        target?.let(::openInBatch) ?: onBack()
    }

    // Once the sticker exists there is nothing left to do here: on to the pack that holds it.
    LaunchedEffect(state.createdIn) {
        val pack = state.createdIn ?: return@LaunchedEffect
        val added = if (state.soundLost) R.string.preview_sticker_added_silent else R.string.preview_sticker_added
        Toast.makeText(context, context.getString(added, pack.name), Toast.LENGTH_LONG).show()
        // Recorded together with others: on to the next one; the pack comes after the last.
        val next = state.batch.getOrNull(state.batch.indexOf(viewModel.file) + 1)
        if (next != null) {
            openInBatch(next)
        } else {
            context.startActivity(
                Intent(context, PackActivity::class.java).putExtra(PackActivity.EXTRA_PACK_ID, pack.id)
            )
            onBack()
        }
    }

    // A sound brought in by the user plays over the video (or the photo) instead of the recorded one.
    val custom = state.customSound
    val customPlayer = remember(custom?.file, custom?.durationMs) {
        custom?.let { sound ->
            try {
                MediaPlayer().apply {
                    setDataSource(sound.file.path)
                    prepare()
                }
            } catch (_: Exception) {
                null
            }
        }
    }
    DisposableEffect(customPlayer) {
        onDispose { customPlayer?.release() }
    }
    val customAudible = state.soundOn && state.mic == null
    val videoAudible = state.waveform != null && custom == null && customAudible
    val customStartMs = state.customStartMs
    val customLengthMs = state.customLengthMs
    val customOffsetMs = state.customOffsetMs

    /** Keeps the custom sound in step with the video: it plays only where it was placed. */
    fun followVideo(sinceSectionStartMs: Long) {
        val player = customPlayer ?: return
        try {
            val into = sinceSectionStartMs - customOffsetMs
            val shouldPlay = customAudible && into >= 0 && into < customLengthMs
            if (shouldPlay && !player.isPlaying) {
                player.seekTo((customStartMs + into).toInt())
                player.start()
            } else if (!shouldPlay && player.isPlaying) {
                player.pause()
            }
        } catch (_: IllegalStateException) {
            // The player was released in the meantime.
        }
    }

    fun silenceCustomSound() {
        try {
            if (customPlayer?.isPlaying == true) customPlayer.pause()
        } catch (_: IllegalStateException) {
            // The player was released in the meantime.
        }
    }

    /** Starts the custom sound again from the beginning of its piece. */
    fun restartCustomSound() {
        val player = customPlayer ?: return
        try {
            if (customAudible) {
                player.seekTo(customStartMs.toInt())
                player.start()
            } else if (player.isPlaying) {
                player.pause()
            }
        } catch (_: IllegalStateException) {
            // The player was released in the meantime.
        }
    }

    // Playback loops over the section chosen for the sticker.
    LaunchedEffect(
        state.startMs,
        state.windowMs,
        videoView,
        customPlayer,
        customStartMs,
        customLengthMs,
        customOffsetMs,
        customAudible
    ) {
        val view = videoView ?: return@LaunchedEffect
        val start = state.startMs.toInt()
        view.seekTo(start)
        view.start()
        silenceCustomSound()
        while (true) {
            delay(50)
            val position = view.currentPosition
            positionMs = position.toLong()
            if (position >= start + state.windowMs || position < start - 300) {
                view.seekTo(start)
                silenceCustomSound()
            } else {
                followVideo((position - start).toLong())
            }
        }
    }
    // A photo has no playback of its own: the sound loops by its own length.
    LaunchedEffect(state.isPhoto, customPlayer, customStartMs, customLengthMs, customAudible) {
        if (!state.isPhoto || customPlayer == null) return@LaunchedEffect
        while (true) {
            restartCustomSound()
            delay(customLengthMs.coerceAtLeast(500L))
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

            if (state.batch.isNotEmpty()) {
                BatchRow(
                    batch = state.batch,
                    current = viewModel.file,
                    loadThumbnail = viewModel::thumbnail,
                    enabled = !state.busy,
                    onOpen = ::openInBatch
                )
            }

            MediaFrame(
                framing = state.framing,
                enabled = !state.busy,
                onTransform = viewModel::transformFraming,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                if (state.isPhoto) {
                    FileImage(
                        file = viewModel.file,
                        loader = viewModel::photo,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = state.framing.zoom
                            scaleY = state.framing.zoom
                            translationX = state.framing.dx * size.width
                            translationY = state.framing.dy * size.height
                        },
                        shape = RectangleShape
                    )
                } else {
                    PreviewVideo(
                        path = viewModel.file.path,
                        audible = videoAudible,
                        framing = state.framing,
                        aspect = state.mediaAspect
                    ) { videoView = it }
                }
            }
            if (state.blackCapture) {
                val next = state.batch.getOrNull(state.batch.indexOf(viewModel.file) + 1)
                BlackCaptureNotice(
                    inBatch = next != null,
                    enabled = !state.busy && !discarding,
                    onRetry = {
                        discarding = true
                        afterDiscard = next
                        viewModel.deleteRecording(alsoFromGallery = false)
                    },
                    onKeep = viewModel::keepBlackCapture
                )
            }
            if (!state.blackCapture && !state.framing.isDefault) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.preview_framing_cut),
                        style = AppType.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextAction(
                        text = stringResource(R.string.preview_framing_reset),
                        onClick = viewModel::resetFraming,
                        enabled = !state.busy
                    )
                }
            }

            if (!state.blackCapture) {
                if (!state.isPhoto) SectionRange(state, viewModel, positionMs)
                SoundSection(state, viewModel)
            }

            if (state.busy) ProgressBar(progress = state.progress)

            state.message?.let { message ->
                AppCard { Text(message.resolve(), style = AppType.bodySmall, color = colors.onBackground) }
            }

            if (!state.blackCapture) {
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

/**
 * The recordings made together (several areas at once): which one is on show, a tap to go to
 * another, and "Skip" to move on without making a sticker of this one.
 */
/** In place of the usual controls when a capture came out all black. */
@Composable
private fun BlackCaptureNotice(inBatch: Boolean, enabled: Boolean, onRetry: () -> Unit, onKeep: () -> Unit) {
    val colors = AppTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .background(colors.primaryContainer)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(stringResource(R.string.preview_black_title), style = AppType.title, color = colors.onBackground)
        Text(stringResource(R.string.preview_black_text), style = AppType.bodySmall, color = colors.onSurfaceVariant)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        PrimaryButton(
            text = stringResource(if (inBatch) R.string.preview_black_discard else R.string.preview_black_retry),
            onClick = onRetry,
            enabled = enabled
        )
        TextAction(
            text = stringResource(R.string.preview_black_keep),
            onClick = onKeep,
            enabled = enabled,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun BatchRow(
    batch: List<File>,
    current: File,
    loadThumbnail: (File) -> Bitmap?,
    enabled: Boolean,
    onOpen: (File) -> Unit
) {
    val colors = AppTheme.colors
    val index = batch.indexOf(current)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        batch.forEach { file ->
            val isCurrent = file == current
            FileImage(
                file = file,
                loader = loadThumbnail,
                modifier = Modifier
                    .size(Sizes.minTouchTarget)
                    .then(
                        if (isCurrent) {
                            Modifier.border(
                                Sizes.buttonBorder,
                                colors.primary,
                                AppShapes.button
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = enabled && !isCurrent, role = Role.Button) { onOpen(file) },
                shape = AppShapes.button,
                contentScale = ContentScale.Crop
            )
        }
        Text(
            stringResource(R.string.preview_batch_position, index + 1, batch.size),
            style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(start = Spacing.s)
        )
        batch.getOrNull(index + 1)?.let { next ->
            TextAction(
                text = stringResource(R.string.preview_batch_skip),
                onClick = { onOpen(next) },
                enabled = enabled
            )
        }
    }
}

/**
 * The square of the sticker, with the video or picture inside as it will come out. Two fingers
 * enlarge it; once enlarged, one finger moves it (before that, a finger scrolls the page as usual).
 */
@Composable
private fun MediaFrame(
    framing: Framing,
    enabled: Boolean,
    onTransform: (zoomChange: Float, moveX: Float, moveY: Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val enlarged by rememberUpdatedState(framing.zoom > 1f)
    Box(
        modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(AppShapes.card)
            .background(AppTheme.colors.primaryContainer)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || enlarged) {
                            val pan = event.calculatePan()
                            onTransform(event.calculateZoom(), pan.x / size.width, pan.y / size.height)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** What the screen needs from the video being played. Calls made after it is gone do nothing. */
private class VideoPlayback(private val player: MediaPlayer) {
    val currentPosition: Int
        get() = try {
            player.currentPosition
        } catch (_: IllegalStateException) {
            0
        }

    fun seekTo(ms: Int) {
        try {
            player.seekTo(ms)
        } catch (_: IllegalStateException) {
            // Released in the meantime.
        }
    }

    fun start() {
        try {
            player.start()
        } catch (_: IllegalStateException) {
            // Released in the meantime.
        }
    }

    fun setVolume(volume: Float) {
        try {
            player.setVolume(volume, volume)
        } catch (_: IllegalStateException) {
            // Released in the meantime.
        }
    }
}

/**
 * The video, drawn on a texture so it can be enlarged, moved and cut by the square around it
 * (a plain video view cannot). It fills the square as the sticker will: whole by default.
 */
@Composable
private fun PreviewVideo(
    path: String,
    audible: Boolean,
    framing: Framing,
    aspect: Float,
    onReady: (VideoPlayback?) -> Unit
) {
    var playback by remember { mutableStateOf<VideoPlayback?>(null) }
    val currentAudible by rememberUpdatedState(audible)
    val currentFraming by rememberUpdatedState(framing)
    val currentAspect by rememberUpdatedState(aspect)

    // A texture stretches the video over the whole view: bring it back to its shape, then
    // enlarge and move it as the framing says.
    fun place(view: TextureView, framing: Framing, aspect: Float) {
        val matrix = Matrix()
        matrix.setScale(
            framing.fittedWidth(aspect) * framing.zoom,
            framing.fittedHeight(aspect) * framing.zoom,
            view.width / 2f,
            view.height / 2f
        )
        matrix.postTranslate(framing.dx * view.width, framing.dy * view.height)
        view.setTransform(matrix)
    }
    // The preview sounds like the sticker will: silent when its sound is off.
    LaunchedEffect(audible, playback) {
        playback?.setVolume(if (audible) 1f else 0f)
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            TextureView(viewContext).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var player: MediaPlayer? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        place(this@apply, currentFraming, currentAspect)
                        val created = MediaPlayer()
                        player = created
                        try {
                            created.setDataSource(path)
                            created.setSurface(Surface(texture))
                            created.isLooping = true
                            created.setOnPreparedListener { prepared ->
                                val ready = VideoPlayback(prepared)
                                ready.setVolume(if (currentAudible) 1f else 0f)
                                ready.start()
                                playback = ready
                                onReady(ready)
                            }
                            created.prepareAsync()
                        } catch (_: Exception) {
                            created.release()
                            player = null
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        place(this@apply, currentFraming, currentAspect)
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        playback = null
                        onReady(null)
                        player?.release()
                        player = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        update = { view -> place(view, framing, aspect) }
    )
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

/** Side handle of the section: a filled bar with a grip line, to show it can be pulled. */
@Composable
private fun RangeHandle(modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    Box(modifier.fillMaxHeight().background(colors.primary, AppShapes.button), contentAlignment = Alignment.Center) {
        Box(Modifier.width(3.dp).height(20.dp).background(colors.onPrimary, AppShapes.button))
    }
}
