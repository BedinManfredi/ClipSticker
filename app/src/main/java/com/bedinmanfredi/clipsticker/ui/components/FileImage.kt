package com.bedinmanfredi.clipsticker.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.bedinmanfredi.clipsticker.ui.theme.ClipShapes
import com.bedinmanfredi.clipsticker.ui.theme.ClipTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Thumbnail of a file, decoded off the main thread by [loader]. Shows a tinted box while loading
 * or when [file] is null (an empty slot).
 */
@Composable
fun FileImage(
    file: File?,
    loader: (File) -> Bitmap?,
    modifier: Modifier = Modifier,
    shape: Shape = ClipShapes.card,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, file) {
        value = if (file == null) null else withContext(Dispatchers.IO) { loader(file) }
    }
    Box(modifier.clip(shape).background(ClipTheme.colors.primaryContainer)) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}
