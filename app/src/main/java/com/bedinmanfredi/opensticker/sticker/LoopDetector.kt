package com.bedinmanfredi.opensticker.sticker

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Finds out whether a recording repeats itself (a looping GIF or video recorded for more than one
 * round) and how long one round lasts. Every frame is reduced to a tiny brightness signature;
 * the period is the first time shift at which the recording looks like itself again.
 */
object LoopDetector {

    private const val TAG = "LoopDetector"

    /** Side of the brightness grid each frame is reduced to. */
    private const val GRID = 16

    /** Time resolution of the analysis. */
    private const val STEP_MS = 40L
    private const val MAX_ANALYSED_MS = 20_000L
    private const val MIN_PERIOD_MS = 400L

    /** Below this average brightness change the recording is considered still. */
    private const val MIN_MOTION = 2.0

    /** A shift counts as "same picture again" below this share of the typical difference. */
    private const val MATCH_RATIO = 0.35

    /** Between the start and the loop point the picture must have really changed. */
    private const val PEAK_RATIO = 0.7

    /** Shortest overlap, as a share of the analysed part, that still proves a repetition. */
    private const val MIN_OVERLAP = 0.4
    private const val TIMEOUT_US = 10_000L

    private class Frame(val timeMs: Long, val signature: ByteArray)

    /** Length of one round in milliseconds, or null when the recording does not repeat. */
    fun findPeriodMs(video: File, maxPeriodMs: Long): Long? = try {
        period(resample(decode(video)), maxPeriodMs)
    } catch (e: Exception) {
        Log.w(TAG, "analysis failed", e)
        null
    }

    /**
     * Pure analysis, on signatures taken every [STEP_MS]. Kept separate from decoding so the
     * thresholds can be reasoned about (and simulated) without a device.
     */
    internal fun period(samples: List<ByteArray>, maxPeriodMs: Long): Long? {
        val n = samples.size
        val minShift = (MIN_PERIOD_MS / STEP_MS).toInt()
        val maxShift = min((n * (1 - MIN_OVERLAP)).toInt(), (maxPeriodMs / STEP_MS).toInt())
        val lastShift = n - n / 5
        if (maxShift <= minShift || lastShift < maxShift) return null

        // difference[p] = how different the recording is from itself shifted by p steps.
        val difference = DoubleArray(lastShift + 1)
        for (shift in 1..lastShift) {
            var total = 0L
            for (i in 0 until n - shift) total += distance(samples[i], samples[i + shift])
            difference[shift] = total.toDouble() / ((n - shift) * GRID * GRID)
        }
        val typical = difference.copyOfRange(1, maxShift + 1).sorted()[maxShift / 2]
        if (typical < MIN_MOTION) return null
        val threshold = typical * MATCH_RATIO

        var peak = 0.0
        for (shift in 1..maxShift) {
            if (shift >= minShift && difference[shift] < threshold && peak >= typical * PEAK_RATIO) {
                // Best match inside the run of shifts that are under the threshold.
                var end = shift
                while (end + 1 <= lastShift && difference[end + 1] < threshold) end++
                var best = shift
                for (candidate in shift..end) if (difference[candidate] < difference[best]) best = candidate
                return (refine(best, difference, threshold, lastShift) * STEP_MS).roundToLong()
            }
            peak = max(peak, difference[shift])
        }
        return null
    }

    /** Sharpens the period using its multiples: the k-th repetition pins it down k times better. */
    private fun refine(shift: Int, difference: DoubleArray, threshold: Double, lastShift: Int): Double {
        var period = shift.toDouble()
        var multiple = 2
        while (true) {
            val center = (period * multiple).roundToInt()
            if (center + 1 > lastShift) break
            var best = center - 1
            for (candidate in center - 1..center + 1) if (difference[candidate] < difference[best]) best = candidate
            if (difference[best] >= threshold) break
            period = best.toDouble() / multiple
            multiple++
        }
        return period
    }

    private fun distance(a: ByteArray, b: ByteArray): Int {
        var sum = 0
        for (i in a.indices) sum += abs((a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF))
        return sum
    }

    /** One signature every [STEP_MS]: the frame that was on screen at that moment. */
    private fun resample(frames: List<Frame>): List<ByteArray> {
        if (frames.isEmpty()) return emptyList()
        val startMs = frames.first().timeMs
        val lengthMs = frames.last().timeMs - startMs
        val out = ArrayList<ByteArray>()
        var index = 0
        var timeMs = 0L
        while (timeMs <= lengthMs) {
            while (index + 1 < frames.size && frames[index + 1].timeMs - startMs <= timeMs) index++
            out += frames[index].signature
            timeMs += STEP_MS
        }
        return out
    }

    /** Decodes the first [MAX_ANALYSED_MS] of the video, keeping only a signature of each frame. */
    private fun decode(video: File): List<Frame> {
        val frames = ArrayList<Frame>()
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(video.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return frames
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            format.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            val codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (idle < 500) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(inputIndex))
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0 || extractor.sampleTime > MAX_ANALYSED_MS * 1000) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (outputIndex < 0) {
                    idle++
                    continue
                }
                idle = 0
                if (info.size > 0) {
                    codec.getOutputImage(outputIndex)?.use { image ->
                        frames += Frame(info.presentationTimeUs / 1000, signature(image))
                    }
                }
                codec.releaseOutputBuffer(outputIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {}
            decoder?.release()
            extractor.release()
        }
        return frames
    }

    /** Average brightness of each cell of a [GRID] x [GRID] grid, read from the luma plane. */
    private fun signature(image: Image): ByteArray {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val crop = image.cropRect
        val out = ByteArray(GRID * GRID)
        for (gridY in 0 until GRID) {
            for (gridX in 0 until GRID) {
                var sum = 0
                for (sampleY in 0 until 3) {
                    val y = crop.top + (((gridY + (sampleY + 0.5f) / 3f) * crop.height()) / GRID).toInt()
                        .coerceIn(0, crop.height() - 1)
                    for (sampleX in 0 until 3) {
                        val x = crop.left + (((gridX + (sampleX + 0.5f) / 3f) * crop.width()) / GRID).toInt()
                            .coerceIn(0, crop.width() - 1)
                        sum += buffer.get(y * rowStride + x * pixelStride).toInt() and 0xFF
                    }
                }
                out[gridY * GRID + gridX] = (sum / 9).toByte()
            }
        }
        return out
    }
}
