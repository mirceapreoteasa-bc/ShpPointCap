package org.shppointcap.app.map.raster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UtmRasterTest {

    @Test
    fun utmMatchWhenZoneMatches() {
        val md = mapOf("srs" to "EPSG:32610")
        val crs = RasterCrs.classify("tiff", md, null, 10)
        assertEquals(RasterCrs.UTM_MATCH, crs)
        assertTrue(RasterCrs.isSupported(crs))
    }

    @Test
    fun utmMatchFromPrjSidecar() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_10N\",AUTHORITY[\"EPSG\",\"32610\"]]"
        val crs = RasterCrs.classify("tiff", emptyMap(), prj, 10)
        assertEquals(RasterCrs.UTM_MATCH, crs)
    }

    @Test
    fun utmMatchFromNad83Epsg() {
        val md = mapOf("srs" to "EPSG:26910")
        val crs = RasterCrs.classify("tiff", md, null, 10)
        assertEquals(RasterCrs.UTM_MATCH, crs)
    }

    @Test
    fun utmMismatchWhenZoneDiffers() {
        val md = mapOf("srs" to "EPSG:32609")
        val crs = RasterCrs.classify("tiff", md, null, 10)
        assertEquals(RasterCrs.UTM_MISMATCH, crs)
        assertTrue(!RasterCrs.isSupported(crs))
    }

    @Test
    fun utmMismatchFromPrjSidecar() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_9N\",AUTHORITY[\"EPSG\",\"32609\"]]"
        val crs = RasterCrs.classify("tiff", emptyMap(), prj, 10)
        assertEquals(RasterCrs.UTM_MISMATCH, crs)
    }

    @Test
    fun webMercatorStillWorks() {
        val md = mapOf("srs" to "EPSG:3857")
        val crs = RasterCrs.classify("tiff", md, null, 10)
        assertEquals(RasterCrs.WEB_MERCATOR, crs)
    }

    @Test
    fun unknownWhenNoCrs() {
        val crs = RasterCrs.classify("tiff", emptyMap(), null, 10)
        assertEquals(RasterCrs.UNKNOWN, crs)
    }

    @Test
    fun geoTiffFormatAccepted() {
        val md = mapOf("srs" to "EPSG:32610")
        val crs = RasterCrs.classify("geotiff", md, null, 10)
        assertEquals(RasterCrs.UTM_MATCH, crs)
    }

    @Test
    fun tifExtensionAccepted() {
        val md = mapOf("srs" to "EPSG:32610")
        val crs = RasterCrs.classify("tif", md, null, 10)
        assertEquals(RasterCrs.UTM_MATCH, crs)
    }
}