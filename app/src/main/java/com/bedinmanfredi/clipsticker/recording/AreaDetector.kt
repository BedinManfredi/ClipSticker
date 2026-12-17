package com.bedinmanfredi.clipsticker.recording

import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.abs

/**
 * While the user is choosing the area, watches the screen and looks for rectangles where the
 * picture keeps changing (a playing video or GIF), to offer them as ready-made frames.
 *
 * It owns the screen capture during the selection; when recording starts the same capture is
 * handed over to the recorder ([handOver]), because the system allows one capture per consent.
 */
class AreaDetector(
    private val projection: MediaProjection,
    private val screenW: Int,
    private val screenH: Int,
    private val densityDpi: Int,
    minSidePx: Int,
    private val onAreas: (List<Rect>) -> Unit
) {
    companion object {
        private const val TAG = "AreaDetector"

        /** Side of a grid cell, in pixels. Areas are found with this precision. */
        private const val CELL = 12
        private const val SAMPLE_INTERVAL_MS = 120L
        private const val WINDOW_MS = 1_200L

        /** A longer pause between frames means the screen was still: the window starts again. */
        private const val MAX_GAP_MS = 500L

        /** Changes needed within a window for a cell to count as moving. */
        private const val MIN_HITS = 3

        /** Smallest brightness change of a cell that counts (still screens are captured identical). */
        private const val MIN_CHANGE = 6

        /** More than this share of the screen moving means scrolling or a transition, not a video. */
        private const val MAX_SCREEN_SHARE = 0.6
        private const val MIN_FILL = 0.4
        private const val MAX_AREAS = 4
    }

    private val thread = HandlerThread("clip-areas").apply { start() }
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2)
    private var display: VirtualDisplay? = null

    @Volatile
    private var analysing = true

    private val cols = screenW / CELL
    private val rows = screenH / CELL
    private val minCells = (minSidePx + CELL - 1) / CELL
    private var previous = IntArray(cols * rows)
    private var current = IntArray(cols * rows)
    private val hits = IntArray(cols * rows)
    private var hasPrevious = false
    private var lastSampleMs = 0L
    private var windowStartMs = 0L
    private var lastAreas: List<Rect> = emptyList()

    /** Starts capturing the screen. Returns false when the capture could not start. */
    fun start(): Boolean = try {
        reader.setOnImageAvailableListener({ onImage() }, handler)
        display = projection.createVirtualDisplay(
            "ClipSticker",
            screenW,
            screenH,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )
        true
    } catch (e: Exception) {
        Log.w(TAG, "start", e)
        closeReader()
        false
    }

    /** Stops looking for areas; the capture stays alive for the recorder. */
    fun stopAnalysis() {
        analysing = false
    }

    /** Detaches the screen capture so the recorder can reuse it. */
    fun handOver(): VirtualDisplay? {
        analysing = false
        val handed = display
        display = null
        handed?.surface = null
        closeReader()
        return handed
    }

    fun release() {
        analysing = false
        display?.release()
        display = null
        closeReader()
    }

    private fun closeReader() {
        reader.setOnImageAvailableListener(null, null)
        handler.post {
            reader.close()
            thread.quitSafely()
        }
    }

    private fun onImage() {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            if (analysing && now - lastSampleMs >= SAMPLE_INTERVAL_MS) {
                if (now - lastSampleMs > MAX_GAP_MS) resetWindow(now)
                lastSampleMs = now
                sample(image)
                if (now - windowStartMs >= WINDOW_MS) closeWindow(now)
            }
        } catch (e: Exception) {
            Log.w(TAG, "frame", e)
        } finally {
            image.close()
        }
    }

    private fun resetWindow(now: Long) {
        hits.fill(0)
        windowStartMs = now
        hasPrevious = false
        lastAreas = emptyList()
    }

    /** Reads two pixels per cell and counts the cells that changed since the previous sample. */
    private fun sample(image: Image) {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val near = CELL / 4
        val far = CELL * 3 / 4
        for (cellY in 0 until rows) {
            val rowA = (cellY * CELL + near) * rowStride
            val rowB = (cellY * CELL + far) * rowStride
            for (cellX in 0 until cols) {
                val offsetA = rowA + (cellX * CELL + near) * pixelStride
                val offsetB = rowB + (cellX * CELL + far) * pixelStride
                val value = (buffer.get(offsetA).toInt() and 0xFF) +
                    (buffer.get(offsetA + 1).toInt() and 0xFF) +
                    (buffer.get(offsetA + 2).toInt() and 0xFF) +
                    (buffer.get(offsetB).toInt() and 0xFF) +
                    (buffer.get(offsetB + 1).toInt() and 0xFF) +
                    (buffer.get(offsetB + 2).toInt() and 0xFF)
                val index = cellY * cols + cellX
                current[index] = value
                if (hasPrevious && abs(value - previous[index]) >= MIN_CHANGE) hits[index]++
            }
        }
        val swap = previous
        previous = current
        current = swap
        hasPrevious = true
    }

    /** End of a window: areas are offered once two windows in a row agree on them. */
    private fun closeWindow(now: Long) {
        val areas = findAreas()
        val stable = areas.isNotEmpty() && sameAreas(areas, lastAreas)
        hits.fill(0)
        windowStartMs = now
        lastAreas = areas
        if (stable) {
            analysing = false
            main.post { onAreas(areas) }
        }
    }

    private fun sameAreas(a: List<Rect>, b: List<Rect>): Boolean {
        if (a.size != b.size) return false
        val tolerance = CELL * 2
        return a.all { first ->
            b.any { second ->
                abs(first.left - second.left) <= tolerance &&
                    abs(first.top - second.top) <= tolerance &&
                    abs(first.right - second.right) <= tolerance &&
                    abs(first.bottom - second.bottom) <= tolerance
            }
        }
    }

    /** Groups the moving cells into rectangles and keeps the ones that look like a video. */
    private fun findAreas(): List<Rect> {
        val total = cols * rows
        val moving = BooleanArray(total) { hits[it] >= MIN_HITS }
        if (moving.count { it } > total * MAX_SCREEN_SHARE) return emptyList()

        val areas = ArrayList<Rect>()
        val queue = IntArray(total)
        for (start in 0 until total) {
            if (!moving[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            moving[start] = false
            var minX = cols
            var maxX = 0
            var minY = rows
            var maxY = 0
            var count = 0
            while (head < tail) {
                val cell = queue[head++]
                val x = cell % cols
                val y = cell / cols
                count++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) continue
                        val next = ny * cols + nx
                        if (moving[next]) {
                            moving[next] = false
                            queue[tail++] = next
                        }
                    }
                }
            }
            val width = maxX - minX + 1
            val height = maxY - minY + 1
            val bigEnough = width >= minCells && height >= minCells
            val notWholeScreen = width * height <= total * MAX_SCREEN_SHARE
            val filled = count >= width * height * MIN_FILL
            if (bigEnough && notWholeScreen && filled) {
                areas += Rect(minX * CELL, minY * CELL, (maxX + 1) * CELL, (maxY + 1) * CELL)
            }
        }
        return areas.sortedByDescending { it.width() * it.height() }.take(MAX_AREAS)
    }
}
