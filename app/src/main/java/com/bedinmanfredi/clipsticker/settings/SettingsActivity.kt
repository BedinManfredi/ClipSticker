package com.bedinmanfredi.clipsticker.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.clipsticker.ui.theme.ClipAppTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClipAppTheme { SettingsScreen(onBack = ::finish) } }
    }
}
