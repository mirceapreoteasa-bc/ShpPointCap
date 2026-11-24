package org.shppointcap.app.map.raster

import org.junit.Assert.assertEquals
import org.junit.Test

class RasterFormatTest {

    @Test
    fun mbtiles() {
        assertEquals(RasterFormat.MBTILES, RasterFormat.classify("basemap.mbtiles"))
    }

    @Test
    fun tif() {
        assertEquals(RasterFormat.GEOTIFF, RasterFormat.classify("photo.tif"))
    }

    @Test
    fun tiff() {
        assertEquals(RasterFormat.GEOTIFF, RasterFormat.classify("photo.tiff"))
    }

    @Test
    fun caseInsensitiveMbtiles() {
        assertEquals(RasterFormat.MBTILES, RasterFormat.classify("BASE.MBTILES"))
    }

    @Test
    fun unknown() {
        assertEquals(RasterFormat.UNKNOWN, RasterFormat.classify("image.png"))
    }

    @Test
    fun extensionOnly() {
        assertEquals(RasterFormat.GEOTIFF, RasterFormat.classify(".tif"))
        assertEquals(RasterFormat.MBTILES, RasterFormat.classify(".MBTILES"))
    }
}
