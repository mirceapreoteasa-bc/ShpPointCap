package org.shppointcap.app.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GnssReportTest {

    private fun sat(c: Int, id: Int, cn0: Float, el: Float, used: Boolean, hz: Double = 1_575_420_000.0) =
        GnssReport.Sat(c, id, cn0, el, 0f, used, hz)

    @Test fun countsBySystemAndUse() {
        val sats = listOf(
            sat(1, 1, 40f, 70f, true), sat(1, 2, 35f, 45f, true), sat(1, 3, 15f, 5f, false),
            sat(6, 11, 30f, 20f, true), sat(3, 7, 20f, 10f, false),
        )
        val s = GnssReport.summarize(sats, 3.0)
        assertEquals(5, s.inView)
        assertEquals(3, s.used)
        val gps = s.systems.first { it.name.startsWith("GPS") }
        assertEquals(3, gps.inView); assertEquals(2, gps.used)
        assertEquals(37.5, gps.meanCn0Used, 1e-9)
        assertEquals(listOf("GPS (USA)", "GLONASS (Russia)", "Galileo (EU)"), s.systems.map { it.name })
        assertArrayEquals(intArrayOf(1, 1, 1, 0), s.usedByElevation)
    }

    @Test fun dualFrequencySatelliteCountsOnce() {
        val sats = listOf(
            sat(1, 5, 38f, 50f, true, 1_575_420_000.0),
            sat(1, 5, 33f, 50f, true, 1_176_450_000.0),
        )
        val s = GnssReport.summarize(sats, null)
        assertEquals(1, s.inView)
        assertEquals(1, s.used)
        assertEquals(1, s.systems[0].l5)
    }

    @Test fun underFourSatellitesIsNoFix() {
        val s = GnssReport.summarize(listOf(sat(1, 1, 40f, 70f, true), sat(1, 2, 40f, 70f, true)), null)
        assertTrue(s.expected, s.expected.startsWith("No position fix: 2 satellites used"))
    }

    @Test fun manyStrongSatellitesIsGood() {
        val sats = (1..14).map { sat(if (it % 2 == 0) 1 else 6, it, 38f, 40f + it, true) }
        val s = GnssReport.summarize(sats, 2.5)
        assertTrue(s.expected, s.expected.contains("Good signal: expect about 2–4 m from 14 satellites"))
        assertTrue(s.expected, s.expected.contains("Phone reports ±2.5 m"))
        assertTrue(s.expected, s.expected.contains("within ±5 m"))
    }

    @Test fun faintLowSatellitesAreExplained() {
        val sats = (1..6).map { sat(1, it, 20f, 8f, true) }
        val e = GnssReport.summarize(sats, 12.0).expected
        assertTrue(e, e.contains("Weak signal"))
        assertTrue(e, e.contains("Few satellites high"))
        assertTrue(e, e.contains("Many low satellites"))
        assertTrue(e, e.contains("faint"))
    }

    @Test fun l5Detection() {
        assertTrue(GnssReport.isL5(1_176_450_000.0))
        assertTrue(!GnssReport.isL5(1_575_420_000.0))
        assertTrue(!GnssReport.isL5(0.0))
    }
}
