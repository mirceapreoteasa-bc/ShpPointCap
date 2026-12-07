package org.shppointcap.app.map

import kotlin.math.hypot

/**
 * Moving the map without re-rendering it. A layer cached for one centre is drawn for a nearby centre at
 * the same scale by shifting its bitmap; it is rendered again only once the view has settled. Following
 * the GPS re-centres only when the fix has moved a visible distance, so GPS wobble while standing still
 * does not count as a move at all.
 */
object ViewShift {
    /** How long the view must stay still before shifted layers are rendered again. */
    const val SETTLE_MS = 250L

    /** Share of the shorter screen side the fix may drift from the centre before the map follows it. */
    const val FOLLOW_SLACK = 0.04

    /** Screen offset, in pixels, at which a bitmap rendered for (cacheE, cacheN) is drawn for (e, n). */
    fun offset(cacheE: Double, cacheN: Double, e: Double, n: Double, metresPerPxE: Double, metresPerPxN: Double,
               out: FloatArray = FloatArray(2)): FloatArray {
        out[0] = ((cacheE - e) / metresPerPxE).toFloat()
        out[1] = ((n - cacheN) / metresPerPxN).toFloat()
        return out
    }

    /**
     * Screen rectangle (left, top, right, bottom) at which a bitmap rendered for the view centred on
     * (cacheE, cacheN) at [cacheMpp] metres per pixel is drawn for the view centred on (e, n) at [mpp];
     * both views are [w] x [h] pixels. After a zoom step the old bitmap is drawn enlarged or shrunk
     * here until the layer has been rendered again.
     */
    fun placement(cacheE: Double, cacheN: Double, cacheMpp: Double, e: Double, n: Double, mpp: Double,
                  w: Int, h: Int, out: FloatArray = FloatArray(4)): FloatArray {
        val left = w / 2.0 + (cacheE - w / 2.0 * cacheMpp - e) / mpp
        val top = h / 2.0 - (cacheN + h / 2.0 * cacheMpp - n) / mpp
        out[0] = left.toFloat()
        out[1] = top.toFloat()
        out[2] = (left + w * cacheMpp / mpp).toFloat()
        out[3] = (top + h * cacheMpp / mpp).toFloat()
        return out
    }

    /** True when the fix at (fixE, fixN) is far enough from the centre (e, n) for the map to follow it. */
    fun shouldFollow(e: Double, n: Double, fixE: Double, fixN: Double, metresPerPx: Double, screenW: Int, screenH: Int): Boolean {
        if (e.isNaN() || n.isNaN() || metresPerPx <= 0 || screenW <= 0 || screenH <= 0) return true
        val px = hypot(fixE - e, fixN - n) / metresPerPx
        return px > FOLLOW_SLACK * minOf(screenW, screenH)
    }
}
