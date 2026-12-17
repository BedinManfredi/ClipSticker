package com.bedinmanfredi.clipsticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * WebP animato senza NDK: ogni fotogramma viene compresso con l'encoder WebP di sistema
 * e il suo bitstream (ALPH + VP8/VP8L) viene incapsulato in un chunk ANMF.
 */
object AnimatedWebp {

    fun encode(frames: List<Bitmap>, size: Int, quality: Int, frameMs: Int): ByteArray {
        val canvasBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        val chunks = ByteArrayOutputStream()
        var hasAlpha = false
        try {
            for (frame in frames) {
                canvasBmp.eraseColor(Color.TRANSPARENT)
                canvas.drawBitmap(
                    frame,
                    ((size - frame.width) / 2).toFloat(),
                    ((size - frame.height) / 2).toFloat(),
                    null,
                )
                val still = ByteArrayOutputStream()
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                canvasBmp.compress(format, quality, still)
                val image = extractImageChunks(still.toByteArray())
                if (image.alpha) hasAlpha = true

                val anmf = ByteArrayOutputStream()
                anmf.write24(0) // X / 2
                anmf.write24(0) // Y / 2
                anmf.write24(size - 1)
                anmf.write24(size - 1)
                anmf.write24(frameMs)
                anmf.write(0x02) // nessun blending, nessuna disposal
                anmf.write(image.data)
                chunks.writeChunk("ANMF", anmf.toByteArray())
            }
        } finally {
            canvasBmp.recycle()
        }

        val vp8x = ByteArrayOutputStream().apply {
            write(0x02 or (if (hasAlpha) 0x10 else 0)) // animazione (+ alpha)
            write(0); write(0); write(0)
            write24(size - 1)
            write24(size - 1)
        }
        val anim = ByteArrayOutputStream().apply {
            write(0); write(0); write(0); write(0) // colore di sfondo BGRA
            write(0); write(0) // loop infinito
        }
        val body = ByteArrayOutputStream().apply {
            writeChunk("VP8X", vp8x.toByteArray())
            writeChunk("ANIM", anim.toByteArray())
            write(chunks.toByteArray())
        }
        val bodyBytes = body.toByteArray()
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray(Charsets.US_ASCII))
            write32(4 + bodyBytes.size)
            write("WEBP".toByteArray(Charsets.US_ASCII))
            write(bodyBytes)
        }.toByteArray()
    }

    private class ImageChunks(val data: ByteArray, val alpha: Boolean)

    private fun extractImageChunks(webp: ByteArray): ImageChunks {
        require(webp.size > 12 && String(webp, 0, 4, Charsets.US_ASCII) == "RIFF" && String(webp, 8, 4, Charsets.US_ASCII) == "WEBP") {
            "WebP non valido"
        }
        val out = ByteArrayOutputStream()
        var alpha = false
        var pos = 12
        while (pos + 8 <= webp.size) {
            val fourcc = String(webp, pos, 4, Charsets.US_ASCII)
            val len = (webp[pos + 4].toInt() and 0xFF) or
                ((webp[pos + 5].toInt() and 0xFF) shl 8) or
                ((webp[pos + 6].toInt() and 0xFF) shl 16) or
                ((webp[pos + 7].toInt() and 0xFF) shl 24)
            val total = 8 + len + (len and 1)
            if (fourcc == "ALPH" || fourcc == "VP8 " || fourcc == "VP8L") {
                out.write(webp, pos, minOf(total, webp.size - pos))
                if (fourcc != "VP8 ") alpha = true
            }
            pos += total
        }
        return ImageChunks(out.toByteArray(), alpha)
    }

    private fun ByteArrayOutputStream.write24(v: Int) {
        write(v and 0xFF); write((v shr 8) and 0xFF); write((v shr 16) and 0xFF)
    }

    private fun ByteArrayOutputStream.write32(v: Int) {
        write(v and 0xFF); write((v shr 8) and 0xFF); write((v shr 16) and 0xFF); write((v shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeChunk(fourcc: String, payload: ByteArray) {
        write(fourcc.toByteArray(Charsets.US_ASCII))
        write32(payload.size)
        write(payload)
        if (payload.size and 1 == 1) write(0)
    }
}
