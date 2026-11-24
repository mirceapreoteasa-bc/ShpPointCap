package org.shppointcap.app.map.raster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MercatorTest {

    @Test
    fun tileBoundsZ0EqualsFullExtent() {
        val b = Mercator.tileBoundsMetres(0, 0, 0)
        val half = Math.PI * Mercator.R
        assertEquals(-half, b[0], 1.0)
        assertEquals(-half, b[1], 1.0)
        assertEquals(half, b[2], 1.0)
        assertEquals(half, b[3], 1.0)
    }

    @Test
    fun roundTripTileMetresTile() {
        val z = 3
        for (x in 0 until (1 shl z)) {
            for (y in 0 until (1 shl z)) {
                val (mx, my) = Mercator.tileToMercatorMetres(z, x, y)
                val (tx, ty) = Mercator.mercatorMetresToTile(mx, my, z)
                assertEquals(x, tx)
                assertEquals(y, ty)
            }
        }
    }

    @Test
    fun mercatorMetresToLatLonRoundTrip() {
        val (mx, my) = Mercator.latLonToMercatorMetres(45.0, -120.0)
        val (lat, lon) = Mercator.mercatorMetresToLatLon(mx, my)
        assertEquals(45.0, lat, 1e-6)
        assertEquals(-120.0, lon, 1e-6)
    }
}
