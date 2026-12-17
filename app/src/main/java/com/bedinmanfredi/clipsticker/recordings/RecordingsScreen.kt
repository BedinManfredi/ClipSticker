package com.bedinmanfredi.clipsticker.recordings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.home.RecordingRow
import com.bedinmanfredi.clipsticker.preview.PreviewActivity
import com.bedinmanfredi.clipsticker.ui.components.ClipCard
import com.bedinmanfredi.clipsticker.ui.components.ClipDialog
import com.bedinmanfredi.clipsticker.ui.components.IconAction
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import com.bedinmanfredi.clipsticker.ui.theme.ClipType
import com.bedinmanfredi.clipsticker.ui.theme.Spacing
import java.io.File

/** The "Recordings" section: every recording kept in the app, to reopen or delete. */
@Composable
fun RecordingsScreen(viewModel: RecordingsViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = ClipTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<File?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m)
    ) {
        item {
            Text(
                stringResource(R.string.tab_recordings),
                style = ClipType.headline.copy(fontSize = 24.sp),
                color = colors.onBackground
            )
        }
        state.message?.let { message ->
            item { ClipCard { Text(message.resolve(), style = ClipType.bodySmall, color = colors.onBackground) } }
        }
        items(state.recordings, key = { it.file.path }) { recording ->
            ClipCard(
                contentPadding = 12.dp,
                onClick = {
                    context.startActivity(
                        Intent(context, PreviewActivity::class.java)
                            .putExtra(PreviewActivity.EXTRA_PATH, recording.file.path)
                    )
                }
            ) {
                RecordingRow(recording, viewModel::thumbnail) {
                    IconAction(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.preview_delete),
                        onClick = { toDelete = recording.file }
                    )
                }
            }
        }
        item {
            Text(
                stringResource(
                    if (state.recordings.isEmpty()) R.string.home_recordings_empty else R.string.recordings_hint
                ),
                style = ClipType.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }

    toDelete?.let { file ->
        DeleteRecordingDialog(
            hasGalleryCopy = remember(file) { viewModel.hasGalleryCopy(file) },
            onDelete = { alsoFromGallery ->
                viewModel.delete(file, alsoFromGallery)
                toDelete = null
            },
            onDismiss = { toDelete = null }
        )
    }
}

/** Asks before deleting a recording; offers to delete the gallery copy too when there is one. */
@Composable
fun DeleteRecordingDialog(
    hasGalleryCopy: Boolean,
    onDelete: (alsoFromGallery: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ClipDialog(
        title = stringResource(R.string.recording_delete_title),
        text = stringResource(R.string.recording_delete_text),
        confirmLabel = stringResource(R.string.common_delete),
        onConfirm = { onDelete(false) },
        dismissLabel = stringResource(R.string.common_cancel),
        onDismiss = onDismiss,
        secondaryLabel = if (hasGalleryCopy) stringResource(R.string.recording_delete_gallery) else null,
        onSecondary = { onDelete(true) }
    )
}
