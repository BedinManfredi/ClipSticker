package com.bedinmanfredi.opensticker.packs

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.opensticker.sticker.StickerPack
import com.bedinmanfredi.opensticker.sticker.StickerPackRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PackUiState(
    val pack: StickerPack? = null,
    val stickers: List<File> = emptyList(),
    val canAddToWhatsApp: Boolean = false,
    /** True once the pack has been deleted (or no longer exists): the screen should close. */
    val gone: Boolean = false
)

class PackViewModel(application: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    private val packId: String = checkNotNull(savedStateHandle.get<String>(PackActivity.EXTRA_PACK_ID))
    private val repository = StickerPackRepository(application)

    private val _uiState = MutableStateFlow(PackUiState())
    val uiState: StateFlow<PackUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = withContext(Dispatchers.IO) {
                val pack = repository.find(packId)
                if (pack == null) {
                    PackUiState(gone = true)
                } else {
                    PackUiState(pack, pack.stickers, pack.canAddToWhatsApp)
                }
            }
        }
    }

    fun rename(name: String) = change { repository.rename(packId, name) }

    fun deleteStickers(stickers: List<File>) = change {
        stickers.forEach { repository.deleteSticker(packId, it) }
    }

    fun deletePack() = change { repository.delete(packId) }

    fun thumbnail(file: File): Bitmap? = repository.thumbnail(file)

    private fun change(action: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { action() }
            refresh()
        }
    }
}
