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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.bedinmanfredi.clipsticker.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Selection frame shown over other apps, made of three overlay windows:
 * - the frame (not touchable, touches go through to the app below), drawn OUTSIDE the recorded area;
 * - the toolbar (move / record-stop / close), above or below the frame;
 * - the resize handle on the bottom-right corner (hidden while recording).
 */
class OverlayController(
    private val context: Context,
    private val screenW: Int,
    private val screenH: Int,
    private val listener: Listener,
) {
    interface Listener {
        fun onRecordClicked()
        fun onStopClicked()
        fun onCloseClicked()
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private val border = dp(3)
    private val minSize = dp(48)
    private val handleSize = dp(36)

    /** Recorded area in screen coordinates. Replaced (never mutated) on change: the recorder thread reads it. */
    @Volatile
    var rect: Rect = Rect(
        (screenW * 0.15).toInt(), (screenH * 0.3).toInt(),
        (screenW * 0.85).toInt(), (screenH * 0.6).toInt(),
    )
        private set

    private var recording = false
    private var shown = false

    private val frameView = FrameView(context)
    private val frameParams = params(touchable = false).apply { alpha = 0.8f }

    private val moveButton = circleButton("✥", 0xCC222222.toInt())
    private val recButton = circleButton("●", 0xFFE53935.toInt())
    private val closeButton = circleButton("✕", 0xCC222222.toInt())
    private val toolbar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        val pad = dp(4)
        setPadding(pad, pad, pad, pad)
        listOf(moveButton, recButton, closeButton).forEach { b ->
            addView(b, LinearLayout.LayoutParams(dp(44), dp(44)).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }
    private val toolbarParams = params(touchable = true).apply {
        width = WindowManager.LayoutParams.WRAP_CONTENT
        height = WindowManager.LayoutParams.WRAP_CONTENT
    }

    private val handleView = circleButton("⤡", 0xEEFFFFFF.toInt(), Color.BLACK)
    private val handleParams = params(touchable = true).apply {
        width = handleSize
        height = handleSize
    }

    init {
        moveButton.contentDescription = context.getString(R.string.overlay_move)
        recButton.contentDescription = context.getString(R.string.overlay_record)
        closeButton.contentDescription = context.getString(R.string.overlay_close)
        handleView.contentDescription = context.getString(R.string.overlay_resize)
        recButton.setOnClickListener { if (recording) listener.onStopClicked() else listener.onRecordClicked() }
        closeButton.setOnClickListener { listener.onCloseClicked() }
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

    fun dismiss() {
        if (!shown) return
        listOf(frameView, toolbar, handleView).forEach { v ->
            try { wm.removeView(v) } catch (_: Exception) {}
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
        recButton.text = if (value) "■" else "●"
        recButton.contentDescription = context.getString(if (value) R.string.overlay_stop else R.string.overlay_record)
        closeButton.visibility = if (value) View.GONE else View.VISIBLE
        handleView.visibility = if (value) View.GONE else View.VISIBLE
        frameView.color = if (value) 0xFFE53935.toInt() else Color.WHITE
        frameView.invalidate()
        if (shown) layoutWindows(update = true)
    }

    fun setBusy() {
        recButton.isEnabled = false
        moveButton.isEnabled = false
        recButton.text = "…"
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
                    startX = e.rawX; startY = e.rawY; startRect = Rect(rect)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - startX).roundToInt()
                    val dy = (e.rawY - startY).roundToInt()
                    val next = transform(Rect(startRect), dx, dy)
                    setRect(if (view === handleView) clampResize(next) else clampMove(next))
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
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun circleButton(label: String, bg: Int, fg: Int = Color.WHITE) = TextView(context).apply {
        text = label
        textSize = 18f
        setTextColor(fg)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(bg)
        }
    }

    private inner class FrameView(context: Context) : View(context) {
        var color: Int = Color.WHITE
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            paint.color = color
            paint.strokeWidth = border.toFloat()
            val half = border / 2f
            canvas.drawRect(half, half, width - half, height - half, paint)
        }
    }
}
