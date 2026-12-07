package org.gcap.core.raster

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** quad_ovr_le.tif: 512 px at 5 m (2560 m across), overviews at 10, 20 and 40 m; red (220, 10, 10) NW, green NE, blue SW, white SE. */
class BasemapWindowTest {

    private val pyramid = GeoTiffPyramid.open(ArrayByteSource(
        BasemapWindowTest::class.java.getResourceAsStream("/raster/quad_ovr_le.tif")!!.readBytes()))!!
    private val b = pyramid.levels[0].worldBounds()!!

    @Test
    fun zoomedOutReadsTheCoarsestLevelStillAsSharpAsTheScreen() {
        // 2560 m on 100 px = 25.6 m a pixel: the 20 m overview, decoded at screen size
        val plan = BasemapWindow.plan(pyramid, b, 100, 100)!!
        assertEquals(128, plan.level.width)
        assertEquals(100, plan.width)
        assertEquals(100, plan.height)
    }

    @Test
    fun zoomedInPastTheRasterDecodesAtItsOwnSize() {
        // 100 m on 400 px = 0.25 m a pixel: full resolution, 22 raster pixels across, stretched by the canvas
        val world = doubleArrayOf(b[0] + 500, b[1] + 500, b[0] + 600, b[1] + 575)
        val plan = BasemapWindow.plan(pyramid, world, 400, 300)!!
        assertEquals(512, plan.level.width)
        assertEquals(22, plan.width)
        assertEquals(16, plan.height)
    }

    @Test
    fun theDecodedWindowHasTheRightColours() {
        val midE = (b[0] + b[2]) / 2
        val midN = (b[1] + b[3]) / 2
        for ((world, rgb) in listOf(
            doubleArrayOf(b[0], midN, midE, b[3]) to 0xDC0A0A,   // NW: 220, 10, 10
            doubleArrayOf(midE, b[1], b[2], midN) to 0xFFFFFF,   // SE
        )) {
            val plan = BasemapWindow.plan(pyramid, world, 64, 64)!!
            val px = IntArray(plan.width * plan.height)
            assertTrue(plan.level.decodeWindow(world, plan.width, plan.height, px))
            assertEquals(rgb, px[px.size / 2 + plan.width / 2] and 0xFFFFFF)
        }
    }

    @Test
    fun noWindowForAnEmptyScreen() {
        assertNull(BasemapWindow.plan(pyramid, b, 0, 100))
        assertNull(BasemapWindow.plan(pyramid, doubleArrayOf(10.0, 10.0, 10.0, 20.0), 100, 100))
        assertNotNull(BasemapWindow.plan(pyramid, b, 1, 1))
    }
}
