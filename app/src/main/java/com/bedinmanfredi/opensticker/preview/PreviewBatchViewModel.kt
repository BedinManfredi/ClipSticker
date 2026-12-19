package com.bedinmanfredi.opensticker.preview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.opensticker.sticker.StickerPack
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreviewBatchUiState(
    /** The captures still to be turned into stickers, in the order they were taken. */
    val files: List<File> = emptyList(),
    /** Which of [files] is on show. */
    val current: Int = 0,
    /** True on the page that lists all the stickers before creating them. */
    val summary: Boolean = false,
    /** True while the stickers are being made. */
    val creating: Boolean = false,
    /** How far the whole creation is, from 0 to 1. */
    val progress: Float = 0f,
    /** Set once all the stickers exist: the screen moves on to [Done.pack]. */
    val done: Done? = null,
    /** Stickers made before one of them failed, to be told once. */
    val madeBeforeFailure: Int = 0
) {
    val isBatch: Boolean get() = files.size > 1
    val currentFile: File? get() = files.getOrNull(current)
}

/** [pack] received the last sticker; [soundLost] is true when any of them came out silent. */
data class Done(val pack: StickerPack, val count: Int, val soundLost: Boolean)

/**
 * The captures taken together (several areas at once), fixed one at a time and then made into
 * stickers all together. Each capture keeps its own [PreviewViewModel], so going back and forth
 * loses nothing. A capture taken alone is a batch of one.
 */
class PreviewBatchViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val _uiState = MutableStateFlow(PreviewBatchUiState())
    val uiState: StateFlow<PreviewBatchUiState> = _uiState.asStateFlow()

    init {
        val file = File(checkNotNull(savedStateHandle.get<String>(PreviewActivity.EXTRA_PATH)))
        val batch = savedStateHandle.get<Array<String>>(PreviewActivity.EXTRA_BATCH)
            ?.map(::File)
            ?.filter { it.exists() }
            .orEmpty()
        val files = if (batch.size > 1 && file in batch) batch else listOf(file)
        _uiState.value = PreviewBatchUiState(files = files, current = files.indexOf(file))
    }

    fun open(file: File) {
        _uiState.update {
            val index = it.files.indexOf(file)
            if (it.creating || index < 0) it else it.copy(current = index, summary = false)
        }
    }

    /** On to the next capture; after the last, on to the page that lists them all. */
    fun next() {
        _uiState.update {
            when {
                it.creating -> it
                it.current < it.files.lastIndex -> it.copy(current = it.current + 1)
                else -> it.copy(summary = true)
            }
        }
    }

    /** From the list back to the last capture. Returns false when there is nothing to go back to here. */
    fun back(): Boolean {
        val state = _uiState.value
        if (state.creating) return true
        if (!state.summary) return false
        _uiState.update { it.copy(summary = false, current = it.files.lastIndex) }
        return true
    }

    /** A capture thrown away: it leaves the row, and the one after it (or before, if it was the last) shows. */
    fun remove(file: File) {
        _uiState.update {
            val files = it.files - file
            it.copy(files = files, current = it.current.coerceAtMost(files.lastIndex).coerceAtLeast(0))
        }
    }

    fun failureTold() {
        _uiState.update { it.copy(madeBeforeFailure = 0) }
    }

    /**
     * Makes every capture into a sticker, each into its own pack, one after the other. A capture
     * without a pack is shown with the pack sheet open instead. When one fails, the ones already
     * made leave the row and the failed one is shown with the reason.
     */
    fun createAll(items: List<PreviewViewModel>) {
        if (_uiState.value.creating || items.isEmpty()) return
        val missing = items.firstOrNull { it.uiState.value.pack == null }
        if (missing != null) {
            open(missing.file)
            missing.choosePack()
            return
        }
        _uiState.update { it.copy(creating = true, progress = 0f) }
        viewModelScope.launch {
            var made = 0
            var soundLost = false
            var lastPack: StickerPack? = null
            items.forEachIndexed { index, item ->
                item.setCreating(0f)
                try {
                    val result = item.makeSticker { progress ->
                        item.setCreating(progress)
                        _uiState.update { it.copy(progress = (index + progress) / items.size) }
                    }
                    item.setCreating(null)
                    made++
                    soundLost = soundLost || result.soundLost
                    lastPack = result.pack
                    _uiState.update { it.copy(files = it.files - item.file) }
                } catch (e: Exception) {
                    item.showFailure(e)
                    _uiState.update {
                        it.copy(
                            creating = false,
                            summary = false,
                            current = it.files.indexOf(item.file).coerceAtLeast(0),
                            madeBeforeFailure = made
                        )
                    }
                    return@launch
                }
            }
            val pack = lastPack ?: return@launch
            _uiState.update { it.copy(done = Done(pack, made, soundLost)) }
        }
    }
}
