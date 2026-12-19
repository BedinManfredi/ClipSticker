package com.bedinmanfredi.opensticker.preview

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.os.bundleOf
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.packs.PackActivity
import com.bedinmanfredi.opensticker.sticker.StickerPackRepository
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.FileImage
import com.bedinmanfredi.opensticker.ui.components.ListRow
import com.bedinmanfredi.opensticker.ui.components.PrimaryButton
import com.bedinmanfredi.opensticker.ui.components.ProgressBar
import com.bedinmanfredi.opensticker.ui.components.ScreenHeader
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.components.TextFieldDialog
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Sizes
import com.bedinmanfredi.opensticker.ui.theme.Spacing
import java.io.File

/**
 * The preview of one capture or of several taken together: one page per capture, then, for
 * several, a page listing them all with their packs, and the stickers made all at once.
 */
@Composable
fun PreviewHost(onClose: () -> Unit, fresh: Boolean, batchViewModel: PreviewBatchViewModel = viewModel()) {
    val context = LocalContext.current
    val batch by batchViewModel.uiState.collectAsStateWithLifecycle()

    // One view model per capture, kept for as long as the preview is open.
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val baseExtras = (owner as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
        ?: CreationExtras.Empty
    val items = batch.files.map { file ->
        key(file.path) {
            viewModel<PreviewViewModel>(
                key = file.path,
                extras = MutableCreationExtras(baseExtras).apply {
                    set(
                        DEFAULT_ARGS_KEY,
                        bundleOf(PreviewActivity.EXTRA_PATH to file.path, PreviewActivity.EXTRA_FRESH to fresh)
                    )
                }
            )
        }
    }
    val states: List<State<PreviewUiState>> = items.map {
        key(it.file.path) { it.uiState.collectAsStateWithLifecycle() }
    }

    // A capture thrown away leaves the row; with none left there is nothing to do here.
    states.forEachIndexed { index, state ->
        val file = items[index].file
        key(file.path) {
            LaunchedEffect(state.value.deleted) {
                if (state.value.deleted) batchViewModel.remove(file)
            }
        }
    }
    LaunchedEffect(batch.files.isEmpty(), batch.done, batch.creating) {
        if (batch.files.isEmpty() && batch.done == null && !batch.creating) onClose()
    }

    LaunchedEffect(batch.done) {
        val done = batch.done ?: return@LaunchedEffect
        val text = when {
            done.count > 1 -> context.resources.getQuantityString(
                R.plurals.preview_stickers_made,
                done.count,
                done.count
            )
            done.soundLost -> context.getString(R.string.preview_sticker_added_silent, done.pack.name)
            else -> context.getString(R.string.preview_sticker_added, done.pack.name)
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        context.startActivity(
            Intent(context, PackActivity::class.java).putExtra(PackActivity.EXTRA_PACK_ID, done.pack.id)
        )
        onClose()
    }
    LaunchedEffect(batch.madeBeforeFailure) {
        val made = batch.madeBeforeFailure
        if (made == 0) return@LaunchedEffect
        val text = context.resources.getQuantityString(R.plurals.preview_stickers_made, made, made)
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        batchViewModel.failureTold()
    }

    BackHandler { if (!batchViewModel.back()) onClose() }
    val goBack = { if (!batchViewModel.back()) onClose() }

    val currentIndex = batch.current.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val current = items.getOrNull(currentIndex) ?: return
    if (batch.summary) {
        SummaryScreen(
            items = items,
            states = states.map { it.value },
            creating = batch.creating,
            progress = batch.progress,
            onOpen = batchViewModel::open,
            onCreate = { batchViewModel.createAll(items) },
            onBack = goBack
        )
    } else {
        key(current.file.path) {
            PreviewScreen(
                viewModel = current,
                batch = batch.files,
                loadThumbnail = current::thumbnail,
                enabled = !batch.creating,
                onOpen = batchViewModel::open,
                onPrimary = {
                    if (batch.isBatch) batchViewModel.next() else batchViewModel.createAll(listOf(current))
                },
                onBack = goBack
            )
        }
    }

    // The pack sheet of whichever capture asked for it, from its page or from the list.
    items.forEachIndexed { index, item ->
        val state = states[index].value
        key(item.file.path) { PackSheet(item, state) }
    }
}

@Composable
private fun PackSheet(item: PreviewViewModel, state: PreviewUiState) {
    var naming by remember { mutableStateOf(false) }
    val choices = state.packChoices
    if (choices != null && !naming) {
        PackChooserSheet(
            choices = choices,
            selectedId = state.selectedPackId,
            onSelect = item::selectPack,
            onNewPack = { naming = true },
            onConfirm = item::confirmPack,
            onDismiss = item::dismissPackChoice
        )
    }
    if (naming) {
        TextFieldDialog(
            title = stringResource(R.string.packs_new),
            initialValue = "",
            placeholder = stringResource(R.string.packs_name_hint),
            maxLength = StickerPackRepository.MAX_NAME_LENGTH,
            confirmLabel = stringResource(R.string.packs_create),
            onConfirm = { name ->
                item.createPack(name)
                naming = false
            },
            dismissLabel = stringResource(R.string.common_cancel),
            onDismiss = { naming = false }
        )
    }
}

/** All the captures about to become stickers, each with its pack, and the one button that makes them. */
@Composable
private fun SummaryScreen(
    items: List<PreviewViewModel>,
    states: List<PreviewUiState>,
    creating: Boolean,
    progress: Float,
    onOpen: (File) -> Unit,
    onCreate: () -> Unit,
    onBack: () -> Unit
) {
    val colors = AppTheme.colors
    Scaffold(containerColor = colors.background) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l)
        ) {
            ScreenHeader(title = stringResource(R.string.summary_title), onBack = onBack)
            Text(stringResource(R.string.summary_text), style = AppType.bodySmall, color = colors.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                items.forEachIndexed { index, item ->
                    val state = states[index]
                    AppCard(contentPadding = Spacing.s, onClick = if (creating) null else ({ onOpen(item.file) })) {
                        ListRow(
                            title = stringResource(R.string.summary_item, index + 1),
                            detail = state.pack?.let { stringResource(R.string.summary_in_pack, it.name) }
                                ?: stringResource(R.string.preview_pack_none),
                            leading = {
                                FileImage(
                                    file = item.file,
                                    loader = item::thumbnail,
                                    modifier = Modifier.size(Sizes.minTouchTarget),
                                    shape = AppShapes.button,
                                    contentScale = ContentScale.Crop
                                )
                            },
                            trailing = {
                                TextAction(
                                    text = stringResource(R.string.preview_pack_change),
                                    onClick = item::choosePack,
                                    enabled = !creating
                                )
                            }
                        )
                    }
                }
            }
            if (creating) ProgressBar(progress = progress)
            PrimaryButton(
                text = pluralStringResource(R.plurals.preview_create_count, items.size, items.size),
                onClick = onCreate,
                enabled = !creating
            )
        }
    }
}
