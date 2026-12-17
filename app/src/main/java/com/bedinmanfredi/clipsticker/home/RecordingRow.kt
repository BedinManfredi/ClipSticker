package com.bedinmanfredi.clipsticker.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.ui.components.FileImage
import com.bedinmanfredi.clipsticker.ui.components.ListRow
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import java.io.File
import java.text.DateFormat
import java.util.Date

/** A recording as a list row: thumbnail, date, duration and size, plus a trailing action. */
@Composable
fun RecordingRow(
    recording: RecordingItem,
    loadThumbnail: (File) -> Bitmap?,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit
) {
    val date = remember(recording.lastModified) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(recording.lastModified))
    }
    val detail = stringResource(
        R.string.format_detail_pair,
        if (recording.file.extension == "png") {
            stringResource(R.string.recording_photo)
        } else {
            stringResource(R.string.format_seconds, recording.durationMs / 1000f)
        },
        stringResource(R.string.format_megabytes, recording.sizeBytes / 1_048_576f)
    )
    ListRow(
        title = date,
        detail = detail,
        modifier = modifier,
        leading = {
            FileImage(
                file = recording.file,
                loader = loadThumbnail,
                modifier = Modifier.size(44.dp),
                shape = ClipShapes.button,
                contentScale = ContentScale.Crop
            )
        },
        trailing = trailing
    )
}
