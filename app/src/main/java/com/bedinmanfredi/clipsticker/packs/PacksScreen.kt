package com.bedinmanfredi.clipsticker.packs

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.sticker.StickerPack
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.FileImage
import com.bedinmanfredi.clipsticker.ui.components.SecondaryButton
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.components.TextFieldDialog
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import java.io.File

/** The "Stickers" section: the list of packs. */
@Composable
fun PacksScreen(viewModel: PacksViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showNewPack by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            WhatsApp.validationError(result.resultCode, result.data)?.let { reason ->
                toast(context, context.getString(R.string.common_whatsapp_rejected, reason))
            }
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.l)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tab_stickers),
                    style = ClipType.headline.copy(fontSize = 24.sp),
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f)
                )
                TextAction(text = stringResource(R.string.packs_new), onClick = { showNewPack = true })
            }
        }
        items(state.packs, key = { it.pack.id }) { item ->
            PackCard(
                item = item,
                loadThumbnail = viewModel::thumbnail,
                onOpen = {
                    context.startActivity(
                        Intent(context, PackActivity::class.java).putExtra(PackActivity.EXTRA_PACK_ID, item.pack.id)
                    )
                },
                onAddToWhatsApp = {
                    launchWhatsApp(context, item.pack) { intent -> whatsAppLauncher.launch(intent) }
                }
            )
        }
    }

    if (showNewPack) {
        TextFieldDialog(
            title = stringResource(R.string.packs_new),
            initialValue = "",
            placeholder = stringResource(R.string.packs_name_hint),
            maxLength = StickerPackRepository.MAX_NAME_LENGTH,
            confirmLabel = stringResource(R.string.packs_create),
            onConfirm = { name ->
                viewModel.createPack(name)
                showNewPack = false
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { showNewPack = false }
        )
    }
}

@Composable
private fun PackCard(
    item: PackItem,
    loadThumbnail: (File) -> Bitmap?,
    onOpen: () -> Unit,
    onAddToWhatsApp: () -> Unit
) {
    val colors = ClipTheme.colors
    ClipCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(item.pack.name, style = ClipType.title, color = colors.onBackground, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.format_count_of, item.count, StickerPackRepository.MAX_PER_PACK),
                style = ClipType.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurfaceVariant
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            repeat(PacksViewModel.THUMBNAILS) { index ->
                FileImage(
                    file = item.latestStickers.getOrNull(index),
                    loader = loadThumbnail,
                    modifier = Modifier.weight(1f).aspectRatio(1f)
                )
            }
        }
        if (item.canAddToWhatsApp) {
            SecondaryButton(text = stringResource(R.string.common_add_to_whatsapp), onClick = onAddToWhatsApp)
        } else {
            val missing = StickerPackRepository.MIN_PER_PACK - item.count
            Text(
                pluralStringResource(R.plurals.packs_missing, missing, missing),
                style = ClipType.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/** Opens WhatsApp to add or update [pack], showing a message when that is not possible. */
internal fun launchWhatsApp(context: Context, pack: StickerPack, launch: (Intent) -> Unit) {
    val intent = WhatsApp.addPackIntent(context, pack)
    if (intent == null) {
        toast(context, context.getString(R.string.common_whatsapp_not_installed))
        return
    }
    try {
        launch(intent)
    } catch (_: Exception) {
        toast(context, context.getString(R.string.common_whatsapp_open_failed))
    }
}

internal fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
