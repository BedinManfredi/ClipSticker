package com.bedinmanfredi.opensticker.preview

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Records a short sound from the microphone into a WAV file, for a sticker. Only runs while the
 * user keeps the recording panel open, after tapping "Record with the microphone".
 *
 * [onLevel] gets the loudness (0..1) of each piece as it arrives; [onLimit] is called when
 * [MAX_MS] is reached. Both are called from the recording thread.
 */
class MicRecorder(private val out: File, private val onLevel: (Float) -> Unit, private val onLimit: () -> Unit) {

    companion object {
        const val MAX_MS = 10_000L
        private const val RATE = 48_000

        /** Samples read at a time: a tenth of a second, one bar of the drawing. */
        private const val CHUNK_SAMPLES = RATE / 10
    }

    @Volatile
    private var running = false
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val pcm = ByteArrayOutputStream()

    /** Returns false when the phone does not let the app use the microphone. */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        return try {
            val minBytes = AudioRecord.getMinBufferSize(
                RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBytes, CHUNK_SAMPLES * 2 * 4)
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return false
            }
            recorder.startRecording()
            record = recorder
            running = true
            thread = Thread({ loop(recorder) }, "mic-recorder").also { it.start() }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Stops and writes the file. Returns false when nothing usable was recorded. */
    fun stop(): Boolean {
        halt()
        val bytes = synchronized(pcm) { pcm.toByteArray() }
        if (bytes.size < RATE / 2) return false
        return try {
            out.outputStream().use { stream ->
                stream.write(wavHeader(bytes.size))
                stream.write(bytes)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun cancel() {
        halt()
    }

    private fun halt() {
        running = false
        try {
            thread?.join(1000)
        } catch (_: InterruptedException) {}
        thread = null
        try {
            record?.stop()
        } catch (_: Exception) {}
        record?.release()
        record = null
    }

    private fun loop(recorder: AudioRecord) {
        val chunk = ByteArray(CHUNK_SAMPLES * 2)
        val maxBytes = (MAX_MS * RATE / 1000 * 2).toInt()
        var total = 0
        while (running) {
            val read = recorder.read(chunk, 0, chunk.size)
            if (read < 0) break
            if (read == 0) continue
            val keep = minOf(read, maxBytes - total)
            synchronized(pcm) { pcm.write(chunk, 0, keep) }
            total += keep
            val shorts = ByteBuffer.wrap(chunk, 0, read).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            var peak = 0
            while (shorts.hasRemaining()) peak = max(peak, abs(shorts.get().toInt()))
            onLevel(peak / 32767f)
            if (total >= maxBytes) {
                running = false
                onLimit()
            }
        }
    }

    /** The 44 bytes that make raw 16-bit mono samples a WAV file. */
    private fun wavHeader(dataBytes: Int): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(36 + dataBytes)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16)
        putShort(1)
        putShort(1)
        putInt(RATE)
        putInt(RATE * 2)
        putShort(2)
        putShort(16)
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataBytes)
    }.array()
}
