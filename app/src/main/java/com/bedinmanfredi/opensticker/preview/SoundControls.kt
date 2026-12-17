package com.bedinmanfredi.opensticker.preview

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.sticker.StickerMaker
import com.bedinmanfredi.opensticker.ui.UiText
import com.bedinmanfredi.opensticker.ui.components.ListRow
import com.bedinmanfredi.opensticker.ui.components.SectionHeader
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.max

/** Share of the track taken by the window when the sound goes under a video: it never gets too thin to see. */
private const val VIDEO_WINDOW_FRACTION = 0.4f

/** Seconds of sound shown at once for a photo, where the window can grow up to the sticker limit. */
private const val PHOTO_SPAN_MS = 20_000L
private const val PHOTO_WINDOW_LEFT = 0.25f
private const val ZOOM_BARS = 34

/** Minutes and seconds, as in "1:07". */
private fun clock(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

/**
 * Sound of the sticker: the one captured with the recording, one the user brings in (a file or a
 * microphone take), or the invitation to add one when there is none.
 */
@Composable
internal fun SoundSection(state: PreviewUiState, viewModel: PreviewViewModel) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    var choosing by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.pickSound(uri)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startMic() else viewModel.showMessage(UiText(R.string.preview_sound_mic_denied))
    }
    val custom = state.customSound
    val waveform = state.waveform
    val enabled = !state.busy

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            state.soundLoading -> Text(
                stringResource(R.string.preview_sound_loading),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
            custom != null -> {
                if (state.isPhoto) {
                    SectionHeader(
                        title = stringResource(R.string.preview_sound_length_title),
                        trailing = stringResource(
                            R.string.preview_sound_length_value,
                            seconds(state.customLengthMs),
                            seconds(StickerMaker.MAX_DURATION_MS)
                        )
                    )
                }
                val fileName = custom.name
                val name = when {
                    fileName == null -> stringResource(R.string.preview_sound_from_mic)
                    fileName.isBlank() -> stringResource(R.string.preview_sound_from_file)
                    else -> fileName
                }
                if (state.soundPlaceable) {
                    val used = state.customLengthMs
                    val length = if (used < custom.durationMs) {
                        stringResource(R.string.preview_sound_part, seconds(used), seconds(custom.durationMs))
                    } else {
                        seconds(custom.durationMs)
                    }
                    SoundHeader(
                        label = stringResource(R.string.preview_sound_label, name, length),
                        enabled = enabled,
                        onChange = { choosing = true }
                    )
                    PlaceTrack(
                        sound = custom,
                        sectionMs = state.windowMs,
                        startMs = state.customStartMs,
                        lengthMs = used,
                        offsetMs = state.customOffsetMs,
                        soundOn = state.soundOn,
                        enabled = enabled,
                        onToggle = viewModel::toggleSound,
                        onPlacementChange = viewModel::setSoundPlacement
                    )
                    Text(
                        if (state.soundOn) {
                            stringResource(R.string.preview_sound_place_hint, seconds(state.customOffsetMs))
                        } else {
                            stringResource(R.string.preview_sound_off_hint)
                        },
                        style = AppType.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    SoundHeader(
                        label = stringResource(R.string.preview_sound_label, name, clock(custom.durationMs)),
                        enabled = enabled,
                        onChange = { choosing = true }
                    )
                    ZoomTrack(
                        sound = custom,
                        startMs = state.customStartMs,
                        lengthMs = state.customLengthMs,
                        resizable = state.isPhoto,
                        soundOn = state.soundOn,
                        enabled = enabled,
                        onToggle = viewModel::toggleSound,
                        onWindowChange = viewModel::setSoundWindow
                    )
                    SoundHint(
                        when {
                            !state.soundOn -> R.string.preview_sound_off_hint
                            state.isPhoto -> R.string.preview_sound_photo_hint
                            else -> R.string.preview_sound_custom_hint
                        }
                    )
                }
            }
            waveform != null -> {
                SoundHeader(
                    label = stringResource(R.string.preview_sound_from_recording),
                    enabled = enabled,
                    onChange = { choosing = true }
                )
                SoundTrack(
                    waveform = waveform,
                    soundOn = state.soundOn,
                    startFraction = state.startMs.toFloat() / state.durationMs.coerceAtLeast(1L),
                    endFraction = (state.startMs + state.windowMs).toFloat() / state.durationMs.coerceAtLeast(1L),
                    enabled = enabled,
                    onToggle = viewModel::toggleSound
                )
                SoundHint(if (state.soundOn) R.string.preview_sound_on_hint else R.string.preview_sound_off_hint)
            }
            else -> {
                AddSoundBox(enabled = enabled, onClick = { choosing = true })
                SoundHint(if (state.isPhoto) R.string.preview_sound_none_photo else R.string.preview_sound_none_video)
            }
        }
    }

    if (choosing) {
        SoundSourceSheet(
            canGoBack = custom != null && waveform != null,
            onFile = {
                choosing = false
                filePicker.launch(arrayOf("audio/*"))
            },
            onMic = {
                choosing = false
                val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.startMic() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            },
            onRecordingSound = {
                choosing = false
                viewModel.useRecordingSound()
            },
            onDismiss = { choosing = false }
        )
    }
    state.mic?.let { mic ->
        MicSheet(mic = mic, onStop = viewModel::stopMic, onCancel = viewModel::cancelMic)
    }
}

@Composable
private fun SoundHint(text: Int) {
    Text(stringResource(text), style = AppType.bodySmall, color = AppTheme.colors.onSurfaceVariant)
}

/** What the sound is, and the way to replace it. */
@Composable
private fun SoundHeader(label: String, enabled: Boolean, onChange: () -> Unit) {
    val colors = AppTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(
            label,
            style = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextAction(text = stringResource(R.string.preview_sound_change), onClick = onChange, enabled = enabled)
    }
}

/** Shown where the track would be when there is no sound yet (a photo, or a silent recording). */
@Composable
private fun AddSoundBox(enabled: Boolean, onClick: () -> Unit) {
    val colors = AppTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(AppShapes.button)
            .border(Sizes.buttonBorder, colors.outline, AppShapes.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            stringResource(R.string.preview_sound_add),
            style = AppType.body.copy(fontWeight = FontWeight.Bold),
            color = colors.accent
        )
    }
}

/** Square button that turns the sticker sound on and off. */
@Composable
private fun SoundButton(soundOn: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val colors = AppTheme.colors
    val label = stringResource(if (soundOn) R.string.preview_sound_turn_off else R.string.preview_sound_turn_on)
    Box(
        Modifier
            .size(Sizes.minTouchTarget)
            .clip(AppShapes.button)
            .background(if (soundOn) colors.primary else colors.outline)
            .clickable(enabled = enabled, role = Role.Switch, onClickLabel = label, onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(if (soundOn) R.drawable.ic_sound_on else R.drawable.ic_sound_off),
            contentDescription = label,
            modifier = Modifier.size(Sizes.icon),
            tint = if (soundOn) colors.onPrimary else colors.onSurfaceVariant
        )
    }
}

/**
 * Sound of the recording under the strip: the loudness along the whole recording, blue where it
 * falls inside the section of the sticker. It follows the video, so there is nothing to move here.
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
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoundButton(soundOn, enabled, onToggle)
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
}

private enum class SoundGrab { SCROLL, START, END }

/**
 * A sound brought in by the user, shown enlarged: only a few seconds at a time, so the piece for
 * the sticker is easy to place however long the file is. The window stays put and the sound is
 * dragged under it; with [resizable] (photos) its sides also change how long the sound lasts.
 * A thin bar below shows where the piece sits in the whole file.
 */
@Composable
private fun ZoomTrack(
    sound: CustomSound,
    startMs: Long,
    lengthMs: Long,
    resizable: Boolean,
    soundOn: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onWindowChange: (startMs: Long, lengthMs: Long) -> Unit
) {
    val colors = AppTheme.colors
    val spanMs = if (resizable) PHOTO_SPAN_MS else max(1000L, (lengthMs / VIDEO_WINDOW_FRACTION).toLong())
    val windowLeft = if (resizable) PHOTO_WINDOW_LEFT else (1f - VIDEO_WINDOW_FRACTION) / 2
    val windowWidth = (lengthMs.toFloat() / spanMs).coerceAtMost(1f - windowLeft)
    val viewStartMs = startMs - (windowLeft * spanMs).toLong()
    val currentStart by rememberUpdatedState(startMs)
    val currentLength by rememberUpdatedState(lengthMs)
    val currentSpan by rememberUpdatedState(spanMs)

    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoundButton(soundOn, enabled, onToggle)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(Sizes.minTouchTarget)
                    .pointerInput(resizable, enabled) {
                        if (!enabled) return@pointerInput
                        var grab = SoundGrab.SCROLL
                        val reach = 28.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { position ->
                                val left = size.width * windowLeft
                                val right = left + size.width * currentLength / currentSpan
                                val toLeft = abs(position.x - left)
                                val toRight = abs(position.x - right)
                                grab = when {
                                    !resizable -> SoundGrab.SCROLL
                                    toRight <= reach && toRight <= toLeft -> SoundGrab.END
                                    toLeft <= reach -> SoundGrab.START
                                    else -> SoundGrab.SCROLL
                                }
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = (dragAmount / size.width * currentSpan).toLong()
                            when (grab) {
                                // The sound follows the finger, so its start goes the other way.
                                SoundGrab.SCROLL -> onWindowChange(currentStart - deltaMs, currentLength)
                                SoundGrab.END -> onWindowChange(currentStart, currentLength + deltaMs)
                                SoundGrab.START -> onWindowChange(currentStart + deltaMs, currentLength - deltaMs)
                            }
                        }
                    }
            ) {
                val slot = size.width / ZOOM_BARS
                val barWidth = slot * 0.6f
                val smallest = 3.dp.toPx()
                val barMs = spanMs.toFloat() / ZOOM_BARS
                for (index in 0 until ZOOM_BARS) {
                    val fromMs = viewStartMs + (index * barMs).toLong()
                    val toMs = fromMs + barMs.toLong()
                    // Nothing is drawn before the beginning or after the end of the sound.
                    if (toMs <= 0L || fromMs >= sound.durationMs) continue
                    val first = (max(0L, fromMs) / sound.peakStepMs).toInt().coerceAtMost(sound.peaks.lastIndex)
                    val last = (toMs / sound.peakStepMs).toInt().coerceIn(first, sound.peaks.lastIndex)
                    var level = 0f
                    for (i in first..last) level = max(level, sound.peaks[i])
                    val middle = (index + 0.5f) / ZOOM_BARS
                    val inside = middle >= windowLeft && middle <= windowLeft + windowWidth
                    val barHeight = (size.height * 0.85f * level).coerceAtLeast(smallest)
                    drawRoundRect(
                        color = if (soundOn && inside) colors.primary else colors.outline,
                        topLeft = Offset(index * slot + (slot - barWidth) / 2, (size.height - barHeight) / 2),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2)
                    )
                }
                // The window: what ends up in the sticker.
                val left = size.width * windowLeft
                val width = size.width * windowWidth
                val corner = CornerRadius(8.dp.toPx())
                val edge = 3.dp.toPx()
                drawRoundRect(
                    color = colors.primary.copy(alpha = 0.08f),
                    topLeft = Offset(left, 0f),
                    size = Size(width, size.height),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = colors.primary,
                    topLeft = Offset(left + edge / 2, edge / 2),
                    size = Size(width - edge, size.height - edge),
                    cornerRadius = corner,
                    style = Stroke(edge)
                )
                if (resizable) {
                    val handle = 14.dp.toPx()
                    val grip = Size(3.dp.toPx(), 18.dp.toPx())
                    for (x in listOf(left, left + width - handle)) {
                        drawRoundRect(colors.primary, Offset(x, 0f), Size(handle, size.height), corner)
                        drawRoundRect(
                            color = colors.onPrimary,
                            topLeft = Offset(x + (handle - grip.width) / 2, (size.height - grip.height) / 2),
                            size = grip,
                            cornerRadius = CornerRadius(grip.width / 2)
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val times = AppType.bodySmall.copy(fontWeight = FontWeight.Bold)
                Text(clock(max(0L, viewStartMs)), style = times, color = colors.onSurfaceVariant)
                Text(stringResource(R.string.preview_sound_scroll), style = times, color = colors.accent)
                Text(
                    clock((viewStartMs + spanMs).coerceIn(0L, sound.durationMs)),
                    style = times,
                    color = colors.onSurfaceVariant
                )
            }
            // Where the piece sits in the whole sound.
            Box(Modifier.fillMaxWidth().height(6.dp).background(colors.outline, AppShapes.round)) {
                val total = sound.durationMs.coerceAtLeast(1L).toFloat()
                Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                    val before = startMs / total
                    val piece = (lengthMs / total).coerceAtLeast(0.02f)
                    val after = (1f - before - piece).coerceAtLeast(0f)
                    if (before > 0f) Box(Modifier.weight(before))
                    Box(Modifier.weight(piece).fillMaxHeight().background(colors.primary, AppShapes.round))
                    if (after > 0f) Box(Modifier.weight(after))
                }
            }
        }
    }
}

/**
 * A sound shorter than the video section. The grey lane is the section; the blue block is the
 * sound, dragged to where it should begin. Its two handles cut it from either end.
 */
@Composable
private fun PlaceTrack(
    sound: CustomSound,
    sectionMs: Long,
    startMs: Long,
    lengthMs: Long,
    offsetMs: Long,
    soundOn: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onPlacementChange: (startMs: Long, lengthMs: Long, offsetMs: Long) -> Unit
) {
    val colors = AppTheme.colors
    val section = sectionMs.coerceAtLeast(1L)
    val currentStart by rememberUpdatedState(startMs)
    val currentLength by rememberUpdatedState(lengthMs)
    val currentOffset by rememberUpdatedState(offsetMs)
    val currentSection by rememberUpdatedState(section)

    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoundButton(soundOn, enabled, onToggle)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(Sizes.minTouchTarget)
                    .clip(AppShapes.button)
                    .background(colors.outline.copy(alpha = 0.5f))
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        var grab = SoundGrab.SCROLL
                        val reach = 28.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { position ->
                                val left = size.width.toFloat() * currentOffset / currentSection
                                val right = size.width.toFloat() * (currentOffset + currentLength) / currentSection
                                val toLeft = abs(position.x - left)
                                val toRight = abs(position.x - right)
                                // In the middle of the block the finger moves it; near a side it cuts.
                                val inside = position.x > left + reach / 2 && position.x < right - reach / 2
                                grab = when {
                                    inside -> SoundGrab.SCROLL
                                    toRight <= reach && toRight <= toLeft -> SoundGrab.END
                                    toLeft <= reach -> SoundGrab.START
                                    else -> SoundGrab.SCROLL
                                }
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = (dragAmount / size.width * currentSection).toLong()
                            when (grab) {
                                SoundGrab.SCROLL -> onPlacementChange(
                                    currentStart,
                                    currentLength,
                                    currentOffset + deltaMs
                                )
                                SoundGrab.END -> {
                                    val room = currentSection - currentOffset
                                    onPlacementChange(
                                        currentStart,
                                        (currentLength + deltaMs).coerceAtMost(room),
                                        currentOffset
                                    )
                                }
                                // The right end stays where it is, in the sound and on the section.
                                SoundGrab.START -> {
                                    val shift = deltaMs.coerceIn(
                                        -minOf(currentStart, currentOffset),
                                        (currentLength - MIN_SOUND_USE_MS).coerceAtLeast(0L)
                                    )
                                    onPlacementChange(
                                        currentStart + shift,
                                        currentLength - shift,
                                        currentOffset + shift
                                    )
                                }
                            }
                        }
                    }
            ) {
                val left = size.width * offsetMs / section
                val width = (size.width * lengthMs / section).coerceAtLeast(1f)
                val corner = CornerRadius(8.dp.toPx())
                val edge = 3.dp.toPx()
                val handle = 14.dp.toPx()
                val tint = if (soundOn) colors.primary else colors.onSurfaceVariant
                drawRoundRect(tint.copy(alpha = 0.08f), Offset(left, 0f), Size(width, size.height), corner)

                // The loudness of the piece in use, between the two handles.
                val room = width - 2 * handle
                val bars = (room / 5.dp.toPx()).toInt()
                if (bars > 0) {
                    val slot = room / bars
                    val barWidth = slot * 0.6f
                    val barMs = lengthMs.toFloat() / bars
                    for (index in 0 until bars) {
                        val fromMs = startMs + (index * barMs).toLong()
                        val first = (fromMs / sound.peakStepMs).toInt().coerceIn(0, sound.peaks.lastIndex)
                        val last = ((fromMs + barMs.toLong()) / sound.peakStepMs).toInt()
                            .coerceIn(first, sound.peaks.lastIndex)
                        var level = 0f
                        for (i in first..last) level = max(level, sound.peaks[i])
                        val barHeight = (size.height * 0.7f * level).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(
                                left + handle + index * slot + (slot - barWidth) / 2,
                                (size.height - barHeight) / 2
                            ),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2)
                        )
                    }
                }
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(left + edge / 2, edge / 2),
                    size = Size((width - edge).coerceAtLeast(1f), size.height - edge),
                    cornerRadius = corner,
                    style = Stroke(edge)
                )
                val grip = Size(3.dp.toPx(), 18.dp.toPx())
                for (x in listOf(left, left + width - handle)) {
                    drawRoundRect(tint, Offset(x, 0f), Size(handle, size.height), corner)
                    drawRoundRect(
                        color = colors.onPrimary,
                        topLeft = Offset(x + (handle - grip.width) / 2, (size.height - grip.height) / 2),
                        size = grip,
                        cornerRadius = CornerRadius(grip.width / 2)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val times = AppType.bodySmall.copy(fontWeight = FontWeight.Bold)
                Text(seconds(0L), style = times, color = colors.onSurfaceVariant)
                Text(stringResource(R.string.preview_sound_move), style = times, color = colors.accent)
                Text(seconds(sectionMs), style = times, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** "Change sound": the two ways to bring in another sound, and the way back to the recorded one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundSourceSheet(
    canGoBack: Boolean,
    onFile: () -> Unit,
    onMic: () -> Unit,
    onRecordingSound: () -> Unit,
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
            Modifier.navigationBarsPadding().padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SectionHeader(title = stringResource(R.string.preview_sound_change))
            SourceRow(
                icon = R.drawable.ic_sound_file,
                title = stringResource(R.string.preview_sound_file_title),
                detail = stringResource(R.string.preview_sound_file_text),
                onClick = onFile
            )
            SourceRow(
                icon = R.drawable.ic_sound_mic,
                title = stringResource(R.string.preview_sound_mic_title),
                detail = stringResource(R.string.preview_sound_mic_text),
                onClick = onMic
            )
            if (canGoBack) {
                TextAction(text = stringResource(R.string.preview_sound_back_to_recording), onClick = onRecordingSound)
            }
        }
    }
}

@Composable
private fun SourceRow(@DrawableRes icon: Int, title: String, detail: String, onClick: () -> Unit) {
    val colors = AppTheme.colors
    ListRow(
        title = title,
        detail = detail,
        modifier = Modifier
            .clip(AppShapes.button)
            .border(1.dp, colors.outline, AppShapes.button)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Spacing.m),
        leading = {
            Box(
                Modifier.size(40.dp).background(colors.primaryContainer, AppShapes.button),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = colors.accent
                )
            }
        },
        trailing = {
            Icon(
                painter = painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                modifier = Modifier.size(Sizes.icon),
                tint = colors.onSurfaceVariant
            )
        }
    )
}

/** Recording from the microphone: the loudness so far, the time, the button that ends it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MicSheet(mic: MicUiState, onStop: () -> Unit, onCancel: () -> Unit) {
    val colors = AppTheme.colors
    ModalBottomSheet(
        onDismissRequest = onCancel,
        shape = AppShapes.card,
        containerColor = colors.surface,
        contentColor = colors.onBackground,
        tonalElevation = 0.dp,
        dragHandle = null
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SectionHeader(title = stringResource(R.string.preview_sound_mic_title))
            val total = (MicRecorder.MAX_MS / 100).toInt()
            Canvas(Modifier.fillMaxWidth().height(56.dp)) {
                val slot = size.width / total
                val barWidth = slot * 0.6f
                val smallest = 3.dp.toPx()
                for (index in 0 until total) {
                    val level = mic.levels.getOrNull(index)
                    val barHeight = (size.height * (level ?: 0f)).coerceAtLeast(smallest)
                    drawRoundRect(
                        color = if (level != null) colors.primary else colors.outline,
                        topLeft = Offset(index * slot + (slot - barWidth) / 2, (size.height - barHeight) / 2),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2)
                    )
                }
            }
            Text(seconds(mic.elapsedMs), style = AppType.headline, color = colors.onBackground)
            Text(
                stringResource(R.string.preview_sound_mic_hint, seconds(MicRecorder.MAX_MS)),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Box(
                Modifier
                    .size(72.dp)
                    .clip(AppShapes.round)
                    .background(colors.recording)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.preview_sound_mic_stop),
                        onClick = onStop
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(24.dp).background(colors.onPrimary, AppShapes.button))
            }
            TextAction(text = stringResource(R.string.common_cancel), onClick = onCancel)
        }
    }
}
