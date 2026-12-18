package com.bedinmanfredi.opensticker.recording

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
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
 * and only the found areas (videos and pictures) are shown, filled, each with a tick to take it
 * or leave it. The bar then offers a photo or a recording of all the ticked areas together.
 *
 * Several areas can also be chosen by hand: the "+" button pins the area under the frame, which
 * is then free to go to the next one. Pinned areas and the frame are recorded together.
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

    private val frameView = FrameView(context)
    private val frameParams = params(touchable = false).apply { alpha = 0.8f }

    private val buttonSize = dp(48)

    private val moveButton = iconButton(R.drawable.ic_move, Color.WHITE)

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

    private val toolbar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(toolbarColor)
        }
        addView(moveButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(autoButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(pinButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(photoButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(recButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(counterView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, buttonSize))
        addView(closeButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
    }

    /** True while the found areas are shown in place of the frame. */
    private var autoMode = false

    /** Windows of the found areas and of their bar, while auto mode is on. */
    private val suggestionViews = ArrayList<View>()

    /** Areas taken for a photo or recording of several at once: ticked in auto mode, or pinned by hand. */
    private val picked = ArrayList<Rect>()

    /** Windows of the areas pinned by hand. */
    private val pinViews = ArrayList<View>()

    /** Outlines of the areas being recorded, when they are fixed (several, or one taken in auto mode). */
    private val recordingViews = ArrayList<View>()
    private var fixedRecording = false

    // Texts and buttons of the bar of auto mode, changed as areas are ticked.
    private var foundCount = 0
    private var barTitle: TextView? = null
    private var barHint: TextView? = null
    private var barManual: TextView? = null
    private var barPhoto: View? = null
    private var barRecord: View? = null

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
    private val handleParams = params(touchable = true).apply {
        width = handleSize
        height = handleSize
    }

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
        closeButton.setOnClickListener { listener.onCloseClicked() }
        autoButton.contentDescription = context.getString(R.string.overlay_auto)
        autoButton.setOnClickListener { enterAutoMode() }
        photoButton.contentDescription = context.getString(R.string.overlay_photo)
        photoButton.setOnClickListener {
            if (shown && !recording && !autoMode) {
                val areas = manualAreas() ?: listOf(Rect(rect))
                // Out of the way, so that the photo shows only what is underneath.
                setFrameWindowsVisible(false)
                pinViews.forEach { it.visibility = View.GONE }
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
        layoutWindows()
        wm.addView(frameView, frameParams)
        wm.addView(toolbar, toolbarParams)
        wm.addView(handleView, handleParams)
        shown = true
    }

    /** Brings the frame back when a photo could not be taken. */
    fun restoreAfterPhoto() {
        if (!shown) return
        if (autoMode) {
            autoMode = false
            hideSuggestions()
            picked.clear()
        }
        setFrameWindowsVisible(true)
        pinViews.forEach { it.visibility = View.VISIBLE }
    }

    /**
     * What to record when several areas were chosen by hand: the pinned ones and the one under the
     * frame, unless the frame is still sitting on a pinned one. Null when nothing is pinned.
     */
    private fun manualAreas(): List<Rect>? {
        if (picked.isEmpty()) return null
        val frame = Rect(rect)
        val alreadyPinned = picked.any { overlapShare(frame, it) >= SAME_AREA_SHARE }
        return if (alreadyPinned) ArrayList(picked) else picked + frame
    }

    /** Share of the smaller of two areas that the other covers. */
    private fun overlapShare(a: Rect, b: Rect): Float {
        val width = min(a.right, b.right) - max(a.left, b.left)
        val height = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (width <= 0 || height <= 0) return 0f
        val smaller = min(a.width().toLong() * a.height(), b.width().toLong() * b.height())
        return if (smaller <= 0L) 0f else width.toLong() * height / smaller.toFloat()
    }

    /** Pins the area under the frame and moves the frame a little aside, free for the next one. */
    private fun pinFrame() {
        if (!shown || recording || autoMode || picked.size >= MAX_PICKED - 1) return
        val area = Rect(rect)
        if (picked.any { overlapShare(area, it) >= SAME_AREA_SHARE }) return
        picked += area
        addPinWindows(area)
        setRect(clampMove(Rect(area).apply { offset(dp(24), dp(24)) }))
        listener.onOverlayMoved()
    }

    private fun addPinWindows(area: Rect) {
        val tint = AreaTint(context).apply { checked = true }
        val tintParams = params(touchable = false).apply {
            alpha = 0.8f
            x = area.left
            y = area.top
            width = area.width()
            height = area.height()
        }
        val mark = CheckMark(context).apply {
            checked = true
            contentDescription = context.getString(R.string.overlay_unpin)
        }
        onTap(mark) {
            picked.remove(area)
            listOf(tint, mark).forEach { view ->
                try {
                    wm.removeView(view)
                } catch (_: Exception) {}
                pinViews.remove(view)
            }
            listener.onOverlayMoved()
        }
        try {
            wm.addView(tint, tintParams)
            pinViews += tint
            wm.addView(mark, markParams(area))
            pinViews += mark
        } catch (_: Exception) {}
    }

    private fun removePins() {
        pinViews.forEach { view ->
            try {
                wm.removeView(view)
            } catch (_: Exception) {}
        }
        pinViews.clear()
    }

    /** The tick sits in the top-right corner of its area. */
    private fun markParams(area: Rect) = params(touchable = true).apply {
        width = buttonSize
        height = buttonSize
        x = (area.right - buttonSize).coerceIn(0, screenW - buttonSize)
        y = area.top.coerceIn(0, screenH - buttonSize)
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
        // Areas pinned by hand would be read as part of the page: the two ways do not mix.
        removePins()
        picked.clear()
        setFrameWindowsVisible(false)
        listener.onAutoRequested()
    }

    /**
     * Shows the found areas, filled, each with a tick to take it or leave it. Returns the parts
     * of the screen now covered (areas and bar), or null when nothing was shown.
     */
    fun showFoundAreas(areas: List<Rect>): List<Rect>? {
        if (!shown || !autoMode || suggestionViews.isNotEmpty()) return null
        picked.clear()
        foundCount = areas.size
        areas.forEach { area ->
            // The tint lets touches through, so the page underneath can still be scrolled on it
            // (like the frame, it must stay translucent for that). Only the tick takes the tap.
            val tint = AreaTint(context)
            val tintParams = params(touchable = false).apply {
                alpha = 0.8f
                x = area.left
                y = area.top
                width = area.width()
                height = area.height()
            }
            addSuggestionWindow(tint, tintParams)

            val mark = CheckMark(context).apply {
                contentDescription = context.getString(R.string.overlay_area_take)
            }
            onTap(mark) {
                val taken = picked.remove(area)
                if (!taken && picked.size < MAX_PICKED) picked += area
                val checked = area in picked
                tint.checked = checked
                mark.checked = checked
                refreshBar()
            }
            addSuggestionWindow(mark, markParams(area))
        }

        val bar = suggestionBar()
        refreshBar()
        val margin = dp(16)
        val barWidth = screenW - margin * 2
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(barWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED
        )
        val barParams = params(touchable = true).apply {
            width = barWidth
            height = WindowManager.LayoutParams.WRAP_CONTENT
            x = margin
            y = screenH - bar.measuredHeight - dp(96)
        }
        addSuggestionWindow(bar, barParams)
        val barArea = Rect(barParams.x, barParams.y, barParams.x + barWidth, barParams.y + bar.measuredHeight)
        return areas + barArea
    }

    /** The bar says what was found until something is ticked; then how many, with what to do with them. */
    private fun refreshBar() {
        val count = picked.size
        barTitle?.text = when {
            count > 0 -> context.resources.getQuantityString(R.plurals.overlay_areas_picked, count, count)
            foundCount > 0 -> context.resources.getQuantityString(R.plurals.overlay_areas_found, foundCount, foundCount)
            else -> context.getString(R.string.overlay_areas_none)
        }
        barHint?.text = context.getString(
            when {
                count > 1 -> R.string.overlay_areas_picked_hint
                count == 1 -> R.string.overlay_areas_picked_one_hint
                foundCount > 0 -> R.string.overlay_areas_hint
                else -> R.string.overlay_areas_none_hint
            }
        )
        // With something ticked the button gets short, to leave room, and adds areas by hand.
        barManual?.text =
            context.getString(if (count > 0) R.string.overlay_areas_more else R.string.overlay_areas_manual)
        barManual?.contentDescription =
            context.getString(if (count > 0) R.string.overlay_areas_more_description else R.string.overlay_areas_manual)
        barPhoto?.visibility = if (count > 0) View.VISIBLE else View.GONE
        barRecord?.visibility = if (count > 0) View.VISIBLE else View.GONE
    }

    /** Takes the found areas off the screen, staying in auto mode. False when not in auto mode. */
    fun clearFoundAreas(): Boolean {
        if (!shown || !autoMode) return false
        hideSuggestions()
        picked.clear()
        return true
    }

    /** Back to the frame, wherever [rect] is now. */
    private fun exitAutoMode() {
        if (!autoMode) return
        autoMode = false
        hideSuggestions()
        picked.clear()
        setFrameWindowsVisible(true)
        if (shown) layoutWindows(update = true)
        listener.onOverlayMoved()
    }

    /**
     * Back to the frame keeping what was ticked: the ticked areas stay on screen as pinned ones,
     * and the frame is free to pick more by hand.
     */
    private fun continueByHand() {
        if (!autoMode) return
        val kept = ArrayList(picked)
        autoMode = false
        hideSuggestions()
        kept.forEach { addPinWindows(it) }
        setFrameWindowsVisible(true)
        if (shown) layoutWindows(update = true)
        listener.onOverlayMoved()
    }

    private fun setFrameWindowsVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.GONE
        frameView.visibility = visibility
        toolbar.visibility = visibility
        handleView.visibility = visibility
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
    }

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
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(hint)
        }

        fun button(text: Int, filled: Boolean, onClick: () -> Unit) = TextView(context).apply {
            this.text = context.getString(text)
            setTextColor(if (filled) toolbarColor else Color.WHITE)
            textSize = 15f
            typeface = bold
            gravity = Gravity.CENTER
            minHeight = buttonSize
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                if (filled) setColor(Color.WHITE) else setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener { onClick() }
        }
        val manual = button(R.string.overlay_areas_manual, filled = false) {
            if (picked.isEmpty()) exitAutoMode() else continueByHand()
        }
        val photo = button(R.string.overlay_areas_photo, filled = false) {
            val areas = ArrayList(picked)
            if (areas.isNotEmpty()) {
                // Out of the way, so that the photo shows only what is underneath.
                hideSuggestions()
                listener.onPhotoClicked(areas)
            }
        }
        val record = button(R.string.overlay_record, filled = true) {
            val areas = ArrayList(picked)
            if (areas.isNotEmpty()) listener.onRecordClicked(areas)
        }
        barTitle = title
        barHint = hint
        barManual = manual
        barPhoto = photo
        barRecord = record

        fun wrap() = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(8) }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(toolbarColor)
            }
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(manual, wrap())
            addView(photo, wrap())
            addView(record, wrap())
        }
    }

    /**
     * Recording of fixed areas (several, or one taken in auto mode): each gets a red outline, and
     * the frame gives way to a small bar with the stop button and the seconds, kept off the areas
     * when there is room, because whatever is on screen ends up in the recording.
     */
    fun showRecordingAreas(areas: List<Rect>) {
        if (!shown) return
        autoMode = false
        hideSuggestions()
        removePins()
        picked.clear()
        recording = true
        fixedRecording = true
        frameView.visibility = View.GONE
        handleView.visibility = View.GONE
        toolbar.visibility = View.VISIBLE
        listOf(moveButton, autoButton, pinButton, photoButton, closeButton).forEach { it.visibility = View.GONE }
        recButton.setImageDrawable(stopDrawable())
        recButton.contentDescription = context.getString(R.string.overlay_stop)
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
        picked.clear()
        recordingViews.forEach { view ->
            try {
                wm.removeView(view)
            } catch (_: Exception) {}
        }
        recordingViews.clear()
        autoMode = false
        if (!shown) return
        listOf(frameView, toolbar, handleView).forEach { v ->
            try {
                wm.removeView(v)
            } catch (_: Exception) {}
        }
        shown = false
    }

    /** Aligns the frame to the encoder size (multiples of 16) before recording. */
    fun lockSize(width: Int, height: Int) {
        val r = Rect(rect.left, rect.top, rect.left + width, rect.top + height)
        setRect(clampMove(r))
    }

    fun setRecording(value: Boolean) {
        recording = value
        if (value) exitAutoMode()
        autoButton.visibility = if (value) View.GONE else View.VISIBLE
        pinButton.visibility = if (value) View.GONE else View.VISIBLE
        photoButton.visibility = if (value) View.GONE else View.VISIBLE
        recButton.setImageDrawable(if (value) stopDrawable() else recordDrawable())
        recButton.contentDescription = context.getString(if (value) R.string.overlay_stop else R.string.overlay_record)
        closeButton.visibility = if (value) View.GONE else View.VISIBLE
        handleView.visibility = if (value) View.GONE else View.VISIBLE
        frameView.color = if (value) recordingColor else selectingColor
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

        // While fixed areas are being recorded the bar stays where it was put, off the areas.
        if (fixedRecording) return
        toolbar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val tw = toolbar.measuredWidth
        val th = toolbar.measuredHeight
        val gap = dp(4)
        toolbarParams.x = (r.left - border).coerceIn(0, max(0, screenW - tw))
        toolbarParams.y = when {
            r.top - border - gap - th >= 0 -> r.top - border - gap - th
            r.bottom + border + gap + th <= screenH -> r.bottom + border + gap
            else -> r.top + border + gap // no room: it ends up inside the recorded area
        }

        handleParams.x = (r.right - handleSize / 2).coerceIn(0, screenW - handleSize)
        handleParams.y = (r.bottom - handleSize / 2).coerceIn(0, screenH - handleSize)

        if (update) {
            try {
                wm.updateViewLayout(frameView, frameParams)
                wm.updateViewLayout(toolbar, toolbarParams)
                wm.updateViewLayout(handleView, handleParams)
            } catch (_: Exception) {}
        }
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

    /** The tick of an area: an empty circle, or a blue one with a check when the area is taken. */
    private inner class CheckMark(context: Context) : View(context) {
        var checked = false
            set(value) {
                field = value
                invalidate()
            }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            val radius = dp(14).toFloat()
            paint.style = Paint.Style.FILL
            paint.color = if (checked) selectingColor else Color.WHITE
            canvas.drawCircle(centerX, centerY, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2).toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            if (checked) {
                paint.color = Color.WHITE
                paint.strokeWidth = dp(3).toFloat()
                val unit = radius / 14f
                path.reset()
                path.moveTo(centerX - 6 * unit, centerY)
                path.lineTo(centerX - 2 * unit, centerY + 4 * unit)
                path.lineTo(centerX + 6 * unit, centerY - 5 * unit)
                canvas.drawPath(path, paint)
            } else {
                paint.color = 0xFF5C5C57.toInt()
                canvas.drawCircle(centerX, centerY, radius - dp(1), paint)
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
