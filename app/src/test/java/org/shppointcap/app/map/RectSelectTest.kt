package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RectSelectTest {

    private fun shape(vararg parts: List<Pair<Double, Double>>): ShpFormat.Shape {
        val ps = parts.map { part -> part.map { doubleArrayOf(it.first, it.second) } }
        val xs = ps.flatten().map { it[0] }; val ys = ps.flatten().map { it[1] }
        return ShpFormat.Shape(0, 0, ps, xs.min(), ys.min(), xs.max(), ys.max())
    }

    private val square = shape(listOf(0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0, 0.0 to 10.0, 0.0 to 0.0))

    @Test
    fun pointInsideOrOnTheEdgeIsSelectedOutsideIsNot() {
        val p = shape(listOf(5.0 to 5.0))
        assertTrue(RectSelect.hits(p, false, 0.0, 0.0, 10.0, 10.0))
        assertTrue(RectSelect.hits(p, false, 5.0, 5.0, 8.0, 8.0))
        assertFalse(RectSelect.hits(p, false, 6.0, 6.0, 8.0, 8.0))
    }

    @Test
    fun cornersMayBeGivenInAnyOrder() {
        val p = shape(listOf(5.0 to 5.0))
        assertTrue(RectSelect.hits(p, false, 10.0, 10.0, 0.0, 0.0))
        assertTrue(RectSelect.hits(p, false, 10.0, 0.0, 0.0, 10.0))
    }

    @Test
    fun lineCrossingTheRectangleWithNoVertexInsideIsSelected() {
        val line = shape(listOf(-10.0 to 5.0, 20.0 to 5.0))
        assertTrue(RectSelect.hits(line, false, 0.0, 0.0, 10.0, 10.0))
        val diagonalMiss = shape(listOf(-10.0 to 30.0, 30.0 to -10.0)) // passes the corner region outside
        assertFalse(RectSelect.hits(diagonalMiss, false, 0.0, 0.0, 5.0, 5.0))
    }

    @Test
    fun polygonContainingTheWholeRectangleIsSelectedAsPolygonNotAsLine() {
        assertTrue(RectSelect.hits(square, true, 4.0, 4.0, 6.0, 6.0))
        assertFalse(RectSelect.hits(square, false, 4.0, 4.0, 6.0, 6.0))
    }

    @Test
    fun rectangleInsideAHoleDoesNotSelectThePolygon() {
        val withHole = shape(
            listOf(0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0, 0.0 to 10.0, 0.0 to 0.0),
            listOf(3.0 to 3.0, 7.0 to 3.0, 7.0 to 7.0, 3.0 to 7.0, 3.0 to 3.0),
        )
        assertFalse(RectSelect.hits(withHole, true, 4.0, 4.0, 6.0, 6.0))
        assertTrue(RectSelect.hits(withHole, true, 1.0, 1.0, 2.0, 2.0))
    }

    @Test
    fun featureFarAwayIsNotSelected() {
        assertFalse(RectSelect.hits(square, true, 20.0, 20.0, 30.0, 30.0))
    }
}
