package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Test

class PinchZoomTest {

    private val w = 1000
    private val h = 800

    @Test fun spreadingFingersZoomsIn() {
        assertEquals(5000, PinchZoom.scaleFor(10000, 200f, 400f, 500, 400000))
        assertEquals(20000, PinchZoom.scaleFor(10000, 400f, 200f, 500, 400000))
    }

    @Test fun scaleStaysWithinZoomLimits() {
        assertEquals(500, PinchZoom.scaleFor(1000, 100f, 1000f, 500, 400000))
        assertEquals(400000, PinchZoom.scaleFor(200000, 1000f, 100f, 500, 400000))
        // limits given the wrong way round still clamp
        assertEquals(500, PinchZoom.scaleFor(1000, 100f, 1000f, 400000, 500))
    }

    @Test fun zeroSpreadKeepsTheScale() {
        assertEquals(10000, PinchZoom.scaleFor(10000, 0f, 300f, 500, 400000))
        assertEquals(10000, PinchZoom.scaleFor(10000, 300f, 0f, 500, 400000))
    }

    @Test fun pureDragMovesTheMapWithTheFingers() {
        // 1:10000 on 1000 px = 0.5 m/px; fingers move 100 px right and 40 px down
        val c = PinchZoom.centreFor(500000.0, 5500000.0, 10000, 300f, 300f, 10000, 400f, 340f, w, h)
        assertEquals(500000.0 - 50.0, c[0], 1e-9) // map moves right -> centre moves west
        assertEquals(5500000.0 + 20.0, c[1], 1e-9) // map moves down -> centre moves north
    }

    @Test fun zoomKeepsTheGroundPointUnderTheFingers() {
        val e0 = 500000.0; val n0 = 5500000.0
        val fx = 800f; val fy = 150f
        val m0 = PinchZoom.metresPerPx(10000.0, w)
        val groundE = e0 + (fx - w / 2.0) * m0
        val groundN = n0 - (fy - h / 2.0) * m0
        val scale = PinchZoom.scaleFor(10000, 200f, 500f, 500, 400000)
        val c = PinchZoom.centreFor(e0, n0, 10000, fx, fy, scale, fx, fy, w, h)
        val m1 = PinchZoom.metresPerPx(scale.toDouble(), w)
        assertEquals(groundE, c[0] + (fx - w / 2.0) * m1, 1e-6)
        assertEquals(groundN, c[1] - (fy - h / 2.0) * m1, 1e-6)
    }

    @Test fun pinchAtTheCentreKeepsTheCentre() {
        val c = PinchZoom.centreFor(500000.0, 5500000.0, 10000, w / 2f, h / 2f, 2500, w / 2f, h / 2f, w, h)
        assertEquals(500000.0, c[0], 1e-9)
        assertEquals(5500000.0, c[1], 1e-9)
    }

    @Test fun metresPerPxMatchesTheMapWindow() {
        // windowMeters: 500 m wide at 1:10000
        assertEquals(0.5, PinchZoom.metresPerPx(10000.0, 1000), 1e-12)
        assertEquals(2.0, PinchZoom.metresPerPx(40000.0, 1000), 1e-12)
    }
}
