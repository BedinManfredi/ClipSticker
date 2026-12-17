package com.bedinmanfredi.clipsticker.home

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import com.bedinmanfredi.clipsticker.data.RecordingRepository
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class HomeUiState(
    val overlayGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val packs: List<PackItem> = emptyList(),
    val recordings: List<RecordingItem> = emptyList(),
)

data class PackItem(val pack: StickerPack, val count: Int, val canAddToWhatsApp: Boolean)

data class RecordingItem(val file: File, val lastModified: Long, val sizeBytes: Long)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val recordings = RecordingRepository(application)
    private val packs = StickerPackRepository(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** Re-reads permissions and files: called whenever the screen comes back to the foreground. */
    fun refresh() {
        val app = getApplication<Application>()
        _uiState.value = HomeUiState(
            overlayGranted = Settings.canDrawOverlays(app),
            notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            packs = packs.packs().map { PackItem(it, it.stickers.size, it.canAddToWhatsApp) },
            recordings = recordings.list().map { RecordingItem(it, it.lastModified(), it.length()) },
        )
    }

    fun deleteRecording(file: File) {
        recordings.delete(file)
        refresh()
    }
}
