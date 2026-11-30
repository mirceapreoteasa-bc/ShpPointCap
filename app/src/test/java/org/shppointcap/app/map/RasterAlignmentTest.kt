package org.shppointcap.app.map

import org.junit.Assert.*
import org.junit.Test

class RasterAlignmentTest {

    private fun bounds(minX: Double, minY: Double, maxX: Double, maxY: Double) =
        LayerVerification.Bounds(minX, minY, maxX, maxY)

    @Test
    fun fullOverlap() {
        val raster = bounds(0.0, 0.0, 100.0, 100.0)
        val vectors = bounds(10.0, 10.0, 90.0, 90.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.FULL_OVERLAP, result.status)
        assertTrue(result.message.contains("fully covers"))
        assertTrue(result.overlapFraction > 0.99)
    }

    @Test
    fun partialOverlap() {
        val raster = bounds(0.0, 0.0, 50.0, 100.0)
        val vectors = bounds(0.0, 0.0, 100.0, 100.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.PARTIAL_OVERLAP, result.status)
        assertTrue(result.message.contains("partially covers"))
        assertTrue(result.overlapFraction > 0.4 && result.overlapFraction < 0.6)
    }

    @Test
    fun noOverlap() {
        val raster = bounds(0.0, 0.0, 50.0, 50.0)
        val vectors = bounds(100.0, 100.0, 200.0, 200.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.NO_OVERLAP, result.status)
        assertTrue(result.message.contains("NO spatial overlap"))
        assertEquals(0.0, result.overlapFraction, 1e-9)
    }

    @Test
    fun noRaster() {
        val vectors = bounds(0.0, 0.0, 100.0, 100.0)
        val result = LayerVerification.checkRasterVectorAlignment(null, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.NO_RASTER, result.status)
    }

    @Test
    fun noVectors() {
        val raster = bounds(0.0, 0.0, 100.0, 100.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, null)
        assertEquals(LayerVerification.AlignmentResult.Status.NO_VECTORS, result.status)
    }

    @Test
    fun emptyVectors() {
        val raster = bounds(0.0, 0.0, 100.0, 100.0)
        val vectors = bounds(0.0, 0.0, 0.0, 0.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.NO_VECTORS, result.status)
    }

    @Test
    fun rasterContainsVectorsExactly() {
        val raster = bounds(0.0, 0.0, 100.0, 100.0)
        val vectors = bounds(0.0, 0.0, 100.0, 100.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.FULL_OVERLAP, result.status)
    }

    @Test
    fun rasterLargerThanVectors() {
        val raster = bounds(-10.0, -10.0, 110.0, 110.0)
        val vectors = bounds(0.0, 0.0, 100.0, 100.0)
        val result = LayerVerification.checkRasterVectorAlignment(raster, vectors)
        assertEquals(LayerVerification.AlignmentResult.Status.FULL_OVERLAP, result.status)
    }

    @Test
    fun boundsIntersects() {
        val a = bounds(0.0, 0.0, 10.0, 10.0)
        val b = bounds(5.0, 5.0, 15.0, 15.0)
        assertTrue(a.intersects(b))
    }

    @Test
    fun boundsNoIntersect() {
        val a = bounds(0.0, 0.0, 10.0, 10.0)
        val b = bounds(20.0, 20.0, 30.0, 30.0)
        assertTrue(!a.intersects(b))
    }

    @Test
    fun boundsContains() {
        val a = bounds(0.0, 0.0, 100.0, 100.0)
        val b = bounds(10.0, 10.0, 90.0, 90.0)
        assertTrue(a.contains(b))
        assertTrue(!b.contains(a))
    }
}