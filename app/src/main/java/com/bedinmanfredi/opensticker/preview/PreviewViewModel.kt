package com.bedinmanfredi.opensticker.preview

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.data.RecordingRepository
import com.bedinmanfredi.opensticker.data.SettingsRepository
import com.bedinmanfredi.opensticker.sticker.Framing
import com.bedinmanfredi.opensticker.sticker.LoopDetector
import com.bedinmanfredi.opensticker.sticker.RecordingAudio
import com.bedinmanfredi.opensticker.sticker.StickerException
import com.bedinmanfredi.opensticker.sticker.StickerMaker
import com.bedinmanfredi.opensticker.sticker.StickerPack
import com.bedinmanfredi.opensticker.sticker.StickerPackRepository
import com.bedinmanfredi.opensticker.sticker.StickerSound
import com.bedinmanfredi.opensticker.ui.UiText
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the section used for the sticker is chosen. */
enum class RangeMode {
    /** Exactly one round of a recording that repeats itself. */
    ONE_LOOP,

    /** As long as possible, placed by hand. */
    FREE
}

data class PreviewUiState(
    /** True for a photo of an area: no section to choose, and the sticker is a still one. */
    val isPhoto: Boolean = false,
    val durationMs: Long = 0L,
    /** Length of the sticker section: one round in [RangeMode.ONE_LOOP], otherwise up to the WhatsApp limit. */
    val windowMs: Long = 0L,
    /** Length of one round when the recording repeats itself, or null. */
    val loopMs: Long? = null,
    val mode: RangeMode = RangeMode.FREE,
    val maxStartMs: Long = 0L,
    /** Small frames of the recording, drawn along the strip. */
    val stripFrames: List<Bitmap> = emptyList(),
    val startMs: Long = 0L,
    /** How the video or picture is placed in the square of the sticker. */
    val framing: Framing = Framing(),
    /** Width over height of the video or picture. */
    val mediaAspect: Float = 1f,
    /** Loudness along the recording, for the sound track; null when the recording has no sound. */
    val waveform: List<Float>? = null,
    /** Whether the sticker takes the sound of its section. Only matters when there is a [waveform]. */
    val soundOn: Boolean = true,
    /**
     * True when a capture just made came out black all over, until the user decides to keep it:
     * the screen then explains why instead of offering the usual controls.
     */
    val blackCapture: Boolean = false,
    /** True when the last sticker was meant to have a sound but came out silent. */
    val soundLost: Boolean = false,
    /** Sound brought in by the user (a file or a microphone take), used instead of the recording's. */
    val customSound: CustomSound? = null,
    /** Where in the [customSound] the piece for the sticker begins. */
    val soundStartMs: Long = 0L,
    /** Length of the sound of a photo sticker: a photo has no length of its own. */
    val photoSoundMs: Long = 4_000L,
    /** How much of a sound shorter than the video section is used (the rest is cut with the handles). */
    val soundUseMs: Long = Long.MAX_VALUE,
    /** Where in the video section a sound shorter than it begins. */
    val soundOffsetMs: Long = 0L,
    /** True while a picked sound is being read. */
    val soundLoading: Boolean = false,
    /** The microphone recording in progress, or null. */
    val mic: MicUiState? = null,
    val busy: Boolean = false,
    val progress: Float = 0f,
    val message: UiText? = null,
    /** Pack that will receive the sticker, or null while none can. */
    val pack: StickerPack? = null,
    /** Packs offered by the "Which pack?" sheet, or null when the sheet is closed. */
    val packChoices: List<PackChoice>? = null,
    val selectedPackId: String? = null,
    /** True once the recording has been deleted: the screen should close. */
    val deleted: Boolean = false
) {
    /**
     * True when the custom sound is shorter than the video section: it is then shown whole on the
     * section, to be placed and shortened, instead of being scrolled under a window.
     */
    val soundPlaceable: Boolean
        get() = customSound?.let { !isPhoto && it.durationMs <= windowMs } ?: false

    /** Length of the piece of [customSound] that goes into the sticker. */
    val customLengthMs: Long
        get() = customSound?.let {
            when {
                isPhoto -> min(photoSoundMs, it.durationMs)
                soundPlaceable -> min(soundUseMs, it.durationMs).coerceAtLeast(min(MIN_SOUND_USE_MS, it.durationMs))
                else -> min(windowMs, it.durationMs)
            }
        } ?: 0L

    /** Where in the video section the sound begins: only a sound shorter than the section can start later. */
    val customOffsetMs: Long
        get() = if (soundPlaceable) soundOffsetMs.coerceIn(0L, (windowMs - customLengthMs).coerceAtLeast(0L)) else 0L

    /** Start of that piece, kept inside the sound whatever the section of the video became. */
    val customStartMs: Long
        get() = customSound?.let { soundStartMs.coerceIn(0L, (it.durationMs - customLengthMs).coerceAtLeast(0L)) } ?: 0L
}

/** [name] is the file name, or null for a microphone take. [peaks] holds one loudness value every [peakStepMs]. */
class CustomSound(val file: File, val name: String?, val durationMs: Long, val peaks: List<Float>, val peakStepMs: Long)

/** Shortest piece of a sound that can be kept when shortening it. */
const val MIN_SOUND_USE_MS = 300L

data class MicUiState(val levels: List<Float> = emptyList(), val elapsedMs: Long = 0L)

data class PackChoice(val pack: StickerPack, val count: Int, val full: Boolean)

class PreviewViewModel(application: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    val file = File(checkNotNull(savedStateHandle.get<String>(PreviewActivity.EXTRA_PATH)))

    private val recordings = RecordingRepository(application)
    private val settings = SettingsRepository(application)
    private val packs = StickerPackRepository(application)
    private val stickerMaker = StickerMaker(packs)

    private val _uiState = MutableStateFlow(PreviewUiState())
    val uiState: StateFlow<PreviewUiState> = _uiState.asStateFlow()

    private val isPhoto = recordings.isPhoto(file)

    init {
        val durationMs = recordings.durationMs(file)
        val windowMs = min(durationMs, StickerMaker.MAX_DURATION_MS)
        _uiState.value = PreviewUiState(
            isPhoto = isPhoto,
            durationMs = durationMs,
            windowMs = windowMs,
            maxStartMs = (durationMs - windowMs).coerceAtLeast(0L)
        )
        viewModelScope.launch {
            val choices = loadPackChoices()
            val preferred = settings.lastPackId.first()
            val pack = (choices.firstOrNull { it.pack.id == preferred && !it.full } ?: choices.firstOrNull { !it.full })
            _uiState.update { if (it.pack == null) it.copy(pack = pack?.pack) else it }
        }
        viewModelScope.launch {
            val aspect = withContext(Dispatchers.IO) { recordings.aspect(file) }
            _uiState.update { it.copy(mediaAspect = aspect) }
        }
        if (savedStateHandle.get<Boolean>(PreviewActivity.EXTRA_FRESH) == true) {
            viewModelScope.launch {
                val black = withContext(Dispatchers.IO) { recordings.looksBlack(file) }
                if (black) _uiState.update { it.copy(blackCapture = true) }
            }
        }
        if (!isPhoto) {
            detectLoop(durationMs)
            viewModelScope.launch {
                val frames = withContext(Dispatchers.IO) { recordings.stripFrames(file, STRIP_FRAMES) }
                _uiState.update { it.copy(stripFrames = frames) }
            }
            viewModelScope.launch {
                val waveform = withContext(Dispatchers.Default) {
                    RecordingAudio.waveform(file, durationMs, WAVEFORM_BARS)
                }
                _uiState.update { it.copy(waveform = waveform) }
            }
        }
    }

    /** The user wants the black capture as it is: back to the usual controls. */
    fun keepBlackCapture() {
        _uiState.update { it.copy(blackCapture = false) }
    }

    fun photo(file: File): Bitmap? = recordings.photo(file)

    fun thumbnail(file: File): Bitmap? = recordings.thumbnail(file)

    /** Looks for a repetition in the background; when there is one, the section becomes one round. */
    private fun detectLoop(durationMs: Long) {
        viewModelScope.launch {
            val loopMs = withContext(Dispatchers.Default) {
                LoopDetector.findPeriodMs(file, StickerMaker.MAX_DURATION_MS)
            } ?: return@launch
            if (loopMs >= durationMs) return@launch
            _uiState.update { it.copy(loopMs = loopMs) }
            // Do not move the section under the user's finger or during a creation.
            val current = _uiState.value
            if (!current.busy && current.startMs == 0L) setMode(RangeMode.ONE_LOOP)
        }
    }

    fun setMode(mode: RangeMode) {
        _uiState.update {
            val loopMs = it.loopMs
            if (it.busy || (mode == RangeMode.ONE_LOOP && loopMs == null)) return@update it
            val windowMs = if (mode == RangeMode.ONE_LOOP && loopMs != null) {
                loopMs
            } else {
                min(it.durationMs, StickerMaker.MAX_DURATION_MS)
            }
            val maxStartMs = (it.durationMs - windowMs).coerceAtLeast(0L)
            it.copy(
                mode = mode,
                windowMs = windowMs,
                maxStartMs = maxStartMs,
                startMs = it.startMs.coerceIn(0L, maxStartMs)
            )
        }
    }

    /**
     * Sets the section by hand, from the strip: moved (same length) or stretched from one side.
     * A length that is no longer one round switches to the free mode.
     */
    fun setRange(startMs: Long, endMs: Long) {
        _uiState.update {
            if (it.busy || it.durationMs <= 0L) return@update it
            val shortest = min(MIN_SECTION_MS, it.durationMs)
            val longest = min(it.durationMs, StickerMaker.MAX_DURATION_MS)
            val windowMs = (endMs - startMs).coerceIn(shortest, longest)
            // Keep still the side that was not dragged.
            val start = if (startMs != it.startMs && endMs == it.startMs + it.windowMs) endMs - windowMs else startMs
            val maxStartMs = (it.durationMs - windowMs).coerceAtLeast(0L)
            val mode = if (it.loopMs != null && windowMs == it.loopMs) it.mode else RangeMode.FREE
            it.copy(mode = mode, windowMs = windowMs, maxStartMs = maxStartMs, startMs = start.coerceIn(0L, maxStartMs))
        }
    }

    private companion object {
        const val STRIP_FRAMES = 8
        const val WAVEFORM_BARS = 48
        const val PEAK_STEP_MS = 50L
        const val MIC_LEVEL_MS = 100L
        const val PICKED_SOUND_FILE = "sound_picked_"
        const val MIC_SOUND_FILE = "sound_mic_"
        const val MIN_SECTION_MS = 500L
    }

    /** Enlarges and moves the video or picture in the square of the sticker, following the fingers. */
    fun transformFraming(zoomChange: Float, moveX: Float, moveY: Float) {
        _uiState.update {
            if (it.busy) return@update it
            val framing = Framing(it.framing.zoom * zoomChange, it.framing.dx + moveX, it.framing.dy + moveY)
            it.copy(framing = framing.clamped(it.mediaAspect))
        }
    }

    fun resetFraming() {
        _uiState.update { if (it.busy) it else it.copy(framing = Framing()) }
    }

    /** Uses a sound file picked from the phone instead of the sound of the recording. */
    fun pickSound(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(soundLoading = true, message = null) }
            val app = getApplication<Application>()
            val picked = withContext(Dispatchers.IO) {
                try {
                    val copy = File(app.cacheDir, PICKED_SOUND_FILE + file.nameWithoutExtension)
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        copy.outputStream().use { input.copyTo(it) }
                    } ?: return@withContext null
                    val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    copy to name
                } catch (_: Exception) {
                    null
                }
            }
            adoptSound(picked?.first, picked?.second ?: "")
        }
    }

    /** Back to the sound captured with the recording. */
    fun useRecordingSound() {
        _uiState.update { if (it.busy) it else it.copy(customSound = null, soundStartMs = 0L) }
    }

    /** Moves the piece of the custom sound used by the sticker and, for a photo, changes its length. */
    fun setSoundWindow(startMs: Long, lengthMs: Long) {
        _uiState.update {
            val custom = it.customSound
            if (it.busy || custom == null) return@update it
            val length = if (it.isPhoto) {
                val longest = min(StickerMaker.MAX_DURATION_MS, custom.durationMs)
                lengthMs.coerceIn(min(MIN_SECTION_MS, longest), longest)
            } else {
                min(it.windowMs, custom.durationMs)
            }
            val start = startMs.coerceIn(0L, (custom.durationMs - length).coerceAtLeast(0L))
            it.copy(soundStartMs = start, photoSoundMs = if (it.isPhoto) length else it.photoSoundMs)
        }
    }

    /**
     * Places a sound shorter than the video section: which piece of it is used ([startMs] for
     * [lengthMs]) and where in the section it begins ([offsetMs]).
     */
    fun setSoundPlacement(startMs: Long, lengthMs: Long, offsetMs: Long) {
        _uiState.update {
            val custom = it.customSound
            if (it.busy || custom == null || !it.soundPlaceable) return@update it
            val start = startMs.coerceIn(0L, (custom.durationMs - MIN_SOUND_USE_MS).coerceAtLeast(0L))
            val length = lengthMs.coerceIn(min(MIN_SOUND_USE_MS, custom.durationMs), custom.durationMs - start)
            val offset = offsetMs.coerceIn(0L, (it.windowMs - length).coerceAtLeast(0L))
            it.copy(soundStartMs = start, soundUseMs = length, soundOffsetMs = offset)
        }
    }

    private var micRecorder: MicRecorder? = null

    /** Starts recording from the microphone. The permission has been granted by now. */
    fun startMic() {
        if (micRecorder != null || _uiState.value.busy) return
        val file = File(getApplication<Application>().cacheDir, "$MIC_SOUND_FILE${this.file.nameWithoutExtension}.wav")
        val recorder = MicRecorder(
            out = file,
            onLevel = { level ->
                _uiState.update { state ->
                    val mic = state.mic ?: return@update state
                    state.copy(mic = MicUiState(mic.levels + level, mic.elapsedMs + MIC_LEVEL_MS))
                }
            },
            onLimit = { viewModelScope.launch { stopMic() } }
        )
        // The panel must be there before the first level arrives.
        _uiState.update { it.copy(mic = MicUiState(), message = null) }
        if (recorder.start()) {
            micRecorder = recorder
        } else {
            _uiState.update { it.copy(mic = null, message = UiText(R.string.preview_sound_mic_failed)) }
        }
    }

    /** Ends the microphone recording and uses it as the sound of the sticker. */
    fun stopMic() {
        val recorder = micRecorder ?: return
        micRecorder = null
        val file = File(getApplication<Application>().cacheDir, "$MIC_SOUND_FILE${this.file.nameWithoutExtension}.wav")
        viewModelScope.launch {
            _uiState.update { it.copy(mic = null, soundLoading = true) }
            val saved = withContext(Dispatchers.IO) { recorder.stop() }
            adoptSound(if (saved) file else null, null)
        }
    }

    fun cancelMic() {
        val recorder = micRecorder
        micRecorder = null
        _uiState.update { it.copy(mic = null) }
        if (recorder != null) viewModelScope.launch(Dispatchers.IO) { recorder.cancel() }
    }

    /** Reads the sound and makes it the one of the sticker; a null [file] means it could not be had. */
    private suspend fun adoptSound(file: File?, name: String?) {
        val peaks = if (file == null) {
            null
        } else {
            withContext(Dispatchers.Default) { RecordingAudio.peaks(file, PEAK_STEP_MS) }
        }
        if (file == null || peaks == null || peaks.durationMs < MIN_SECTION_MS) {
            _uiState.update { it.copy(soundLoading = false, message = UiText(R.string.preview_sound_unreadable)) }
            return
        }
        val sound = CustomSound(file, name, peaks.durationMs, peaks.values, peaks.stepMs)
        _uiState.update {
            it.copy(
                soundLoading = false,
                customSound = sound,
                soundStartMs = 0L,
                soundUseMs = Long.MAX_VALUE,
                soundOffsetMs = 0L,
                soundOn = true
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        micRecorder?.cancel()
        micRecorder = null
    }

    fun toggleSound() {
        _uiState.update { if (it.busy) it else it.copy(soundOn = !it.soundOn) }
    }

    fun showMessage(message: UiText) {
        _uiState.update { it.copy(message = message) }
    }

    fun saveVideo() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, progress = 0f, message = null) }
            val saved = withContext(Dispatchers.IO) { recordings.saveToGallery(file) }
            val message = when {
                !saved -> if (isPhoto) R.string.preview_photo_save_failed else R.string.preview_video_save_failed
                isPhoto -> R.string.preview_photo_saved
                else -> R.string.preview_video_saved
            }
            _uiState.update { it.copy(busy = false, message = UiText(message)) }
        }
    }

    /** Opens the "Which pack?" sheet on the pack chosen so far, or the one used last time. */
    fun choosePack() {
        if (_uiState.value.busy) return
        viewModelScope.launch { loadChoices(preferredId = _uiState.value.pack?.id ?: settings.lastPackId.first()) }
    }

    fun selectPack(id: String) {
        _uiState.update { it.copy(selectedPackId = id) }
    }

    fun dismissPackChoice() {
        _uiState.update { it.copy(packChoices = null) }
    }

    /** The pack selected in the sheet becomes the one of this sticker. */
    fun confirmPack() {
        _uiState.update { state ->
            val choice = state.packChoices?.firstOrNull { it.pack.id == state.selectedPackId && !it.full }
                ?: return@update state
            state.copy(pack = choice.pack, packChoices = null, message = null)
        }
    }

    /** Creates a pack from the sheet and selects it. */
    fun createPack(name: String) {
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) { packs.create(name) }
            loadChoices(preferredId = created.id)
        }
    }

    /** Only packs that can take this kind of sticker: WhatsApp does not accept mixed packs. */
    private suspend fun loadPackChoices(): List<PackChoice> = withContext(Dispatchers.IO) {
        packs.packs()
            .filter { it.animated == null || it.animated == !isPhoto }
            .map { PackChoice(it, it.stickers.size, it.isFull) }
    }

    private suspend fun loadChoices(preferredId: String?) {
        val choices = loadPackChoices()
        val selected = choices.firstOrNull { it.pack.id == preferredId && !it.full }
            ?: choices.firstOrNull { !it.full }
        _uiState.update { it.copy(packChoices = choices, selectedPackId = selected?.pack?.id) }
    }

    /** Shows the work on this sticker: [progress] while it is being made, null once done or failed. */
    fun setCreating(progress: Float?) {
        _uiState.update {
            if (progress == null) it.copy(busy = false) else it.copy(busy = true, progress = progress, message = null)
        }
    }

    /** Shows why this sticker could not be made. */
    fun showFailure(error: Exception) {
        val message = when ((error as? StickerException)?.reason) {
            StickerException.Reason.TOO_HEAVY -> R.string.preview_error_too_heavy
            StickerException.Reason.NO_FRAMES -> R.string.preview_error_no_frames
            StickerException.Reason.PACK_UNAVAILABLE -> R.string.preview_error_pack
            null -> R.string.preview_error_generic
        }
        _uiState.update { it.copy(busy = false, message = UiText(message)) }
    }

    /**
     * Makes the sticker into its pack, as set on screen. Throws [StickerException] or any other
     * error when it cannot be made.
     */
    suspend fun makeSticker(onProgress: (Float) -> Unit): StickerMaker.Result {
        val current = _uiState.value
        val packId = checkNotNull(current.pack?.id)
        val result = withContext(Dispatchers.Default) {
            val endMs = current.startMs + current.windowMs
            val custom = current.customSound
            val soundClip = when {
                !current.soundOn -> null
                custom != null -> StickerSound.Clip(
                    custom.file,
                    current.customStartMs,
                    current.customStartMs + current.customLengthMs,
                    current.customOffsetMs
                )
                current.waveform != null -> StickerSound.Clip(file, current.startMs, endMs)
                else -> null
            }
            if (isPhoto) return@withContext stickerMaker.makeStill(file, packId, soundClip, current.framing)
            stickerMaker.make(file, current.startMs, endMs, packId, soundClip, current.framing, onProgress)
        }
        settings.setLastPackId(result.pack.id)
        return result
    }

    fun hasGalleryCopy(): Boolean = recordings.hasGalleryCopy(file)

    fun deleteRecording(alsoFromGallery: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { recordings.delete(file, alsoFromGallery) }
            _uiState.update { it.copy(deleted = true) }
        }
    }
}
