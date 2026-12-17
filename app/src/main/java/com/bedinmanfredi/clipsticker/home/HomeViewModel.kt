package com.bedinmanfredi.clipsticker.home

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.data.AvailableUpdate
import com.bedinmanfredi.clipsticker.data.RecordingRepository
import com.bedinmanfredi.clipsticker.data.SettingsRepository
import com.bedinmanfredi.clipsticker.data.UpdateRepository
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val overlayGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val packs: List<PackItem> = emptyList(),
    val recordings: List<RecordingItem> = emptyList(),
    /** False only once the stored flag has been read and the setup was never completed. */
    val onboardingDone: Boolean = true,
    /** Current step of the guided tour, or null when the tour is not running. */
    val tourStep: TourStep? = null,
    /** A newer release to offer, or null. */
    val availableUpdate: AvailableUpdate? = null
)

enum class TourStep { RECORD, FRAME_DEMO, PACK }

/** A pack as shown on the home: its latest stickers first. */
data class PackItem(
    val pack: StickerPack,
    val count: Int,
    val latestStickers: List<File>,
    val canAddToWhatsApp: Boolean
)

data class RecordingItem(val file: File, val lastModified: Long, val sizeBytes: Long, val durationMs: Long)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val recordings = RecordingRepository(application)
    private val packs = StickerPackRepository(application)
    private val settings = SettingsRepository(application)
    private val updates = UpdateRepository(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(settings.onboardingDone, settings.tourDone) { onboarding, tour -> onboarding to tour }
                .collect { (onboardingDone, tourDone) ->
                    _uiState.update {
                        it.copy(
                            onboardingDone = onboardingDone,
                            tourStep = if (onboardingDone && !tourDone) it.tourStep ?: TourStep.RECORD else null
                        )
                    }
                }
        }
        checkForUpdate()
    }

    private fun checkForUpdate() {
        viewModelScope.launch {
            val update = withContext(Dispatchers.IO) { updates.check() }
            _uiState.update { it.copy(availableUpdate = update) }
        }
    }

    /** Hides the update pop-up until the next app start. */
    fun dismissUpdate() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun nextTourStep() {
        val current = _uiState.value.tourStep ?: return
        val following = TourStep.entries.getOrNull(current.ordinal + 1)
        if (following == null) endTour() else _uiState.update { it.copy(tourStep = following) }
    }

    fun endTour() {
        _uiState.update { it.copy(tourStep = null) }
        viewModelScope.launch { settings.setTourDone(true) }
    }

    /** Re-reads permissions and files: called whenever the screen comes back to the foreground. */
    fun refresh() {
        val app = getApplication<Application>()
        _uiState.update {
            it.copy(
                overlayGranted = Settings.canDrawOverlays(app),
                notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            )
        }
        viewModelScope.launch {
            val (packItems, recordingItems) = withContext(Dispatchers.IO) {
                val packItems = packs.packs().map { pack ->
                    val stickers = pack.stickers
                    PackItem(
                        pack,
                        stickers.size,
                        stickers.takeLast(THUMBNAILS_PER_PACK).reversed(),
                        pack.canAddToWhatsApp
                    )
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
