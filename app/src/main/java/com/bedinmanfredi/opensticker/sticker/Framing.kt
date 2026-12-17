package com.bedinmanfredi.opensticker.sticker

import android.graphics.RectF
import kotlin.math.max

/**
 * How the video or picture sits in the square of the sticker: enlarged by [zoom] and moved by
 * [dx] and [dy], given as shares of the side of the square. The default shows it whole.
 */
data class Framing(val zoom: Float = 1f, val dx: Float = 0f, val dy: Float = 0f) {

    companion object {
        const val MAX_ZOOM = 5f
    }

    val isDefault: Boolean get() = zoom == 1f && dx == 0f && dy == 0f

    /**
     * The same framing kept within reason for a video or picture of that [aspect] (width over
     * height): never smaller than whole, and never moved further than its own edge, so no empty
     * band opens on a side that it could fill.
     */
    fun clamped(aspect: Float): Framing {
        val scale = zoom.coerceIn(1f, MAX_ZOOM)
        val maxDx = max(0f, (fittedWidth(aspect) * scale - 1f) / 2f)
        val maxDy = max(0f, (fittedHeight(aspect) * scale - 1f) / 2f)
        return Framing(scale, dx.coerceIn(-maxDx, maxDx), dy.coerceIn(-maxDy, maxDy))
    }

    /** Where the whole video or picture falls in a square of [side] pixels; parts outside it are cut. */
    fun mediaRect(aspect: Float, side: Int): RectF {
        val width = fittedWidth(aspect) * zoom * side
        val height = fittedHeight(aspect) * zoom * side
        val centerX = side / 2f + dx * side
        val centerY = side / 2f + dy * side
        return RectF(centerX - width / 2, centerY - height / 2, centerX + width / 2, centerY + height / 2)
    }

    /** Share of the side taken by the width of something of that [aspect] fitted whole in the square. */
    fun fittedWidth(aspect: Float): Float = if (aspect >= 1f) 1f else aspect

    fun fittedHeight(aspect: Float): Float = if (aspect >= 1f) 1f / aspect else 1f
}
