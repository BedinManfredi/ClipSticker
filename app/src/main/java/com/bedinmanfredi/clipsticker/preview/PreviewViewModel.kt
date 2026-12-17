package com.bedinmanfredi.clipsticker.preview

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.data.RecordingRepository
import com.bedinmanfredi.clipsticker.sticker.StickerException
import com.bedinmanfredi.clipsticker.sticker.StickerMaker
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.UiText
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PreviewUiState(
    val durationMs: Long = 0L,
    /** Length of the sticker section: the whole recording, capped at the WhatsApp limit. */
    val windowMs: Long = 0L,
    val maxStartMs: Long = 0L,
    val startMs: Long = 0L,
    val busy: Boolean = false,
    val progress: Float = 0f,
    val message: UiText? = null,
    /** Pack that received the last sticker, when it can be added to WhatsApp. */
    val packToAdd: StickerPack? = null
)

class PreviewViewModel(application: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    val file = File(checkNotNull(savedStateHandle.get<String>(PreviewActivity.EXTRA_PATH)))

    private val recordings = RecordingRepository(application)
    private val stickerMaker = StickerMaker(StickerPackRepository(application))

    private val _uiState = MutableStateFlow(PreviewUiState())
    val uiState: StateFlow<PreviewUiState> = _uiState.asStateFlow()

    init {
        val durationMs = recordings.durationMs(file)
        val windowMs = min(durationMs, StickerMaker.MAX_DURATION_MS)
        _uiState.value = PreviewUiState(
            durationMs = durationMs,
            windowMs = windowMs,
            maxStartMs = (durationMs - windowMs).coerceAtLeast(0L)
        )
    }

    fun setStart(startMs: Long) {
        _uiState.update { it.copy(startMs = startMs.coerceIn(0L, it.maxStartMs)) }
    }

    fun showMessage(message: UiText) {
        _uiState.update { it.copy(message = message) }
    }

    fun saveVideo() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, progress = 0f, message = null) }
            val saved = withContext(Dispatchers.IO) { recordings.saveToGallery(file) }
            val message = if (saved) R.string.preview_video_saved else R.string.preview_video_save_failed
            _uiState.update { it.copy(busy = false, message = UiText(message)) }
        }
    }

    fun generateSticker() {
        val current = _uiState.value
        if (current.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, progress = 0f, message = null) }
            try {
                val result = withContext(Dispatchers.Default) {
                    stickerMaker.make(file, current.startMs, current.startMs + current.windowMs) { progress ->
                        _uiState.update { it.copy(progress = progress) }
                    }
                }
                val pack = result.pack
                val count = pack.stickers.size
                val missing = StickerPackRepository.MIN_PER_PACK - count
                val message = if (missing > 0) {
                    UiText(
                        R.string.preview_sticker_created_missing,
                        result.bytes / 1024,
                        result.fps,
                        pack.name,
                        count,
                        StickerPackRepository.MAX_PER_PACK,
                        missing
                    )
                } else {
                    UiText(
                        R.string.preview_sticker_created,
                        result.bytes / 1024,
                        result.fps,
                        pack.name,
                        count,
                        StickerPackRepository.MAX_PER_PACK
                    )
                }
                _uiState.update {
                    it.copy(busy = false, message = message, packToAdd = pack.takeIf { p -> p.canAddToWhatsApp })
                }
            } catch (e: StickerException) {
                val message = when (e.reason) {
                    StickerException.Reason.TOO_HEAVY -> R.string.preview_error_too_heavy
                    StickerException.Reason.NO_FRAMES -> R.string.preview_error_no_frames
                }
                _uiState.update { it.copy(busy = false, message = UiText(message)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = UiText(R.string.preview_error_generic)) }
            }
        }
    }

    fun deleteRecording() {
        recordings.delete(file)
    }

    fun onWhatsAppResult(resultCode: Int, data: Intent?) {
        WhatsApp.validationError(resultCode, data)?.let { reason ->
            showMessage(UiText(R.string.common_whatsapp_rejected, reason))
        }
    }
}
