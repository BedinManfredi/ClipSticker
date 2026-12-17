package com.bedinmanfredi.clipsticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Converte un tratto di registrazione in uno sticker animato WhatsApp (512×512, ≤ 500 KB, ≤ 10 s). */
object StickerMaker {

    const val MAX_DURATION_MS = 10_000L
    private const val MAX_BYTES = 500 * 1024
    private const val SIZE = 512
    private const val TRAY_SIZE = 96
    private const val EXTRACT_FPS = 12

    /** Tentativi in ordine: (fps, qualità). Si scende finché il file sta sotto il limite. */
    private val ATTEMPTS = listOf(
        12 to 75, 12 to 55, 10 to 45, 10 to 35, 8 to 30, 6 to 25, 5 to 15,
    )

    class Result(val pack: StickerStore.Pack, val bytes: Int, val fps: Int)

    fun make(
        context: Context,
        video: File,
        startMs: Long,
        endMs: Long,
        progress: (Float) -> Unit,
    ): Result {
        val durationMs = (endMs - startMs).coerceIn(200L, MAX_DURATION_MS)
        val frames = ArrayList<Bitmap>()
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(video.path)
            val count = max(2, (durationMs * EXTRACT_FPS / 1000).toInt())
            for (i in 0 until count) {
                val tUs = (startMs + i * 1000L / EXTRACT_FPS) * 1000L
                val src = mmr.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST, SIZE, SIZE)
                if (src != null) {
                    frames += fit565(src)
                    src.recycle()
                }
                progress(0.7f * (i + 1) / count)
            }
            check(frames.size >= 2) { "Impossibile leggere i fotogrammi della registrazione" }

            for ((n, attempt) in ATTEMPTS.withIndex()) {
                val (fps, quality) = attempt
                val selected = pick(frames, fps)
                val frameMs = max(8, (durationMs / selected.size).toInt())
                val webp = AnimatedWebp.encode(selected, SIZE, quality, frameMs)
                progress(0.7f + 0.3f * (n + 1) / ATTEMPTS.size)
                if (webp.size <= MAX_BYTES) {
                    val pack = StickerStore.addSticker(context, webp, trayPng(frames.first()))
                    progress(1f)
                    return Result(pack, webp.size, fps)
                }
            }
            error("Sticker troppo pesante anche alla qualità minima: prova un tratto più corto o un'area più piccola")
        } finally {
            mmr.release()
            frames.forEach { it.recycle() }
        }
    }

    private fun pick(frames: List<Bitmap>, fps: Int): List<Bitmap> {
        if (fps >= EXTRACT_FPS) return frames
        val out = ArrayList<Bitmap>()
        var k = 0
        while (true) {
            val idx = (k * EXTRACT_FPS.toFloat() / fps).roundToInt()
            if (idx >= frames.size) break
            out += frames[idx]
            k++
        }
        return if (out.size >= 2) out else frames.take(2)
    }

    /** Riduce il fotogramma per stare in 512×512 mantenendo le proporzioni (RGB_565 per risparmiare memoria). */
    private fun fit565(src: Bitmap): Bitmap {
        val scale = min(SIZE.toFloat() / src.width, SIZE.toFloat() / src.height)
        val w = max(1, (src.width * scale).roundToInt())
        val h = max(1, (src.height * scale).roundToInt())
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(src, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun trayPng(frame: Bitmap): ByteArray {
        val tray = Bitmap.createBitmap(TRAY_SIZE, TRAY_SIZE, Bitmap.Config.ARGB_8888)
        val scale = min(TRAY_SIZE.toFloat() / frame.width, TRAY_SIZE.toFloat() / frame.height)
        val w = (frame.width * scale).roundToInt()
        val h = (frame.height * scale).roundToInt()
        val left = (TRAY_SIZE - w) / 2
        val top = (TRAY_SIZE - h) / 2
        Canvas(tray).drawBitmap(frame, null, Rect(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        val out = ByteArrayOutputStream()
        tray.compress(Bitmap.CompressFormat.PNG, 100, out)
        tray.recycle()
        return out.toByteArray()
    }
}
