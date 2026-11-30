package org.shppointcap.app.map

import org.junit.Assert.*
import org.gcap.core.ShpFormat
import org.junit.Test
import kotlin.math.abs

class MultiZoneTest {

    @Test
    fun adjacentZones9and10ProduceInfoNotError() {
        val z9 = "PROJCS[\"WGS_1984_UTM_Zone_9N\",AUTHORITY[\"EPSG\",\"32609\"]]"
        val z10 = "PROJCS[\"WGS_1984_UTM_Zone_10N\",AUTHORITY[\"EPSG\",\"32610\"]]"
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val layers = listOf(
            LayerVerification.LayerInput("zone9.shp", true, z9, shp, dbf),
            LayerVerification.LayerInput("zone10.shp", true, z10, shp, dbf),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertEquals(1, conflicts.size)
        assertTrue("Should be informational, not error", conflicts[0].message.startsWith("INFO:"))
        assertTrue(conflicts[0].message.contains("Zone 9"))
        assertTrue(conflicts[0].message.contains("Zone 10"))
    }

    @Test
    fun adjacentZones10and11ProduceInfoNotError() {
        val z10 = "PROJCS[\"WGS_1984_UTM_Zone_10N\",AUTHORITY[\"EPSG\",\"32610\"]]"
        val z11 = "PROJCS[\"WGS_1984_UTM_Zone_11N\",AUTHORITY[\"EPSG\",\"32611\"]]"
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val layers = listOf(
            LayerVerification.LayerInput("z10.shp", true, z10, shp, dbf),
            LayerVerification.LayerInput("z11.shp", true, z11, shp, dbf),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertEquals(1, conflicts.size)
        assertTrue("Should be informational", conflicts[0].message.startsWith("INFO:"))
    }

    @Test
    fun nonAdjacentZonesProduceHardConflict() {
        val z9 = "PROJCS[\"WGS_1984_UTM_Zone_9N\",AUTHORITY[\"EPSG\",\"32609\"]]"
        val z11 = "PROJCS[\"WGS_1984_UTM_Zone_11N\",AUTHORITY[\"EPSG\",\"32611\"]]"
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val layers = listOf(
            LayerVerification.LayerInput("z9.shp", true, z9, shp, dbf),
            LayerVerification.LayerInput("z11.shp", true, z11, shp, dbf),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertEquals(1, conflicts.size)
        assertTrue("Should be hard conflict", !conflicts[0].message.startsWith("INFO:"))
        assertTrue(conflicts[0].message.contains("2 zones apart"))
    }

    @Test
    fun utmZoneReprojectionRoundTrip() {
        // Zone 9 → WGS84 → Zone 10 round-trip
        val lat = 49.0
        val lon = -126.0  // near zone 9/10 boundary
        val zone9 = Utm.meridianZone(lon) // should be 10 (zone 10 covers -126 to -120)
        // Actually -126 is on the boundary. Let's use -124 (zone 10) and -128 (zone 9)
        val lon9 = -128.0
        val lon10 = -124.0
        val zone9n = Utm.meridianZone(lon9)
        val zone10n = Utm.meridianZone(lon10)
        assertEquals(9, zone9n)
        assertEquals(10, zone10n)

        // Project zone 9 point to zone 10
        val (e9, n9) = Utm.wgs84ToUtmZone(lat, lon9, zone9n)
        val (rlat, rlon) = Utm.utmToLatLon(e9, n9, zone9n)
        assertTrue("Zone 9 round-trip lat", abs(rlat - lat) < 1e-6)
        assertTrue("Zone 9 round-trip lon", abs(rlon - lon9) < 1e-6)

        // Convert zone 9 → WGS84 → zone 10
        val (lat2, lon2) = Utm.utmToLatLon(e9, n9, zone9n)
        val (e10, n10) = Utm.wgs84ToUtmZone(lat2, lon2, zone10n)
        // Now convert back: zone 10 → WGS84 → zone 9
        val (lat3, lon3) = Utm.utmToLatLon(e10, n10, zone10n)
        val (e9b, n9b) = Utm.wgs84ToUtmZone(lat3, lon3, zone9n)
        assertTrue("Zone 9→10→9 easting round-trip", abs(e9b - e9) < 1.0)
        assertTrue("Zone 9→10→9 northing round-trip", abs(n9b - n9) < 1.0)
    }

    @Test
    fun utmZone1011Boundary() {
        // Zone 10/11 boundary at -120°
        val lon10 = -122.0
        val lon11 = -118.0
        assertEquals(10, Utm.meridianZone(lon10))
        assertEquals(11, Utm.meridianZone(lon11))

        val lat = 50.0
        val (e10, n10) = Utm.wgs84ToUtmZone(lat, lon10, 10)
        val (e11, n11) = Utm.wgs84ToUtmZone(lat, lon11, 11)

        // Round-trip through working zone 10
        val (rlat10, rlon10) = Utm.utmToLatLon(e10, n10, 10)
        assertTrue("Zone 10 round-trip", abs(rlat10 - lat) < 1e-6 && abs(rlon10 - lon10) < 1e-6)

        val (rlat11, rlon11) = Utm.utmToLatLon(e11, n11, 11)
        assertTrue("Zone 11 round-trip", abs(rlat11 - lat) < 1e-6 && abs(rlon11 - lon11) < 1e-6)
    }

    @Test
    fun zoneDiffCalculation() {
        assertEquals(1, kotlin.math.abs(9 - 10))
        assertEquals(1, kotlin.math.abs(10 - 11))
        assertEquals(2, kotlin.math.abs(9 - 11))
    }
}