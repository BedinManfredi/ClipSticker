package com.bedinmanfredi.opensticker.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recordings are MP4 files, and photos of an area PNG files, kept in the app's private storage
 * until the user exports them. Photos live in the same list as the videos.
 */
class RecordingRepository(context: Context) {

    private companion object {
        const val THUMBNAIL_SIZE = 160

        /** Black check: frames looked at, points per side on each, and the darkest that is not black. */
        const val BLACK_CHECK_FRAMES = 6
        const val BLACK_CHECK_GRID = 24
        const val BLACK_LEVEL = 16

        /** Pictures brought in from the phone are scaled down to this side: a sticker is 512 px. */
        private const val MAX_IMPORTED_SIDE = 2048
    }

    private val appContext = context.applicationContext

    private fun dir(): File = File(appContext.filesDir, "recordings").apply { mkdirs() }

    fun newFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir(), "clip_$stamp.mp4")
    }

    fun newPhotoFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir(), "clip_$stamp.png")
    }

    /** Files for several recordings made at the same instant (more areas recorded together). */
    fun newFiles(count: Int, photo: Boolean): List<File> {
        if (count == 1) return listOf(if (photo) newPhotoFile() else newFile())
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val extension = if (photo) "png" else "mp4"
        return List(count) { File(dir(), "clip_${stamp}_${it + 1}.$extension") }
    }

    fun isPhoto(file: File): Boolean = file.extension == "png"

    /**
     * Copies a video or a picture chosen from the phone among the recordings, so it can be turned
     * into a sticker like one of them. Returns null when it is neither, or cannot be read.
     */
    fun importMedia(uri: Uri): File? = try {
        val resolver = appContext.contentResolver
        val type = resolver.getType(uri).orEmpty()
        when {
            type.startsWith("video/") -> {
                val file = newFile()
                val copied = try {
                    resolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } != null
                } catch (_: Exception) {
                    false
                }
                // A file that is not really a video is of no use among the recordings.
                if (copied && durationMs(file) > 0L) {
                    file
                } else {
                    file.delete()
                    null
                }
            }
            type.startsWith("image/") -> {
                val source = ImageDecoder.createSource(resolver, uri)
                val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > MAX_IMPORTED_SIDE) {
                        val scale = MAX_IMPORTED_SIDE.toFloat() / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
                newPhotoFile().also { file ->
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    fun list(): List<File> = dir().listFiles { f -> f.extension == "mp4" || f.extension == "png" }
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

    /** Full picture of a photo, or null when the file can't be read. */
    fun photo(file: File): Bitmap? = BitmapFactory.decodeFile(file.path)

    /** Width over height of a recording as it is shown (a video filmed upright counts as upright); 1 if unknown. */
    fun aspect(file: File): Float {
        var width = 0
        var height = 0
        if (isPhoto(file)) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            width = bounds.outWidth
            height = bounds.outHeight
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                fun read(key: Int): Int = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
                width = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                height = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val turned = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
                if (turned) width = height.also { height = width }
            } catch (_: Exception) {
                // Unknown size: treated as square below.
            } finally {
                retriever.release()
            }
        }
        return if (width > 0 && height > 0) width.toFloat() / height else 1f
    }

    /** Length of a recording; 0 for a photo. */
    fun durationMs(file: File): Long {
        if (isPhoto(file)) return 0L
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
        if (isPhoto(file)) return photoThumbnail(file)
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

    /**
     * True when the photo, or every frame looked at along the video, is black all over: what an
     * app that does not let itself be captured leaves in a recording.
     */
    fun looksBlack(file: File): Boolean {
        val frames = if (isPhoto(file)) listOfNotNull(photoThumbnail(file)) else stripFrames(file, BLACK_CHECK_FRAMES)
        return frames.isNotEmpty() && frames.all(::isBlack)
    }

    private fun isBlack(picture: Bitmap): Boolean {
        val stepX = maxOf(1, picture.width / BLACK_CHECK_GRID)
        val stepY = maxOf(1, picture.height / BLACK_CHECK_GRID)
        var y = stepY / 2
        while (y < picture.height) {
            var x = stepX / 2
            while (x < picture.width) {
                val pixel = picture.getPixel(x, y)
                if (Color.red(pixel) > BLACK_LEVEL ||
                    Color.green(pixel) > BLACK_LEVEL ||
                    Color.blue(pixel) > BLACK_LEVEL
                ) {
                    return false
                }
                x += stepX
            }
            y += stepY
        }
        return true
    }

    /** [count] small frames spread along the recording, for the strip where the section is chosen. */
    fun stripFrames(file: File, count: Int): List<Bitmap> {
        val durationMs = durationMs(file)
        if (durationMs <= 0L) return emptyList()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            (0 until count).mapNotNull { index ->
                val timeUs = durationMs * 1000L * (2 * index + 1) / (2 * count)
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMBNAIL_SIZE,
                    THUMBNAIL_SIZE
                )
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            retriever.release()
        }
    }

    private fun photoThumbnail(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMBNAIL_SIZE && bounds.outHeight / (sample * 2) >= THUMBNAIL_SIZE) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /**
     * Copies a video to Movies/OpenSticker, or a photo to Pictures/OpenSticker. Returns false if
     * the copy failed. (The column names are the same for videos and images.)
     */
    fun saveToGallery(file: File): Boolean {
        val photo = isPhoto(file)
        val resolver = appContext.contentResolver
        val folder = if (photo) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, if (photo) "image/png" else "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "$folder/OpenSticker")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = if (photo) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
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
