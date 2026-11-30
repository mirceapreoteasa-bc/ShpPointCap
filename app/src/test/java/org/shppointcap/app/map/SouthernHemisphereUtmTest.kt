package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SouthernHemisphereUtmTest {

    @Test
    fun wgs84ToUtmSouthernHemisphere() {
        // Sydney, Australia: -33.8688, 151.2093 → UTM zone 56, southern hemisphere
        val (e, n) = Utm.wgs84ToUtmZone(-33.8688, 151.2093, 56)
        assertTrue("Easting should be ~334000", abs(e - 334000.0) < 1000)
        assertTrue("Northing should be ~6,250,000 (southern, +10M)", n > 6_000_000.0 && n < 7_000_000.0)
    }

    @Test
    fun utmToLatLonSouthernHemisphere() {
        // Reverse: UTM zone 56 southern → lat/lon
        val (lat, lon) = Utm.utmToLatLon(334000.0, 6250000.0, 56, southern = true)
        assertTrue("Lat should be ~-33.9", abs(lat - (-33.9)) < 0.5)
        assertTrue("Lon should be ~151.2", abs(lon - 151.2) < 0.5)
    }

    @Test
    fun roundTripSouthernHemisphere() {
        val lat = -33.8688
        val lon = 151.2093
        val zone = Utm.meridianZone(lon)
        val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
        val (rlat, rlon) = Utm.utmToLatLon(e, n, zone, southern = true)
        assertTrue("Lat round-trip", abs(rlat - lat) < 1e-6)
        assertTrue("Lon round-trip", abs(rlon - lon) < 1e-6)
    }

    @Test
    fun roundTripNearEquatorSouthern() {
        val lat = -1.0
        val lon = 100.0
        val zone = Utm.meridianZone(lon)
        val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
        val (rlat, rlon) = Utm.utmToLatLon(e, n, zone, southern = true)
        assertTrue("Lat round-trip near equator", abs(rlat - lat) < 1e-6)
        assertTrue("Lon round-trip near equator", abs(rlon - lon) < 1e-6)
    }

    @Test
    fun roundTripNorthernStillWorks() {
        val lat = 49.0
        val lon = -123.0
        val zone = Utm.meridianZone(lon)
        val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
        val (rlat, rlon) = Utm.utmToLatLon(e, n, zone, southern = false)
        assertTrue("Lat round-trip northern", abs(rlat - lat) < 1e-6)
        assertTrue("Lon round-trip northern", abs(rlon - lon) < 1e-6)
    }

    @Test
    fun epsg327xxReturnsSouthernZone() {
        for (zone in 1..60) {
            val epsg = 32700 + zone
            val lc = Utm.classifyEpsg(epsg)
            assertEquals(Utm.Crs.UTM_METERS, lc?.kind)
            assertEquals(zone, lc?.utmZone)
            assertEquals(true, lc?.southern)
        }
    }

    @Test
    fun epsg326xxReturnsNorthernZone() {
        for (zone in 1..60) {
            val epsg = 32600 + zone
            val lc = Utm.classifyEpsg(epsg)
            assertEquals(Utm.Crs.UTM_METERS, lc?.kind)
            assertEquals(zone, lc?.utmZone)
            assertEquals(false, lc?.southern)
        }
    }

    @Test
    fun isSouthernFromPrjZoneName() {
        val prjS = "PROJCS[\"WGS_1984_UTM_Zone_56S\",GEOGCS[\"GCS_WGS_1984\"]]"
        assertTrue(Utm.isSouthernHemisphere(prjS))
        val prjN = "PROJCS[\"WGS_1984_UTM_Zone_10N\",GEOGCS[\"GCS_WGS_1984\"]]"
        assertTrue(!Utm.isSouthernHemisphere(prjN))
    }

    @Test
    fun isSouthernFromFalseNorthing() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_56S\",PARAMETER[\"False_Northing\",10000000.0]]"
        assertTrue(Utm.isSouthernHemisphere(prj))
    }

    @Test
    fun isSouthernFromSouthKeyword() {
        val prj = "PROJCS[\"WGS 84 / UTM zone 56S (Southern Hemisphere)\"]"
        assertTrue(Utm.isSouthernHemisphere(prj))
    }

    @Test
    fun classifySouthernFromEpsg() {
        val lc = Utm.classify("EPSG:32756")
        assertEquals(Utm.Crs.UTM_METERS, lc.kind)
        assertEquals(56, lc.utmZone)
        assertEquals(true, lc.southern)
    }
}