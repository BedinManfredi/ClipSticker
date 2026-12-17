package com.bedinmanfredi.clipsticker.home

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.data.RecordingRepository
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class HomeUiState(
    val overlayGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val packs: List<PackItem> = emptyList(),
    val recordings: List<RecordingItem> = emptyList(),
)

/** A pack as shown on the home: its latest stickers first. */
data class PackItem(
    val pack: StickerPack,
    val count: Int,
    val latestStickers: List<File>,
    val canAddToWhatsApp: Boolean,
)

data class RecordingItem(val file: File, val lastModified: Long, val sizeBytes: Long, val durationMs: Long)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val recordings = RecordingRepository(application)
    private val packs = StickerPackRepository(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** Re-reads permissions and files: called whenever the screen comes back to the foreground. */
    fun refresh() {
        val app = getApplication<Application>()
        _uiState.update {
            it.copy(
                overlayGranted = Settings.canDrawOverlays(app),
                notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }
        viewModelScope.launch {
            val (packItems, recordingItems) = withContext(Dispatchers.IO) {
                val packItems = packs.packs().map { pack ->
                    val stickers = pack.stickers
                    PackItem(pack, stickers.size, stickers.takeLast(THUMBNAILS_PER_PACK).reversed(), pack.canAddToWhatsApp)
                }
                val recordingItems = recordings.list().map { file ->
                    RecordingItem(file, file.lastModified(), file.length(), recordings.durationMs(file))
                }
                packItems to recordingItems
            }
            _uiState.update { it.copy(packs = packItems, recordings = recordingItems) }
        }
    }

    fun stickerThumbnail(file: File): Bitmap? = packs.thumbnail(file)

    fun recordingThumbnail(file: File): Bitmap? = recordings.thumbnail(file)

    companion object {
        const val THUMBNAILS_PER_PACK = 3
    }
}
