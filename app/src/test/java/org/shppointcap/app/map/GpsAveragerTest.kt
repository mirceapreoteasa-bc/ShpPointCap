package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsAveragerTest {

    @Test fun averagesTheReadings() {
        val a = GpsAverager(4, 10.0)
        a.add(500000.0, 5500000.0, 3.0, 1, true)
        a.add(500002.0, 5500000.0, 3.0, 2, true)
        a.add(500002.0, 5500002.0, 3.0, 3, true)
        assertFalse(a.done)
        a.add(500000.0, 5500002.0, 3.0, 4, true)
        assertTrue(a.done)
        val m = a.mean()!!
        assertEquals(500001.0, m[0], 1e-9)
        assertEquals(5500001.0, m[1], 1e-9)
        // every reading is sqrt(2) m from the average
        assertEquals(Math.sqrt(2.0), a.spreadM(), 1e-9)
    }

    @Test fun readingsOverTheAccuracyLimitDoNotCount() {
        val a = GpsAverager(2, 5.0)
        assertFalse(a.add(500100.0, 5500100.0, 12.0, 1, true))
        assertTrue(a.add(500000.0, 5500000.0, 4.0, 2, true))
        assertEquals(1, a.count)
        assertEquals(1, a.rejected)
        assertEquals(500000.0, a.mean()!![0], 1e-9)
        assertEquals(4.0, a.lastAccuracyM, 0.0)
    }

    @Test fun networkFixesDoNotCount() {
        val a = GpsAverager(2, 50.0)
        assertFalse(a.add(500000.0, 5500000.0, 20.0, 1, fromGps = false))
        assertEquals(0, a.count)
        // a 100 m network fix must not show as the GPS accuracy
        assertTrue(a.lastAccuracyM.isNaN())
        assertNull(a.mean())
    }

    @Test fun theSameFixTwiceCountsOnce() {
        val a = GpsAverager(3, 10.0)
        a.add(500000.0, 5500000.0, 3.0, 1000, true)
        a.add(500000.0, 5500000.0, 3.0, 1000, true)
        assertEquals(1, a.count)
    }

    @Test fun stopsAtTheTarget() {
        val a = GpsAverager(1, 10.0)
        assertTrue(a.add(500000.0, 5500000.0, 3.0, 1, true))
        assertFalse(a.add(600000.0, 5600000.0, 3.0, 2, true))
        assertEquals(500000.0, a.mean()!![0], 1e-9)
        assertEquals(0.0, a.spreadM(), 0.0)
    }

    @Test fun targetBelowOneMeansOne() {
        assertEquals(1, GpsAverager(0, 10.0).target)
    }

    @Test fun keepsMillimetresAtRealNorthings() {
        val a = GpsAverager(1000, 10.0)
        for (i in 0 until 1000) a.add(512345.678 + (i % 2) * 0.002, 5612345.678, 3.0, i.toLong(), true)
        assertEquals(512345.679, a.mean()!![0], 1e-6)
        assertEquals(0.001, a.spreadM(), 1e-6)
    }
}
