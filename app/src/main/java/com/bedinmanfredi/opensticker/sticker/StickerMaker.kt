package com.bedinmanfredi.opensticker.sticker

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class StickerException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NO_FRAMES, TOO_HEAVY, PACK_UNAVAILABLE }
}

/**
 * Turns a section of a recording into an animated WhatsApp sticker (512x512, max 500 KB, max 10 s),
 * or a photo into a still one (512x512, max 100 KB).
 */
class StickerMaker(private val packs: StickerPackRepository) {

    companion object {
        const val MAX_DURATION_MS = 10_000L
        private const val MAX_BYTES = 500 * 1024
        private const val MAX_STILL_BYTES = 100 * 1024

        /** WebP qualities tried in order for a still sticker, until the file fits the size limit. */
        private val STILL_QUALITIES = listOf(90, 80, 70, 60, 50, 40, 30, 20)
        private const val SIZE = 512
        private const val TRAY_SIZE = 96
        private const val EXTRACT_FPS = 12

        /** Attempts in order, as (fps, quality): go down until the file fits the size limit. */
        private val ATTEMPTS = listOf(
            12 to 75,
            12 to 55,
            10 to 45,
            10 to 35,
            8 to 30,
            6 to 25,
            5 to 15
        )
    }

    /** [soundLost] is true when a sound was asked for but could not be made: the sticker is silent. */
    class Result(val pack: StickerPack, val bytes: Int, val fps: Int, val soundLost: Boolean = false)

    @Throws(StickerException::class)
    fun make(
        video: File,
        startMs: Long,
        endMs: Long,
        packId: String,
        soundClip: StickerSound.Clip?,
        progress: (Float) -> Unit
    ): Result {
        val durationMs = (endMs - startMs).coerceIn(200L, MAX_DURATION_MS)
        val sound = soundClip?.let { StickerSound.make(it) }
        val frames = ArrayList<Bitmap>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(video.path)
            val count = max(2, (durationMs * EXTRACT_FPS / 1000).toInt())
            for (i in 0 until count) {
                val timeUs = (startMs + i * 1000L / EXTRACT_FPS) * 1000L
                val source = retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, SIZE, SIZE)
                if (source != null) {
                    frames += fitRgb565(source)
                    source.recycle()
                }
                progress(0.7f * (i + 1) / count)
            }
            if (frames.size < 2) throw StickerException(StickerException.Reason.NO_FRAMES)

            for ((attemptIndex, attempt) in ATTEMPTS.withIndex()) {
                val (fps, quality) = attempt
                val selected = pick(frames, fps)
                val frameMs = max(8, (durationMs / selected.size).toInt())
                val webp = AnimatedWebp.encode(selected, SIZE, quality, frameMs)
                progress(0.7f + 0.3f * (attemptIndex + 1) / ATTEMPTS.size)
                if (webp.size <= MAX_BYTES) {
                    val pack = packs.addSticker(packId, webp, trayPng(frames.first()), animated = true, sound = sound)
                        ?: throw StickerException(StickerException.Reason.PACK_UNAVAILABLE)
                    progress(1f)
                    return Result(pack, webp.size, fps, soundLost = soundClip != null && sound == null)
                }
            }
            throw StickerException(StickerException.Reason.TOO_HEAVY)
        } finally {
            retriever.release()
            frames.forEach { it.recycle() }
        }
    }

    /** Still sticker from a photo: the picture fitted and centred on a transparent 512x512 canvas. */
    @Throws(StickerException::class)
    fun makeStill(image: File, packId: String, soundClip: StickerSound.Clip? = null): Result {
        val sound = soundClip?.let { StickerSound.make(it) }
        val source = BitmapFactory.decodeFile(image.path) ?: throw StickerException(StickerException.Reason.NO_FRAMES)
        val canvasBitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        try {
            val scale = min(SIZE.toFloat() / source.width, SIZE.toFloat() / source.height)
            val width = max(1, (source.width * scale).roundToInt())
            val height = max(1, (source.height * scale).roundToInt())
            val left = (SIZE - width) / 2
            val top = (SIZE - height) / 2
            Canvas(canvasBitmap).drawBitmap(
                source,
                null,
                Rect(left, top, left + width, top + height),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= 30) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            for (quality in STILL_QUALITIES) {
                val out = ByteArrayOutputStream()
                canvasBitmap.compress(format, quality, out)
                if (out.size() <= MAX_STILL_BYTES) {
                    val pack =
                        packs.addSticker(packId, out.toByteArray(), trayPng(source), animated = false, sound = sound)
                            ?: throw StickerException(StickerException.Reason.PACK_UNAVAILABLE)
                    return Result(pack, out.size(), 0, soundLost = soundClip != null && sound == null)
                }
            }
            throw StickerException(StickerException.Reason.TOO_HEAVY)
        } finally {
            canvasBitmap.recycle()
            source.recycle()
        }
    }

    private fun pick(frames: List<Bitmap>, fps: Int): List<Bitmap> {
        if (fps >= EXTRACT_FPS) return frames
        val out = ArrayList<Bitmap>()
        var k = 0
        while (true) {
            val index = (k * EXTRACT_FPS.toFloat() / fps).roundToInt()
            if (index >= frames.size) break
            out += frames[index]
            k++
        }
        return if (out.size >= 2) out else frames.take(2)
    }

    /** Scales the frame to fit 512x512 keeping its aspect ratio (RGB_565 to save memory). */
    private fun fitRgb565(source: Bitmap): Bitmap {
        val scale = min(SIZE.toFloat() / source.width, SIZE.toFloat() / source.height)
        val width = max(1, (source.width * scale).roundToInt())
        val height = max(1, (source.height * scale).roundToInt())
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(source, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun trayPng(frame: Bitmap): ByteArray {
        val tray = Bitmap.createBitmap(TRAY_SIZE, TRAY_SIZE, Bitmap.Config.ARGB_8888)
        val scale = min(TRAY_SIZE.toFloat() / frame.width, TRAY_SIZE.toFloat() / frame.height)
        val width = (frame.width * scale).roundToInt()
        val height = (frame.height * scale).roundToInt()
        val left = (TRAY_SIZE - width) / 2
        val top = (TRAY_SIZE - height) / 2
        Canvas(tray).drawBitmap(
            frame,
            null,
            Rect(left, top, left + width, top + height),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )
        val out = ByteArrayOutputStream()
        tray.compress(Bitmap.CompressFormat.PNG, 100, out)
        tray.recycle()
        return out.toByteArray()
    }
}
