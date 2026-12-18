package com.bedinmanfredi.opensticker.recording

import android.graphics.Bitmap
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
import kotlin.math.max
import kotlin.math.min

/**
 * While the user is choosing the area, watches the screen to offer ready-made frames on request
 * ([findNow]): rectangles where the picture keeps changing (a playing video or GIF) and still
 * pictures standing on a flat page background.
 *
 * The screen capture starts only at the first request ([start]): from that moment the system shows
 * its running timer in the status bar, which must not happen while the user is just placing the
 * frame. When recording starts the same capture is handed over to the recorder ([handOver]),
 * because the system allows one capture per consent.
 */
class AreaDetector(
    private val projection: MediaProjection,
    private val screenW: Int,
    private val screenH: Int,
    private val densityDpi: Int,
    minSidePx: Int,
    private val minPictureSidePx: Int
) {
    companion object {
        private const val TAG = "AreaDetector"

        /** Side of a grid cell, in pixels. Areas are found with this precision. */
        private const val CELL = 12

        /** A colour channel up to this is black; and the share of the screen that may not be. */
        private const val BLACK_LEVEL = 10
        private const val BLACK_MAX_LIT_SHARE = 0.03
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
        private const val MAX_AREAS = 6

        /** How long after a request the screen is read: the overlay needs a moment to get out of the way. */
        private const val CLEAN_SCREEN_DELAY_MS = 350L

        /** The page background must cover at least this share of the screen to be trusted. */
        private const val MIN_BACKGROUND_SHARE = 0.25

        /** Summed colour difference from the background above which a pixel is content. */
        private const val CONTENT_DIFFERENCE = 30

        /** Brightness range inside a cell above which the cell has detail (a picture, not a flat panel). */
        private const val DETAIL_RANGE = 12
        private const val MIN_PICTURE_FILL = 0.8
        private const val MIN_PICTURE_DETAIL = 0.3

        // Pictures that barely stand out (a drawing in a pale box on a white page).
        private const val FAINT_CONTENT_DIFFERENCE = 8
        private const val FAINT_MIN_DETAIL = 0.08

        /** Pause between two readings of the screen when waiting for it to stop moving. */
        private const val STILL_INTERVAL_MS = 250L
        private const val STILL_MAX_READINGS = 10

        /** Two readings this many pixels apart still count as a page that has stopped. */
        private const val STILL_TOLERANCE = 4

        /**
         * To tell a scroll from videos playing, the screen is split in blocks of this many cells
         * per side: a scroll changes something in many blocks at once, a video only in its own.
         */
        private const val BLOCK = 15

        /** Changed cells that make a block count. */
        private const val BLOCK_MIN_CHANGES = 3

        /** Share of the blocks changing at once that means the page underneath moved. */
        private const val PAGE_MOVED_SHARE = 0.3

        /** A moving area this much inside a picture is the same thing. */
        private const val SAME_AREA_SHARE = 0.6

        /** Step, in pixels, used to grow an area up to the edges of the picture it belongs to. */
        private const val EDGE_STEP = 2

        /** A line whose colours differ less than this is flat background, not picture. */
        private const val FLAT_RANGE = 18

        /** Pixels skipped between two readings along a line. */
        private const val LINE_STRIDE = 4

        // Pictures found by their frame (when the page has no flat background).
        /** One reading every this many pixels along a line. */
        private const val EDGE_SAMPLE = 4

        /** Change in brightness (sum of red, green, blue) across a line that counts as a sharp side. */
        private const val EDGE_CONTRAST = 60

        /** Readings in a row that may be missing along a side without breaking it. */
        private const val EDGE_MAX_GAP = 24

        /** Share of a side that must be sharp. */
        private const val EDGE_MIN_COVER = 0.6

        /** Share of the top and bottom sides that must be covered by one horizontal line. */
        private const val SIDE_MIN_COVER = 0.7

        /** Pixels a top or bottom line may be away from where the vertical sides end. */
        private const val EDGE_TOLERANCE = 10

        /** Share of each vertical side that the two must have in common. */
        private const val SIDES_AGREE = 0.8
        private const val MAX_EDGES = 600
    }

    private val thread = HandlerThread("clip-areas").apply { start() }
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2)
    private var display: VirtualDisplay? = null

    /** True once the screen capture is running. */
    val isStarted: Boolean get() = display != null

    @Volatile
    private var analysing = true

    private val cols = screenW / CELL
    private val rows = screenH / CELL
    private val minCells = (minSidePx + CELL - 1) / CELL
    private val minPictureCells = (minPictureSidePx + CELL - 1) / CELL
    private var previous = IntArray(cols * rows)
    private var current = IntArray(cols * rows)
    private val hits = IntArray(cols * rows)
    private var hasPrevious = false
    private var lastSampleMs = 0L
    private var windowStartMs = 0L

    /**
     * True when the last screen read for [findNow] was black all over: the app underneath does
     * not let itself be captured.
     */
    @Volatile
    var screenLooksBlack = false
        private set

    /** Areas of the previous window, or null when there is nothing to compare with yet. */
    private var lastAreas: List<Rect>? = null

    /** Moving areas confirmed by two windows in a row, not yet stretched to their picture. */
    private var movingAreas: List<Rect> = emptyList()

    /** Cells covered by the areas on show (and their bar) while watching for the page to move, or null. */
    private var watchMask: BooleanArray? = null
    private var watchCovered: List<Rect> = emptyList()

    /** Moving areas that already caused a refresh of the areas on show: they do not cause another. */
    private var refreshedFor: List<Rect> = emptyList()
    private val blockCols = (cols + BLOCK - 1) / BLOCK
    private val blockRows = (rows + BLOCK - 1) / BLOCK
    private val blockChanges = IntArray(blockCols * blockRows)
    private val blockChangesUncovered = IntArray(blockCols * blockRows)
    private var onPageMoved: (() -> Unit)? = null

    /** True while a [capture] request waits for a clean screen. */
    private var capturePending = false

    /** Copy of the latest whole screen seen since the request. */
    private var captureScreen: Bitmap? = null

    /** True while a [findNow] request waits for a clean screen. */
    private var findPending = false

    /** Result computed on the latest screen seen since the request. */
    private var findCandidate: List<Rect>? = null

    @Volatile
    private var restartRequested = false

    /** Starts capturing the screen. Returns false when the capture could not start. */
    fun start(): Boolean = try {
        reader.setOnImageAvailableListener({ onImage() }, handler)
        display = projection.createVirtualDisplay(
            "OpenSticker",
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

    /**
     * Finds the areas worth a frame on the screen as it is now. The caller must have hidden the
     * overlay first: the screen is read a moment later, so that the overlay is not in the picture.
     * With [whenStill] it keeps reading until two readings in a row agree, i.e. until the page
     * underneath has stopped moving.
     */
    fun findNow(whenStill: Boolean = false, extraDelayMs: Long = 0L, onResult: (List<Rect>) -> Unit) {
        handler.post {
            val delayMs = CLEAN_SCREEN_DELAY_MS + extraDelayMs
            readScreen(null, if (whenStill) STILL_MAX_READINGS else 0, delayMs, onResult)
        }
    }

    private fun readScreen(previous: List<Rect>?, readingsLeft: Int, delayMs: Long, onResult: (List<Rect>) -> Unit) {
        findPending = true
        findCandidate = null
        handler.postDelayed({
            // No new screen since the last reading means nothing moved.
            val seen = findCandidate
            val result = seen ?: previous ?: emptyList()
            val still = previous != null && (seen == null || sameAreas(result, previous, STILL_TOLERANCE))
            if (readingsLeft <= 0 || still) {
                findPending = false
                findCandidate = null
                main.post { onResult(result) }
            } else {
                readScreen(result, readingsLeft - 1, STILL_INTERVAL_MS, onResult)
            }
        }, delayMs)
    }

    /**
     * Takes a picture of each of the [areas] as they are on screen now, all from the same
     * instant. Like [findNow], the caller must have hidden the overlay first. [onResult] gets the
     * pictures in the order of the areas, or null when no screen could be read.
     */
    fun capture(areas: List<Rect>, extraDelayMs: Long = 0L, onResult: (List<Bitmap>?) -> Unit) {
        handler.post { capturePending = true }
        handler.postDelayed({
            capturePending = false
            val screen = captureScreen
            captureScreen = null
            val pictures = screen?.let { whole ->
                val cut = areas.mapNotNull { crop(whole, it) }
                whole.recycle()
                cut.takeIf { it.size == areas.size } ?: run {
                    cut.forEach { it.recycle() }
                    null
                }
            }
            main.post { onResult(pictures) }
        }, CLEAN_SCREEN_DELAY_MS + extraDelayMs)
    }

    /** A copy of [area] cut out of [screen], which is left as it is. */
    private fun crop(screen: Bitmap, area: Rect): Bitmap? = try {
        val left = area.left.coerceIn(0, screen.width - 1)
        val top = area.top.coerceIn(0, screen.height - 1)
        val width = area.width().coerceAtMost(screen.width - left)
        val height = area.height().coerceAtMost(screen.height - top)
        val cropped = Bitmap.createBitmap(screen, left, top, width, height)
        // An area as big as the screen comes back as the screen itself: it must outlive it.
        if (cropped === screen) screen.copy(Bitmap.Config.ARGB_8888, false) else cropped
    } catch (e: Exception) {
        Log.w(TAG, "crop", e)
        null
    }

    /** Keeps a copy of the whole screen: the picture is cut out of the last one seen. */
    private fun keepScreen(image: Image) {
        val plane = image.planes[0]
        val buffer = plane.buffer
        buffer.rewind()
        // Rows can be wider than the screen (padding), and the last one can be cut short.
        val width = plane.rowStride / plane.pixelStride
        val height = buffer.remaining() / plane.rowStride
        var screen = captureScreen
        if (screen == null || screen.width != width || screen.height != height) {
            screen?.recycle()
            screen = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            captureScreen = screen
        }
        screen.copyPixelsFromBuffer(buffer)
    }

    /**
     * While areas are on show: calls [onMoved] once, as soon as the page underneath moves (a
     * scroll), so that they can be taken away and found again. [covered] are the screen parts
     * hidden by what is on show, where changes do not count (a GIF keeps playing under its area).
     */
    fun watchPage(covered: List<Rect>, onMoved: () -> Unit) {
        val mask = BooleanArray(cols * rows)
        for (area in covered) {
            val fromX = (area.left / CELL - 1).coerceAtLeast(0)
            val toX = (area.right / CELL + 1).coerceAtMost(cols - 1)
            val fromY = (area.top / CELL - 1).coerceAtLeast(0)
            val toY = (area.bottom / CELL + 1).coerceAtMost(rows - 1)
            for (y in fromY..toY) for (x in fromX..toX) mask[y * cols + x] = true
        }
        handler.post {
            watchMask = mask
            watchCovered = covered
            onPageMoved = onMoved
            // The areas appearing on screen must not count as a change.
            hasPrevious = false
        }
    }

    fun stopWatching() {
        handler.post {
            watchMask = null
            onPageMoved = null
        }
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
                if (restartRequested || now - lastSampleMs > MAX_GAP_MS) {
                    restartRequested = false
                    resetWindow(now)
                }
                lastSampleMs = now
                sample(image)
                if (now - windowStartMs >= WINDOW_MS) closeWindow(now)
            }
            // Every screen seen after a request replaces the previous one: the last is the cleanest.
            if (findPending) {
                findCandidate = findAreasOn(image)
                screenLooksBlack = looksBlack(image)
            }
            if (capturePending) keepScreen(image)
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

    /**
     * Reads two pixels per cell and counts the cells that changed since the previous sample. Also
     * notices when the whole page moves.
     */
    private fun sample(image: Image) {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val near = CELL / 4
        val far = CELL * 3 / 4
        val mask = watchMask
        blockChanges.fill(0)
        blockChangesUncovered.fill(0)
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
                if (hasPrevious && abs(value - previous[index]) >= MIN_CHANGE) {
                    hits[index]++
                    val block = (cellY / BLOCK) * blockCols + cellX / BLOCK
                    blockChanges[block]++
                    if (mask != null && !mask[index]) blockChangesUncovered[block]++
                }
            }
        }
        val pageMoved = blockChanges.size * PAGE_MOVED_SHARE
        // The page moved: what was moving before is somewhere else now.
        if (blockChanges.count { it >= BLOCK_MIN_CHANGES } > pageMoved) {
            movingAreas = emptyList()
            refreshedFor = emptyList()
            lastAreas = null
            hits.fill(0)
        }
        if (mask != null && blockChangesUncovered.count { it >= BLOCK_MIN_CHANGES } > pageMoved) notifyPageMoved()
        val swap = previous
        previous = current
        current = swap
        hasPrevious = true
    }

    /** End of a window: moving areas count once two windows in a row agree on them. */
    private fun closeWindow(now: Long) {
        val areas = findMovingAreas()
        val before = lastAreas
        if (before != null && sameAreas(areas, before)) {
            movingAreas = areas
            refreshForNewVideos(areas)
        }
        hits.fill(0)
        windowStartMs = now
        lastAreas = areas
    }

    /**
     * With areas on show: a video noticed only now (it takes a couple of seconds of watching) and
     * not among them asks for a refresh, once.
     */
    private fun refreshForNewVideos(moving: List<Rect>) {
        if (watchMask == null) return
        val covered = watchCovered
        val fresh = moving.filter { area -> covered.none { overlapShare(area, it) >= SAME_AREA_SHARE } }
        if (fresh.isEmpty() || sameAreas(fresh, refreshedFor)) return
        refreshedFor = fresh
        notifyPageMoved()
    }

    private fun notifyPageMoved() {
        val moved = onPageMoved
        watchMask = null
        onPageMoved = null
        if (moved != null) main.post(moved)
    }

    private fun sameAreas(a: List<Rect>, b: List<Rect>, tolerance: Int = CELL * 2): Boolean {
        if (a.size != b.size) return false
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
     * Black at the centre of nearly every cell. The system bars are drawn by the system and stay
     * visible on a protected screen, so a few cells are allowed to be lit.
     */
    private fun looksBlack(image: Image): Boolean {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val half = CELL / 2
        var lit = 0
        val allowed = (cols * rows * BLACK_MAX_LIT_SHARE).toInt()
        for (cellY in 0 until rows) {
            val row = (cellY * CELL + half) * plane.rowStride
            for (cellX in 0 until cols) {
                val offset = row + (cellX * CELL + half) * plane.pixelStride
                val bright = (buffer.get(offset).toInt() and 0xFF) > BLACK_LEVEL ||
                    (buffer.get(offset + 1).toInt() and 0xFF) > BLACK_LEVEL ||
                    (buffer.get(offset + 2).toInt() and 0xFF) > BLACK_LEVEL
                if (bright && ++lit > allowed) return false
            }
        }
        return true
    }

    /** Still pictures plus moving areas, each fitted to its picture, in reading order. */
    private fun findAreasOn(image: Image): List<Rect> {
        // Pages with a flat background first; when that finds nothing (e.g. a picture opened over
        // a blurred page), pictures are looked for by their straight, sharp sides instead.
        val onFlatPage = findPictures(image)
        val pictures = if (onFlatPage.isNotEmpty()) {
            onFlatPage.map { fitToPicture(it, image) }
        } else {
            // Last resort: pictures that barely stand out, like a drawing in a pale box on a
            // white page. Their sides are too soft to be adjusted, so they are taken as found.
            findFramedPictures(image).ifEmpty { findPictures(image, faint = true) }
        }
        val moving = movingAreas.map { fitToPicture(it, image) }
            .filter { area -> pictures.none { overlapShare(area, it) >= SAME_AREA_SHARE } }
        return (pictures + moving).distinct()
            .sortedWith(compareBy({ it.top }, { it.left }))
            .take(MAX_AREAS)
    }

    /** Share of [area] that lies inside [other]. */
    private fun overlapShare(area: Rect, other: Rect): Double {
        val overlap = Rect()
        if (!overlap.setIntersect(area, other)) return 0.0
        return overlap.width().toDouble() * overlap.height() / (area.width().toDouble() * area.height())
    }

    /**
     * Still pictures: blocks that differ from the page background, are nearly full rectangles and
     * have detail inside. Text is left out because its lines are thin or ragged; flat panels
     * because they have no detail. Finds nothing when the page has no dominant background colour.
     *
     * With [faint], a block only has to differ slightly from the background and needs little
     * detail: it finds pale boxes with a drawing inside, but also plain cards and panels, so it is
     * used only when nothing else was found.
     */
    private fun findPictures(image: Image, faint: Boolean = false): List<Rect> {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val total = cols * rows

        // Background: the most common colour among the cell centres, on a coarse palette.
        val palette = IntArray(1 shl 15)
        val half = CELL / 2
        for (cellY in 0 until rows) {
            val row = (cellY * CELL + half) * rowStride
            for (cellX in 0 until cols) {
                val offset = row + (cellX * CELL + half) * pixelStride
                val key = ((buffer.get(offset).toInt() and 0xFF) shr 3 shl 10) or
                    ((buffer.get(offset + 1).toInt() and 0xFF) shr 3 shl 5) or
                    ((buffer.get(offset + 2).toInt() and 0xFF) shr 3)
                palette[key]++
            }
        }
        var backgroundKey = 0
        for (key in palette.indices) if (palette[key] > palette[backgroundKey]) backgroundKey = key
        if (palette[backgroundKey] < total * MIN_BACKGROUND_SHARE) return emptyList()
        var backgroundR = ((backgroundKey shr 10) and 31) * 8 + 4
        var backgroundG = ((backgroundKey shr 5) and 31) * 8 + 4
        var backgroundB = (backgroundKey and 31) * 8 + 4
        if (faint) {
            // Small differences need the exact colour, not the middle of its palette entry:
            // the average of the cells that fell in it.
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            for (cellY in 0 until rows) {
                val row = (cellY * CELL + half) * rowStride
                for (cellX in 0 until cols) {
                    val offset = row + (cellX * CELL + half) * pixelStride
                    val r = buffer.get(offset).toInt() and 0xFF
                    val g = buffer.get(offset + 1).toInt() and 0xFF
                    val b = buffer.get(offset + 2).toInt() and 0xFF
                    if (((r shr 3 shl 10) or (g shr 3 shl 5) or (b shr 3)) == backgroundKey) {
                        sumR += r
                        sumG += g
                        sumB += b
                    }
                }
            }
            val cells = palette[backgroundKey]
            backgroundR = (sumR / cells).toInt()
            backgroundG = (sumG / cells).toInt()
            backgroundB = (sumB / cells).toInt()
        }
        val contentDifference = if (faint) FAINT_CONTENT_DIFFERENCE else CONTENT_DIFFERENCE
        val minDetail = if (faint) FAINT_MIN_DETAIL else MIN_PICTURE_DETAIL

        // Five readings per cell: is it content, and does it have detail?
        val content = BooleanArray(total)
        val detailed = BooleanArray(total)
        val near = CELL / 4
        val far = CELL * 3 / 4
        val offsetsX = intArrayOf(half, near, far, near, far)
        val offsetsY = intArrayOf(half, near, near, far, far)
        for (cellY in 0 until rows) {
            for (cellX in 0 until cols) {
                var isContent = false
                var darkest = Int.MAX_VALUE
                var brightest = Int.MIN_VALUE
                for (i in offsetsX.indices) {
                    val offset = (cellY * CELL + offsetsY[i]) * rowStride + (cellX * CELL + offsetsX[i]) * pixelStride
                    val r = buffer.get(offset).toInt() and 0xFF
                    val g = buffer.get(offset + 1).toInt() and 0xFF
                    val b = buffer.get(offset + 2).toInt() and 0xFF
                    val difference = abs(r - backgroundR) + abs(g - backgroundG) + abs(b - backgroundB)
                    if (difference > contentDifference) isContent = true
                    val brightness = r + g + b
                    if (brightness < darkest) darkest = brightness
                    if (brightness > brightest) brightest = brightness
                }
                val index = cellY * cols + cellX
                content[index] = isContent
                detailed[index] = brightest - darkest > DETAIL_RANGE
            }
        }

        // Blocks of touching content cells (sides only: a diagonal touch does not join two blocks).
        val pictures = ArrayList<Rect>()
        val queue = IntArray(total)
        for (start in 0 until total) {
            if (!content[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            content[start] = false
            var minX = cols
            var maxX = 0
            var minY = rows
            var maxY = 0
            var count = 0
            var detail = 0
            while (head < tail) {
                val cell = queue[head++]
                val x = cell % cols
                val y = cell / cols
                count++
                if (detailed[cell]) detail++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x > 0 && content[cell - 1]) {
                    content[cell - 1] = false
                    queue[tail++] = cell - 1
                }
                if (x < cols - 1 && content[cell + 1]) {
                    content[cell + 1] = false
                    queue[tail++] = cell + 1
                }
                if (y > 0 && content[cell - cols]) {
                    content[cell - cols] = false
                    queue[tail++] = cell - cols
                }
                if (y < rows - 1 && content[cell + cols]) {
                    content[cell + cols] = false
                    queue[tail++] = cell + cols
                }
            }
            val width = maxX - minX + 1
            val height = maxY - minY + 1
            val bigEnough = width >= minPictureCells && height >= minPictureCells
            val notWholeScreen = width * height <= total * MAX_SCREEN_SHARE
            val full = count >= width * height * MIN_PICTURE_FILL
            val hasDetail = detail >= count * minDetail
            if (bigEnough && notWholeScreen && full && hasDetail) {
                pictures += Rect(minX * CELL, minY * CELL, (maxX + 1) * CELL, (maxY + 1) * CELL)
            }
        }
        return pictures
    }

    /** A straight sharp line on the screen: [line] is its x (vertical) or y (horizontal), in pixels. */
    private class Edge(val line: Int, val from: Int, val to: Int)

    /**
     * Pictures recognised by their frame: four straight sides where the screen changes sharply,
     * with detail inside. Works when the page behind is not one flat colour, for example a
     * picture opened full screen over a blurred page. Text and blurred shapes have no long
     * straight sides; flat panels have no detail.
     */
    private fun findFramedPictures(image: Image): List<Rect> {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        fun brightness(x: Int, y: Int): Int {
            val offset = y * rowStride + x * pixelStride
            return (buffer.get(offset).toInt() and 0xFF) +
                (buffer.get(offset + 1).toInt() and 0xFF) +
                (buffer.get(offset + 2).toInt() and 0xFF)
        }

        val minSamples = minPictureSidePx / EDGE_SAMPLE
        val samplesDown = screenH / EDGE_SAMPLE
        val samplesAcross = screenW / EDGE_SAMPLE
        val sharp = BooleanArray(max(samplesDown, samplesAcross))

        val vertical = ArrayList<Edge>()
        for (x in 2 until screenW - 1) {
            for (sample in 0 until samplesDown) {
                val y = sample * EDGE_SAMPLE
                sharp[sample] = abs(brightness(x + 1, y) - brightness(x - 2, y)) >= EDGE_CONTRAST
            }
            addEdges(sharp, samplesDown, x, minSamples, vertical)
        }
        val horizontal = ArrayList<Edge>()
        for (y in 2 until screenH - 1) {
            for (sample in 0 until samplesAcross) {
                val x = sample * EDGE_SAMPLE
                sharp[sample] = abs(brightness(x, y + 1) - brightness(x, y - 2)) >= EDGE_CONTRAST
            }
            addEdges(sharp, samplesAcross, y, minSamples, horizontal)
        }
        // A busy screen is not worth the time: no picture stands out there anyway.
        if (vertical.size > MAX_EDGES || horizontal.size > MAX_EDGES) return emptyList()

        /** True when a horizontal edge runs along most of the side at height [y], between [left] and [right]. */
        fun hasSide(y: Int, left: Int, right: Int): Boolean = horizontal.any { edge ->
            abs(edge.line - y) <= EDGE_TOLERANCE &&
                min(edge.to, right) - max(edge.from, left) >= (right - left) * SIDE_MIN_COVER
        }

        val candidates = ArrayList<Rect>()
        for (leftEdge in vertical) {
            for (rightEdge in vertical) {
                if (rightEdge.line - leftEdge.line < minPictureSidePx) continue
                val top = max(leftEdge.from, rightEdge.from)
                val bottom = min(leftEdge.to, rightEdge.to)
                val height = bottom - top
                if (height < minPictureSidePx) continue
                // The two sides must be about the same stretch of the screen.
                if (height < (leftEdge.to - leftEdge.from) * SIDES_AGREE) continue
                if (height < (rightEdge.to - rightEdge.from) * SIDES_AGREE) continue
                if (hasSide(top, leftEdge.line, rightEdge.line) && hasSide(bottom, leftEdge.line, rightEdge.line)) {
                    candidates += Rect(leftEdge.line, top, rightEdge.line, bottom)
                }
            }
        }

        val pictures = ArrayList<Rect>()
        val maxArea = screenW.toLong() * screenH * MAX_SCREEN_SHARE
        for (rect in candidates.sortedByDescending { it.width().toLong() * it.height() }) {
            if (rect.width().toLong() * rect.height() > maxArea) continue
            // Soft sides give several lines next to each other: keep one picture for each place.
            if (pictures.any { overlapShare(rect, it) >= SAME_AREA_SHARE }) continue
            if (detailShare(rect, ::brightness) < MIN_PICTURE_DETAIL) continue
            pictures += rect
            if (pictures.size == MAX_AREAS) break
        }
        return pictures
    }

    /**
     * Adds to [edges] the stretches of [sharp] long enough to be the side of a picture. Short
     * holes are bridged (a dark part of the picture against a dark page), as long as the line
     * stays sharp for most of its length.
     */
    private fun addEdges(sharp: BooleanArray, count: Int, line: Int, minSamples: Int, edges: MutableList<Edge>) {
        var start = -1
        var last = -1
        var hits = 0
        fun close() {
            val length = last - start + 1
            if (start >= 0 && length >= minSamples && hits >= length * EDGE_MIN_COVER) {
                edges += Edge(line, start * EDGE_SAMPLE, (last + 1) * EDGE_SAMPLE)
            }
        }
        for (sample in 0 until count) {
            if (!sharp[sample]) continue
            if (start < 0 || sample - last > EDGE_MAX_GAP + 1) {
                close()
                start = sample
                hits = 0
            }
            last = sample
            hits++
        }
        close()
    }

    /** Share of the cells of [area] that have detail inside (a flat panel has none). */
    private fun detailShare(area: Rect, brightness: (Int, Int) -> Int): Double {
        val near = CELL / 4
        val far = CELL * 3 / 4
        val half = CELL / 2
        val offsetsX = intArrayOf(half, near, far, near, far)
        val offsetsY = intArrayOf(half, near, near, far, far)
        var cells = 0
        var detailed = 0
        var y = area.top
        while (y + CELL <= area.bottom) {
            var x = area.left
            while (x + CELL <= area.right) {
                var darkest = Int.MAX_VALUE
                var brightest = Int.MIN_VALUE
                for (i in offsetsX.indices) {
                    val value = brightness(x + offsetsX[i], y + offsetsY[i])
                    if (value < darkest) darkest = value
                    if (value > brightest) brightest = value
                }
                cells++
                if (brightest - darkest > DETAIL_RANGE) detailed++
                x += CELL
            }
            y += CELL
        }
        return if (cells == 0) 0.0 else detailed.toDouble() / cells
    }

    /**
     * A GIF often moves only in one part: grows the moving area until every side touches flat
     * background, so the whole picture is taken. Falls back to the moving area when the picture
     * has no clear edges (the result would cover most of the screen).
     */
    private fun fitToPicture(area: Rect, image: Image): Rect {
        val plane = image.planes[0]
        val lines = LineReader(plane.buffer, plane.rowStride, plane.pixelStride)
        var left = area.left
        var top = area.top
        var right = area.right
        var bottom = area.bottom

        // Areas are rounded to whole cells: first pull back sides that ended up on background.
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
        }

        private fun add(x: Int, y: Int) {
            val offset = y * rowStride + x * pixelStride
            val value = (buffer.get(offset).toInt() and 0xFF) +
                (buffer.get(offset + 1).toInt() and 0xFF) +
                (buffer.get(offset + 2).toInt() and 0xFF)
            if (value < minimum) minimum = value
            if (value > maximum) maximum = value
            read++
        }

        private fun isFlat(): Boolean = read > 0 && maximum - minimum <= FLAT_RANGE
    }

    /** Groups the moving cells into rectangles and keeps the ones that look like a video. */
    private fun findMovingAreas(): List<Rect> {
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
