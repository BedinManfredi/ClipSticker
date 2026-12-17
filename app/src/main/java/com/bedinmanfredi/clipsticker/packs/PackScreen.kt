package com.bedinmanfredi.clipsticker.packs

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.sticker.StickerPackRepository
import com.bedinmanfredi.clipsticker.sticker.WhatsApp
import com.bedinmanfredi.clipsticker.ui.components.ClipDialog
import com.bedinmanfredi.clipsticker.ui.components.FileImage
import com.bedinmanfredi.clipsticker.ui.components.IconAction
import com.bedinmanfredi.clipsticker.ui.components.PrimaryButton
import com.bedinmanfredi.clipsticker.ui.components.ScreenHeader
import com.bedinmanfredi.clipsticker.ui.components.SectionHeader
import com.bedinmanfredi.clipsticker.ui.components.SelectionMark
import com.bedinmanfredi.clipsticker.ui.components.TextAction
import com.bedinmanfredi.clipsticker.ui.components.TextFieldDialog
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PackScreen(onBack: () -> Unit, viewModel: PackViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var deletingPack by remember { mutableStateOf(false) }
    // Stickers picked for deletion: a long press picks the first, then a tap adds or removes.
    var selected by remember { mutableStateOf(emptySet<File>()) }
    var deletingStickers by remember { mutableStateOf(false) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    LaunchedEffect(state.gone) {
        if (state.gone) onBack()
    }

    val whatsAppLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            WhatsApp.validationError(result.resultCode, result.data)?.let { reason ->
                toast(context, context.getString(R.string.common_whatsapp_rejected, reason))
            }
        }

    val pack = state.pack
    Scaffold(containerColor = colors.background) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m)
        ) {
            if (selected.isEmpty()) {
                ScreenHeader(title = pack?.name.orEmpty(), onBack = onBack) {
                    IconAction(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.pack_rename),
                        onClick = { renaming = true }
                    )
                }
            } else {
                ScreenHeader(
                    title = pluralStringResource(R.plurals.selection_count, selected.size, selected.size),
                    onBack = { selected = emptySet() }
                ) {
                    IconAction(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.common_delete),
                        onClick = { deletingStickers = true }
                    )
                }
            }
            SectionHeader(
                title = pluralStringResource(R.plurals.pack_sticker_count, state.stickers.size, state.stickers.size),
                trailing = stringResource(R.string.pack_max, StickerPackRepository.MAX_PER_PACK)
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s)
            ) {
                items(state.stickers, key = { it.path }) { sticker ->
                    val isSelected = sticker in selected
                    val toggle = { selected = if (isSelected) selected - sticker else selected + sticker }
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(ClipShapes.card)
                            .combinedClickable(
                                onClick = { if (selected.isNotEmpty()) toggle() },
                                onLongClick = toggle
                            )
                    ) {
                        FileImage(file = sticker, loader = viewModel::thumbnail, modifier = Modifier.fillMaxSize())
                        if (selected.isNotEmpty()) {
                            SelectionMark(isSelected, Modifier.align(Alignment.TopEnd).padding(Spacing.s))
                        }
                    }
                }
            }
            Text(
                stringResource(if (state.stickers.isEmpty()) R.string.pack_empty else R.string.pack_long_press_hint),
                style = ClipType.bodySmall,
                color = colors.onSurfaceVariant
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PrimaryButton(
                    text = stringResource(R.string.common_add_to_whatsapp),
                    onClick = {
                        if (pack != null) launchWhatsApp(context, pack) { intent -> whatsAppLauncher.launch(intent) }
                    },
                    enabled = state.canAddToWhatsApp
                )
                TextAction(text = stringResource(R.string.pack_delete), onClick = { deletingPack = true })
            }
        }
    }

    if (renaming && pack != null) {
        TextFieldDialog(
            title = stringResource(R.string.pack_rename),
            initialValue = pack.name,
            placeholder = stringResource(R.string.packs_name_hint),
            maxLength = StickerPackRepository.MAX_NAME_LENGTH,
            confirmLabel = stringResource(R.string.common_save),
            onConfirm = { name ->
                viewModel.rename(name)
                renaming = false
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { renaming = false }
        )
    }
    if (deletingStickers) {
        ClipDialog(
            title = pluralStringResource(R.plurals.pack_stickers_delete_title, selected.size, selected.size),
            text = stringResource(R.string.pack_sticker_delete_text),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                viewModel.deleteStickers(selected.toList())
                selected = emptySet()
                deletingStickers = false
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { deletingStickers = false }
        )
    }
    if (deletingPack) {
        ClipDialog(
            title = stringResource(R.string.pack_delete_title),
            text = stringResource(R.string.pack_delete_text),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                deletingPack = false
                viewModel.deletePack()
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { deletingPack = false }
        )
    }
}
