package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LambertTest {

    // Standard Lambert Conformal Conic for Canada (approximate parameters).
    // Using GRS80 ellipsoid, standard parallels 49 and 77, central meridian -95.
    private val lccPrj = "PROJCS[\"NAD_1983_Lambert_Conformal_Conic\"," +
        "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
        "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
        "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Lambert_Conformal_Conic\"]," +
        "PARAMETER[\"False_Easting\",0.0],PARAMETER[\"False_Northing\",0.0]," +
        "PARAMETER[\"Central_Meridian\",-95.0],PARAMETER[\"Standard_Parallel_1\",49.0]," +
        "PARAMETER[\"Standard_Parallel_2\",77.0],PARAMETER[\"Latitude_Of_Origin\",49.0]," +
        "UNIT[\"Meter\",1.0]]"

    // BC-style Lambert with two standard parallels.
    private val bcLambertPrj = "PROJCS[\"BC_Lambert\"," +
        "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
        "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
        "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Lambert_Conformal_Conic\"]," +
        "PARAMETER[\"False_Easting\",0.0],PARAMETER[\"False_Northing\",0.0]," +
        "PARAMETER[\"Central_Meridian\",-123.0],PARAMETER[\"Standard_Parallel_1\",49.0]," +
        "PARAMETER[\"Standard_Parallel_2\",54.0],PARAMETER[\"Latitude_Of_Origin\",51.0]," +
        "UNIT[\"Meter\",1.0]]"

    @Test
    fun paramsParseLambert() {
        val p = Lambert.params(lccPrj)
        assertNotNull(p)
        p!!
        assertEquals(49.0, p.lat0Deg, 1e-9)
        assertEquals(-95.0, p.lon0Deg, 1e-9)
        assertEquals(49.0, p.lat1Deg, 1e-9)
        assertEquals(77.0, p.lat2Deg, 1e-9)
        assertEquals(0.0, p.fe, 1e-9)
        assertEquals(0.0, p.fn, 1e-9)
    }

    @Test
    fun paramsParseBcLambert() {
        val p = Lambert.params(bcLambertPrj)
        assertNotNull(p)
        p!!
        assertEquals(51.0, p.lat0Deg, 1e-9)
        assertEquals(-123.0, p.lon0Deg, 1e-9)
        assertEquals(49.0, p.lat1Deg, 1e-9)
        assertEquals(54.0, p.lat2Deg, 1e-9)
    }

    @Test
    fun paramsRejectIncomplete() {
        assertNull(Lambert.params("PROJCS[\"X\",PROJECTION[\"Lambert_Conformal_Conic\"]]"))
        assertNull(Lambert.params(""))
    }

    @Test
    fun roundTripSubMillimeter() {
        // Test round-trip: lat/lon -> LCC -> lat/lon with sub-millimeter accuracy
        val p = Lambert.params(lccPrj)!!
        val testPoints = listOf(
            Pair(50.0, -100.0),
            Pair(60.0, -95.0),
            Pair(45.0, -90.0),
            Pair(70.0, -110.0),
            Pair(55.0, -105.0),
        )
        for ((lat, lon) in testPoints) {
            val (e, n) = Lambert.fromWgs84(lat, lon, p)
            val (rlat, rlon) = Lambert.toWgs84(e, n, p)
            assertTrue("lat round-trip $lat -> $rlat", abs(rlat - lat) < 1e-9)
            assertTrue("lon round-trip $lon -> $rlon", abs(rlon - lon) < 1e-9)
        }
    }

    @Test
    fun roundTripBcSubMillimeter() {
        val p = Lambert.params(bcLambertPrj)!!
        val testPoints = listOf(
            Pair(51.0, -123.0),
            Pair(49.0, -120.0),
            Pair(53.0, -126.0),
            Pair(48.0, -122.0),
            Pair(55.0, -124.0),
        )
        for ((lat, lon) in testPoints) {
            val (e, n) = Lambert.fromWgs84(lat, lon, p)
            val (rlat, rlon) = Lambert.toWgs84(e, n, p)
            assertTrue("lat round-trip $lat -> $rlat", abs(rlat - lat) < 1e-9)
            assertTrue("lon round-trip $lon -> $rlon", abs(rlon - lon) < 1e-9)
        }
    }

    @Test
    fun singleStandardParallel() {
        // When standard parallels are equal, use single-parallel formula
        val singlePrj = "PROJCS[\"LCC_SINGLE\"," +
            "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
            "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
            "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Lambert_Conformal_Conic\"]," +
            "PARAMETER[\"False_Easting\",500000.0],PARAMETER[\"False_Northing\",0.0]," +
            "PARAMETER[\"Central_Meridian\",-120.0],PARAMETER[\"Standard_Parallel_1\",45.0]," +
            "PARAMETER[\"Standard_Parallel_2\",45.0],PARAMETER[\"Latitude_Of_Origin\",45.0]," +
            "UNIT[\"Meter\",1.0]]"
        val p = Lambert.params(singlePrj)
        assertNotNull(p)
        val (e, n) = Lambert.fromWgs84(45.0, -120.0, p!!)
        val (rlat, rlon) = Lambert.toWgs84(e, n, p)
        assertTrue("lat round-trip", abs(rlat - 45.0) < 1e-9)
        assertTrue("lon round-trip", abs(rlon - (-120.0)) < 1e-9)
    }

    @Test
    fun classifyCrsSeesLambert() {
        assertEquals(Utm.Crs.LAMBERT, Utm.classifyCrs(lccPrj))
    }
}