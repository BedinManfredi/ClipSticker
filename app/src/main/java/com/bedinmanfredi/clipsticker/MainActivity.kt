package com.bedinmanfredi.clipsticker

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClipTheme { MainScreen() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen() {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

    val overlayOk = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val notifOk = remember(refresh) {
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val recordings = remember(refresh) { Recordings.list(ctx) }
    val packs = remember(refresh) { StickerStore.packs(ctx) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val waLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        WhatsApp.resultMessage(res.resultCode, res.data)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("ClipSticker") }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!overlayOk) {
                item {
                    SetupCard(
                        "Serve il permesso \"Mostra sopra altre app\" per il riquadro di selezione.",
                        "Concedi",
                    ) {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    }
                }
            }
            if (!notifOk) {
                item {
                    SetupCard("Consenti le notifiche per vedere il pulsante Stop durante la registrazione.", "Consenti") {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            item {
                Button(
                    onClick = { ctx.startActivity(Intent(ctx, ProjectionRequestActivity::class.java)) },
                    enabled = overlayOk,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Avvia registrazione") }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                item {
                    OutlinedButton(onClick = { requestTile(ctx) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Aggiungi il riquadro alla tendina")
                    }
                }
            } else {
                item {
                    Text(
                        "Puoi aggiungere il riquadro ClipSticker dalla matita delle Impostazioni rapide.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            item { SectionTitle("Sticker") }
            if (packs.isEmpty()) {
                item { Text("Nessuno sticker. Registra una clip e premi \"Crea sticker\".", style = MaterialTheme.typography.bodyMedium) }
            }
            items(packs, key = { it.id }) { pack ->
                val count = pack.stickers.size
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(pack.name, style = MaterialTheme.typography.titleMedium)
                        Text("$count/${StickerStore.MAX_PER_PACK} sticker", style = MaterialTheme.typography.bodyMedium)
                        if (count < StickerStore.MIN_PER_PACK) {
                            Text(
                                "WhatsApp accetta pacchetti da almeno ${StickerStore.MIN_PER_PACK} sticker: ne mancano ${StickerStore.MIN_PER_PACK - count}.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Button(
                            enabled = pack.canAddToWhatsApp,
                            onClick = {
                                val intent = WhatsApp.addPackIntent(ctx, pack)
                                if (intent == null) {
                                    Toast.makeText(ctx, "WhatsApp non è installato", Toast.LENGTH_LONG).show()
                                } else {
                                    try { waLauncher.launch(intent) } catch (e: Exception) {
                                        Toast.makeText(ctx, "Impossibile aprire WhatsApp", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        ) { Text("Aggiungi / aggiorna in WhatsApp") }
                    }
                }
            }

            item { SectionTitle("Registrazioni") }
            if (recordings.isEmpty()) {
                item { Text("Ancora nessuna registrazione.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(recordings, key = { it.path }) { file ->
                RecordingRow(
                    file = file,
                    onOpen = {
                        ctx.startActivity(
                            Intent(ctx, PreviewActivity::class.java).putExtra(PreviewActivity.EXTRA_PATH, file.path)
                        )
                    },
                    onDelete = { file.delete(); refresh++ },
                )
            }
        }
    }
}

@Composable
private fun SetupCard(text: String, action: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun RecordingRow(file: File, onOpen: () -> Unit, onDelete: () -> Unit) {
    val date = remember(file) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(file.lastModified())) }
    val sizeMb = remember(file) { "%.1f MB".format(file.length() / 1_048_576.0) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(date, style = MaterialTheme.typography.bodyLarge)
                Text(sizeMb, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onDelete) { Text("Elimina") }
        }
    }
}

private fun requestTile(context: Context) {
    if (Build.VERSION.SDK_INT < 33) return
    val sbm = context.getSystemService(StatusBarManager::class.java)
    sbm.requestAddTileService(
        ComponentName(context, ClipTileService::class.java),
        context.getString(R.string.app_name),
        Icon.createWithResource(context, R.drawable.ic_tile),
        context.mainExecutor,
    ) { result ->
        val msg = when (result) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Riquadro aggiunto"
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Il riquadro è già nella tendina"
            else -> null
        }
        msg?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
}
