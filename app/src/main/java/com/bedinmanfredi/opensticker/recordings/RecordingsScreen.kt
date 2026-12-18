package com.bedinmanfredi.opensticker.recordings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.home.RecordingRow
import com.bedinmanfredi.opensticker.preview.PreviewActivity
import com.bedinmanfredi.opensticker.ui.components.AppCard
import com.bedinmanfredi.opensticker.ui.components.AppDialog
import com.bedinmanfredi.opensticker.ui.components.IconAction
import com.bedinmanfredi.opensticker.ui.components.SelectAllRow
import com.bedinmanfredi.opensticker.ui.components.SelectionMark
import com.bedinmanfredi.opensticker.ui.components.TextAction
import com.bedinmanfredi.opensticker.ui.theme.AppShapes
import com.bedinmanfredi.opensticker.ui.theme.AppTheme
import com.bedinmanfredi.opensticker.ui.theme.AppType
import com.bedinmanfredi.opensticker.ui.theme.Spacing
import java.io.File

/** The "Recordings" section: every recording kept in the app, to reopen or delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordingsScreen(viewModel: RecordingsViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Recordings waiting for the confirmation to be deleted.
    var toDelete by remember { mutableStateOf(emptySet<File>()) }

    // Recordings picked for deletion: a long press picks the first, then a tap adds or removes.
    var selected by remember { mutableStateOf(emptySet<File>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (selected.isEmpty()) {
                        stringResource(R.string.tab_recordings)
                    } else {
                        pluralStringResource(R.plurals.selection_count, selected.size, selected.size)
                    },
                    style = AppType.headline.copy(fontSize = 24.sp),
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f)
                )
                if (selected.isNotEmpty()) {
                    TextAction(text = stringResource(R.string.common_cancel), onClick = { selected = emptySet() })
                    IconAction(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.common_delete),
                        onClick = { toDelete = selected }
                    )
                }
            }
        }
        if (selected.isNotEmpty()) {
            item {
                val all = state.recordings.map { it.file }.toSet()
                // In the column of the marks of the cards: border, padding of the card, padding of the mark.
                SelectAllRow(
                    allSelected = selected.containsAll(all),
                    onClick = { selected = if (selected.containsAll(all)) emptySet() else all },
                    markEndPadding = 25.dp
                )
            }
        }
        state.message?.let { message ->
            item { AppCard { Text(message.resolve(), style = AppType.bodySmall, color = colors.onBackground) } }
        }
        items(state.recordings, key = { it.file.path }) { recording ->
            val file = recording.file
            val isSelected = file in selected
            val toggle = { selected = if (isSelected) selected - file else selected + file }
            val open = {
                context.startActivity(
                    Intent(context, PreviewActivity::class.java).putExtra(PreviewActivity.EXTRA_PATH, file.path)
                )
            }
            AppCard(
                modifier = Modifier
                    .clip(AppShapes.card)
                    .combinedClickable(
                        onClick = { if (selected.isNotEmpty()) toggle() else open() },
                        onLongClick = toggle
                    ),
                contentPadding = 12.dp
            ) {
                RecordingRow(recording, viewModel::thumbnail) {
                    if (selected.isNotEmpty()) {
                        SelectionMark(isSelected, Modifier.padding(12.dp))
                    } else {
                        IconAction(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.preview_delete),
                            onClick = { toDelete = setOf(file) }
                        )
                    }
                }
            }
        }
        item {
            Text(
                stringResource(
                    if (state.recordings.isEmpty()) R.string.home_recordings_empty else R.string.recordings_hint
                ),
                style = AppType.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }

    if (toDelete.isNotEmpty()) {
        val files = toDelete
        DeleteRecordingDialog(
            hasGalleryCopy = remember(files) { viewModel.hasGalleryCopy(files) },
            count = files.size,
            onDelete = { alsoFromGallery ->
                viewModel.delete(files, alsoFromGallery)
                toDelete = emptySet()
                selected = emptySet()
            },
            onDismiss = { toDelete = emptySet() }
        )
    }
}

/** Asks before deleting a recording; offers to delete the gallery copy too when there is one. */
@Composable
fun DeleteRecordingDialog(
    hasGalleryCopy: Boolean,
    onDelete: (alsoFromGallery: Boolean) -> Unit,
    onDismiss: () -> Unit,
    count: Int = 1
) {
    AppDialog(
        title = if (count == 1) {
            stringResource(R.string.recording_delete_title)
        } else {
            pluralStringResource(R.plurals.recordings_delete_title, count, count)
        },
        text = stringResource(R.string.recording_delete_text),
        confirmLabel = stringResource(R.string.common_delete),
        onConfirm = { onDelete(false) },
        dismissLabel = stringResource(R.string.common_cancel),
        onDismiss = onDismiss,
        secondaryLabel = if (hasGalleryCopy) stringResource(R.string.recording_delete_gallery) else null,
        onSecondary = { onDelete(true) }
    )
}
