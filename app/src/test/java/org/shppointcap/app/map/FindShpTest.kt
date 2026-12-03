package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FindShpTest {

    /** The data folder where the bug showed up: a tracks layer, no layer called "track". */
    private val realFolder = listOf(
        "tracks.cpg", "tracks.dbf", "tracks.prj", "tracks.qix", "tracks.qmd", "tracks.shp", "tracks.shx",
        "roads.shp", "roads_lite.shp", "points.shp", "xgv_mp.shp", "xgv_mp (1).shp", "xgv_mp (2).shp",
        "mirshp.json",
    )

    @Test fun trackDoesNotPullInTracksShp() {
        assertNull(LayerImport.findShp(realFolder, "track"))
    }

    @Test fun trackIsFoundWhenItReallyExists() {
        assertEquals("track.shp", LayerImport.findShp(realFolder + "track.shp", "track"))
        // and tracks.shp is still reachable under its own name
        assertEquals("tracks.shp", LayerImport.findShp(realFolder + "track.shp", "tracks"))
    }

    @Test fun nameInsideAnotherNameNeverMatches() {
        val files = listOf("my_track.shp", "track_old.shp", "retracks.shp", "backtrack.shp")
        assertNull(LayerImport.findShp(files, "track"))
        assertNull(LayerImport.findShp(files, "tracks"))
    }

    @Test fun ignoresCase() {
        assertEquals("ground_call.shp", LayerImport.findShp(listOf("ground_call.shp"), "Ground_Call"))
        assertEquals("XGV_MP.SHP", LayerImport.findShp(listOf("XGV_MP.SHP"), "xgv_mp"))
        assertEquals("xgv_mp.shp", LayerImport.findShp(realFolder, "XGV_MP"))
    }

    @Test fun ignoresTheFileExtensionInTheRequest() {
        assertEquals("roads.shp", LayerImport.findShp(realFolder, "roads"))
        assertEquals("roads.shp", LayerImport.findShp(realFolder, "roads.shp"))
        assertEquals("roads.shp", LayerImport.findShp(realFolder, "ROADS.SHP"))
    }

    @Test fun onlyShpFilesCount() {
        assertNull(LayerImport.findShp(listOf("track.dbf", "track.shx", "track.prj", "track.shp.xml"), "track"))
    }

    @Test fun numberedCopiesAreNotTheBaseLayer() {
        val files = listOf("xgv_mp (1).shp", "xgv_mp (2).shp")
        assertNull(LayerImport.findShp(files, "xgv_mp"))
        assertEquals("xgv_mp (1).shp", LayerImport.findShp(files, "xgv_mp (1)"))
    }

    @Test fun exactCaseWinsWhenTwoFilesDifferOnlyByCase() {
        val files = listOf("Roads.shp", "roads.shp")
        assertEquals("roads.shp", LayerImport.findShp(files, "roads"))
        assertEquals("Roads.shp", LayerImport.findShp(files, "Roads"))
    }

    @Test fun dotsInsideTheNameAreKept() {
        assertEquals("roads.v2.shp", LayerImport.findShp(listOf("roads.v2.shp", "roads.shp"), "roads.v2"))
    }

    @Test fun blankNameFindsNothing() {
        assertNull(LayerImport.findShp(realFolder, ""))
        assertNull(LayerImport.findShp(realFolder, "   "))
        assertNull(LayerImport.findShp(realFolder, ".shp"))
    }

    @Test fun everyLayerInTheFolderIsFoundByItsOwnName() {
        for (f in realFolder.filter { it.endsWith(".shp") }) {
            assertEquals(f, LayerImport.findShp(realFolder, LayerImport.stemOf(f)))
        }
    }
}
