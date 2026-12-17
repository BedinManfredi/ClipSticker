package com.bedinmanfredi.opensticker.packs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bedinmanfredi.opensticker.ui.theme.ClipAppTheme

/** One pack: its stickers, with rename and delete. */
class PackActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PACK_ID = "pack_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent.getStringExtra(EXTRA_PACK_ID) == null) {
            finish()
            return
        }
        // PackViewModel reads EXTRA_PACK_ID from its SavedStateHandle (filled from the intent extras).
        setContent { ClipAppTheme { PackScreen(onBack = ::finish) } }
    }
}
