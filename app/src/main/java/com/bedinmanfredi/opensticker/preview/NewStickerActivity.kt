package com.bedinmanfredi.opensticker.preview

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.bedinmanfredi.opensticker.data.RecordingRepository
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A sticker built from what is already on the phone: the preview, still empty. Choosing a video
 * or a picture copies it among the recordings and opens the usual preview on it.
 */
class NewStickerActivity : ComponentActivity() {

    private var loading by mutableStateOf(false)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                NewStickerScreen(loading = loading, failed = failed, onPicked = ::bringIn, onBack = ::finish)
            }
        }
    }

    private fun bringIn(uri: Uri) {
        if (loading) return
        loading = true
        failed = false
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { RecordingRepository(applicationContext).importMedia(uri) }
            if (file == null) {
                loading = false
                failed = true
            } else {
                startActivity(
                    Intent(this@NewStickerActivity, PreviewActivity::class.java)
                        .putExtra(PreviewActivity.EXTRA_PATH, file.path)
                )
                finish()
            }
        }
    }
}
