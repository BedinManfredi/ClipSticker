package com.bedinmanfredi.clipsticker.sticker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * Animated WebP without the NDK: each frame is compressed with the system WebP encoder and its
 * bitstream (ALPH + VP8/VP8L chunks) is wrapped in an ANMF chunk.
 */
object AnimatedWebp {

    fun encode(frames: List<Bitmap>, size: Int, quality: Int, frameMs: Int): ByteArray {
        val canvasBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        val chunks = ByteArrayOutputStream()
        var hasAlpha = false
        try {
            for (frame in frames) {
                canvasBitmap.eraseColor(Color.TRANSPARENT)
                canvas.drawBitmap(
                    frame,
                    ((size - frame.width) / 2).toFloat(),
                    ((size - frame.height) / 2).toFloat(),
                    null,
                )
                val still = ByteArrayOutputStream()
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= 30) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.WEBP
                }
                canvasBitmap.compress(format, quality, still)
                val image = extractImageChunks(still.toByteArray())
                if (image.alpha) hasAlpha = true

                val anmf = ByteArrayOutputStream()
                anmf.write24(0) // X / 2
                anmf.write24(0) // Y / 2
                anmf.write24(size - 1)
                anmf.write24(size - 1)
                anmf.write24(frameMs)
                anmf.write(0x02) // no blending, no disposal
                anmf.write(image.data)
                chunks.writeChunk("ANMF", anmf.toByteArray())
            }
        } finally {
            canvasBitmap.recycle()
        }

        val vp8x = ByteArrayOutputStream().apply {
            write(0x02 or (if (hasAlpha) 0x10 else 0)) // animation (+ alpha)
            write(0)
            write(0)
            write(0)
            write24(size - 1)
            write24(size - 1)
        }
        val anim = ByteArrayOutputStream().apply {
            repeat(4) { write(0) } // background colour, BGRA
            repeat(2) { write(0) } // loop forever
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
        require(
            webp.size > 12 &&
                String(webp, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(webp, 8, 4, Charsets.US_ASCII) == "WEBP",
        ) { "Not a WebP file" }
        val out = ByteArrayOutputStream()
        var alpha = false
        var position = 12
        while (position + 8 <= webp.size) {
            val fourcc = String(webp, position, 4, Charsets.US_ASCII)
            val length = (webp[position + 4].toInt() and 0xFF) or
                ((webp[position + 5].toInt() and 0xFF) shl 8) or
                ((webp[position + 6].toInt() and 0xFF) shl 16) or
                ((webp[position + 7].toInt() and 0xFF) shl 24)
            val total = 8 + length + (length and 1)
            if (fourcc == "ALPH" || fourcc == "VP8 " || fourcc == "VP8L") {
                out.write(webp, position, minOf(total, webp.size - position))
                if (fourcc != "VP8 ") alpha = true
            }
            position += total
        }
        return ImageChunks(out.toByteArray(), alpha)
    }

    private fun ByteArrayOutputStream.write24(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
    }

    private fun ByteArrayOutputStream.write32(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeChunk(fourcc: String, payload: ByteArray) {
        write(fourcc.toByteArray(Charsets.US_ASCII))
        write32(payload.size)
        write(payload)
        if (payload.size and 1 == 1) write(0)
    }
}
