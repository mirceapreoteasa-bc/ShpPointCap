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
}
