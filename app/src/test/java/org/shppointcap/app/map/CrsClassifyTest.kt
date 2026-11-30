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

    @Test
    fun detectLinearScaleMeters() {
        val prj = "PROJCS[\"UTM\",UNIT[\"Meter\",1.0]]"
        assertEquals(1.0, Utm.detectLinearScale(prj), 1e-9)
    }

    @Test
    fun detectLinearScaleInternationalFoot() {
        val prj = "PROJCS[\"StatePlane\",UNIT[\"Foot\",0.3048]]"
        assertEquals(0.3048, Utm.detectLinearScale(prj), 1e-9)
    }

    @Test
    fun detectLinearScaleUsSurveyFoot() {
        val prj = "PROJCS[\"StatePlane\",UNIT[\"Foot_US\",0.3048006096012192]]"
        assertEquals(0.3048006096012192, Utm.detectLinearScale(prj), 1e-12)
    }

    @Test
    fun detectLinearScaleDistinguishesGeographicUnit() {
        // Geographic UNIT["Degree", ...] should not be mistaken for linear
        val prj = "GEOGCS[\"WGS 84\",UNIT[\"Degree\",0.0174532925199433]]"
        assertEquals(1.0, Utm.detectLinearScale(prj), 1e-9)
    }

    @Test
    fun detectLinearScaleFullPrj() {
        val prj = "PROJCS[\"NAD_1983_StatePlane_Washington_North_FIPS_4601_Feet\"," +
            "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
            "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
            "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Lambert_Conformal_Conic\"]," +
            "PARAMETER[\"False_Easting\",500000.0],PARAMETER[\"False_Northing\",0.0]," +
            "PARAMETER[\"Central_Meridian\",-120.8333333333333],PARAMETER[\"Standard_Parallel_1\",47.50]," +
            "PARAMETER[\"Standard_Parallel_2\",48.7333333333333]," +
            "PARAMETER[\"Latitude_Of_Origin\",47.0],UNIT[\"Foot_US\",0.3048006096012192]]"
        assertEquals(0.3048006096012192, Utm.detectLinearScale(prj), 1e-12)
    }

    @Test
    fun detectLinearScaleNull() {
        assertEquals(1.0, Utm.detectLinearScale(null), 1e-9)
        assertEquals(1.0, Utm.detectLinearScale(""), 1e-9)
    }

    @Test
    fun toWktUtmNorth() {
        val wkt = Utm.toWkt(Utm.Crs.UTM_METERS, 10, false, 1.0)
        assertTrue(wkt.contains("UTM_Zone_10N"))
        assertTrue(wkt.contains("False_Northing\",0.0"))
        assertTrue(wkt.contains("Central_Meridian\",-123.0"))
        // Round-trip
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(wkt))
        assertEquals(10, Utm.classify(wkt).utmZone)
    }

    @Test
    fun toWktUtmSouth() {
        val wkt = Utm.toWkt(Utm.Crs.UTM_METERS, 56, true, 1.0)
        assertTrue(wkt.contains("UTM_Zone_56S"))
        assertTrue(wkt.contains("False_Northing\",1.0E7") || wkt.contains("False_Northing\",10000000.0"))
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(wkt))
        assertEquals(56, Utm.classify(wkt).utmZone)
        assertTrue(Utm.classify(wkt).southern)
    }

    @Test
    fun toWktUtmFeet() {
        val wkt = Utm.toWkt(Utm.Crs.UTM_METERS, 10, false, 0.3048)
        assertTrue(wkt.contains("Foot\",0.3048"))
        assertEquals(0.3048, Utm.detectLinearScale(wkt), 1e-9)
        assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(wkt))
    }

    @Test
    fun toWktWgs84() {
        val wkt = Utm.toWkt(Utm.Crs.WGS84_DEGREES)
        assertTrue(wkt.contains("GCS_WGS_1984"))
        assertEquals(Utm.Crs.WGS84_DEGREES, Utm.classifyCrs(wkt))
    }

    @Test
    fun toWktAlbers() {
        val wkt = Utm.toWkt(Utm.Crs.ALBERS)
        assertTrue(wkt.contains("Albers"))
        assertEquals(Utm.Crs.ALBERS, Utm.classifyCrs(wkt))
    }

    @Test
    fun toWktMercator() {
        val wkt = Utm.toWkt(Utm.Crs.MERCATOR)
        assertTrue(wkt.contains("Mercator"))
        assertEquals(Utm.Crs.MERCATOR, Utm.classifyCrs(wkt))
    }

    @Test
    fun toWktLambert() {
        val wkt = Utm.toWkt(Utm.Crs.LAMBERT)
        assertTrue(wkt.contains("Lambert"))
        assertEquals(Utm.Crs.LAMBERT, Utm.classifyCrs(wkt))
    }

    @Test
    fun toWktLambertPreservesOriginal() {
        val original = "PROJCS[\"Custom Lambert\",PROJECTION[\"Lambert_Conformal_Conic\"]]"
        val wkt = Utm.toWkt(Utm.Crs.LAMBERT, originalPrj = original)
        assertEquals(original, wkt)
    }

    @Test
    fun classifyStoresLinearScale() {
        val prj = "PROJCS[\"WGS_1984_UTM_Zone_10N\",GEOGCS[\"GCS_WGS_1984\"],PROJECTION[\"Transverse_Mercator\"],UNIT[\"Foot\",0.3048]]"
        val lc = Utm.classify(prj)
        assertEquals(0.3048, lc.linearScale, 1e-9)
    }
}
