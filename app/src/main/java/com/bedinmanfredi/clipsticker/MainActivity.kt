package com.bedinmanfredi.clipsticker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.clipsticker.home.HomeScreen
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClipTheme { HomeScreen() } }
    }
}
