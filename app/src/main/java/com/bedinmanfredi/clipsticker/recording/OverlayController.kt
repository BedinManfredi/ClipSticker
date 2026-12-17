package com.bedinmanfredi.clipsticker.recording

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.ui.theme.LightClipColors
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Selection frame shown over other apps. Two modes, never on screen together.
 *
 * By hand (default), three overlay windows:
 * - the frame (not touchable, touches go through to the app below), drawn OUTSIDE the recorded area;
 * - the toolbar (move / auto / record-stop with a seconds counter / close), above or below the frame;
 * - the resize handle on the bottom-right corner (hidden while recording).
 *
 * Auto (the "auto" button, enabled when playing videos were found): the frame goes away and only
 * the found areas are shown, filled; a tap on one puts the frame on it and goes back to "by hand".
 */
class OverlayController(
    private val context: Context,
    private val screenW: Int,
    private val screenH: Int,
    private val listener: Listener
) {
    interface Listener {
        fun onRecordClicked()
        fun onStopClicked()
        fun onCloseClicked()

        /** The overlay's own windows moved or changed: what the area detector saw is no longer reliable. */
        fun onOverlayMoved()
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private val border = dp(3)
    private val minSize = dp(48)
    private val handleSize = dp(36)

    /** Smallest side of an area worth suggesting, in pixels. */
    val minAreaSide: Int get() = minSize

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
    private val selectingColor = LightClipColors.primary.toArgb()
    private val recordingColor = LightClipColors.recording.toArgb()
    private val toolbarColor = 0xFF111111.toInt()

    private val frameView = FrameView(context)
    private val frameParams = params(touchable = false).apply { alpha = 0.8f }

    private val buttonSize = dp(48)

    private val moveButton = iconButton(R.drawable.ic_move, Color.WHITE)

    /** Opens the areas found on screen; dimmed until there are some. */
    private val autoIcon = iconButton(R.drawable.ic_auto, Color.WHITE)

    /** Number of areas found, on the corner of the auto button. */
    private val autoBadge = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 11f
        typeface = ResourcesCompat.getFont(context, R.font.manrope_extrabold)
        gravity = Gravity.CENTER
        includeFontPadding = false
        minWidth = dp(16)
        minHeight = dp(16)
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(selectingColor)
        }
        visibility = View.GONE
    }
    private val autoButton = FrameLayout(context).apply {
        addView(autoIcon, FrameLayout.LayoutParams(buttonSize, buttonSize))
        addView(
            autoBadge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(16),
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(5)
                marginEnd = dp(4)
            }
        )
    }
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
        addView(recButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
        addView(counterView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, buttonSize))
        addView(closeButton, LinearLayout.LayoutParams(buttonSize, buttonSize))
    }

    /** Playing videos found on screen, most recent result. */
    private var foundAreas: List<Rect> = emptyList()

    /** True while the found areas are shown in place of the frame. */
    private var autoMode = false

    /** Windows of the found areas and of their bar, while auto mode is on. */
    private val suggestionViews = ArrayList<View>()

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
        recButton.setOnClickListener { if (recording) listener.onStopClicked() else listener.onRecordClicked() }
        closeButton.setOnClickListener { listener.onCloseClicked() }
        autoButton.setOnClickListener { if (foundAreas.isNotEmpty()) enterAutoMode() }
        refreshAutoButton()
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

    /** True where the overlay's own windows (frame border, toolbar, handle) cover the screen. */
    fun covers(x: Int, y: Int): Boolean {
        if (autoMode) return false
        val r = rect
        val onBorder = x >= r.left - border &&
            x < r.right + border &&
            y >= r.top - border &&
            y < r.bottom + border &&
            !r.contains(x, y)
        if (onBorder) return true
        val onToolbar = x >= toolbarParams.x &&
            x < toolbarParams.x + toolbar.width &&
            y >= toolbarParams.y &&
            y < toolbarParams.y + toolbar.height
        if (onToolbar) return true
        return x >= handleParams.x &&
            x < handleParams.x + handleSize &&
            y >= handleParams.y &&
            y < handleParams.y + handleSize
    }

    /** Latest areas found on screen: they update the auto button, and are shown only on request. */
    fun setFoundAreas(areas: List<Rect>) {
        // What is on screen in auto mode stays put until the user chooses.
        if (autoMode || recording) return
        foundAreas = areas
        refreshAutoButton()
    }

    private fun refreshAutoButton() {
        val count = foundAreas.size
        autoIcon.alpha = if (count > 0) 1f else 0.4f
        autoBadge.text = count.toString()
        autoBadge.visibility = if (count > 0) View.VISIBLE else View.GONE
        autoButton.contentDescription = if (count > 0) {
            context.resources.getQuantityString(R.plurals.overlay_areas_found, count, count)
        } else {
            context.getString(R.string.overlay_auto_none)
        }
    }

    /** Hides the frame and shows the found areas, filled and numbered: a tap puts the frame on one. */
    private fun enterAutoMode() {
        if (!shown || recording || autoMode) return
        val areas = foundAreas
        autoMode = true
        setFrameWindowsVisible(false)
        areas.forEachIndexed { index, area ->
            val view = AreaView(context, index + 1)
            view.contentDescription = context.getString(R.string.overlay_area_use, index + 1)
            view.setOnClickListener {
                rect = clampMove(Rect(area))
                exitAutoMode()
            }
            val areaParams = params(touchable = true).apply {
                x = area.left
                y = area.top
                width = area.width()
                height = area.height()
            }
            addSuggestionWindow(view, areaParams)
        }

        val bar = suggestionBar(areas.size)
        val margin = dp(16)
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(screenW - margin * 2, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.UNSPECIFIED
        )
        val barParams = params(touchable = true).apply {
            width = bar.measuredWidth
            height = WindowManager.LayoutParams.WRAP_CONTENT
            x = (screenW - bar.measuredWidth) / 2
            y = screenH - bar.measuredHeight - dp(96)
        }
        addSuggestionWindow(bar, barParams)
        listener.onOverlayMoved()
    }

    /** Back to the frame, wherever [rect] is now. */
    private fun exitAutoMode() {
        if (!autoMode) return
        autoMode = false
        hideSuggestions()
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

    private fun suggestionBar(count: Int): View {
        val bold = ResourcesCompat.getFont(context, R.font.manrope_bold)
        val title = TextView(context).apply {
            text = context.resources.getQuantityString(R.plurals.overlay_areas_found, count, count)
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = bold
        }
        val hint = TextView(context).apply {
            text = context.getString(R.string.overlay_areas_hint)
            setTextColor(0xFFC8C8C0.toInt())
            textSize = 13f
            typeface = ResourcesCompat.getFont(context, R.font.manrope_medium)
        }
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
            setPadding(dp(16), 0, dp(16), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener { exitAutoMode() }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(toolbarColor)
            }
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                manual,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(12) }
            )
        }
    }

    fun dismiss() {
        handler.removeCallbacks(counterTick)
        hideSuggestions()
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

    /** A found area in auto mode: filled, with a label inviting to tap it. Clearly not the frame. */
    private inner class AreaView(context: Context, private val number: Int) : View(context) {
        private val fill = Paint().apply {
            color = selectingColor
            alpha = 97
        }
        private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = toolbarColor
            textAlign = Paint.Align.CENTER
            textSize = dp(14).toFloat()
            typeface = ResourcesCompat.getFont(context, R.font.manrope_bold)
        }
        private val fullText = context.getString(R.string.overlay_area_use, number)

        override fun onDraw(canvas: Canvas) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            // Narrow areas get the number alone.
            val padding = dp(12).toFloat()
            val text = if (label.measureText(fullText) + padding * 4 <= width) fullText else number.toString()
            val halfWidth = label.measureText(text) / 2 + padding
            val halfHeight = dp(18).toFloat()
            val centerX = width / 2f
            val centerY = height / 2f
            val radius = dp(8).toFloat()
            canvas.drawRoundRect(
                centerX - halfWidth,
                centerY - halfHeight,
                centerX + halfWidth,
                centerY + halfHeight,
                radius,
                radius,
                pill
            )
            canvas.drawText(text, centerX, centerY - (label.ascent() + label.descent()) / 2, label)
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
