package org.shppointcap.app.map

import android.location.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GpsQualityTest {

    @Test
    fun accuracyOkTrueAtThreshold() {
        assertTrue(GpsQuality.accuracyOk(10.0f, 10.0))
    }

    @Test
    fun accuracyOkFalseAbove() {
        assertFalse(GpsQuality.accuracyOk(10.1f, 10.0))
    }

    @Test
    fun accuracyOkTrueBelow() {
        assertTrue(GpsQuality.accuracyOk(5.0f, 10.0))
    }

    @Test
    fun captureReadsHdopFromExtras() {
        val loc = Location("gps")
        val b = android.os.Bundle()
        b.putFloat("hdop", 1.5f)
        loc.extras = b
        val meta = GpsQuality.capture(loc, 8)
        assertEquals(1.5, meta.hdop, 0.001)
        assertEquals("GPS", meta.fixType)
        assertEquals(8, meta.sats)
        assertEquals(listOf(meta.hdop.toString(), "GPS", "8"), GpsQuality.rowValues(meta))
    }

    @Test
    fun captureDefaultsHdopZeroWhenAbsent() {
        val loc = Location("network")
        val meta = GpsQuality.capture(loc, 3)
        assertEquals(0.0, meta.hdop, 0.001)
        assertEquals("NETWORK", meta.fixType)
        assertEquals(3, meta.sats)
    }

    @Test
    fun captureUnknownProviderUsesProviderName() {
        val loc = Location("fused")
        val meta = GpsQuality.capture(loc, 0)
        assertEquals("fused", meta.fixType)
    }

    @Test
    fun captureUnknownWhenBlankProvider() {
        val loc = Location("")
        val meta = GpsQuality.capture(loc, 0)
        assertEquals("UNKNOWN", meta.fixType)
    }
}
