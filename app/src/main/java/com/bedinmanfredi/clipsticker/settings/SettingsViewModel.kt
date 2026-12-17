package com.bedinmanfredi.clipsticker.settings

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.data.SettingsRepository
import com.bedinmanfredi.clipsticker.data.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val overlayGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val versionName: String = "",
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SettingsRepository(application)

    private val _uiState = MutableStateFlow(SettingsUiState(versionName = readVersionName()))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settings.themeMode.collect { mode -> _uiState.update { it.copy(themeMode = mode) } }
        }
    }

    /** Re-reads permissions: called whenever the screen comes back to the foreground. */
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
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    /** Makes the home show the guided tour again, then calls [onSaved]. */
    fun replayTour(onSaved: () -> Unit) {
        viewModelScope.launch {
            settings.setTourDone(false)
            onSaved()
        }
    }

    private fun readVersionName(): String {
        val app = getApplication<Application>()
        return try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        } catch (_: PackageManager.NameNotFoundException) {
            ""
        }
    }
}
