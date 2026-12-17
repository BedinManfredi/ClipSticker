package com.bedinmanfredi.clipsticker.onboarding

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep { OVERLAY, NOTIFICATIONS, TILE, DONE }

data class OnboardingUiState(val step: OnboardingStep = OnboardingStep.OVERLAY)

class OnboardingViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SettingsRepository(application)

    private val _uiState = MutableStateFlow(OnboardingUiState(firstPendingStep(OnboardingStep.OVERLAY)))
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    /** Called whenever the screen comes back to the foreground: moves on once the permission is granted. */
    fun refresh() {
        _uiState.update { it.copy(step = firstPendingStep(it.step)) }
    }

    /** Leaves the current step, granted or postponed. */
    fun next() {
        _uiState.update { state ->
            val following = OnboardingStep.entries[(state.step.ordinal + 1).coerceAtMost(OnboardingStep.DONE.ordinal)]
            state.copy(step = firstPendingStep(following))
        }
    }

    /** Marks the setup as completed, then calls [onSaved]. */
    fun complete(onSaved: () -> Unit) {
        viewModelScope.launch {
            settings.setOnboardingDone(true)
            onSaved()
        }
    }

    /** Skips the steps that are already satisfied, starting from [from]. */
    private fun firstPendingStep(from: OnboardingStep): OnboardingStep {
        var step = from
        if (step == OnboardingStep.OVERLAY && overlayGranted()) step = OnboardingStep.NOTIFICATIONS
        if (step == OnboardingStep.NOTIFICATIONS && notificationsGranted()) step = OnboardingStep.TILE
        return step
    }

    private fun overlayGranted(): Boolean = Settings.canDrawOverlays(getApplication())

    private fun notificationsGranted(): Boolean {
        val app = getApplication<Application>()
        return Build.VERSION.SDK_INT < 33 ||
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
