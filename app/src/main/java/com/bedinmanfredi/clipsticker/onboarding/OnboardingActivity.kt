package com.bedinmanfredi.clipsticker.onboarding

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.clipsticker.recording.ProjectionRequestActivity
import com.bedinmanfredi.clipsticker.ui.theme.ClipAppTheme

/** First-run setup: one permission per step. Shown by the home until it has been completed. */
class OnboardingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClipAppTheme {
                OnboardingScreen(
                    onFinished = { startRecording ->
                        if (startRecording) startActivity(Intent(this, ProjectionRequestActivity::class.java))
                        finish()
                    },
                )
            }
        }
    }
}
