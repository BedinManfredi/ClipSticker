package com.bedinmanfredi.opensticker.recording

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.bedinmanfredi.opensticker.R
import com.bedinmanfredi.opensticker.ui.theme.LightColors
import java.util.Locale
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Selection frame shown over other apps. Two modes, never on screen together.
 *
 * By hand (default), three overlay windows:
 * - the frame (not touchable, touches go through to the app below), drawn OUTSIDE the recorded area;
 * - the toolbar (move / auto / photo / record-stop with a seconds counter / close), above or below the frame;
 * - the resize handle on the bottom-right corner (hidden while recording).
 *
 * Auto (the "auto" button): the frame goes away, the screen is read without the overlay on it,
 * and only the found areas (videos and pictures) are shown, filled, each with a numbered label
 * to tap. Tapping one brings the frame back, on that area, with the usual toolbar.
 *
 * Several areas: there is always one frame, plus the areas already taken ("pinned"). Tapping
 * another found area pins the one under the frame and moves the frame to the new one; the "+"
 * button does the same for an area chosen by hand. Pinned areas and the frame are recorded
 * together, and the toolbar says how many they are.
 */
class OverlayController(
    private val context: Context,
    private val screenW: Int,
    private val screenH: Int,
    private val listener: Listener
) {
    interface Listener {
        /** [areas] are the areas to record together, fixed; null means the frame alone, which can move. */
        fun onRecordClicked(areas: List<Rect>?)
        fun onStopClicked()
        fun onCloseClicked()

        /** The overlay's own windows moved or changed: what the area detector saw is no longer reliable. */
        fun onOverlayMoved()

        /** The user asked for a photo of each of the [areas]. The overlay is already out of the way. */
        fun onPhotoClicked(areas: List<Rect>)

        /**
         * The user asked for the areas found on screen. The frame is already hidden: answer with
         * [showFoundAreas].
         */
        fun onAutoRequested()
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private companion object {
        /** Most areas recorded or photographed together: each video needs an encoder of its own. */
        const val MAX_PICKED = 5

        /** Two areas covering each other this much are the same area. */
        const val SAME_AREA_SHARE = 0.6f

        /** Windows that make up the darkened screen around the areas; enough for five areas and some found ones. */
        const val VEIL_PIECES = 40

        /** How much the page outside the areas is blurred, where Android allows it. */
        const val VEIL_BLUR_DP = 20

        /** The veil's colour; its window is 80% opaque on top of this. */
        const val VEIL_COLOR = 0x8C0B0B0E.toInt()

        /** Lighter, where the page under the veil is also blurred: the blur already hides it. */
        const val VEIL_BLUR_COLOR = 0x590B0B0E
    }

    private val border = dp(3)
    private val minSize = dp(48)
    private val handleSize = dp(36)

    /** Smallest side of an area worth suggesting, in pixels. */
    val minAreaSide: Int get() = minSize

    /** Smallest side of a still picture worth suggesting: avatars and icons stay out. */
    val minPictureSide: Int get() = dp(64)

    /** Recorded area in screen coordinates. Replaced (never mutated) on change: the recorder thread reads it. */
    @Volatile
    var rect: Rect = Rect(
        (screenW * 0.15).toInt(),
        (screenH * 0.3).toInt(),
        (screenW * 0.85).toInt(),
        (screenH * 0.6).toInt()
    )
        private set

    private var recording = false
    private var shown = false

    // Fixed colours: the overlay sits on other apps, so it does not follow the app theme.
    private val selectingColor = LightColors.primary.toArgb()
    private val recordingColor = LightColors.recording.toArgb()
    private val toolbarColor = 0xFF111111.toInt()

    /**
     * The bars and the move handle are outlined in the frame's colour, so they read as its controls
     * and stand out also on dark apps, where the black alone would disappear.
     */
    private val controlBorder = dp(3)

    private val frameView = FrameView(context)
    private val frameParams = params(touchable = false).apply { alpha = 0.8f }

    private val buttonSize = dp(48)

    private val moveBackground = GradientDrawable().apply {
        cornerRadius = dp(8).toFloat()
        setColor(toolbarColor)
        setStroke(controlBorder, selectingColor)
    }

    /** Handle to drag the frame around: a small window of its own, on the frame's top-left corner. */
    private val moveButton = iconButton(R.drawable.ic_move, Color.WHITE).apply {
        val padding = dp(8)
        setPadding(padding, padding, padding, padding)
        background = moveBackground
    }

    /** Looks for videos and pictures on screen and offers them as areas. */
    private val autoButton = iconButton(R.drawable.ic_auto, Color.WHITE)

    /** Pins the area under the frame, to record it together with others. */
    private val pinButton = iconButton(R.drawable.ic_add, Color.WHITE)

    /** Takes a photo of the area instead of recording it. */
    private val photoButton = iconButton(R.drawable.ic_photo, Color.WHITE)
    private val recButton = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER }
    private val closeButton = iconButton(R.drawable.ic_close, Color.WHITE)

    /** Seconds elapsed, shown next to the stop button while recording. */
    private val counterView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = ResourcesCompat.getFont(context, R.font.manrope_bold)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, dp(14), 0)
        visibility = View.GONE
    }

    /** How many areas will be recorded together, at the start of the toolbar; hidden with one. */
    private val countView = TextView(context).apply {
        setTextColor(0xFF111111.toInt())
        textSize = 13f
        typeface = ResourcesCompat.getFont(context, R.font.manrope_bold)
        setPadding(dp(9), dp(5), dp(9), dp(5))
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(Color.WHITE)
        }
        visibility = View.GONE
    }

    private val toolbarBackground = controlBackground(selectingColor)
    private val toolbarTab = appTab(selectingColor)

    private val toolbarRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = toolbarBackground
        addView(
            countView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(10)
                marginEnd = dp(2)
            }
        )
        addView(autoButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(pinButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(photoButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(recButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(counterView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, buttonSize))
        addView(closeButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
    }

    /** The toolbar's window: the app's name on a tab, above the row of buttons. */
    private val toolbar = withTab(toolbarTab, toolbarRow, fillWidth = false)

    /** True while the found areas are shown in place of the frame. */
    private var autoMode = false

    /** Window of the bar of auto mode, while it is on. */
    private val suggestionViews = ArrayList<View>()

    /**
     * The bar of auto mode stays on screen for as long as auto mode is on, also while the screen
     * is being searched again: it is the only way out of auto mode, so it must never be missing.
     */
    private var suggestionBarView: View? = null
    private var suggestionBarParams: WindowManager.LayoutParams? = null
    private var suggestionTitle: TextView? = null
    private var suggestionHint: TextView? = null

    /** A found area still to be taken: its number, and its windows (tint and label). */
    private class Candidate(val number: Int, val area: Rect) {
        val views = ArrayList<View>()
        var label: TextView? = null
        var labelParams: WindowManager.LayoutParams? = null
    }

    /** An area already taken: recorded together with the one under the frame. Its ✕ takes it away. */
    private class Pin(val area: Rect, val number: Int?) {
        val views = ArrayList<View>()
    }

    private val candidates = ArrayList<Candidate>()
    private val pins = ArrayList<Pin>()

    /** Number and place of the found area the frame was put on, while it is still there. */
    private var frameNumber: Int? = null
    private var frameOrigin: Rect? = null

    /** Outlines of the areas being recorded, when they are fixed (several of them). */
    private val recordingViews = ArrayList<View>()
    private var fixedRecording = false
    private val recordingAreas = ArrayList<Rect>()

    /** True when the frame was put away with its ✕: only the taken areas will be recorded. */
    private var frameDropped = false

    /** True while a finger is moving or resizing the frame: the veil waits for it to stop. */
    private var dragging = false

    /**
     * True once an area was chosen (a found one tapped, or one taken with "+"): from then on the
     * screen around it is veiled and the page underneath cannot be touched, so that what was
     * chosen cannot scroll away. "Auto" starts again from nothing.
     */
    private var areaChosen = false

    /**
     * Invisible window over the whole screen, under all the others, that takes the touches meant
     * for the page underneath once an area is chosen and while recording. Touchable only then.
     */
    private val blockerView = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val blockerParams = params(touchable = false)

    private val handler = Handler(Looper.getMainLooper())
    private var recordingStartMs = 0L
    private val counterTick = object : Runnable {
        override fun run() {
            val seconds = (SystemClock.elapsedRealtime() - recordingStartMs) / 1000
            counterView.text = String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
            handler.postDelayed(this, 500)
        }
    }
    private val toolbarParams = params(touchable = true).apply {
        width = WindowManager.LayoutParams.WRAP_CONTENT
        height = WindowManager.LayoutParams.WRAP_CONTENT
    }

    private val handleView = iconButton(R.drawable.ic_resize, 0xFF111111.toInt()).apply {
        val padding = dp(8)
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setStroke(dp(1), 0xFFE4E4DE.toInt())
        }
    }

    /** The frame's own ✕, when areas are already taken: puts the frame away, keeping those. */
    private val dropButton = iconButton(R.drawable.ic_close, Color.WHITE).apply {
        val padding = dp(7)
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(selectingColor)
        }
        visibility = View.GONE
    }
    private val dropParams = params(touchable = true).apply {
        width = dp(32)
        height = dp(32)
    }

    private val handleParams = params(touchable = true).apply {
        width = handleSize
        height = handleSize
    }
    private val moveParams = params(touchable = true).apply {
        width = handleSize
        height = handleSize
    }

    /**
     * The screen outside the chosen areas is veiled, so that what will be taken stands out. The
     * veil is made of rectangles around the areas, never over them, so that the areas stay clear
     * (and unblurred). They are made once, when the frame appears, and reused, so that they always
     * stay under the other windows. They do not take touches: the blocker under them does.
     */
    private val veilViews = ArrayList<View>()
    private val veilParams = ArrayList<WindowManager.LayoutParams>()

    /**
     * Each piece of the veil is a window of its own, made as a dialog: only a dialog's window can
     * blur what is under it (Android 12 and later). Where blurring is off (older Android, battery
     * saver, some phones) the pieces are just darker.
     */
    private val veilDialogs = ArrayList<Dialog>()
    private val blurListener: Consumer<Boolean> = Consumer { setVeilBlur(it) }

    init {
        moveButton.contentDescription = context.getString(R.string.overlay_move)
        recButton.contentDescription = context.getString(R.string.overlay_record)
        closeButton.contentDescription = context.getString(R.string.overlay_close)
        handleView.contentDescription = context.getString(R.string.overlay_resize)
        recButton.setImageDrawable(recordDrawable())
        recButton.setOnClickListener {
            if (recording) listener.onStopClicked() else listener.onRecordClicked(manualAreas())
        }
        pinButton.contentDescription = context.getString(R.string.overlay_pin)
        pinButton.setOnClickListener { pinFrame() }
        dropButton.contentDescription = context.getString(R.string.overlay_frame_drop)
        onTap(dropButton) { dropFrame() }
        closeButton.setOnClickListener { listener.onCloseClicked() }
        autoButton.contentDescription = context.getString(R.string.overlay_auto)
        autoButton.setOnClickListener { enterAutoMode() }
        photoButton.contentDescription = context.getString(R.string.overlay_photo)
        photoButton.setOnClickListener {
            if (shown && !recording && !autoMode) {
                val areas = manualAreas() ?: listOf(Rect(rect))
                // Out of the way, so that the photo shows only what is underneath.
                setFrameWindowsVisible(false)
                removeCandidates()
                pins.forEach { pin -> pin.views.forEach { it.visibility = View.GONE } }
                listener.onPhotoClicked(areas)
            }
        }
        installDrag(moveButton) { start, dx, dy -> start.apply { offset(dx, dy) } }
        installDrag(handleView) { start, dx, dy ->
            Rect(start.left, start.top, start.right + dx, start.bottom + dy)
        }
    }

    fun show() {
        if (shown) return
        // The touch blocker first, then the veil, so that every other window stays on top of them.
        blockerParams.x = 0
        blockerParams.y = 0
        blockerParams.width = screenW
        blockerParams.height = screenH
        try {
            wm.addView(blockerView, blockerParams)
        } catch (_: Exception) {}
        val blur = blurAvailable()
        repeat(VEIL_PIECES) {
            val pieceParams = params(touchable = false).apply {
                alpha = 0.8f
                width = 0
                height = 0
            }
            try {
                val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar)
                dialog.setCancelable(false)
                val window = dialog.window ?: return@repeat
                // The decor first: making it sets the theme's own size, which ours then replaces.
                val piece = window.decorView
                piece.visibility = View.GONE
                window.setBackgroundDrawable(ColorDrawable(if (blur) VEIL_BLUR_COLOR else VEIL_COLOR))
                window.attributes = pieceParams
                if (Build.VERSION.SDK_INT >= 31) {
                    window.setBackgroundBlurRadius(if (blur) dp(VEIL_BLUR_DP) else 0)
                }
                dialog.show()
                veilDialogs += dialog
                veilViews += piece
                veilParams += pieceParams
            } catch (_: Exception) {}
        }
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                wm.addCrossWindowBlurEnabledListener(context.mainExecutor, blurListener)
            } catch (_: Exception) {}
        }
        layoutWindows()
        wm.addView(frameView, frameParams)
        wm.addView(moveButton, moveParams)
        wm.addView(toolbar, toolbarParams)
        wm.addView(handleView, handleParams)
        wm.addView(dropButton, dropParams)
        shown = true
        layoutVeil()
    }

    /** Brings the frame back when a photo could not be taken. */
    fun restoreAfterPhoto() {
        if (!shown) return
        if (autoMode) {
            autoMode = false
            hideSuggestions()
            removeCandidates()
        }
        setFrameWindowsVisible(true)
        pins.forEach { pin -> pin.views.forEach { it.visibility = View.VISIBLE } }
    }

    /**
     * What to record when several areas were chosen: the pinned ones and the one under the frame,
     * unless the frame is still sitting on a pinned one. Null when nothing is pinned.
     */
    private fun manualAreas(): List<Rect>? {
        if (pins.isEmpty()) return null
        val frame = Rect(rect)
        val taken = pins.map { it.area }
        if (frameDropped) return taken
        val alreadyPinned = taken.any { overlapShare(frame, it) >= SAME_AREA_SHARE }
        return if (alreadyPinned) taken else taken + frame
    }

    /** Share of the smaller of two areas that the other covers. */
    private fun overlapShare(a: Rect, b: Rect): Float {
        val width = min(a.right, b.right) - max(a.left, b.left)
        val height = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (width <= 0 || height <= 0) return 0f
        val smaller = min(a.width().toLong() * a.height(), b.width().toLong() * b.height())
        return if (smaller <= 0L) 0f else width.toLong() * height / smaller.toFloat()
    }

    /** The "+" button: pins the area under the frame and moves the frame a little aside, free for the next one. */
    private fun pinFrame() {
        if (!shown || recording || autoMode) return
        if (frameDropped) {
            // The frame comes back, next to the last area taken, free to be moved.
            frameDropped = false
            val last = pins.lastOrNull()?.area ?: Rect(rect)
            setFrameWindowsVisible(true)
            raiseFrameWindows()
            setRect(clampMove(Rect(last).apply { offset(dp(24), dp(24)) }))
            listener.onOverlayMoved()
            return
        }
        val area = Rect(rect)
        if (pins.any { overlapShare(area, it.area) >= SAME_AREA_SHARE }) return
        if (!pinCurrentFrame()) return
        areaChosen = true
        raiseFrameWindows()
        setRect(clampMove(Rect(area).apply { offset(dp(24), dp(24)) }))
        listener.onOverlayMoved()
    }

    /**
     * The frame's ✕: the frame goes away and only the taken areas stay. A found area it was on
     * goes back among those to take. "+" brings the frame back.
     */
    private fun dropFrame() {
        if (!shown || recording || autoMode || frameDropped || pins.isEmpty()) return
        val left = frameNumber
        val leftArea = frameOrigin
        if (left != null && leftArea != null && overlapShare(Rect(rect), leftArea) >= SAME_AREA_SHARE) {
            addCandidate(left, leftArea)
        }
        frameNumber = null
        frameOrigin = null
        frameDropped = true
        setFrameWindowsVisible(true)
        refreshCandidateLabels()
        raiseFrameWindows()
        layoutWindows(update = true)
        listener.onOverlayMoved()
    }

    /**
     * Makes the area under the frame a pinned one. True when it is pinned (now or already),
     * false when there is no room for one more.
     */
    private fun pinCurrentFrame(): Boolean {
        val area = Rect(rect)
        if (pins.any { overlapShare(area, it.area) >= SAME_AREA_SHARE }) return true
        if (pins.size >= MAX_PICKED - 1) return false
        // The frame keeps the number of its found area only while it is still on it.
        val stillThere = frameOrigin?.let { overlapShare(area, it) >= SAME_AREA_SHARE } == true
        addPin(Pin(area, if (stillThere) frameNumber else null))
        frameNumber = null
        frameOrigin = null
        return true
    }

    private fun addPin(pin: Pin) {
        val area = pin.area
        // Touchable: a tap puts the frame back on it, to change it.
        val tint = AreaTint(context).apply {
            checked = true
            contentDescription = context.getString(R.string.overlay_pin_edit)
        }
        onTap(tint) { editPin(pin) }
        val remove = iconButton(R.drawable.ic_close, Color.WHITE).apply {
            val padding = dp(7)
            setPadding(padding, padding, padding, padding)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(selectingColor)
            }
            contentDescription = context.getString(R.string.overlay_unpin)
        }
        onTap(remove) { removePin(pin) }
        val size = dp(32)
        val inset = dp(8)
        val removeParams = params(touchable = true).apply {
            width = size
            height = size
            x = (area.right - inset - size).coerceIn(0, max(0, screenW - size))
            // Inside the area, and never under the status bar.
            y = max(area.top + inset, min(dp(40), area.bottom - inset - size)).coerceIn(0, max(0, screenH - size))
        }
        try {
            wm.addView(
                tint,
                tintParams(area).apply {
                    flags =
                        flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                }
            )
            pin.views += tint
            wm.addView(remove, removeParams)
            pin.views += remove
        } catch (_: Exception) {}
        pins += pin
    }

    /** The ✕ of a taken area: it goes away; a found one goes back among those to take. */
    private fun removePin(pin: Pin) {
        if (recording || pin !in pins) return
        removeViews(pin.views)
        pins.remove(pin)
        if (frameDropped && pins.isEmpty()) {
            // Nothing would be left: the frame comes back, on the area just removed.
            frameDropped = false
            frameNumber = pin.number
            frameOrigin = Rect(pin.area)
            setFrameWindowsVisible(true)
            refreshCandidateLabels()
            raiseFrameWindows()
            setRect(Rect(pin.area))
            listener.onOverlayMoved()
            return
        }
        pin.number?.let { addCandidate(it, pin.area) }
        raiseFrameWindows()
        layoutWindows(update = true)
        listener.onOverlayMoved()
    }

    /**
     * A taken area tapped: the frame goes back on it, to move or resize it. Whatever the frame was
     * on is left, since it was not taken yet; a found area goes back among those to take.
     */
    private fun editPin(pin: Pin) {
        if (recording || autoMode || pin !in pins) return
        val left = frameNumber
        val leftArea = frameOrigin
        if (left != null && leftArea != null && overlapShare(Rect(rect), leftArea) >= SAME_AREA_SHARE) {
            addCandidate(left, leftArea)
        }
        removeViews(pin.views)
        pins.remove(pin)
        if (frameDropped) {
            frameDropped = false
            setFrameWindowsVisible(true)
        }
        frameNumber = pin.number
        frameOrigin = Rect(pin.area)
        refreshCandidateLabels()
        raiseFrameWindows()
        setRect(Rect(pin.area))
        listener.onOverlayMoved()
    }

    private fun removePins() {
        pins.forEach { removeViews(it.views) }
        pins.clear()
    }

    private fun removeCandidates() {
        candidates.forEach { removeViews(it.views) }
        candidates.clear()
    }

    private fun removeViews(views: MutableList<View>) {
        views.forEach { view ->
            try {
                wm.removeView(view)
            } catch (_: Exception) {}
        }
        views.clear()
    }

    /** The tint lets touches through, so the page underneath can still be scrolled on it. */
    private fun tintParams(area: Rect) = params(touchable = false).apply {
        alpha = 0.8f
        x = area.left
        y = area.top
        width = area.width()
        height = area.height()
    }

    /** The label of an area: white while the area is to take, blue once taken. */
    private fun areaLabel(taken: Boolean) = TextView(context).apply {
        setTextColor(if (taken) Color.WHITE else toolbarColor)
        textSize = 14f
        typeface = ResourcesCompat.getFont(context, R.font.manrope_bold)
        gravity = Gravity.CENTER
        maxLines = 1
        minHeight = dp(40)
        setPadding(dp(12), 0, dp(12), 0)
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(if (taken) selectingColor else Color.WHITE)
        }
    }

    /**
     * The label sits in the middle of its area, pulled inside the part of the screen that is
     * free: never under the status bar or the navigation bar.
     */
    private fun labelParams(label: View, area: Rect) = params(touchable = true).apply { placeLabel(this, label, area) }

    private fun placeLabel(layoutParams: WindowManager.LayoutParams, label: View, area: Rect) {
        label.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val width = min(label.measuredWidth, screenW)
        val height = label.measuredHeight
        layoutParams.width = width
        layoutParams.height = height
        layoutParams.x = (area.centerX() - width / 2).coerceIn(0, max(0, screenW - width))
        layoutParams.y = (area.centerY() - height / 2).coerceIn(dp(40), max(dp(40), screenH - height - dp(56)))
    }

    private fun addCandidate(number: Int, area: Rect) {
        val candidate = Candidate(number, area)
        val label = areaLabel(taken = false)
        label.text = candidateText(number)
        label.contentDescription = label.text
        onTap(label) { takeCandidate(candidate) }
        val layoutParams = labelParams(label, area)
        try {
            wm.addView(AreaTint(context).also { candidate.views += it }, tintParams(area))
            wm.addView(label, layoutParams)
            candidate.views += label
            candidate.label = label
            candidate.labelParams = layoutParams
        } catch (_: Exception) {}
        candidates += candidate
        candidates.sortBy { it.number }
    }

    /** "Use it" for the first area, "add it" once the frame is already on one. */
    private fun candidateText(number: Int) = context.getString(
        if (autoMode) R.string.overlay_area_use else R.string.overlay_area_add,
        number
    )

    private fun refreshCandidateLabels() {
        candidates.forEach { candidate ->
            val label = candidate.label ?: return@forEach
            val layoutParams = candidate.labelParams ?: return@forEach
            label.text = candidateText(candidate.number)
            label.contentDescription = label.text
            placeLabel(layoutParams, label, candidate.area)
            try {
                wm.updateViewLayout(label, layoutParams)
            } catch (_: Exception) {}
        }
    }

    /**
     * A found area was tapped. The first one brings the frame back, on it; the next ones pin the
     * area under the frame and move the frame on.
     */
    private fun takeCandidate(candidate: Candidate) {
        if (!shown || recording || candidate !in candidates) return
        val first = autoMode
        // A put-away frame is not an area: it just comes back, on the one tapped.
        val wasDropped = frameDropped
        if (!first && !wasDropped && !pinCurrentFrame()) return
        areaChosen = true
        removeViews(candidate.views)
        candidates.remove(candidate)
        if (first) {
            autoMode = false
            hideSuggestions()
            setFrameWindowsVisible(true)
        }
        if (wasDropped) {
            frameDropped = false
            setFrameWindowsVisible(true)
        }
        frameNumber = candidate.number
        frameOrigin = Rect(candidate.area)
        refreshCandidateLabels()
        raiseFrameWindows()
        setRect(Rect(candidate.area))
        listener.onOverlayMoved()
    }

    /** Labels added later would cover the toolbar: the frame's windows go back on top. */
    private fun raiseFrameWindows() {
        if (!shown) return
        listOf(
            frameView to frameParams,
            moveButton to moveParams,
            toolbar to toolbarParams,
            handleView to handleParams,
            dropButton to dropParams
        ).forEach { (view, p) ->
            try {
                wm.removeViewImmediate(view)
                wm.addView(view, p)
            } catch (_: Exception) {}
        }
    }

    /** A tap, not a swipe: a finger that moves is trying to scroll the page. */
    @SuppressLint("ClickableViewAccessibility")
    private fun onTap(view: View, action: () -> Unit) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                }
                MotionEvent.ACTION_UP -> {
                    val moved = max(abs(event.rawX - downX), abs(event.rawY - downY))
                    if (moved <= slop) action()
                }
            }
            true
        }
    }

    /** Hides the frame and asks for the areas on screen; they arrive through [showFoundAreas]. */
    private fun enterAutoMode() {
        if (!shown || recording || autoMode) return
        autoMode = true
        areaChosen = false
        // Areas already taken would be read as part of the page: a new search starts from nothing.
        removePins()
        removeCandidates()
        frameNumber = null
        frameOrigin = null
        frameDropped = false
        setFrameWindowsVisible(false)
        showSuggestionBar()
        setSuggestionTexts(R.string.overlay_areas_searching, R.string.overlay_areas_searching_hint)
        listener.onAutoRequested()
    }

    /**
     * Shows the found areas, filled, each with its numbered label. Returns the parts of the screen
     * now covered (areas and bar), or null when nothing was shown. [black] says that nothing was
     * found because the screen arrives all black (the app underneath does not let itself be captured).
     */
    fun showFoundAreas(areas: List<Rect>, black: Boolean = false): List<Rect>? {
        if (!shown || !autoMode || candidates.isNotEmpty()) return null
        areas.forEachIndexed { index, area -> addCandidate(index + 1, area) }
        val barArea = showSuggestionBar() ?: return areas
        when {
            areas.isNotEmpty() -> {
                suggestionTitle?.text =
                    context.resources.getQuantityString(R.plurals.overlay_areas_found, areas.size, areas.size)
                suggestionHint?.text = context.getString(R.string.overlay_areas_hint)
            }
            black -> setSuggestionTexts(R.string.overlay_areas_black, R.string.overlay_areas_black_hint)
            else -> setSuggestionTexts(R.string.overlay_areas_none, R.string.overlay_areas_none_hint)
        }
        placeSuggestionBar()
        // The labels were added after the bar: the bar goes back on top of them.
        raiseSuggestionBar()
        return areas + barArea
    }

    /**
     * Takes the found areas off the screen, staying in auto mode, while the screen is searched
     * again. The bar stays: it says it is searching only if it was speaking of areas no longer
     * there, so that a screen where nothing is found does not keep flickering between two texts.
     * False when not in auto mode.
     */
    fun clearFoundAreas(): Boolean {
        if (!shown || !autoMode) return false
        if (candidates.isNotEmpty()) {
            setSuggestionTexts(R.string.overlay_areas_searching, R.string.overlay_areas_searching_hint)
            placeSuggestionBar()
        }
        removeCandidates()
        return true
    }

    /** Adds the bar of auto mode if it is not there yet. Returns the part of the screen it covers. */
    private fun showSuggestionBar(): Rect? {
        if (suggestionBarView == null) {
            val bar = suggestionBar()
            val barParams = params(touchable = true)
            suggestionBarView = bar
            suggestionBarParams = barParams
            measureSuggestionBar(bar, barParams)
            addSuggestionWindow(bar, barParams)
        }
        val barParams = suggestionBarParams ?: return null
        val height = suggestionBarView?.measuredHeight ?: 0
        return Rect(barParams.x, barParams.y, barParams.x + barParams.width, barParams.y + height)
    }

    private fun setSuggestionTexts(title: Int, hint: Int) {
        suggestionTitle?.text = context.getString(title)
        suggestionHint?.text = context.getString(hint)
    }

    private fun measureSuggestionBar(bar: View, barParams: WindowManager.LayoutParams) {
        val margin = dp(16)
        val barWidth = screenW - margin * 2
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(barWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED
        )
        barParams.width = barWidth
        barParams.height = WindowManager.LayoutParams.WRAP_CONTENT
        barParams.x = margin
        barParams.y = screenH - bar.measuredHeight - dp(96)
    }

    /** The texts may take one line or two: the bar keeps its bottom edge where it was. */
    private fun placeSuggestionBar() {
        val bar = suggestionBarView ?: return
        val barParams = suggestionBarParams ?: return
        measureSuggestionBar(bar, barParams)
        try {
            wm.updateViewLayout(bar, barParams)
        } catch (_: Exception) {}
    }

    private fun raiseSuggestionBar() {
        val bar = suggestionBarView ?: return
        val barParams = suggestionBarParams ?: return
        try {
            wm.removeViewImmediate(bar)
            wm.addView(bar, barParams)
        } catch (_: Exception) {}
    }

    /** Back to the frame, wherever [rect] is now. */
    private fun exitAutoMode() {
        if (!autoMode) return
        autoMode = false
        hideSuggestions()
        removeCandidates()
        setFrameWindowsVisible(true)
        if (shown) layoutWindows(update = true)
        listener.onOverlayMoved()
    }

    private fun setFrameWindowsVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.GONE
        // A put-away frame stays away: only its bar comes back.
        val frameVisibility = if (visible && !frameDropped) View.VISIBLE else View.GONE
        frameView.visibility = frameVisibility
        moveButton.visibility = frameVisibility
        toolbar.visibility = visibility
        handleView.visibility = frameVisibility
        updateDropButton()
        layoutVeil()
    }

    private fun addSuggestionWindow(view: View, layoutParams: WindowManager.LayoutParams) {
        try {
            wm.addView(view, layoutParams)
            suggestionViews += view
        } catch (_: Exception) {}
    }

    private fun hideSuggestions() {
        suggestionViews.forEach { view ->
            try {
                wm.removeView(view)
            } catch (_: Exception) {}
        }
        suggestionViews.clear()
        suggestionBarView = null
        suggestionBarParams = null
        suggestionTitle = null
        suggestionHint = null
    }

    /**
     * What auto mode is doing (searching, found, nothing) and the way back to the frame. It stays
     * for as long as auto mode is on, and goes away at the first area tapped.
     */
    private fun suggestionBar(): View {
        val bold = ResourcesCompat.getFont(context, R.font.manrope_bold)
        val title = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = bold
        }
        val hint = TextView(context).apply {
            setTextColor(0xFFC8C8C0.toInt())
            textSize = 13f
            typeface = ResourcesCompat.getFont(context, R.font.manrope_medium)
        }
        suggestionTitle = title
        suggestionHint = hint
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(hint)
        }
        val manual = TextView(context).apply {
            text = context.getString(R.string.overlay_areas_manual)
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = bold
            gravity = Gravity.CENTER
            minHeight = buttonSize
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener { exitAutoMode() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            background = controlBackground(selectingColor)
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                manual,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(12) }
            )
        }
        return withTab(appTab(selectingColor), row, fillWidth = true)
    }

    /**
     * Recording of fixed areas (several of them): each gets a red outline, and
     * the frame gives way to a small bar with the stop button and the seconds, kept off the areas
     * when there is room, because whatever is on screen ends up in the recording.
     */
    fun showRecordingAreas(areas: List<Rect>) {
        if (!shown) return
        autoMode = false
        hideSuggestions()
        removePins()
        removeCandidates()
        recording = true
        fixedRecording = true
        recordingAreas.clear()
        recordingAreas += areas
        dropButton.visibility = View.GONE
        countView.visibility = View.GONE
        frameView.visibility = View.GONE
        handleView.visibility = View.GONE
        moveButton.visibility = View.GONE
        toolbar.visibility = View.VISIBLE
        layoutVeil()
        listOf(autoButton, pinButton, photoButton, closeButton).forEach { it.visibility = View.GONE }
        recButton.setImageDrawable(stopDrawable())
        recButton.contentDescription = context.getString(R.string.overlay_stop)
        setControlsColor(recordingColor)
        for (area in areas) {
            val outline = FrameView(context).apply { color = recordingColor }
            val outlineParams = params(touchable = false).apply {
                alpha = 0.8f
                x = area.left - border
                y = area.top - border
                width = area.width() + border * 2
                height = area.height() + border * 2
            }
            try {
                wm.addView(outline, outlineParams)
                recordingViews += outline
            } catch (_: Exception) {}
        }
        handler.removeCallbacks(counterTick)
        recordingStartMs = SystemClock.elapsedRealtime()
        counterView.visibility = View.VISIBLE
        counterTick.run()

        toolbar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        // The seconds grow from "0:00": leave room so the bar does not have to move.
        val width = toolbar.measuredWidth + dp(16)
        val height = toolbar.measuredHeight
        val left = (screenW - width) / 2
        val places = listOf(screenH - height - dp(96), dp(48), screenH / 2 - height / 2)
        toolbarParams.x = left
        toolbarParams.y = places.firstOrNull { top ->
            val bar = Rect(left, top, left + width, top + height)
            areas.none { Rect.intersects(it, bar) }
        } ?: places.first()
        try {
            wm.updateViewLayout(toolbar, toolbarParams)
        } catch (_: Exception) {}
    }

    fun dismiss() {
        handler.removeCallbacks(counterTick)
        hideSuggestions()
        removePins()
        removeCandidates()
        recordingViews.forEach { view ->
            try {
                wm.removeView(view)
            } catch (_: Exception) {}
        }
        recordingViews.clear()
        recordingAreas.clear()
        autoMode = false
        frameDropped = false
        dragging = false
        areaChosen = false
        if (!shown) return
        listOf(frameView, moveButton, toolbar, handleView, dropButton, blockerView).forEach { v ->
            try {
                wm.removeView(v)
            } catch (_: Exception) {}
        }
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                wm.removeCrossWindowBlurEnabledListener(blurListener)
            } catch (_: Exception) {}
        }
        veilDialogs.forEach { dialog ->
            try {
                dialog.dismiss()
            } catch (_: Exception) {}
        }
        veilDialogs.clear()
        veilViews.clear()
        veilParams.clear()
        shown = false
    }

    /** Aligns the frame to the encoder size (multiples of 16) before recording. */
    fun lockSize(width: Int, height: Int) {
        val r = Rect(rect.left, rect.top, rect.left + width, rect.top + height)
        setRect(clampMove(r))
    }

    fun setRecording(value: Boolean) {
        recording = value
        if (value) {
            exitAutoMode()
            removeCandidates()
        }
        autoButton.visibility = if (value) View.GONE else View.VISIBLE
        pinButton.visibility = if (value) View.GONE else View.VISIBLE
        photoButton.visibility = if (value) View.GONE else View.VISIBLE
        recButton.setImageDrawable(if (value) stopDrawable() else recordDrawable())
        recButton.contentDescription = context.getString(if (value) R.string.overlay_stop else R.string.overlay_record)
        closeButton.visibility = if (value) View.GONE else View.VISIBLE
        handleView.visibility = if (value) View.GONE else View.VISIBLE
        updateDropButton()
        frameView.color = if (value) recordingColor else selectingColor
        setControlsColor(if (value) recordingColor else selectingColor)
        frameView.invalidate()
        handler.removeCallbacks(counterTick)
        if (value) {
            recordingStartMs = SystemClock.elapsedRealtime()
            counterView.visibility = View.VISIBLE
            counterTick.run()
        } else {
            counterView.visibility = View.GONE
        }
        if (shown) layoutWindows(update = true)
        layoutVeil()
    }

    fun setBusy() {
        handler.removeCallbacks(counterTick)
        recButton.isEnabled = false
        moveButton.isEnabled = false
        recButton.alpha = 0.4f
    }

    private fun setRect(r: Rect) {
        rect = r
        if (shown) layoutWindows(update = true)
    }

    private fun clampMove(r: Rect): Rect {
        val w = min(r.width(), screenW)
        val h = min(r.height(), screenH)
        val left = r.left.coerceIn(0, screenW - w)
        val top = r.top.coerceIn(0, screenH - h)
        return Rect(left, top, left + w, top + h)
    }

    private fun clampResize(r: Rect): Rect {
        val right = r.right.coerceIn(r.left + minSize, screenW)
        val bottom = r.bottom.coerceIn(r.top + minSize, screenH)
        return Rect(r.left, r.top, max(right, r.left + 1), max(bottom, r.top + 1))
    }

    private fun layoutWindows(update: Boolean = false) {
        val r = rect
        frameParams.x = r.left - border
        frameParams.y = r.top - border
        frameParams.width = r.width() + border * 2
        frameParams.height = r.height() + border * 2

        // The frame's ✕ sits inside it, top right, like those of the taken areas.
        val dropSize = dropParams.width
        val inset = dp(8)
        dropParams.x = (r.right - inset - dropSize).coerceIn(0, max(0, screenW - dropSize))
        dropParams.y = max(r.top + inset, min(dp(40), r.bottom - inset - dropSize))
            .coerceIn(0, max(0, screenH - dropSize))
        updateDropButton()

        // While fixed areas are being recorded the bar stays where it was put, off the areas.
        if (fixedRecording) return
        val together = if (recording) 0 else manualAreas()?.size ?: 0
        countView.visibility = if (together > 1) View.VISIBLE else View.GONE
        if (together > 1) {
            countView.text = context.resources.getQuantityString(R.plurals.overlay_areas_count, together, together)
        }
        toolbar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val tw = toolbar.measuredWidth
        val th = toolbar.measuredHeight
        // The bar stands apart, at the bottom in the middle; it moves up, or to the middle, when
        // it would cover an area (whatever is on screen there ends up in the recording).
        val frameTaken = if (frameDropped) {
            emptyList<Rect>()
        } else {
            listOf(Rect(r.left - border, r.top - border, r.right + border, r.bottom + border))
        }
        val taken = frameTaken + if (recording) emptyList() else pins.map { it.area }
        val barLeft = (screenW - tw) / 2
        val places = listOf(screenH - th - dp(96), dp(48), screenH / 2 - th / 2)
        toolbarParams.x = barLeft
        toolbarParams.y = places.firstOrNull { top ->
            val bar = Rect(barLeft, top, barLeft + tw, top + th)
            taken.none { Rect.intersects(it, bar) }
        } ?: places.first()

        // The move handle sits on the frame's top-left corner, above it when there is room.
        val gap = dp(4)
        moveParams.x = (r.left - border).coerceIn(0, max(0, screenW - handleSize))
        moveParams.y = when {
            r.top - border - gap - handleSize >= dp(40) -> r.top - border - gap - handleSize
            r.bottom + border + gap + handleSize <= screenH -> r.bottom + border + gap
            else -> r.top + border + gap
        }

        handleParams.x = (r.right - handleSize / 2).coerceIn(0, screenW - handleSize)
        handleParams.y = (r.bottom - handleSize / 2).coerceIn(0, screenH - handleSize)

        if (update) {
            layoutVeil()
            try {
                wm.updateViewLayout(frameView, frameParams)
                wm.updateViewLayout(moveButton, moveParams)
                wm.updateViewLayout(toolbar, toolbarParams)
                wm.updateViewLayout(handleView, handleParams)
                wm.updateViewLayout(dropButton, dropParams)
            } catch (_: Exception) {}
        }
    }

    /**
     * Veils the screen around the frame, the taken areas and the found ones still to take, once
     * an area is chosen, and while recording. Hidden while searching and taking a photo.
     */
    private fun layoutVeil() {
        updateBlocker()
        if (veilViews.isEmpty()) return
        // Never while a finger moves the frame: it would have to follow every step of the finger
        // with dozens of windows, which the system redraws one at a time (the veil came apart in
        // pieces and the frame lagged behind). It waits for the finger to stop.
        val free = when {
            recording -> true
            else -> areaChosen && toolbar.visibility == View.VISIBLE
        }
        val on = shown && !autoMode && !dragging && free
        val pieces = if (on) veilPieces() else emptyList()
        // More pieces than windows (many areas at once): no veil rather than a wrong one.
        val usable = if (pieces.size <= veilViews.size) pieces else emptyList()
        veilViews.forEachIndexed { index, view ->
            val piece = usable.getOrNull(index)
            val pieceParams = veilParams[index]
            if (piece == null) {
                if (view.visibility != View.GONE) view.visibility = View.GONE
                if (pieceParams.width == 0) return@forEachIndexed
                pieceParams.width = 0
                pieceParams.height = 0
            } else {
                view.visibility = View.VISIBLE
                pieceParams.x = piece.left
                pieceParams.y = piece.top
                pieceParams.width = piece.width()
                pieceParams.height = piece.height()
            }
            try {
                wm.updateViewLayout(view, pieceParams)
            } catch (_: Exception) {}
        }
    }

    /** The page underneath stops taking touches once an area is chosen, and while recording. */
    private fun updateBlocker() {
        val block = shown && !autoMode && (recording || areaChosen)
        val flags = if (block) {
            blockerParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            blockerParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (flags == blockerParams.flags) return
        blockerParams.flags = flags
        try {
            wm.updateViewLayout(blockerView, blockerParams)
        } catch (_: Exception) {}
    }

    /** The screen minus the holes, as rectangles that do not overlap: bands between hole edges. */
    private fun veilPieces(): List<Rect> {
        val screen = Rect(0, 0, screenW, screenH)
        val holes = buildList {
            when {
                fixedRecording -> recordingAreas.forEach {
                    add(Rect(it.left - border, it.top - border, it.right + border, it.bottom + border))
                }
                recording -> add(Rect(rect.left - border, rect.top - border, rect.right + border, rect.bottom + border))
                else -> {
                    if (!frameDropped) {
                        add(
                            Rect(
                                rect.left - border,
                                rect.top - border,
                                rect.right + border,
                                rect.bottom + border
                            )
                        )
                    }
                    pins.forEach { add(Rect(it.area)) }
                    candidates.forEach { add(Rect(it.area)) }
                }
            }
        }.mapNotNull { hole -> Rect(hole).takeIf { it.intersect(screen) && !it.isEmpty } }
        val edges = (holes.flatMap { listOf(it.top, it.bottom) } + listOf(0, screenH)).distinct().sorted()
        val pieces = ArrayList<Rect>()
        for (band in 0 until edges.size - 1) {
            val top = edges[band]
            val bottom = edges[band + 1]
            if (bottom <= top) continue
            var x = 0
            holes.filter { it.top < bottom && it.bottom > top }.sortedBy { it.left }.forEach { hole ->
                if (hole.left > x) pieces += Rect(x, top, hole.left, bottom)
                x = max(x, hole.right)
            }
            if (x < screenW) pieces += Rect(x, top, screenW, bottom)
        }
        // Pieces of the same width stacked one on the other become one.
        val merged = ArrayList<Rect>()
        pieces.sortedWith(compareBy({ it.left }, { it.right }, { it.top })).forEach { piece ->
            val last = merged.lastOrNull()
            if (last != null && last.left == piece.left && last.right == piece.right && last.bottom == piece.top) {
                last.bottom = piece.bottom
            } else {
                merged += Rect(piece)
            }
        }
        return merged
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installDrag(view: View, transform: (Rect, Int, Int) -> Rect) {
        var startX = 0f
        var startY = 0f
        var startRect = Rect()
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.rawX
                    startY = e.rawY
                    startRect = Rect(rect)
                    dragging = true
                    layoutVeil()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - startX).roundToInt()
                    val dy = (e.rawY - startY).roundToInt()
                    val next = transform(Rect(startRect), dx, dy)
                    setRect(if (view === handleView) clampResize(next) else clampMove(next))
                    // The moving frame and toolbar must not be taken for a video.
                    if (!recording) listener.onOverlayMoved()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    layoutVeil()
                    true
                }
                else -> true
            }
        }
    }

    private fun params(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** Dark fill with an outline in the frame's colour: the background of the bars. */
    private fun controlBackground(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(8).toFloat()
        setColor(toolbarColor)
        setStroke(controlBorder, color)
    }

    /** Tab with the app's name, sitting on top of a bar, to say whose controls these are. */
    private fun appTab(color: Int) = TextView(context).apply {
        text = context.getString(R.string.app_name)
        setTextColor(Color.WHITE)
        textSize = 11f
        typeface = ResourcesCompat.getFont(context, R.font.manrope_extrabold)
        setPadding(dp(10), dp(3), dp(10), dp(3))
        val radius = dp(6).toFloat()
        background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            setColor(color)
        }
    }

    private fun withTab(tab: View, bar: View, fillWidth: Boolean) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(
            tab,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        addView(
            bar,
            LinearLayout.LayoutParams(
                if (fillWidth) LinearLayout.LayoutParams.MATCH_PARENT else LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun blurAvailable() = Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled

    /** Blurring can be turned off and on while the veil is out (battery saver): it follows. */
    private fun setVeilBlur(enabled: Boolean) {
        val blur = enabled && Build.VERSION.SDK_INT >= 31
        veilDialogs.forEach { dialog ->
            val window = dialog.window ?: return@forEach
            window.setBackgroundDrawable(ColorDrawable(if (blur) VEIL_BLUR_COLOR else VEIL_COLOR))
            if (Build.VERSION.SDK_INT >= 31) {
                window.setBackgroundBlurRadius(if (blur) dp(VEIL_BLUR_DP) else 0)
            }
        }
    }

    /** The frame's ✕ is there only while the frame is out and other areas are taken. */
    private fun updateDropButton() {
        val on = shown &&
            !recording &&
            !autoMode &&
            !frameDropped &&
            pins.isNotEmpty() &&
            frameView.visibility == View.VISIBLE
        val visibility = if (on) View.VISIBLE else View.GONE
        if (dropButton.visibility != visibility) dropButton.visibility = visibility
    }

    /** Blue while choosing, red while recording, like the frame. */
    private fun setControlsColor(color: Int) {
        toolbarBackground.setStroke(controlBorder, color)
        (toolbarTab.background as GradientDrawable).setColor(color)
        moveBackground.setStroke(controlBorder, color)
    }

    private fun iconButton(@DrawableRes icon: Int, tint: Int) = ImageView(context).apply {
        setImageResource(icon)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val padding = dp(12)
        setPadding(padding, padding, padding, padding)
    }

    private fun recordDrawable() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(recordingColor)
        setSize(dp(18), dp(18))
    }

    private fun stopDrawable() = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(3).toFloat()
        setColor(recordingColor)
        setSize(dp(16), dp(16))
    }

    /** A found or pinned area: filled, clearly not the frame; stronger and outlined once taken. */
    private inner class AreaTint(context: Context) : View(context) {
        var checked = false
            set(value) {
                field = value
                invalidate()
            }
        private val fill = Paint().apply { color = selectingColor }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = selectingColor
            style = Paint.Style.STROKE
            strokeWidth = border.toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            fill.alpha = if (checked) 110 else 60
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            if (checked) {
                val half = border / 2f
                canvas.drawRect(half, half, width - half, height - half, outline)
            }
        }
    }

    private inner class FrameView(context: Context) : View(context) {
        var color: Int = selectingColor
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            paint.color = color
            paint.strokeWidth = border.toFloat()
            val half = border / 2f
            canvas.drawRect(half, half, width - half, height - half, paint)
        }
    }
}
