package org.shppointcap.app.map

import kotlin.math.roundToInt

/**
 * Two-finger zoom and pan, as plain maths (JVM-testable). The map is north-up with square pixels:
 * at scale 1:s the screen is 500 m * s / 10000 wide, so metres per pixel = 500 * s / 10000 / width.
 *
 * A gesture keeps its starting state (centre, scale, finger midpoint, finger spread) and every move is
 * worked out from that start, so rounding never builds up while the fingers move.
 */
object PinchZoom {

    /** Metres per screen pixel at scale 1:[scale] on a view [width] pixels wide. */
    fun metresPerPx(scale: Double, width: Int): Double = 500.0 * scale / 10000.0 / width.coerceAtLeast(1)

    /**
     * New scale denominator after the fingers moved from [startSpan] to [span] pixels apart: spreading
     * the fingers zooms in (smaller denominator). Kept within [minScale]..[maxScale].
     */
    fun scaleFor(startScale: Int, startSpan: Float, span: Float, minScale: Int, maxScale: Int): Int {
        val lo = minOf(minScale, maxScale); val hi = maxOf(minScale, maxScale)
        if (startSpan <= 0f || span <= 0f) return startScale.coerceIn(lo, hi)
        val s = (startScale * (startSpan.toDouble() / span)).roundToInt()
        return s.coerceIn(lo, hi)
    }

    /**
     * New map centre (E, N) so that the ground point that was under the starting finger midpoint
     * ([startFx], [startFy]) is now under the current midpoint ([fx], [fy]): the map follows the fingers
     * and zooms about them. Screen y grows downwards, northing upwards.
     */
    fun centreFor(
        startE: Double, startN: Double, startScale: Int,
        startFx: Float, startFy: Float,
        scale: Int, fx: Float, fy: Float,
        width: Int, height: Int,
    ): DoubleArray {
        val m0 = metresPerPx(startScale.toDouble(), width)
        val m1 = metresPerPx(scale.toDouble(), width)
        val midX = width / 2.0; val midY = height / 2.0
        // ground point under the starting midpoint
        val pe = startE + (startFx - midX) * m0
        val pn = startN - (startFy - midY) * m0
        return doubleArrayOf(pe - (fx - midX) * m1, pn + (fy - midY) * m1)
    }
}
