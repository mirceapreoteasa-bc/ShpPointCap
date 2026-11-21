package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShpPointRoundTripTest {

    private val coords = listOf(
        doubleArrayOf(100.0, 200.0),
        doubleArrayOf(110.0, 210.0),
        doubleArrayOf(120.0, 220.0),
    )

    private fun be(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    @Test
    fun pointShpRoundTripsRecordCountGeometryAndAttributes() {
        val shp = ShpFormat.buildPointShp(coords)
        val shx = ShpFormat.buildPointShx(coords)

        val info = ShpFormat.shpHeader(shp)
        assertNotNull(info)
        assertEquals(ShpFormat.TYPE_POINT, info!!.shapeType)
        assertEquals(coords.size, info.recordCount)

        val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
        assertEquals(coords.size, shapes.size)
        for (i in coords.indices) {
            assertEquals(coords[i][0], shapes[i].parts[0][0][0], 1e-9)
            assertEquals(coords[i][1], shapes[i].parts[0][0][1], 1e-9)
        }

        // SHX offsets
        assertEquals(50, be(shx, 100))
        var expectedOffset = 50
        for (i in coords.indices) {
            val o = 100 + i * 8
            val offset = be(shx, o)
            assertEquals(expectedOffset, offset, "record $i offset")
            expectedOffset += 14
        }
        assertEquals(be(shp, 24), expectedOffset)
    }

    @Test
    fun emptyPointShpIsValid() {
        val shp = ShpFormat.buildPointShp(emptyList())
        assertEquals(100, shp.size)
        assertTrue(ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18).isEmpty())
    }
}
