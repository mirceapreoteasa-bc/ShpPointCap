package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class UtmRoundTripAllZonesTest {

    @Test
    fun utmRoundTripAllBcZones() {
        for (zone in 7..11) {
            val lon = zone * 6.0 - 183.0
            val lat = 51.0
            val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
            val (rlat, rlon) = Utm.utmToLatLon(e, n, zone)
            assertTrue("zone $zone lat $lat -> $rlat", abs(rlat - lat) < 1e-6)
            assertTrue("zone $zone lon $lon -> $rlon", abs(rlon - lon) < 1e-6)
            assertEquals(zone, Utm.classify("EPSG:${32600 + zone}").utmZone)
        }
    }

    @Test
    fun albersRoundTripBcAnchors() {
        val bcAlbersPrj = "PROJCS[\"NAD_1983_BC_Environment_Albers\"," +
            "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
            "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
            "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Albers\"]," +
            "PARAMETER[\"False_Easting\",1000000.0],PARAMETER[\"False_Northing\",0.0]," +
            "PARAMETER[\"Central_Meridian\",-126.0],PARAMETER[\"Standard_Parallel_1\",50.0]," +
            "PARAMETER[\"Standard_Parallel_2\",58.5],PARAMETER[\"Latitude_Of_Origin\",45.0]," +
            "UNIT[\"Meter\",1.0]]"
        val anchors = listOf(
            Pair(50.96648, -124.92504),
            Pair(51.18106, -125.06081),
            Pair(50.0, -125.0),
        )
        val p = Albers.params(bcAlbersPrj)!!
        for ((lat, lon) in anchors) {
            val (e, n) = Albers.fromWgs84(lat, lon, p)
            val (rlat, rlon) = Albers.toWgs84(e, n, p)
            assertTrue("lat $lat -> $rlat", abs(rlat - lat) < 1e-6)
            assertTrue("lon $lon -> $rlon", abs(rlon - lon) < 1e-6)
        }
    }

    @Test
    fun classifyCrsZonesSevenToEleven() {
        for (zone in 7..11) {
            val prj = """PROJCS["NAD_1983_UTM_Zone_${zone}N",GEOGCS["GCS_North_American_1983",DATUM["D_North_American_1983",SPHEROID["GRS_1980",6378137.0,298.257222101]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"]]"""
            assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(prj))
            assertEquals(zone, Utm.classify(prj).utmZone)
        }
    }
}
