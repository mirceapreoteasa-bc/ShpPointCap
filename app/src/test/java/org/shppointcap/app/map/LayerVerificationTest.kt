package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerVerificationTest {

    private val utm10Prj = """PROJCS["NAD_1983_UTM_Zone_10N",GEOGCS["GCS_North_American_1983",DATUM["D_North_American_1983",SPHEROID["GRS_1980",6378137.0,298.257222101]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"]]"""
    private val wgsPrj = """GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137.0,298.257223563]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]]"""
    private val albersPrj = "PROJCS[\"NAD_1983_BC_Environment_Albers\"," +
        "GEOGCS[\"GCS_North_American_1983\",DATUM[\"D_North_American_1983\"," +
        "SPHEROID[\"GRS_1980\",6378137.0,298.257222101]],PRIMEM[\"Greenwich\",0.0]," +
        "UNIT[\"Degree\",0.0174532925199433]],PROJECTION[\"Albers\"]," +
        "PARAMETER[\"False_Easting\",1000000.0],PARAMETER[\"False_Northing\",0.0]," +
        "PARAMETER[\"Central_Meridian\",-126.0],PARAMETER[\"Standard_Parallel_1\",50.0]," +
        "PARAMETER[\"Standard_Parallel_2\",58.5],PARAMETER[\"Latitude_Of_Origin\",45.0]," +
        "UNIT[\"Meter\",1.0]]"

    @Test
    fun cleanUtmLayerIsOk() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0), doubleArrayOf(500100.0, 5600100.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A"), listOf("B")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue("expected ok but issues=${report.issues}", report.ok)
        assertEquals(2, report.recordCount)
    }

    @Test
    fun detectsMissingNameAndNan() {
        val coords = listOf(doubleArrayOf(Double.NaN, 5600000.0), doubleArrayOf(500100.0, 5600100.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf(""), listOf("OK")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "nan" })
        assertTrue(report.issues.any { it.code == "name-missing" })
    }

    @Test
    fun detectsLongName() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 20), listOf(listOf("THIS_NAME_IS_TOO_LONG")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "name-long" })
    }

    @Test
    fun detectsMissingNameField() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Other" to 10), listOf(listOf("X")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "name-field" })
    }

    @Test
    fun detectsOobUtm() {
        val coords = listOf(doubleArrayOf(50.0, 60.0)) // degree-like small -> oob + crs-mismatch
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "oob" })
        assertTrue(report.issues.any { it.code == "crs-mismatch" })
    }

    @Test
    fun detectsOobWgs84() {
        val coords = listOf(doubleArrayOf(0.0, 0.0)) // lon/lat out of BC
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, wgsPrj, shp, dbf)
        assertTrue(report.issues.any { it.code == "oob" })
    }

    @Test
    fun detectsOobAlbers() {
        val coords = listOf(doubleArrayOf(9_000_000.0, 9_000_000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, albersPrj, shp, dbf)
        assertTrue(report.issues.any { it.code == "oob" })
    }

    @Test
    fun detectsUnknownCrs() {
        val coords = listOf(doubleArrayOf(1.0, 2.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, "PROJCS[\"Foo\",PROJECTION[\"UnknownProjection\"]]", shp, dbf)
        assertTrue(report.issues.any { it.code == "crs-unknown" })
    }

    @Test
    fun detectsMissingPrj() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, null, shp, dbf)
        assertTrue(report.issues.any { it.code == "prj-missing" })
    }

    @Test
    fun detectsZoneOutsideBc() {
        // zone 33 prj
        val zone33Prj = """PROJCS["WGS_84_UTM_zone_33N",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137.0,298.257223563]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["central_meridian",15.0]]"""
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val report = LayerVerification.inspectLayer("t.shp", true, zone33Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "zone-oob" })
    }

    @Test
    fun detectsMixedZonesWgs84() {
        // points spanning zone 10 and 11
        val coords = listOf(doubleArrayOf(-124.0, 50.0), doubleArrayOf(-117.0, 50.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A"), listOf("B")))
        val report = LayerVerification.inspectLayer("t.shp", true, wgsPrj, shp, dbf)
        assertTrue(report.issues.any { it.code == "mixed-zone" })
    }

    @Test
    fun detectsRecordMismatch() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0), doubleArrayOf(500100.0, 5600100.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A"))) // one row
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "record-mismatch" })
    }

    @Test
    fun scanAggregatesWorkingZone() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val input = LayerVerification.LayerInput("a.shp", true, utm10Prj, shp, dbf)
        val report = LayerVerification.scan(listOf(input))
        assertEquals(10, report.workingZone)
        assertEquals(1, report.okLayers)
    }

    @Test
    fun scanWorkingZoneFromVisibleOnly() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))
        val hidden = LayerVerification.LayerInput("hidden.shp", false, null, shp, dbf)
        val visible = LayerVerification.LayerInput("vis.shp", true, utm10Prj, shp, dbf)
        val report = LayerVerification.scan(listOf(hidden, visible))
        assertEquals(10, report.workingZone)
    }

    @Test
    fun emptyScanReturnsNullWorkingZone() {
        val report = LayerVerification.scan(emptyList())
        assertEquals(0, report.layerCount)
        assertEquals(0, report.okLayers)
        assertEquals(0, report.issueLayers)
        assertEquals(null, report.workingZone)
    }

    @Test
    fun cleanLayerHasZeroIssues() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0), doubleArrayOf(500100.0, 5600100.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A"), listOf("B")))
        val report = LayerVerification.inspectLayer("clean.shp", true, utm10Prj, shp, dbf)
        assertTrue("expected ok but issues=${report.issues}", report.ok)
        assertTrue("expected zero issues but ${report.issues}", report.issues.isEmpty())
    }

    @Test
    fun blankNameIsFlagged() {
        val coords = listOf(doubleArrayOf(500000.0, 5600000.0))
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("   ")))
        val report = LayerVerification.inspectLayer("t.shp", true, utm10Prj, shp, dbf)
        assertTrue(report.issues.any { it.code == "name-missing" })
    }
}
