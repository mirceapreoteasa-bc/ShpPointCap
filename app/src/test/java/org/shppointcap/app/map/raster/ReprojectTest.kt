package org.shppointcap.app.map.raster

import org.junit.Assert.*
import org.junit.Test
import org.shppointcap.app.map.Utm
import org.shppointcap.app.map.Albers
import org.shppointcap.app.map.Mercator
import kotlin.math.abs

class ReprojectTest {

    private fun buildSimpleTiff(width: Int = 4, height: Int = 4, epsg: Int = 32610): ByteArray {
        // Reuse GeoTiffReaderTest's builder pattern — simplified here
        val buf = java.nio.ByteBuffer.allocate(4096).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.put(0x49.toByte()); buf.put(0x49.toByte()); buf.putShort(42); buf.putInt(8)
        val tags = listOf(256, 257, 258, 259, 262, 273, 277, 278, 279, 33550, 33922, 34735)
        val ifdStart = 8
        val ifdSize = 2 + tags.size * 12 + 4
        val dataStart = ifdStart + ifdSize
        var off = dataStart
        val pixelOff = off; off += width * height
        val scaleOff = off; off += 3 * 8
        val tieOff = off; off += 6 * 8
        val geoOff = off; off += 16
        buf.position(ifdStart)
        buf.putShort(tags.size.toShort())
        for (tag in tags) {
            buf.putShort(tag.toShort())
            when (tag) {
                256, 257, 258, 259, 262, 277, 278 -> { buf.putShort(3); buf.putInt(1)
                    when (tag) { 256 -> buf.putInt(width); 257 -> buf.putInt(height); 258 -> buf.putInt(8); 259 -> buf.putInt(1); 262 -> buf.putInt(1); 277 -> buf.putInt(1); 278 -> buf.putInt(height) } }
                273 -> { buf.putShort(4); buf.putInt(1); buf.putInt(pixelOff) }
                279 -> { buf.putShort(4); buf.putInt(1); buf.putInt(width * height) }
                33550 -> { buf.putShort(12); buf.putInt(3); buf.putInt(scaleOff) }
                33922 -> { buf.putShort(12); buf.putInt(6); buf.putInt(tieOff) }
                34735 -> { buf.putShort(3); buf.putInt(8); buf.putInt(geoOff) }
            }
        }
        buf.putInt(0)
        buf.position(pixelOff)
        for (i in 0 until width * height) buf.put((i % 256).toByte())
        buf.position(scaleOff)
        buf.putDouble(1.0); buf.putDouble(-1.0); buf.putDouble(0.0)
        buf.position(tieOff)
        buf.putDouble(0.0); buf.putDouble(0.0); buf.putDouble(0.0)
        buf.putDouble(500000.0); buf.putDouble(5600000.0); buf.putDouble(0.0)
        buf.position(geoOff)
        buf.putShort(1); buf.putShort(1); buf.putShort(0); buf.putShort(1)
        buf.putShort(GeoTiffReader.GEO_KEY_PROJECTED_CS_TYPE.toShort()); buf.putShort(0); buf.putShort(1); buf.putShort(epsg.toShort())
        val result = ByteArray(buf.position())
        buf.flip(); buf.get(result)
        return result
    }

    @Test
    fun utmToSourceCrsIdentity() {
        // UTM source in same zone → identity transform
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.UTM_METERS,
        )
        val (x, y) = Reproject.utmToSourceCrs(500000.0, 5600000.0, 10, src)!!
        assertEquals(500000.0, x, 1e-3)
        assertEquals(5600000.0, y, 1e-3)
    }

    @Test
    fun utmToSourceCrsWgs84() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.WGS84_DEGREES,
        )
        val (x, y) = Reproject.utmToSourceCrs(500000.0, 5600000.0, 10, src)!!
        // Should be lon/lat
        assertTrue("x (lon) should be ~-123", abs(x - (-123.0)) < 1.0)
        assertTrue("y (lat) should be ~50.5", abs(y - 50.5) < 1.0)
    }

    @Test
    fun utmToSourceCrsMercator() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.MERCATOR,
        )
        val (x, y) = Reproject.utmToSourceCrs(500000.0, 5600000.0, 10, src)!!
        // Web Mercator coords should be large (millions)
        assertTrue("x should be millions", abs(x) > 1e6)
    }

    @Test
    fun reprojectBasic() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.UTM_METERS,
        )
        val result = Reproject.reproject(src, 10,
            500000.0, 5599996.0, 500004.0, 5600000.0,
            4, 4)
        assertNotNull(result)
        assertEquals(16, result!!.size)
    }

    @Test
    fun reprojectOutOfBounds() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.UTM_METERS,
        )
        // Viewport far from source data
        val result = Reproject.reproject(src, 10,
            100000.0, 100000.0, 100004.0, 100004.0,
            4, 4)
        assertNotNull(result)
        // All pixels should be 0 (out of bounds)
        assertTrue(result!!.all { it == 0.toByte() })
    }

    @Test
    fun sourceWindow() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.UTM_METERS,
        )
        val window = Reproject.sourceWindow(src, 10,
            500000.0, 5599996.0, 500004.0, 5600000.0)
        assertNotNull(window)
        window!!
        assertTrue("minCol >= 0", window[0] >= 0)
        assertTrue("maxCol < width", window[2] < 4)
    }

    @Test
    fun reprojectReturnsNullForInvalidDims() {
        val src = Reproject.Source(
            reader = GeoTiffReader(buildSimpleTiff()),
            crs = Utm.Crs.UTM_METERS,
        )
        assertNull(Reproject.reproject(src, 10, 0.0, 0.0, 1.0, 1.0, 0, 0))
        assertNull(Reproject.reproject(src, 10, 0.0, 0.0, 1.0, 1.0, -1, 4))
    }
}