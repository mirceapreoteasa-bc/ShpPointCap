package org.gcap.core

import net.jqwik.api.*
import org.junit.jupiter.api.Assertions.*
import java.io.ByteArrayOutputStream

class ShpWriterFuzzTest {

    @Provide
    fun finiteCoords(): Arbitrary<List<DoubleArray>> {
        val point = Combinators.combine(
            Arbitraries.doubles().between(-1e6, 1e6),
            Arbitraries.doubles().between(-1e6, 1e6),
        ).`as` { x, y -> doubleArrayOf(x, y) }
        return point.list().ofMinSize(0).ofMaxSize(50)
    }

    @Provide
    fun parts(): Arbitrary<List<List<DoubleArray>>> {
        val point = Combinators.combine(
            Arbitraries.doubles().between(-1e6, 1e6),
            Arbitraries.doubles().between(-1e6, 1e6),
        ).`as` { x, y -> doubleArrayOf(x, y) }
        val part = point.list().ofMinSize(0).ofMaxSize(20)
        return part.list().ofMinSize(0).ofMaxSize(10)
    }

    @Provide
    fun names(): Arbitrary<List<String>> {
        return Arbitraries.strings().alpha().numeric().ofMaxLength(15)
            .list().ofMinSize(0).ofMaxSize(20)
    }

    @Provide
    fun fieldsAndRows(): Arbitrary<Pair<List<Pair<String, Int>>, List<List<String>>>> {
        val nameArb = Arbitraries.strings().withChars(*"ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()).ofMinLength(1).ofMaxLength(10)
        val lenArb = Arbitraries.integers().between(1, 20)
        val fieldArb = Combinators.combine(nameArb, lenArb).`as` { n, l -> n to l }
        val fieldsArb = fieldArb.list().ofMinSize(1).ofMaxSize(4)
        return fieldsArb.flatMap { fields ->
            val valueArb = Arbitraries.strings().withChars(*"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray()).ofMaxLength(20)
            val rowArb = valueArb.list().ofSize(fields.size)
            val rowsArb = rowArb.list().ofMinSize(0).ofMaxSize(10)
            rowsArb.map { rows -> fields to rows }
        }
    }

    @Property(tries = 200)
    fun pointWriterRoundTripsCountAndFinite(@ForAll("finiteCoords") coords: List<DoubleArray>) {
        val shp = ShpFormat.buildPointShp(coords)
        val info = ShpFormat.shpHeader(shp)
        assertNotNull(info)
        assertEquals(coords.size, info!!.recordCount)
        val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
        assertEquals(coords.size, shapes.size)
        for (i in coords.indices) {
            assertEquals(coords[i][0], shapes[i].parts[0][0][0], 1e-9)
            assertEquals(coords[i][1], shapes[i].parts[0][0][1], 1e-9)
            assertTrue(shapes[i].parts[0][0][0].isFinite())
            assertTrue(shapes[i].parts[0][0][1].isFinite())
        }
    }

    @Property(tries = 200)
    fun polylineWriterNeverCrashesAndDropsShortParts(@ForAll("parts") parts: List<List<DoubleArray>>) {
        val shp = ShpFormat.buildPolylineShp(parts)
        val keepCount = parts.count { it.size >= 2 }
        val info = ShpFormat.shpHeader(shp)
        assertEquals(keepCount, info?.recordCount ?: 0)
        val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
        assertEquals(keepCount, shapes.size)
        for (s in shapes) {
            for (part in s.parts) for (pt in part) {
                assertTrue(pt[0].isFinite() && pt[1].isFinite())
            }
            assertTrue(s.xmin.isFinite() && s.ymin.isFinite() && s.xmax.isFinite() && s.ymax.isFinite())
        }
    }

    @Property(tries = 200)
    fun dbfWriterRoundTripsNames(@ForAll("names") names: List<String>) {
        val bytes = ShpFormat.buildDbf(ByteArray(0), names, "Name", 15)
        val info = ShpFormat.dbfHeader(bytes)
        assertEquals(names.size, info.numRecords)
        val rows = ShpFormat.readDbfRows(bytes)
        assertEquals(names.size, rows.size)
        for (i in names.indices) {
            assertEquals(names[i].take(15), rows[i].values[0])
        }
    }

    @Property(tries = 200)
    fun dbfFieldsWriterRoundTrips(@ForAll("fieldsAndRows") case: Pair<List<Pair<String, Int>>, List<List<String>>>) {
        val (fields, rows) = case
        val bytes = ShpFormat.buildDbfFields(fields, rows)
        val dbf = ShpFormat.dbfHeader(bytes)
        assertEquals(rows.size, dbf.numRecords)
        assertEquals(fields.size, dbf.fields.size)
        val readRows = ShpFormat.readDbfRows(bytes)
        assertEquals(rows.size, readRows.size)
        for (j in fields.indices) {
            val expectedName = fields[j].first.uppercase().filter { it.code in 32..126 }.take(10).trim()
            assertEquals(expectedName, dbf.fields[j].name)
        }
        for (i in rows.indices) {
            for (j in fields.indices) {
                val len = fields[j].second
                val raw = rows[i].getOrNull(j).orEmpty()
                val cleaned = raw.map { if (it.code in 32..126) it else '?' }.joinToString("").take(len)
                assertEquals(cleaned.trim(), readRows[i].values[j])
            }
        }
    }

    @Property(tries = 200)
    fun lyingCountsDoNotCrashOnRead(@ForAll("finiteCoords") coords: List<DoubleArray>) {
        val shp = ShpFormat.buildPointShp(coords)
        val dbf = ShpFormat.buildDbf(ByteArray(0), coords.map { "p" }, "Name", 10)
        val patched = dbf.copyOf()
        val v = 1_000_000
        patched[4] = (v and 0xFF).toByte()
        patched[5] = ((v ushr 8) and 0xFF).toByte()
        patched[6] = ((v ushr 16) and 0xFF).toByte()
        patched[7] = ((v ushr 24) and 0xFF).toByte()
        val rows = ShpFormat.readDbfRows(patched)
        assertTrue(rows.size <= coords.size + 1)
        val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
        assertEquals(coords.size, shapes.size)
    }
}
