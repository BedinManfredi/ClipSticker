package com.bedinmanfredi.opensticker.preview

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.data.RecordingRepository
import com.bedinmanfredi.opensticker.data.SettingsRepository
import com.bedinmanfredi.opensticker.sticker.LoopDetector
import com.bedinmanfredi.opensticker.sticker.RecordingAudio
import com.bedinmanfredi.opensticker.sticker.StickerException
import com.bedinmanfredi.opensticker.sticker.StickerMaker
import com.bedinmanfredi.opensticker.sticker.StickerPack
import com.bedinmanfredi.opensticker.sticker.StickerPackRepository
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
    /** Loudness along the recording, for the sound track; null when the recording has no sound. */
    val waveform: List<Float>? = null,
    /** Whether the sticker takes the sound of its section. Only matters when there is a [waveform]. */
    val soundOn: Boolean = true,
    /** True when the last sticker was meant to have a sound but came out silent. */
    val soundLost: Boolean = false,
    val busy: Boolean = false,
    val progress: Float = 0f,
    val message: UiText? = null,
    /** Pack that has just received the sticker: the screen moves on to it. */
    val createdIn: StickerPack? = null,
    /** Packs offered by the "Which pack?" sheet, or null when the sheet is closed. */
    val packChoices: List<PackChoice>? = null,
    val selectedPackId: String? = null,
    /** True once the recording has been deleted: the screen should close. */
    val deleted: Boolean = false
)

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

    fun photo(file: File): Bitmap? = recordings.photo(file)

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
        const val MIN_SECTION_MS = 500L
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

    /** Opens the "Which pack?" sheet, preselecting the pack used last time when it still has room. */
    fun choosePack() {
        if (_uiState.value.busy) return
        viewModelScope.launch { loadChoices(preferredId = settings.lastPackId.first()) }
    }

    fun selectPack(id: String) {
        _uiState.update { it.copy(selectedPackId = id) }
    }

    fun dismissPackChoice() {
        _uiState.update { it.copy(packChoices = null) }
    }

    /** Creates a pack from the sheet and selects it. */
    fun createPack(name: String) {
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) { packs.create(name) }
            loadChoices(preferredId = created.id)
        }
    }

    private suspend fun loadChoices(preferredId: String?) {
        val choices = withContext(Dispatchers.IO) {
            // Only packs that can take this kind of sticker: WhatsApp does not accept mixed packs.
            packs.packs()
                .filter { it.animated == null || it.animated == !isPhoto }
                .map { PackChoice(it, it.stickers.size, it.isFull) }
        }
        val selected = choices.firstOrNull { it.pack.id == preferredId && !it.full }
            ?: choices.firstOrNull { !it.full }
        _uiState.update { it.copy(packChoices = choices, selectedPackId = selected?.pack?.id) }
    }

    /** Creates the sticker in the pack selected in the sheet. */
    fun generateSticker() {
        val current = _uiState.value
        val packId = current.selectedPackId
        if (current.busy || packId == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, progress = 0f, message = null, packChoices = null) }
            try {
                val result = withContext(Dispatchers.Default) {
                    if (isPhoto) return@withContext stickerMaker.makeStill(file, packId)
                    val withSound = current.waveform != null && current.soundOn
                    val endMs = current.startMs + current.windowMs
                    stickerMaker.make(file, current.startMs, endMs, packId, withSound) { progress ->
                        _uiState.update { it.copy(progress = progress) }
                    }
                }
                val pack = result.pack
                settings.setLastPackId(pack.id)
                // Stays busy: the screen is about to leave for the pack.
                _uiState.update { it.copy(createdIn = pack, soundLost = result.soundLost) }
            } catch (e: StickerException) {
                val message = when (e.reason) {
                    StickerException.Reason.TOO_HEAVY -> R.string.preview_error_too_heavy
                    StickerException.Reason.NO_FRAMES -> R.string.preview_error_no_frames
                    StickerException.Reason.PACK_UNAVAILABLE -> R.string.preview_error_pack
                }
                _uiState.update { it.copy(busy = false, message = UiText(message)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = UiText(R.string.preview_error_generic)) }
            }
        }
    }

    fun hasGalleryCopy(): Boolean = recordings.hasGalleryCopy(file)

    fun deleteRecording(alsoFromGallery: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { recordings.delete(file, alsoFromGallery) }
            _uiState.update { it.copy(deleted = true) }
        }
    }
}
