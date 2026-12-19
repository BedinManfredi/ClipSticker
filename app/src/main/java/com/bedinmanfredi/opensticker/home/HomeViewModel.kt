package com.bedinmanfredi.opensticker.home

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.opensticker.data.AvailableUpdate
import com.bedinmanfredi.opensticker.data.CrashRepository
import com.bedinmanfredi.opensticker.data.RecordingRepository
import com.bedinmanfredi.opensticker.data.SettingsRepository
import com.bedinmanfredi.opensticker.data.UpdateRepository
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
    val lastRecording: RecordingItem? = null,
    /** False only once the stored flag has been read and the setup was never completed. */
    val onboardingDone: Boolean = true,
    /** Current step of the guided tour, or null when the tour is not running. */
    val tourStep: TourStep? = null,
    /** A newer release to offer, or null. */
    val availableUpdate: AvailableUpdate? = null,
    /** Details of a crash that happened since the last time they were shown, or null. */
    val crashReport: String? = null,
    /** True when the crash details can be sent to the error tracker with one tap. */
    val canSendCrash: Boolean = false,
    val sendingCrash: Boolean = false
)

enum class TourStep { RECORD, GALLERY, FRAME_DEMO, PREVIEW_DEMO, STICKERS, RECORDINGS }

data class RecordingItem(val file: File, val lastModified: Long, val sizeBytes: Long, val durationMs: Long)

/** State shared by the main screen: permissions, setup, tour, update notice and the last recording. */
class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val recordings = RecordingRepository(application)
    private val settings = SettingsRepository(application)
    private val updates = UpdateRepository(application)
    private val crashes = CrashRepository(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** When the last update check started, to ask GitHub at most once every [UPDATE_CHECK_INTERVAL_MS]. */
    private var lastUpdateCheckMs = 0L

    /** Version hidden with "Later": not offered again until the next app start. */
    private var dismissedUpdateVersion: String? = null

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
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) { crashes.read() }
            _uiState.update { it.copy(crashReport = report, canSendCrash = crashes.canSend) }
        }
    }

    /**
     * Asks GitHub for a newer release. Runs at start and every time the app comes back to the
     * foreground, so a release published while the app is open is noticed without restarting it.
     */
    private fun checkForUpdate() {
        val now = SystemClock.elapsedRealtime()
        if (lastUpdateCheckMs != 0L && now - lastUpdateCheckMs < UPDATE_CHECK_INTERVAL_MS) return
        lastUpdateCheckMs = now
        viewModelScope.launch {
            val update = withContext(Dispatchers.IO) { updates.check() } ?: return@launch
            if (update.versionName == dismissedUpdateVersion) return@launch
            _uiState.update { it.copy(availableUpdate = update) }
        }
    }

    /** Sends the crash report; [onResult] tells whether it went. Once sent, the details are forgotten. */
    fun sendCrash(onResult: (Boolean) -> Unit) {
        if (_uiState.value.sendingCrash) return
        _uiState.update { it.copy(sendingCrash = true) }
        viewModelScope.launch {
            val sent = withContext(Dispatchers.IO) { crashes.send() }
            _uiState.update { it.copy(sendingCrash = false) }
            if (sent) dismissCrash()
            onResult(sent)
        }
    }

    /** The crash details were seen (sent, copied or neither): forget them. */
    fun dismissCrash() {
        crashes.clear()
        _uiState.update { it.copy(crashReport = null) }
    }

    /** Hides the update pop-up for this version until the next app start; a newer one is still offered. */
    fun dismissUpdate() {
        dismissedUpdateVersion = _uiState.value.availableUpdate?.versionName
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

    /**
     * Re-reads permissions and the last recording, and looks for a newer release: called whenever the
     * screen comes back to the foreground.
     */
    fun refresh() {
        checkForUpdate()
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
            val last = withContext(Dispatchers.IO) {
                recordings.list().firstOrNull()?.let { file ->
                    RecordingItem(file, file.lastModified(), file.length(), recordings.durationMs(file))
                }
            }
            _uiState.update { it.copy(lastRecording = last) }
        }
    }

    fun recordingThumbnail(file: File): Bitmap? = recordings.thumbnail(file)

    private companion object {
        /** GitHub allows about 60 unauthenticated requests per hour: 2 minutes keeps below it. */
        const val UPDATE_CHECK_INTERVAL_MS = 2 * 60 * 1000L
    }
}
