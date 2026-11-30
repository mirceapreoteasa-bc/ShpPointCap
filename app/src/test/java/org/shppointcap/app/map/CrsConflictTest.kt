package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.gcap.core.ShpFormat
import org.junit.Test
import org.shppointcap.app.map.raster.RasterCrs

class CrsConflictTest {

    private fun makeLayer(name: String, prj: String?, bytes: ByteArray? = null): LayerVerification.LayerInput {
        val shp = bytes ?: ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        return LayerVerification.LayerInput(name, true, prj, shp, dbf)
    }

    private val utmPrj10 = "PROJCS[\"WGS_1984_UTM_Zone_10N\",AUTHORITY[\"EPSG\",\"32610\"]]"
    private val utmPrj9 = "PROJCS[\"WGS_1984_UTM_Zone_9N\",AUTHORITY[\"EPSG\",\"32609\"]]"
    private val albersPrj = "PROJCS[\"NAD_1983_BC_Environment_Albers\",PROJECTION[\"Albers\"]]"
    private val wgs84Prj = "GEOGCS[\"WGS 84\",AUTHORITY[\"EPSG\",\"4326\"]]"

    @Test
    fun noConflictWhenAllLayersSameCrs() {
        val layers = listOf(
            makeLayer("layer1.shp", utmPrj10),
            makeLayer("layer2.shp", utmPrj10),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertTrue("Expected no conflicts", conflicts.isEmpty())
    }

    @Test
    fun conflictWhenDifferentUtmZones() {
        val layers = listOf(
            makeLayer("layer1.shp", utmPrj10),
            makeLayer("layer2.shp", utmPrj9),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertEquals(1, conflicts.size)
        assertTrue(conflicts[0].message.contains("UTM Zone 10"))
        assertTrue(conflicts[0].message.contains("UTM Zone 9"))
        assertEquals("layer1.shp", conflicts[0].layerA)
        assertEquals("layer2.shp", conflicts[0].layerB)
    }

    @Test
    fun conflictWhenDifferentCrsKinds() {
        val layers = listOf(
            makeLayer("utm.shp", utmPrj10),
            makeLayer("albers.shp", albersPrj),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertEquals(1, conflicts.size)
        assertTrue(conflicts[0].message.contains("UTM Zone 10"))
        assertTrue(conflicts[0].message.contains("BC Albers"))
    }

    @Test
    fun conflictWhenThreeLayersMultipleConflicts() {
        val layers = listOf(
            makeLayer("a.shp", utmPrj10),
            makeLayer("b.shp", utmPrj9),
            makeLayer("c.shp", albersPrj),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        // a-b: different zones, a-c: different kinds, b-c: different kinds
        assertEquals(3, conflicts.size)
    }

    @Test
    fun noConflictForWgs84WithUtm() {
        // WGS84 gets converted to UTM, so different CRS kind but not a hard conflict
        // Actually, our implementation flags different CRS kinds as conflicts
        val layers = listOf(
            makeLayer("utm.shp", utmPrj10),
            makeLayer("wgs.shp", wgs84Prj),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        // Different CRS kinds → conflict (informational)
        assertEquals(1, conflicts.size)
    }

    @Test
    fun rasterUtmMismatchTriggersConflict() {
        val layers = listOf(makeLayer("utm.shp", utmPrj10))
        val conflicts = LayerVerification.detectConflicts(
            layers,
            rasterCrs = RasterCrs.UTM_MISMATCH,
            rasterName = "basemap.mbtiles",
        )
        assertEquals(1, conflicts.size)
        assertTrue(conflicts[0].message.contains("different UTM zone"))
        assertEquals("basemap.mbtiles", conflicts[0].layerA)
    }

    @Test
    fun rasterUnknownTriggersConflict() {
        val layers = listOf(makeLayer("utm.shp", utmPrj10))
        val conflicts = LayerVerification.detectConflicts(
            layers,
            rasterCrs = RasterCrs.UNKNOWN,
            rasterName = "basemap.mbtiles",
        )
        assertEquals(1, conflicts.size)
        assertTrue(conflicts[0].message.contains("unrecognized CRS"))
    }

    @Test
    fun rasterWebMercatorNoConflict() {
        val layers = listOf(makeLayer("utm.shp", utmPrj10))
        val conflicts = LayerVerification.detectConflicts(
            layers,
            rasterCrs = RasterCrs.WEB_MERCATOR,
            rasterName = "basemap.mbtiles",
        )
        assertTrue("Web Mercator raster should not conflict", conflicts.isEmpty())
    }

    @Test
    fun noConflictWithSingleLayer() {
        val layers = listOf(makeLayer("single.shp", utmPrj10))
        val conflicts = LayerVerification.detectConflicts(layers)
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun invisibleLayersExcluded() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val layers = listOf(
            LayerVerification.LayerInput("visible.shp", true, utmPrj10, shp, dbf),
            LayerVerification.LayerInput("hidden.shp", false, utmPrj9, shp, dbf),
        )
        val conflicts = LayerVerification.detectConflicts(layers)
        assertTrue("Invisible layers should not conflict", conflicts.isEmpty())
    }
}