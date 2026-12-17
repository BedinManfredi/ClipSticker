package com.bedinmanfredi.opensticker.recording

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.util.Log
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Captures what the phone is playing (never the microphone) and encodes it to AAC for the
 * recording. Apps can forbid this capture: their sound then comes out as silence.
 *
 * [videoStartNanos] returns the [System.nanoTime] of the first video frame, or a negative value
 * until there is one: sound before that moment is thrown away, so both tracks start together.
 */
class PlaybackAudioEncoder private constructor(
    private val record: AudioRecord,
    private val encoder: MediaCodec,
    private val videoStartNanos: () -> Long,
    private val write: (ByteBuffer, MediaCodec.BufferInfo) -> Unit
) {
    companion object {
        private const val TAG = "PlaybackAudioEncoder"
        private const val RATE = 48_000
        private const val BIT_RATE = 96_000

        /** Samples read at a time: one AAC frame. */
        private const val CHUNK_SAMPLES = 1024

        /**
         * Track description for the muxer, known before any sound is encoded so the file can
         * start with the first video frame. "csd-0" is the AAC header for AAC-LC, 48 kHz, mono.
         */
        val trackFormat: MediaFormat
            get() = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setByteBuffer("csd-0", ByteBuffer.wrap(byteArrayOf(0x11, 0x88.toByte())))
            }

        /** Starts capturing, or returns null when the phone refuses (recording goes on without sound). */
        @SuppressLint("MissingPermission")
        fun start(
            projection: MediaProjection,
            videoStartNanos: () -> Long,
            write: (ByteBuffer, MediaCodec.BufferInfo) -> Unit
        ): PlaybackAudioEncoder? {
            var record: AudioRecord? = null
            var encoder: MediaCodec? = null
            return try {
                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
                val minBytes = AudioRecord.getMinBufferSize(
                    RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                record = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(max(minBytes, CHUNK_SAMPLES * 2 * 8))
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
                check(record.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord not initialized" }

                val encoderFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK_SAMPLES * 2 * 4)
                }
                encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "AudioRecord not recording" }
                PlaybackAudioEncoder(record, encoder, videoStartNanos, write).also { it.thread.start() }
            } catch (t: Throwable) {
                Log.w(TAG, "no audio capture", t)
                try {
                    record?.release()
                } catch (_: Throwable) {}
                try {
                    encoder?.release()
                } catch (_: Throwable) {}
                null
            }
        }
    }

    @Volatile
    private var running = true
    private val info = MediaCodec.BufferInfo()
    private val thread = Thread({ loop() }, "audio-recorder")

    /** Stops capturing and waits until the last encoded sound has been written. */
    fun stop() {
        running = false
        try {
            thread.join(3000)
        } catch (_: InterruptedException) {}
    }

    private fun loop() {
        val pcm = ByteArray(CHUNK_SAMPLES * 2)
        var samplesFed = 0L
        var offsetUs = -1L
        try {
            while (running) {
                val read = record.read(pcm, 0, pcm.size)
                if (read < 0) break
                if (read == 0) continue
                val startNanos = videoStartNanos()
                if (startNanos < 0) continue
                val samples = read / 2
                if (offsetUs < 0) {
                    // This buffer ended now: it began its own length ago.
                    val beganUs = (System.nanoTime() - startNanos) / 1000L - samples * 1_000_000L / RATE
                    offsetUs = max(0L, beganUs)
                }
                // Times follow the sample count, so the sound never drifts or stutters.
                feed(pcm, read, offsetUs + samplesFed * 1_000_000L / RATE)
                samplesFed += samples
                drain(false)
            }
            val index = encoder.dequeueInputBuffer(100_000L)
            if (index >= 0) {
                encoder.queueInputBuffer(
                    index,
                    0,
                    0,
                    offsetUs.coerceAtLeast(0L) + samplesFed * 1_000_000L / RATE,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
                drain(true)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "audio loop", t)
        } finally {
            try {
                record.stop()
            } catch (_: Throwable) {}
            record.release()
            try {
                encoder.stop()
            } catch (_: Throwable) {}
            encoder.release()
        }
    }

    private fun feed(pcm: ByteArray, size: Int, timeUs: Long) {
        val index = encoder.dequeueInputBuffer(10_000L)
        if (index < 0) return
        val buffer = encoder.getInputBuffer(index) ?: return
        buffer.clear()
        buffer.put(pcm, 0, size)
        encoder.queueInputBuffer(index, 0, size, timeUs, 0)
    }

    private fun drain(endOfStream: Boolean) {
        var idle = 0
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            if (index >= 0) {
                val buffer = encoder.getOutputBuffer(index)
                val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (buffer != null && info.size > 0 && !isConfig) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    write(buffer, info)
                }
                encoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } else if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream || ++idle > 100) return
            }
        }
    }
}
