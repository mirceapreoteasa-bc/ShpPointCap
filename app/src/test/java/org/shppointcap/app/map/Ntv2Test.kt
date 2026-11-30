package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class Ntv2Test {

    /**
     * Build a minimal synthetic NTv2 .gsb file in little-endian format.
     * Grid: 3x3 points, lon from -125 to -123, lat from 49 to 51, 1-degree increments.
     * Shifts: lon_shift = 10 arc-seconds, lat_shift = 5 arc-seconds at all nodes.
     */
    private fun buildSyntheticGsb(littleEndian: Boolean = true): ByteArray {
        val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val buf = ByteBuffer.allocate(10000).order(order)

        // Header: 11 records × 16 bytes = 176 bytes
        buf.putInt(1) // NUM_OGR = 1
        buf.putInt(0) // NUM (unused)
        buf.position(16)
        // GS_TYPE
        val gsType = "SECONDS ".toByteArray(Charsets.US_ASCII)
        buf.put(gsType)
        buf.position(176) // End of header

        // Sub-grid header: 11 records × 16 bytes = 176 bytes
        // Record 0: SUB_NAME (8) + PARENT (8)
        val subName = "TESTGRID".toByteArray(Charsets.US_ASCII)
        val parent = "NONE    ".toByteArray(Charsets.US_ASCII)
        buf.put(subName)
        buf.put(parent)
        // Record 1: CREATED (8) + UPDATED (8)
        val created = "20240101".toByteArray(Charsets.US_ASCII)
        val updated = "20240101".toByteArray(Charsets.US_ASCII)
        buf.put(created)
        buf.put(updated)
        // Record 2: S_LAT (double) + N_LAT (double)
        buf.putDouble(49.0)
        buf.putDouble(51.0)
        // Record 3: E_LONG (double) + W_LONG (double)
        // NTv2 uses positive east longitudes (west is negative in some conventions,
        // but the spec uses positive for west). We'll use negative (standard lon).
        buf.putDouble(-123.0)
        buf.putDouble(-125.0)
        // Record 4: LAT_INC (double) + LONG_INC (double)
        buf.putDouble(1.0)
        buf.putDouble(1.0)
        // Record 5: GS_COUNT (double)
        buf.putDouble(9.0) // 3x3 = 9 points

        // Pad to 176 bytes for sub-grid header
        val subHeaderEnd = 176 + 176
        while (buf.position() < subHeaderEnd) buf.put(0)

        // Grid data: 9 points × 16 bytes (4 floats each)
        // lon_shift=10 arc-sec, lat_shift=5 arc-sec, lon_acc=0.1, lat_acc=0.1
        for (i in 0 until 9) {
            buf.putFloat(10.0f) // lon_shift (arc-seconds)
            buf.putFloat(5.0f)  // lat_shift (arc-seconds)
            buf.putFloat(0.1f)  // lon_accuracy
            buf.putFloat(0.1f)  // lat_accuracy
        }

        val totalSize = buf.position()
        val result = ByteArray(totalSize)
        buf.flip()
        buf.get(result)
        return result
    }

    @Test
    fun loadLittleEndian() {
        val bytes = buildSyntheticGsb(true)
        val grid = Ntv2.load(bytes)
        assertNotNull(grid)
        grid!!
        assertEquals(1, grid.numOgr)
        assertEquals("SECONDS", grid.gsType)
        assertEquals(1, grid.subGrids.size)
        val sub = grid.subGrids[0]
        assertEquals("TESTGRID", sub.name)
        assertEquals("NONE", sub.parent)
        assertEquals(49.0, sub.southLat, 1e-9)
        assertEquals(51.0, sub.northLat, 1e-9)
        assertEquals(9, sub.gsCount)
    }

    @Test
    fun loadBigEndian() {
        val bytes = buildSyntheticGsb(false)
        val grid = Ntv2.load(bytes)
        assertNotNull(grid)
        grid!!
        assertEquals(1, grid.numOgr)
        assertEquals(9, grid.subGrids[0].gsCount)
    }

    @Test
    fun shiftAtGridNodes() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        // At a grid node (integer lon/lat), shift should be exactly 10/5 arc-sec
        val (dLon, dLat) = Ntv2.shift(grid, -124.0, 50.0)!!
        // 10 arc-sec = 10/3600 degrees
        assertEquals(10.0 / 3600.0, dLon, 1e-9)
        assertEquals(5.0 / 3600.0, dLat, 1e-9)
    }

    @Test
    fun shiftAtMidpoint() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        // At midpoint between nodes, bilinear interpolation should give same value
        // (since all nodes have same shift)
        val (dLon, dLat) = Ntv2.shift(grid, -124.5, 50.5)!!
        assertEquals(10.0 / 3600.0, dLon, 1e-9)
        assertEquals(5.0 / 3600.0, dLat, 1e-9)
    }

    @Test
    fun shiftOutOfBounds() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        // Point outside grid
        val result = Ntv2.shift(grid, -130.0, 60.0)
        assertNull(result)
    }

    @Test
    fun shiftAtEdge() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        // Point at the edge of the grid (last valid cell)
        val result = Ntv2.shift(grid, -123.5, 50.5)
        // Should be valid (within grid)
        assertNotNull(result)
    }

    @Test
    fun loadNullOnCorrupt() {
        val corrupt = ByteArray(100) { 0 }
        assertNull(Ntv2.load(corrupt))
    }

    @Test
    fun loadNullOnEmpty() {
        assertNull(Ntv2.load(ByteArray(0)))
    }

    @Test
    fun transformWithGrid() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        val (lon, lat) = Ntv2.transform(-124.0, 50.0, Ntv2.Datum.NAD27, Ntv2.Datum.NAD83, grid)
        // Should shift by +10/3600 lon, +5/3600 lat
        assertTrue("lon shifted", abs(lon - (-124.0 + 10.0/3600.0)) < 1e-9)
        assertTrue("lat shifted", abs(lat - (50.0 + 5.0/3600.0)) < 1e-9)
    }

    @Test
    fun transformWithoutGrid() {
        val (lon, lat) = Ntv2.transform(-124.0, 50.0, Ntv2.Datum.NAD27, Ntv2.Datum.NAD83, null)
        // No grid → no shift
        assertEquals(-124.0, lon, 1e-9)
        assertEquals(50.0, lat, 1e-9)
    }

    @Test
    fun transformSameDatum() {
        val grid = Ntv2.load(buildSyntheticGsb(true))!!
        val (lon, lat) = Ntv2.transform(-124.0, 50.0, Ntv2.Datum.NAD83, Ntv2.Datum.NAD83, grid)
        assertEquals(-124.0, lon, 1e-9)
        assertEquals(50.0, lat, 1e-9)
    }

    @Test
    fun detectDatumNad27() {
        val prj = "PROJCS[\"NAD_1927_UTM_Zone_10N\",DATUM[\"D_North_American_1927\"]]"
        assertEquals(Ntv2.Datum.NAD27, Ntv2.detectDatum(prj))
    }

    @Test
    fun detectDatumNad83() {
        val prj = "PROJCS[\"NAD_1983_UTM_Zone_10N\",DATUM[\"D_North_American_1983\"]]"
        assertEquals(Ntv2.Datum.NAD83, Ntv2.detectDatum(prj))
    }

    @Test
    fun detectDatumWgs84() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_10N\",DATUM[\"D_WGS_1984\"]]"
        assertEquals(Ntv2.Datum.WGS84, Ntv2.detectDatum(prj))
    }

    @Test
    fun detectDatumNull() {
        assertEquals(Ntv2.Datum.UNKNOWN, Ntv2.detectDatum(null))
    }
}