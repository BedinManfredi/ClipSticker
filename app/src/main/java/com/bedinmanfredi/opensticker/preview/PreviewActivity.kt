package com.bedinmanfredi.opensticker.preview

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.theme.ClipAppTheme
import java.io.File

class PreviewActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PATH = "path"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val file = intent.getStringExtra(EXTRA_PATH)?.let(::File)
        if (file == null || !file.exists()) {
            Toast.makeText(this, R.string.preview_not_found, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // PreviewViewModel reads EXTRA_PATH from its SavedStateHandle (filled from the intent extras).
        setContent { ClipAppTheme { PreviewScreen(onBack = ::finish) } }
    }
}
