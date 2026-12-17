package com.bedinmanfredi.clipsticker

import android.os.Bundle
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.min

class PreviewActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PATH = "path"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val file = intent.getStringExtra(EXTRA_PATH)?.let(::File)
        if (file == null || !file.exists()) {
            Toast.makeText(this, "Registrazione non trovata", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContent { ClipTheme { PreviewScreen(file, onBack = ::finish) } }
    }
}

private fun seconds(ms: Long) = String.format(Locale.ITALY, "%.1f s", ms / 1000.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewScreen(file: File, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val durationMs = remember(file) { Recordings.durationMs(file) }
    val windowMs = min(durationMs, StickerMaker.MAX_DURATION_MS)
    val maxStart = (durationMs - windowMs).coerceAtLeast(0L)

    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var stickerMode by remember { mutableStateOf(false) }
    var startMs by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastPack by remember { mutableStateOf<StickerStore.Pack?>(null) }

    val waLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        WhatsApp.resultMessage(res.resultCode, res.data)?.let { message = it }
    }

    // In modalità sticker la riproduzione gira in loop solo sulla finestra scelta.
    LaunchedEffect(stickerMode, startMs, videoView) {
        val vv = videoView ?: return@LaunchedEffect
        if (!stickerMode) return@LaunchedEffect
        val start = startMs.toInt()
        vv.seekTo(start)
        vv.start()
        while (true) {
            delay(100)
            val pos = vv.currentPosition
            if (pos >= start + windowMs || pos < start - 300) vv.seekTo(start)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Anteprima") }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = { c ->
                        VideoView(c).apply {
                            setVideoPath(file.path)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                mp.setVolume(0f, 0f)
                                start()
                            }
                            videoView = this
                        }
                    },
                    onRelease = { it.stopPlayback() },
                )
            }
            Text("Durata: ${seconds(durationMs)}", style = MaterialTheme.typography.bodyMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        val ok = withContext(Dispatchers.IO) { Recordings.saveToGallery(ctx, file) }
                        busy = false
                        message = if (ok) "Video salvato in Movies/ClipSticker" else "Salvataggio non riuscito"
                    }
                }) { Text("Salva video") }
                OutlinedButton(enabled = !busy, onClick = { stickerMode = true; message = null }) {
                    Text("Crea sticker")
                }
            }

            if (stickerMode) {
                Text("Tratto per lo sticker (max ${seconds(StickerMaker.MAX_DURATION_MS)})", style = MaterialTheme.typography.titleMedium)
                if (maxStart > 0) {
                    Slider(
                        value = startMs,
                        onValueChange = { startMs = it },
                        valueRange = 0f..maxStart.toFloat(),
                        enabled = !busy,
                    )
                }
                Text(
                    "Da ${seconds(startMs.toLong())} a ${seconds(startMs.toLong() + windowMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        progress = 0f
                        message = null
                        try {
                            val start = startMs.toLong()
                            val result = withContext(Dispatchers.Default) {
                                StickerMaker.make(ctx, file, start, start + windowMs) { p ->
                                    scope.launch { progress = p }
                                }
                            }
                            lastPack = result.pack
                            val count = result.pack.stickers.size
                            message = "Sticker creato (${result.bytes / 1024} KB, ${result.fps} fps) in ${result.pack.name}: $count/${StickerStore.MAX_PER_PACK}." +
                                if (count < StickerStore.MIN_PER_PACK) " Ne servono ancora ${StickerStore.MIN_PER_PACK - count} per aggiungere il pacchetto a WhatsApp." else ""
                        } catch (e: Throwable) {
                            message = e.message ?: "Errore nella creazione dello sticker"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Genera sticker") }
            }

            if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            lastPack?.takeIf { it.canAddToWhatsApp }?.let { pack ->
                Button(onClick = {
                    val intent = WhatsApp.addPackIntent(ctx, pack)
                    if (intent == null) message = "WhatsApp non è installato"
                    else try { waLauncher.launch(intent) } catch (_: Exception) { message = "Impossibile aprire WhatsApp" }
                }) { Text("Aggiungi / aggiorna in WhatsApp") }
            }

            OutlinedButton(onClick = onBack) { Text("Chiudi") }
        }
    }
}
