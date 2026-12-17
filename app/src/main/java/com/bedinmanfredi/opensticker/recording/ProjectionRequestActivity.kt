package com.bedinmanfredi.opensticker.recording

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.bedinmanfredi.opensticker.MainActivity
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Transparent activity: asks for the screen capture consent and starts the recorder service. */
class ProjectionRequestActivity : ComponentActivity() {

    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            RecorderService.start(this, result.resultCode, data)
        }
        finish()
    }

    private val audioLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        askForCapture()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.recording_overlay_permission_needed, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        if (RecorderService.isRunning) {
            finish()
            return
        }
        if (savedInstanceState == null) {
            val settings = SettingsRepository(this)
            lifecycleScope.launch {
                val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                // Asked once only: without it recordings simply have no sound.
                if (!granted && !settings.audioPermissionAsked.first()) {
                    settings.setAudioPermissionAsked()
                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    askForCapture()
                }
            }
        }
    }

    private fun askForCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // From Android 14 we force the whole screen: the frame coordinates must match the capture.
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        launcher.launch(intent)
    }
}
