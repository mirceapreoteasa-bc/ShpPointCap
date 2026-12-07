package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewShiftTest {

    @Test
    fun aBitmapRenderedForAnotherCentreIsShiftedBySoManyPixels() {
        // 1 m a pixel: the view moved 30 m east and 20 m north, so the old picture slides 30 px left, 20 px down
        val o = ViewShift.offset(500_000.0, 5_450_000.0, 500_030.0, 5_450_020.0, 1.0, 1.0)
        assertEquals(-30f, o[0], 1e-4f)
        assertEquals(20f, o[1], 1e-4f)
        val same = ViewShift.offset(500_000.0, 5_450_000.0, 500_000.0, 5_450_000.0, 0.7, 0.7)
        assertEquals(0f, same[0], 0f)
        assertEquals(0f, same[1], 0f)
    }

    @Test
    fun theShiftedPointLandsWhereADirectRenderPutsIt() {
        // a point drawn at x = w/2 + (e - cacheE)/mpp in the cache must end up at w/2 + (e - centreE)/mpp
        val mpp = 0.69
        val w = 720f
        val cacheE = 503_500.0; val centreE = 503_517.3; val e = 503_610.0
        val inCache = w / 2 + ((e - cacheE) / mpp).toFloat()
        val o = ViewShift.offset(cacheE, 0.0, centreE, 0.0, mpp, mpp)
        assertEquals(w / 2 + ((e - centreE) / mpp).toFloat(), inCache + o[0], 1e-2f)
    }

    @Test
    fun gpsWobbleDoesNotMoveTheMapButWalkingDoes() {
        // 1:10 000 on a 720 x 790 pane: 500 m across, 0.69 m a pixel; 4 % of 720 px is about 20 m
        val mpp = 500.0 / 720
        assertFalse(ViewShift.shouldFollow(0.0, 0.0, 3.0, -2.0, mpp, 720, 790))
        assertFalse(ViewShift.shouldFollow(0.0, 0.0, 15.0, 0.0, mpp, 720, 790))
        assertTrue(ViewShift.shouldFollow(0.0, 0.0, 25.0, 0.0, mpp, 720, 790))
        // the first fix after Start_MAP is always followed
        assertTrue(ViewShift.shouldFollow(Double.NaN, 0.0, 1.0, 1.0, mpp, 720, 790))
        assertTrue(ViewShift.shouldFollow(0.0, 0.0, 0.0, 0.0, mpp, 0, 0))
    }

    @Test
    fun afterAZoomInTheOldBitmapIsDrawnTwiceAsBigAroundTheSameCentre() {
        // 1:10 000 -> 1:5 000 on a 720 x 900 view: 0.694 -> 0.347 m a pixel
        val w = 720; val h = 900
        val r = ViewShift.placement(503_500.0, 5_451_900.0, 500.0 / 720, 503_500.0, 5_451_900.0, 250.0 / 720, w, h)
        assertEquals(-360f, r[0], 1e-2f)
        assertEquals(-450f, r[1], 1e-2f)
        assertEquals(1080f, r[2], 1e-2f)
        assertEquals(1350f, r[3], 1e-2f)
    }

    @Test
    fun aPlacedPointLandsWhereADirectRenderPutsIt() {
        // a point in the old bitmap, mapped through the placement, must land where a new render draws it
        val w = 1080; val h = 1700
        val cE = 503_500.0; val cN = 5_451_900.0; val cMpp = 1000.0 / w
        val e = 503_620.0; val n = 5_451_830.0; val mpp = 500.0 / w
        val pe = 503_700.0; val pn = 5_451_750.0
        val inCacheX = w / 2.0 + (pe - cE) / cMpp; val inCacheY = h / 2.0 - (pn - cN) / cMpp
        val r = ViewShift.placement(cE, cN, cMpp, e, n, mpp, w, h)
        val x = r[0] + inCacheX * (r[2] - r[0]) / w
        val y = r[1] + inCacheY * (r[3] - r[1]) / h
        assertEquals(w / 2.0 + (pe - e) / mpp, x, 0.05)
        assertEquals(h / 2.0 - (pn - n) / mpp, y, 0.05)
        // at the same scale the placement is the plain shift
        val same = ViewShift.placement(cE, cN, mpp, e, n, mpp, w, h)
        val o = ViewShift.offset(cE, cN, e, n, mpp, mpp)
        assertEquals(o[0], same[0], 1e-2f)
        assertEquals(o[1], same[1], 1e-2f)
    }
}
