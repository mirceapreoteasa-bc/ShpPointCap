package org.shppointcap.app.map

import org.gcap.core.ShpFormat

/**
 * Select by rectangle, as ArcMap's and QGIS's Select Features tool does it: a feature is selected when
 * any part of it lies inside the rectangle or touches it. That is a point inside it, a line crossing or
 * entering it, a polygon overlapping it, or a polygon that wholly contains it.
 */
object RectSelect {

    /** Whether [s] meets the rectangle (any two opposite corners, in the layer's map units). */
    fun hits(s: ShpFormat.Shape, polygon: Boolean, ax: Double, ay: Double, bx: Double, by: Double): Boolean {
        val x0 = minOf(ax, bx); val x1 = maxOf(ax, bx)
        val y0 = minOf(ay, by); val y1 = maxOf(ay, by)
        if (s.xmax < x0 || s.xmin > x1 || s.ymax < y0 || s.ymin > y1) return false
        // the rectangle covers the whole bounding box, or a vertex lies inside it
        if (s.xmin >= x0 && s.xmax <= x1 && s.ymin >= y0 && s.ymax <= y1) return true
        for (part in s.parts) for (p in part) if (p[0] in x0..x1 && p[1] in y0..y1) return true
        // a point feature has nothing more to meet
        if (s.parts.all { it.size < 2 }) return false
        // an edge crossing the rectangle (closing edge included for polygons)
        for (part in s.parts) {
            val n = part.size
            val last = if (polygon) n else n - 1
            for (i in 0 until last) {
                val a = part[i]; val b = part[(i + 1) % n]
                if (segmentMeetsRect(a[0], a[1], b[0], b[1], x0, y0, x1, y1)) return true
            }
        }
        // a polygon that contains the whole rectangle
        return polygon && insidePolygon(s, (x0 + x1) / 2, (y0 + y1) / 2)
    }

    /** Even-odd rule over every ring, so holes count as outside. */
    fun insidePolygon(s: ShpFormat.Shape, x: Double, y: Double): Boolean {
        var inside = false
        for (ring in s.parts) {
            val n = ring.size
            var j = n - 1
            for (i in 0 until n) {
                val xi = ring[i][0]; val yi = ring[i][1]
                val xj = ring[j][0]; val yj = ring[j][1]
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
        }
        return inside
    }

    /** Liang-Barsky clip: does segment a-b touch the rectangle? */
    fun segmentMeetsRect(
        ax: Double, ay: Double, bx: Double, by: Double,
        x0: Double, y0: Double, x1: Double, y1: Double,
    ): Boolean {
        val dx = bx - ax; val dy = by - ay
        var t0 = 0.0; var t1 = 1.0
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(ax - x0, x1 - ax, ay - y0, y1 - ay)
        for (k in 0 until 4) {
            if (p[k] == 0.0) {
                if (q[k] < 0) return false
            } else {
                val r = q[k] / p[k]
                if (p[k] < 0) { if (r > t1) return false; if (r > t0) t0 = r }
                else { if (r < t0) return false; if (r < t1) t1 = r }
            }
        }
        return true
    }
}
