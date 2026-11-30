package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MercatorShapefileTest {

    @Test
    fun roundTripEquator() {
        val lat = 0.0; val lon = 0.0
        val (x, y) = Mercator.fromWgs84(lat, lon)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat round-trip", abs(rlat - lat) < 1e-9)
        assertTrue("lon round-trip", abs(rlon - lon) < 1e-9)
    }

    @Test
    fun roundTripMidLatitude() {
        val lat = 49.0; val lon = -123.0
        val (x, y) = Mercator.fromWgs84(lat, lon)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat round-trip", abs(rlat - lat) < 1e-9)
        assertTrue("lon round-trip", abs(rlon - lon) < 1e-9)
    }

    @Test
    fun roundTripHighLatitude() {
        val lat = 80.0; val lon = 10.0
        val (x, y) = Mercator.fromWgs84(lat, lon)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat round-trip", abs(rlat - lat) < 1e-9)
        assertTrue("lon round-trip", abs(rlon - lon) < 1e-9)
    }

    @Test
    fun roundTripNegativeLatitude() {
        val lat = -33.87; val lon = 151.21
        val (x, y) = Mercator.fromWgs84(lat, lon)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat round-trip", abs(rlat - lat) < 1e-9)
        assertTrue("lon round-trip", abs(rlon - lon) < 1e-9)
    }

    @Test
    fun clampsLatitudeAtMax() {
        val (x, y) = Mercator.fromWgs84(90.0, 0.0)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat clamped to MAX_LAT", abs(rlat) <= Mercator.MAX_LAT + 1e-9)
    }

    @Test
    fun clampsLatitudeAtMin() {
        val (x, y) = Mercator.fromWgs84(-90.0, 0.0)
        val (rlat, rlon) = Mercator.toWgs84(x, y)
        assertTrue("lat clamped to -MAX_LAT", rlat >= -Mercator.MAX_LAT - 1e-9)
    }

    @Test
    fun classifyEpsg3857ReturnsMercator() {
        val lc = Utm.classifyEpsg(3857)
        assertEquals(Utm.Crs.MERCATOR, lc?.kind)
    }

    @Test
    fun classifyMercatorFromPrjText() {
        val prj = "PROJCS[\"WGS_1984_Web_Mercator_Auxiliary_Sphere\",GEOGCS[\"GCS_WGS_1984\"],PROJECTION[\"Mercator_Auxiliary_Sphere\"]]"
        assertEquals(Utm.Crs.MERCATOR, Utm.classifyCrs(prj))
    }

    @Test
    fun classifyMercator1SP() {
        val prj = "PROJCS[\"Mercator_1SP\",PROJECTION[\"Mercator_1SP\"]]"
        assertEquals(Utm.Crs.MERCATOR, Utm.classifyCrs(prj))
    }

    @Test
    fun classifyWebMercatorKeyword() {
        val prj = "PROJCS[\"Web_Mercator\",PROJECTION[\"Web_Mercator\"]]"
        assertEquals(Utm.Crs.MERCATOR, Utm.classifyCrs(prj))
    }

    @Test
    fun classifyPseudoMercator() {
        val prj = "PROJCS[\"Popular Visualisation Pseudo Mercator\",PROJECTION[\"Popular_Visualisation_Pseudo_Mercator\"]]"
        assertEquals(Utm.Crs.MERCATOR, Utm.classifyCrs(prj))
    }

    @Test
    fun transverseMercatorNotClassifiedAsMercator() {
        val prj = """PROJCS["NAD_1983_UTM_Zone_10N",PROJECTION["Transverse_Mercator"]]"""
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(prj))
    }

    @Test
    fun crsLabelMercator() {
        assertEquals("Web Mercator", LayerVerification.crsLabel(Utm.Crs.MERCATOR, 0))
    }
}