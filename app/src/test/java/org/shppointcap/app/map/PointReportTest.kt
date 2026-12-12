package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PointReportTest {

    private val utm10 = """PROJCS["NAD_1983_UTM_Zone_10N",GEOGCS["GCS_North_American_1983",DATUM["D_North_American_1983",SPHEROID["GRS_1980",6378137.0,298.257222101]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["False_Easting",500000.0],PARAMETER["Central_Meridian",-123.0],UNIT["Meter",1.0]]"""
    private val wgs84 = """GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137.0,298.257223563]],PRIMEM["Greenwich",0.0],UNIT["Degree",0.0174532925199433]]"""

    private fun lines(text: String) = text.lines()

    @Test fun utmLayerListsNameXYZoneByTheNamingField() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(356138.147, 5671939.985), doubleArrayOf(355963.659, 5671978.035)))
        val dbf = ShpFormat.buildDbfFields(listOf(ShpFormat.DbfField("GCALL_ID", 'C', 10, 0), ShpFormat.DbfField("ELEV", 'N', 8, 1)),
            listOf(listOf("054", "538.0"), listOf("053", "563.0")))
        val r = PointReport.build("XGV_MP.shp", shp, dbf, utm10, "2026-12-12 11:40")
        assertEquals(2, r.points)
        assertTrue(r.text, r.text.contains("Point layer report: XGV_MP.shp"))
        assertTrue(r.text, r.text.contains("Coordinate system: UTM zone 10N, metres"))
        assertTrue(r.text, r.text.contains("Naming field: GCALL_ID"))
        assertTrue(r.text, r.text.contains("Z: from the ELEV field"))
        val row = lines(r.text).first { it.startsWith("1 ") }
        assertTrue(row, row.contains("054") && row.contains("356138.147") && row.contains("5671939.985") &&
            row.contains("538.0") && row.trimEnd().endsWith("10N"))
        // a UTM layer needs no extra UTM columns
        assertTrue(!r.text.contains("UTM E"))
    }

    @Test fun wgs84PointsLayerGetsUtmColumns() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(-122.8, 49.2)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf("motel_2027")))
        val r = PointReport.build("POINTS.shp", shp, dbf, wgs84, "now")
        assertTrue(r.text, r.text.contains("WGS84 latitude / longitude, degrees"))
        assertTrue(r.text, r.text.contains("UTM E"))
        val row = lines(r.text).first { it.startsWith("1 ") }
        assertTrue(row, row.contains("motel_2027") && row.contains("-122.80000000") && row.contains("49.20000000") && row.contains("10N"))
        val (e, n) = Utm.wgs84ToUtmZone(49.2, -122.8, 10)
        assertTrue(row, row.contains(String.format(java.util.Locale.ROOT, "%.3f", e)))
        assertTrue(row, row.contains(String.format(java.util.Locale.ROOT, "%.3f", n)))
        assertTrue(r.text, r.text.contains("Z: not stored in this layer"))
    }

    @Test fun deletedRecordsAreLeftOutAndCounted() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5500000.0), doubleArrayOf(500001.0, 5500001.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("NAME" to 10), listOf(listOf("A"), listOf("B")))
        val hdr = ByteBuffer.wrap(dbf).order(ByteOrder.LITTLE_ENDIAN).getShort(8).toInt()
        val recLen = ByteBuffer.wrap(dbf).order(ByteOrder.LITTLE_ENDIAN).getShort(10).toInt()
        dbf[hdr + recLen] = '*'.code.toByte() // second record deleted
        val r = PointReport.build("xgv_a.shp", shp, dbf, utm10, "now")
        assertEquals(1, r.points)
        assertEquals(1, r.deleted)
        assertTrue(r.text, r.text.contains("1 deleted record left out"))
    }

    @Test fun noPrjSaysAssumed() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(500000.0, 5500000.0)))
        val r = PointReport.build("xgv_b.shp", shp, null, null, "now")
        assertTrue(r.text, r.text.contains("(no .prj: the app assumes this)"))
        assertTrue(r.text, r.text.contains("Naming field: (no .dbf"))
        assertTrue(r.text, lines(r.text).any { it.startsWith("1 ") && it.contains("(blank)") })
    }

    @Test fun pointZIsReadFromTheShapes() {
        // one POINTZ record: x, y, z, m
        val content = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(ShpFormat.TYPE_POINTZ).putDouble(500000.0).putDouble(5500000.0).putDouble(123.4).array()
        val total = 100 + 8 + content.size
        val shp = ByteBuffer.allocate(total)
        shp.order(ByteOrder.BIG_ENDIAN).putInt(0, 9994).putInt(24, total / 2)
        shp.order(ByteOrder.LITTLE_ENDIAN).putInt(28, 1000).putInt(32, ShpFormat.TYPE_POINTZ)
        shp.order(ByteOrder.BIG_ENDIAN).putInt(100, 1).putInt(104, content.size / 2)
        System.arraycopy(content, 0, shp.array(), 108, content.size)
        assertEquals(123.4, PointReport.pointZ(shp.array())[0]!!, 1e-9)
        val r = PointReport.build("xgv_z.shp", shp.array(), null, utm10, "now")
        assertTrue(r.text, r.text.contains("Z: from the shapes (PointZ)"))
        assertTrue(r.text, lines(r.text).any { it.startsWith("1 ") && it.contains("123.4") })
    }

    @Test fun namingFieldFollowsTheApp() {
        val f = listOf(ShpFormat.DbfField("ID", 'N', 5, 0), ShpFormat.DbfField("Name", 'C', 15, 0))
        assertEquals("Name", PointReport.namingField("POINTS", f))
        assertEquals("ID", PointReport.namingField("XGV_MP", f))
    }
}
