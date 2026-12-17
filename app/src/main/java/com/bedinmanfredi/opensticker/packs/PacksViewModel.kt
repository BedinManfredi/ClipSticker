package com.bedinmanfredi.opensticker.packs

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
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

/** A pack as shown in lists: its latest stickers first. */
data class PackItem(
    val pack: StickerPack,
    val count: Int,
    val latestStickers: List<File>,
    val canAddToWhatsApp: Boolean
)

data class PacksUiState(val packs: List<PackItem> = emptyList())

class PacksViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StickerPackRepository(application)

    private val _uiState = MutableStateFlow(PacksUiState())
    val uiState: StateFlow<PacksUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                repository.packs().map { pack ->
                    val stickers = pack.stickers
                    PackItem(pack, stickers.size, stickers.takeLast(THUMBNAILS).reversed(), pack.canAddToWhatsApp)
                }
            }
            _uiState.value = PacksUiState(items)
        }
    }

    fun createPack(name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.create(name) }
            refresh()
        }
    }

    fun thumbnail(file: File): Bitmap? = repository.thumbnail(file)

    companion object {
        const val THUMBNAILS = 4
    }
}
