package com.bedinmanfredi.clipsticker.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Recordings are MP4 files kept in the app's private storage until the user exports them. */
class RecordingRepository(context: Context) {

    private companion object {
        const val THUMBNAIL_SIZE = 160
    }

    private val appContext = context.applicationContext

    private fun dir(): File = File(appContext.filesDir, "recordings").apply { mkdirs() }

    fun newFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir(), "clip_$stamp.mp4")
    }

    fun list(): List<File> = dir().listFiles { f -> f.extension == "mp4" }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()

    /** True when the recording was saved to the gallery from this installation of the app. */
    fun hasGalleryCopy(file: File): Boolean = savedCopyMarker(file).exists()

    /**
     * Deletes the recording from the app. With [alsoFromGallery] it also deletes the copy saved to
     * the gallery; returns false only when that copy could not be deleted.
     */
    fun delete(file: File, alsoFromGallery: Boolean = false): Boolean {
        val marker = savedCopyMarker(file)
        var galleryDeleted = true
        if (alsoFromGallery && marker.exists()) {
            galleryDeleted = try {
                appContext.contentResolver.delete(Uri.parse(marker.readText()), null, null)
                true
            } catch (_: Exception) {
                false
            }
        }
        marker.delete()
        file.delete()
        return galleryDeleted
    }

    private fun savedCopyMarker(file: File): File = File(file.parentFile, file.name + ".saved")

    fun durationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            retriever.release()
        }
    }

    /** Small first-frame thumbnail, or null when the file can't be read. */
    fun thumbnail(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                THUMBNAIL_SIZE,
                THUMBNAIL_SIZE
            )
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    /** Copies the MP4 to Movies/ClipSticker. Returns false if the copy failed. */
    fun saveToGallery(file: File): Boolean {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ClipSticker")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return false
        return try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                resolver.delete(uri, null, null)
                return false
            }
            out.use { stream -> file.inputStream().use { it.copyTo(stream) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            savedCopyMarker(file).writeText(uri.toString())
            true
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }
}
