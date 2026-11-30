package org.shppointcap.app.map.raster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RasterCrsTest {

    @Test
    fun webMercatorForSphericalMercatorMetadata() {
        val md = mapOf("format" to "png", "srs" to "EPSG:3857")
        val crs = RasterCrs.classify("png", md, null, 10)
        assertEquals(RasterCrs.WEB_MERCATOR, crs)
        assertTrue(RasterCrs.isSupported(crs))
    }

    @Test
    fun unknownWhenMissingCrs() {
        val crs = RasterCrs.classify("png", emptyMap(), null, 10)
        assertEquals(RasterCrs.UNKNOWN, crs)
    }

    @Test
    fun utmMismatchWhenSidecarDeclaresDifferentZone() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_10N\", ...]"
        val crs = RasterCrs.classify("png", emptyMap(), prj, 11)
        assertEquals(RasterCrs.UTM_MISMATCH, crs)
    }

    @Test
    fun utmMismatchFromEpsgCode() {
        val md = mapOf("srs" to "EPSG:32610")
        val crs = RasterCrs.classify("png", md, null, 11)
        assertEquals(RasterCrs.UTM_MISMATCH, crs)
    }

    @Test
    fun utmMismatchFromNad83EpsgCode() {
        val md = mapOf("srs" to "EPSG:26910")
        val crs = RasterCrs.classify("png", md, null, 11)
        assertEquals(RasterCrs.UTM_MISMATCH, crs)
    }

    @Test
    fun webMercatorFor3857InPrjText() {
        val prj = "PROJCS[\"WGS_1984_Web_Mercator_Auxiliary_Sphere\",AUTHORITY[\"EPSG\",\"3857\"]]"
        val crs = RasterCrs.classify("png", emptyMap(), prj, 10)
        assertEquals(RasterCrs.WEB_MERCATOR, crs)
    }
}
