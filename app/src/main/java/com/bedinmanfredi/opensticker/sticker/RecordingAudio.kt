package com.bedinmanfredi.opensticker.sticker

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** Reads the sound recorded together with a video: its shape for the preview, its samples for a sticker. */
object RecordingAudio {

    /** Below this peak (out of 32767) the track is treated as silent: nothing was playing, or the app blocked it. */
    private const val SILENCE_PEAK = 96
    private const val TIMEOUT_US = 10_000L

    class Pcm(val samples: ShortArray, val sampleRate: Int)

    /**
     * Loudness along the whole recording as [bars] values between 0 and 1, or null when the
     * recording has no sound worth keeping.
     */
    fun waveform(video: File, durationMs: Long, bars: Int): List<Float>? {
        if (durationMs <= 0L || bars <= 0) return null
        val peaks = IntArray(bars)
        val found = decode(video, 0L, Long.MAX_VALUE) { samples, count, rate, startUs ->
            for (i in 0 until count) {
                val timeMs = (startUs + i * 1_000_000L / rate) / 1000L
                val bar = (timeMs * bars / durationMs).toInt().coerceIn(0, bars - 1)
                val level = abs(samples[i].toInt())
                if (level > peaks[bar]) peaks[bar] = level
            }
        }
        val top = peaks.max()
        if (!found || top < SILENCE_PEAK) return null
        return peaks.map { it.toFloat() / top }
    }

    class Peaks(val values: List<Float>, val stepMs: Long, val durationMs: Long)

    /**
     * Loudness of a whole sound file, one value between 0 and 1 every [stepMs], or null when the
     * file cannot be read as sound. Used for sounds the user brings in, which can be long.
     */
    fun peaks(sound: File, stepMs: Long): Peaks? {
        var levels = IntArray(1024)
        var count = 0
        var endMs = 0L
        val found = decode(sound, 0L, Long.MAX_VALUE) { samples, size, rate, startUs ->
            for (i in 0 until size) {
                val timeMs = (startUs + i * 1_000_000L / rate) / 1000L
                val index = (timeMs / stepMs).toInt()
                if (index < 0) continue
                if (index >= levels.size) levels = levels.copyOf(max(levels.size * 2, index + 1))
                val level = abs(samples[i].toInt())
                if (level > levels[index]) levels[index] = level
                if (index >= count) count = index + 1
                if (timeMs > endMs) endMs = timeMs
            }
        }
        if (!found || count == 0) return null
        val top = max(1, levels.max())
        return Peaks(List(count) { levels[it].toFloat() / top }, stepMs, endMs)
    }

    /** Mono samples of the section, or null when the file has no sound track. */
    fun section(video: File, startMs: Long, endMs: Long): Pcm? {
        var out = ShortArray(48_000)
        var size = 0
        var sampleRate = 0
        val startUs = startMs * 1000L
        val endUs = endMs * 1000L
        val found = decode(video, startUs, endUs) { samples, count, rate, bufferStartUs ->
            sampleRate = rate
            for (i in 0 until count) {
                val timeUs = bufferStartUs + i * 1_000_000L / rate
                if (timeUs < startUs || timeUs >= endUs) continue
                if (size == out.size) out = out.copyOf(size * 2)
                out[size++] = samples[i]
            }
        }
        if (!found || size == 0 || sampleRate == 0) return null
        return Pcm(out.copyOf(size), sampleRate)
    }

    /**
     * Decodes the sound track between two times, mixed down to mono, and hands it over one buffer
     * at a time. Returns false when the file has no sound track or it cannot be read.
     */
    private fun decode(
        video: File,
        startUs: Long,
        endUs: Long,
        onSamples: (samples: ShortArray, count: Int, sampleRate: Int, startUs: Long) -> Unit
    ): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(video.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            extractor.selectTrack(track)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val format = extractor.getTrackFormat(track)
            if (format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_RAW) {
                readRaw(extractor, format, endUs, onSamples)
                return true
            }
            val codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            var mono = ShortArray(4096)
            var inputDone = false
            var idle = 0
            while (true) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(inIndex))
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        sampleRate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIndex >= 0 -> {
                        idle = 0
                        if (info.size > 0 && channels > 0) {
                            val buffer = checkNotNull(codec.getOutputBuffer(outIndex))
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                            val count = shorts.remaining() / channels
                            if (mono.size < count) mono = ShortArray(count)
                            for (i in 0 until count) {
                                var sum = 0
                                for (c in 0 until channels) sum += shorts.get(i * channels + c)
                                mono[i] = (sum / channels).toShort()
                            }
                            onSamples(mono, count, sampleRate, info.presentationTimeUs)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                    }
                    // A decoder that stops answering must not hang the screen.
                    inputDone && ++idle > 300 -> return true
                }
            }
        } catch (_: Exception) {
            return false
        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {}
            decoder?.release()
            extractor.release()
        }
    }

    /** Uncompressed sound (a WAV file, like the microphone recordings): 16-bit samples, read as they are. */
    private fun readRaw(
        extractor: MediaExtractor,
        format: MediaFormat,
        endUs: Long,
        onSamples: (samples: ShortArray, count: Int, sampleRate: Int, startUs: Long) -> Unit
    ) {
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        val buffer = ByteBuffer.allocate(256 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        var mono = ShortArray(4096)
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0 || extractor.sampleTime > endUs) return
            buffer.position(0)
            buffer.limit(size)
            val shorts = buffer.asShortBuffer()
            val count = shorts.remaining() / channels
            if (mono.size < count) mono = ShortArray(count)
            for (i in 0 until count) {
                var sum = 0
                for (c in 0 until channels) sum += shorts.get(i * channels + c)
                mono[i] = (sum / channels).toShort()
            }
            onSamples(mono, count, sampleRate, extractor.sampleTime)
            if (!extractor.advance()) return
        }
    }

    /** Brings samples to another rate by straight-line interpolation: enough for a short sticker sound. */
    fun resample(samples: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate == toRate || samples.isEmpty()) return samples
        val size = max(1, (samples.size.toLong() * toRate / fromRate).toInt())
        return ShortArray(size) { index ->
            val position = index.toDouble() * fromRate / toRate
            val left = position.toInt().coerceAtMost(samples.size - 1)
            val right = (left + 1).coerceAtMost(samples.size - 1)
            val fraction = position - left
            (samples[left] * (1 - fraction) + samples[right] * fraction).toInt().toShort()
        }
    }
}
