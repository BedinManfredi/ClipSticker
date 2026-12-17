package com.bedinmanfredi.opensticker.sticker

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Sound of a sticker, as WhatsApp wants it: mono Opus in an Ogg file (".opus"), at most 10 seconds
 * and 256 KB. One sound that fails WhatsApp's checks makes it refuse the whole pack, so anything
 * doubtful returns null and the sticker stays silent.
 */
object StickerSound {

    const val EXTENSION = "opus"

    private const val RATE = 48_000
    private const val BIT_RATE = 32_000
    private const val MAX_BYTES = 256 * 1024
    private const val MAX_DURATION_MS = 10_000L

    /** Pre-skip of the Opus encoder when it does not say: the usual value at 48 kHz. */
    private const val DEFAULT_PRE_SKIP = 312
    private const val TIMEOUT_US = 10_000L

    /**
     * A piece of a sound file: the recording itself, a file the user picked or a microphone take.
     * [delayMs] is the silence before it, when the sound starts after the beginning of the sticker.
     */
    class Clip(val file: File, val startMs: Long, val endMs: Long, val delayMs: Long = 0L)

    /** The clip as an ".opus" file, or null when there is no usable sound. */
    fun make(clip: Clip): ByteArray? = try {
        val delayMs = clip.delayMs.coerceIn(0L, MAX_DURATION_MS)
        val endMs = minOf(clip.endMs, clip.startMs + MAX_DURATION_MS - delayMs)
        val pcm = RecordingAudio.section(clip.file, clip.startMs, endMs)
        if (pcm == null) {
            null
        } else {
            val sound = RecordingAudio.resample(pcm.samples, pcm.sampleRate, RATE)
            val silence = (delayMs * RATE / 1000).toInt()
            val samples = if (silence ==
                0
            ) {
                sound
            } else {
                ShortArray(silence + sound.size).also { sound.copyInto(it, silence) }
            }
            encode(samples)?.takeIf { it.size <= MAX_BYTES }
        }
    } catch (_: Exception) {
        null
    }

    private fun encode(samples: ShortArray): ByteArray? {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val packets = ArrayList<ByteArray>()
            var preSkip: Int? = null
            val info = MediaCodec.BufferInfo()
            var fed = 0
            var inputDone = false
            var idle = 0
            while (true) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(inIndex))
                        buffer.clear()
                        val count = minOf(buffer.remaining() / 2, samples.size - fed)
                        buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(samples, fed, count)
                        val timeUs = fed * 1_000_000L / RATE
                        fed += count
                        inputDone = fed >= samples.size
                        val flags = if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                        codec.queueInputBuffer(inIndex, 0, count * 2, timeUs, flags)
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (outIndex >= 0) {
                    idle = 0
                    val bytes = read(checkNotNull(codec.getOutputBuffer(outIndex)), info)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        preSkip = preSkip ?: OggOpus.preSkipFrom(bytes)
                    } else if (bytes.isNotEmpty()) {
                        packets += bytes
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (inputDone && ++idle > 300) {
                    break
                }
            }
            if (packets.isEmpty()) return null
            return OggOpus.write(packets, 1, preSkip ?: DEFAULT_PRE_SKIP, RATE, samples.size.toLong())
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {}
            codec.release()
        }
    }

    private fun read(buffer: ByteBuffer, info: MediaCodec.BufferInfo): ByteArray {
        val bytes = ByteArray(info.size)
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        buffer.get(bytes)
        return bytes
    }
}
