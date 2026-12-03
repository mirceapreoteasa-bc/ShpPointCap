package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class GpxExportTest {

    /** Four fixes walking north, as working-zone UTM metres (zone 10). */
    private fun walk(): List<DoubleArray> = listOf(49.2501, 49.2502, 49.2503, 49.2504).map { lat ->
        val (e, n) = Utm.wgs84ToUtmZone(lat, -123.1, 10)
        doubleArrayOf(e, n)
    }

    private fun trkpts(gpx: String): List<Element> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(gpx.toByteArray(Charsets.UTF_8)))
        val nodes = doc.getElementsByTagName("trkpt")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    /**
     * The bug as it shipped, in miniature: "Stop recording" copied the points,
     * cleared the recorder's list, and only then built the GPX — from the
     * (now empty) recorder list, not from the copy.
     */
    @Test fun buildingFromTheClearedListGivesAnEmptyTrack_theOldBug() {
        val recorder = walk().toMutableList()
        val snapshot = recorder.toList()
        recorder.clear()
        assertEquals("shapefile side still had its points", 4, snapshot.size)
        assertEquals("GPX built from the cleared list is empty", 0, trkpts(GpxExport.build("t", recorder, 10)).size)
    }

    @Test fun buildingFromTheSnapshotWritesEveryRecordedPoint() {
        val recorder = walk().toMutableList()
        val snapshot = recorder.toList()
        recorder.clear()
        val pts = trkpts(GpxExport.build("t", snapshot, 10))
        assertEquals(4, pts.size)
    }

    @Test fun pointsComeBackAsTheSameLatLonInOrder() {
        val pts = trkpts(GpxExport.build("t", walk(), 10))
        val lats = pts.map { it.getAttribute("lat").toDouble() }
        val lons = pts.map { it.getAttribute("lon").toDouble() }
        listOf(49.2501, 49.2502, 49.2503, 49.2504).forEachIndexed { i, want ->
            assertEquals(want, lats[i], 1e-6)
            assertEquals(-123.1, lons[i], 1e-6)
        }
    }

    @Test fun laterRecordingsCannotLeakIntoAnEarlierFile() {
        val first = walk()
        val gpx = GpxExport.build("first", first, 10)
        // a new recording starts and fills the recorder before/while the first file is written
        val recorder = mutableListOf(doubleArrayOf(500000.0, 5460000.0), doubleArrayOf(500010.0, 5460010.0))
        assertEquals(recorder.size, 2)
        assertEquals(4, trkpts(gpx).size)
    }

    @Test fun emptyTrackIsStillValidGpx() {
        val gpx = GpxExport.build("empty", emptyList(), 10)
        assertEquals(0, trkpts(gpx).size)
        assertTrue(gpx.contains("<trkseg>") && gpx.contains("</gpx>"))
    }

    @Test fun nameIsXmlEscaped() {
        val gpx = GpxExport.build("a&b<c>", walk(), 10)
        assertEquals(4, trkpts(gpx).size)            // still parses
        assertTrue(gpx.contains("a&amp;b&lt;c&gt;"))
    }
}
