package com.faisal.notifix

internal object IconGeometry {
    data class Layout(val height: Int, val gap: Int, val bottom: Int)

    // Use the same units for every input. The top boundary already clears the
    // first row and camera. Only the space after that boundary can be reused.
    fun layout(base: Int, gap: Int, bottom: Int, icon: Int): Layout {
        val extra = (icon - base).coerceAtLeast(0)
        val fromBottom = minOf(extra, bottom)
        val fromGap = minOf(extra - fromBottom, gap)
        return Layout(base + extra, gap - fromGap, bottom - fromBottom)
    }

    fun iconPixels(density: Float, percent: Int): Int =
        kotlin.math.ceil(15.0 * density * percent / 100.0).toInt()

    fun size(rowHeight: Float, density: Float, scale: Float): Float =
        minOf(rowHeight, 15f * density * scale)

    // cursor measures the visible edge from the start, not the view's slot.
    fun translation(cursor: Float, size: Float, slot: Float, width: Int, rtl: Boolean): Float {
        val center = cursor + size / 2f
        return (if (rtl) width - center else center) - slot / 2f
    }
}
