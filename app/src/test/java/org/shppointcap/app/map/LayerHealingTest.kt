package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerHealingTest {

    private val utm10Prj = """PROJCS["NAD_1983_UTM_Zone_10N",GEOGCS["GCS_North_American_1983",DATUM["D_North_American_1983",SPHEROID["GRS_1980",6378137.0,298.257222101]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"]]"""

    private fun pointShpBytes() = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5600000.0)))

    @Test
    fun detectsMissingSidecars() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = emptySet(),
            headerBytes = pointShpBytes(),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        val issues = report.layers[0].issues
        assertTrue(issues.any { it.code == "sidecar-missing-shx" })
        assertTrue(issues.any { it.code == "sidecar-missing-dbf" })
        assertTrue(issues.any { it.code == "sidecar-missing-prj" })
        assertTrue(issues.any { it.code == "sidecar-missing-cpg" })
        val prjIssue = issues.first { it.code == "sidecar-missing-prj" }
        assertTrue(prjIssue.fixable)
        assertEquals(LayerHealing.FixKind.WRITE_SIDECARS, prjIssue.fix)
        val shxIssue = issues.first { it.code == "sidecar-missing-shx" }
        assertTrue(!shxIssue.fixable)
    }

    @Test
    fun prjCpgMissingFixableShxDbfNot() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf"),
            headerBytes = pointShpBytes(),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        val issues = report.layers[0].issues
        val prj = issues.first { it.code == "sidecar-missing-prj" }
        val cpg = issues.first { it.code == "sidecar-missing-cpg" }
        assertTrue(prj.fixable); assertTrue(cpg.fixable)
    }

    @Test
    fun unreadableHeaderNull() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = null,
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.any { it.code == "unreadable" })
    }

    @Test
    fun unreadableHeaderShort() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = byteArrayOf(1, 2, 3),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.any { it.code == "unreadable" })
    }

    @Test
    fun unreadableHeaderInvalid() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = ByteArray(100),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.any { it.code == "unreadable" })
    }

    @Test
    fun unrecognizedCrs() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = pointShpBytes(),
            prjText = """PROJCS["Foo",PROJECTION["UnknownProjection"]]""",
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.any { it.code == "crs-unknown" })
    }

    @Test
    fun multipointUnsupported() {
        val bytes = pointShpBytes().copyOf()
        // overwrite shape type at offset 32 (little-endian) to 8
        bytes[32] = 8
        bytes[33] = 0
        bytes[34] = 0
        bytes[35] = 0
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = bytes,
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.any { it.code == "multipoint-unsupported" })
    }

    @Test
    fun mixedCaseStem() {
        val fs = LayerHealing.FileSet(
            shpName = "Mixed.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = pointShpBytes(),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        val issue = report.layers[0].issues.first { it.code == "stem-mixed-case" }
        assertTrue(issue.fixable)
        assertEquals(LayerHealing.FixKind.NORMALIZE_STEM_CASE, issue.fix)
    }

    @Test
    fun duplicateProjectRows() {
        val json = """{"layers":[{"name":"track"},{"name":"track"}]}"""
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = pointShpBytes(),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), json)
        assertTrue(report.projectIssues.any { it.code == "duplicate-spec-row" })
    }

    @Test
    fun cleanLayerZeroIssues() {
        val fs = LayerHealing.FileSet(
            shpName = "t.shp",
            presentSidecars = setOf("shx", "dbf", "prj", "cpg"),
            headerBytes = pointShpBytes(),
            prjText = utm10Prj,
        )
        val report = LayerHealing.scan(listOf(fs), null)
        assertTrue(report.layers[0].issues.isEmpty())
    }
}
