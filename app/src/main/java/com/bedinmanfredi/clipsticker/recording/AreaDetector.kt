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
import java.nio.ByteBuffer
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
    /** True where the overlay's own windows cover the screen: the picture cannot be read there. */
    private val coveredByOverlay: (x: Int, y: Int) -> Boolean,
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

        /** Step, in pixels, used to grow an area up to the edges of the picture it belongs to. */
        private const val EDGE_STEP = 2

        /** A line whose colours differ less than this is flat background, not picture. */
        private const val FLAT_RANGE = 18

        /** Pixels skipped between two readings along a line. */
        private const val LINE_STRIDE = 4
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

    /** Areas of the previous window, or null when there is nothing to compare with yet. */
    private var lastAreas: List<Rect>? = null

    /** What was last reported (only changes are reported), or null to report the next result anyway. */
    private var published: List<Rect>? = null

    @Volatile
    private var restartRequested = false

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

    /**
     * Throws away what was seen so far. Called while the overlay itself is moving, which would
     * otherwise be mistaken for a video.
     */
    fun restart() {
        restartRequested = true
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
                if (restartRequested) {
                    restartRequested = false
                    published = null
                    resetWindow(now)
                } else if (now - lastSampleMs > MAX_GAP_MS) {
                    resetWindow(now)
                }
                lastSampleMs = now
                sample(image)
                if (now - windowStartMs >= WINDOW_MS) closeWindow(now, image)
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
        lastAreas = null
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

    /** End of a window: the areas are reported once two windows in a row agree, and only if they changed. */
    private fun closeWindow(now: Long, image: Image) {
        val areas = findAreas().map { expandToPicture(it, image) }.distinct()
        val before = lastAreas
        val stable = before != null && sameAreas(areas, before)
        hits.fill(0)
        windowStartMs = now
        lastAreas = areas
        val reported = published
        if (stable && (reported == null || !sameAreas(areas, reported))) {
            published = areas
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

    /**
     * A GIF often moves only in one part: grows the moving area until every side touches flat
     * background, so the whole picture is taken. Falls back to the moving area when the picture
     * has no clear edges (the result would cover most of the screen).
     */
    private fun expandToPicture(area: Rect, image: Image): Rect {
        val plane = image.planes[0]
        val lines = LineReader(plane.buffer, plane.rowStride, plane.pixelStride)
        var left = area.left
        var top = area.top
        var right = area.right
        var bottom = area.bottom

        // The moving area is rounded to whole cells: first pull back sides that ended up on background.
        var trimmed = 0
        while (trimmed < CELL && right - left > CELL * 2 && lines.flatColumn(left, top, bottom)) {
            left += EDGE_STEP
            trimmed += EDGE_STEP
        }
        trimmed = 0
        while (trimmed < CELL && right - left > CELL * 2 && lines.flatColumn(right - 1, top, bottom)) {
            right -= EDGE_STEP
            trimmed += EDGE_STEP
        }
        trimmed = 0
        while (trimmed < CELL && bottom - top > CELL * 2 && lines.flatRow(top, left, right)) {
            top += EDGE_STEP
            trimmed += EDGE_STEP
        }
        trimmed = 0
        while (trimmed < CELL && bottom - top > CELL * 2 && lines.flatRow(bottom - 1, left, right)) {
            bottom -= EDGE_STEP
            trimmed += EDGE_STEP
        }

        var grown = true
        while (grown) {
            grown = false
            if (left - EDGE_STEP >= 0 && !lines.flatColumn(left - EDGE_STEP, top, bottom)) {
                left -= EDGE_STEP
                grown = true
            }
            if (right + EDGE_STEP <= screenW && !lines.flatColumn(right + EDGE_STEP - 1, top, bottom)) {
                right += EDGE_STEP
                grown = true
            }
            if (top - EDGE_STEP >= 0 && !lines.flatRow(top - EDGE_STEP, left, right)) {
                top -= EDGE_STEP
                grown = true
            }
            if (bottom + EDGE_STEP <= screenH && !lines.flatRow(bottom + EDGE_STEP - 1, left, right)) {
                bottom += EDGE_STEP
                grown = true
            }
        }
        val expanded = Rect(left, top, right, bottom)
        val tooBig = expanded.width().toLong() * expanded.height() > screenW.toLong() * screenH * MAX_SCREEN_SHARE
        return if (tooBig) area else expanded
    }

    /** Tells whether a line of the screen is flat background, reading only its middle part (rounded corners). */
    private inner class LineReader(
        private val buffer: ByteBuffer,
        private val rowStride: Int,
        private val pixelStride: Int
    ) {
        private var minimum = 0
        private var maximum = 0
        private var read = 0
        private var skipped = 0

        fun flatRow(y: Int, from: Int, to: Int): Boolean {
            start()
            val inset = (to - from) / 10
            var x = from + inset
            while (x < to - inset) {
                add(x, y)
                x += LINE_STRIDE
            }
            return isFlat()
        }

        fun flatColumn(x: Int, from: Int, to: Int): Boolean {
            start()
            val inset = (to - from) / 10
            var y = from + inset
            while (y < to - inset) {
                add(x, y)
                y += LINE_STRIDE
            }
            return isFlat()
        }

        private fun start() {
            minimum = Int.MAX_VALUE
            maximum = Int.MIN_VALUE
            read = 0
            skipped = 0
        }

        private fun add(x: Int, y: Int) {
            if (coveredByOverlay(x, y)) {
                skipped++
                return
            }
            val offset = y * rowStride + x * pixelStride
            val value = (buffer.get(offset).toInt() and 0xFF) +
                (buffer.get(offset + 1).toInt() and 0xFF) +
                (buffer.get(offset + 2).toInt() and 0xFF)
            if (value < minimum) minimum = value
            if (value > maximum) maximum = value
            read++
        }

        /** A line mostly hidden by the overlay tells nothing: it is not taken as an edge. */
        private fun isFlat(): Boolean = read > skipped && maximum - minimum <= FLAT_RANGE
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
