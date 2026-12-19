package com.bedinmanfredi.opensticker.preview

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import java.io.File

class PreviewActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PATH = "path"

        /** Paths of all the recordings made together, when several areas were taken at once. */
        const val EXTRA_BATCH = "batch"

        /** True when the preview opens right after a capture: only then a black result is pointed out. */
        const val EXTRA_FRESH = "fresh"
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
        // PreviewBatchViewModel reads the extras from its SavedStateHandle; each capture gets its own
        // PreviewViewModel with its path.
        val fresh = intent.getBooleanExtra(EXTRA_FRESH, false)
        setContent { AppTheme { PreviewHost(onClose = ::finish, fresh = fresh) } }
    }
}
