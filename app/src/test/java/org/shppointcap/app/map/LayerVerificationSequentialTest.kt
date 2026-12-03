package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerVerificationSequentialTest {

    private val utm10Prj = """PROJCS["NAD_1983_UTM_Zone_10N",GEOGCS["GCS_North_American_1983",DATUM["D_North_American_1983",SPHEROID["GRS_1980",6378137.0,298.257222101]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"]]"""
    private val utm9Prj = utm10Prj.replace("Zone_10N", "Zone_9N")

    private fun shp(x: Double = 500000.0) = ShpFormat.buildPointShp(listOf(doubleArrayOf(x, 5600000.0)))
    private fun dbf() = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("A")))

    private fun ref(i: Int, visible: Boolean = true) = LayerVerification.LayerRef("l$i.shp", "l$i", visible)

    @Test fun onlyOneLayersBytesAreHeldAtATime() {
        val refs = (1..21).map { ref(it) }
        var held = 0
        var peak = 0
        val events = ArrayList<String>()
        val reports = LayerVerification.inspectOneAtATime(
            refs,
            readPrj = { utm10Prj },
            readShp = { held++; peak = maxOf(peak, held); events += "load ${it.name}"; shp() },
            readDbf = { dbf() },
            release = { held--; events += "release ${it.name}" },
        )
        assertEquals(21, reports.size)
        assertEquals("never more than one layer in memory", 1, peak)
        assertEquals(0, held)
        // every release comes before the next load
        for (i in 1..20) assertTrue(events.indexOf("release l$i") < events.indexOf("load l${i + 1}"))
    }

    @Test fun reportsMatchTheAllAtOnceScan() {
        val inputs = listOf(
            LayerVerification.LayerInput("a", true, utm10Prj, shp(), dbf()),
            LayerVerification.LayerInput("b", true, utm9Prj, shp(), dbf()),
            LayerVerification.LayerInput("c", false, null, shp(), null),
        )
        val refs = inputs.map { LayerVerification.LayerRef(it.name, it.name, it.visible) }
        val byName = inputs.associateBy { it.name }
        val seq = LayerVerification.inspectOneAtATime(
            refs, { byName[it.key]!!.prjText }, { byName[it.key]!!.shpBytes }, { byName[it.key]!!.dbfBytes }, {},
        )
        assertEquals(LayerVerification.scan(inputs), LayerVerification.summarize(seq))
        assertEquals(LayerVerification.detectConflicts(inputs), LayerVerification.conflictsOf(seq))
    }

    @Test fun counterIsToldBeforeEachLayerInOrder() {
        val told = ArrayList<Triple<Int, Int, String>>()
        LayerVerification.inspectOneAtATime(
            (1..5).map { ref(it) }, { null }, { shp() }, { null }, {},
            onLayer = { i, n, name -> told += Triple(i, n, name) },
        )
        assertEquals(listOf(1, 2, 3, 4, 5), told.map { it.first })
        assertTrue(told.all { it.second == 5 })
        assertEquals("l5", told.last().third)
    }

    @Test fun aLayerThatRunsOutOfMemoryIsFlaggedAndTheRestStillChecked() {
        var released = 0
        val reports = LayerVerification.inspectOneAtATime(
            (1..3).map { ref(it) },
            readPrj = { utm10Prj },
            readShp = { if (it.name == "l2") throw OutOfMemoryError("simulated") else shp() },
            readDbf = { dbf() },
            release = { released++ },
        )
        assertEquals(3, reports.size)
        assertTrue(reports[0].ok)
        assertTrue(reports[1].issues.any { it.code == "too-large" })
        assertEquals("l2", reports[1].name)
        assertTrue(reports[2].ok)
        assertEquals("memory is released even after the failure", 3, released)
    }

    @Test fun aBrokenLayerIsFlaggedAndTheRestStillChecked() {
        val reports = LayerVerification.inspectOneAtATime(
            (1..3).map { ref(it) },
            readPrj = { utm10Prj },
            readShp = { if (it.name == "l1") throw IllegalStateException("bad header") else shp() },
            readDbf = { dbf() },
            release = {},
        )
        assertTrue(reports[0].issues.any { it.code == "unreadable" && it.message.contains("bad header") })
        assertTrue(reports[1].ok && reports[2].ok)
    }

    @Test fun flaggedLayersCountAsIssueLayers() {
        val reports = LayerVerification.inspectOneAtATime(
            listOf(ref(1), ref(2)), { utm10Prj },
            { if (it.name == "l1") throw OutOfMemoryError() else shp() }, { dbf() }, {},
        )
        val summary = LayerVerification.summarize(reports)
        assertEquals(2, summary.layerCount)
        assertEquals(1, summary.issueLayers)
        assertFalse(summary.layers[0].ok)
    }
}
