package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrsClassifyTest {

    @Test
    fun classifyCrsUtmMetersForEpsgStyles() {
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs("EPSG:32611"))
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs("EPSG:32607"))
        assertEquals(11, Utm.classify("EPSG:32611").utmZone)
        assertEquals(7, Utm.classify("EPSG:32607").utmZone)
    }

    @Test
    fun zoneExtractionForZonesSevenToEleven() {
        for (zone in 7..11) {
            assertEquals(zone, Utm.classify("EPSG:${32600 + zone}").utmZone)
        }
    }

    @Test
    fun albersDetection() {
        val bcAlbersPrj = "PROJCS[\"NAD_1983_BC_Environment_Albers\",PROJECTION[\"Albers\"]]"
        assertEquals(Utm.Crs.ALBERS, Utm.classifyCrs(bcAlbersPrj))
    }

    @Test
    fun malformedAndUnknownHandledWithoutCrash() {
        // Should not throw
        Utm.classifyCrs(null)
        Utm.classifyCrs("")
        Utm.classifyCrs("not a crs at all")
        Utm.classifyCrs("PROJCS[\"broken\"")
        // unknown returns OTHER or a safe default; just ensure call completes
        assertTrue(true)
    }

    @Test
    fun epsg4326ClassifiesAsWgs84() {
        assertEquals(Utm.Crs.WGS84_DEGREES, Utm.classifyCrs("EPSG:4326"))
        assertEquals(Utm.Crs.WGS84_DEGREES, Utm.classify("EPSG:4326").kind)
    }

    @Test
    fun epsg3005ClassifiesAsAlbers() {
        assertEquals(Utm.Crs.ALBERS, Utm.classifyCrs("EPSG:3005"))
        assertEquals(Utm.Crs.ALBERS, Utm.classify("EPSG:3005").kind)
    }

    @Test
    fun epsg269xxClassifiesAsUtmWithZone() {
        for (zone in 7..11) {
            val epsg = 26900 + zone
            assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs("EPSG:$epsg"))
            assertEquals(zone, Utm.classify("EPSG:$epsg").utmZone)
        }
    }

    @Test
    fun epsgCodeFromTextExtractsCode() {
        assertEquals(4326, Utm.epsgCodeFromText("EPSG:4326"))
        assertEquals(32610, Utm.epsgCodeFromText("PROJCS[\"WGS_1984_UTM_Zone_10N\",GEOGCS[...],AUTHORITY[\"EPSG\",\"32610\"]]"))
        assertEquals(3005, Utm.epsgCodeFromText("EPSG 3005"))
        assertEquals(null, Utm.epsgCodeFromText(null))
        assertEquals(null, Utm.epsgCodeFromText("no epsg here"))
    }

    @Test
    fun classifyEpsgHandlesAllCodes() {
        assertEquals(Utm.LayerCrs(Utm.Crs.WGS84_DEGREES), Utm.classifyEpsg(4326))
        assertEquals(Utm.LayerCrs(Utm.Crs.ALBERS), Utm.classifyEpsg(3005))
        assertEquals(Utm.LayerCrs(Utm.Crs.UTM_METERS, 10), Utm.classifyEpsg(32610))
        assertEquals(Utm.LayerCrs(Utm.Crs.UTM_METERS, 10), Utm.classifyEpsg(26910))
        assertEquals(Utm.LayerCrs(Utm.Crs.MERCATOR), Utm.classifyEpsg(3857))
        assertEquals(null, Utm.classifyEpsg(99999))
    }

    @Test
    fun zoneFromEpsgHandlesNad83() {
        for (zone in 7..11) {
            assertEquals(zone, Utm.zoneFromEpsg(26900 + zone))
        }
        assertEquals(null, Utm.zoneFromEpsg(4326))
        assertEquals(null, Utm.zoneFromEpsg(3005))
    }

    @Test
    fun classifyHandlesEpsgInWktFormat() {
        val wgs84 = "GEOGCS[\"WGS 84\",DATUM[\"WGS_1984\"],AUTHORITY[\"EPSG\",\"4326\"]]"
        assertEquals(Utm.Crs.WGS84_DEGREES, Utm.classifyCrs(wgs84))
        val utm = "PROJCS[\"WGS 84 / UTM zone 10N\",AUTHORITY[\"EPSG\",\"32610\"]]"
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(utm))
        assertEquals(10, Utm.classify(utm).utmZone)
    }
}
