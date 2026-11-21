package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShpDbfRoundTripTest {

    @Test
    fun dbfRoundTripsEmpty() {
        val dbf = ShpFormat.buildDbf(ByteArray(0), emptyList(), "Name", 10)
        assertEquals(0, ShpFormat.dbfHeader(dbf).numRecords)
        assertTrue(ShpFormat.readDbfRows(dbf).isEmpty())
    }

    @Test
    fun dbfRoundTripsSingleAndMulti() {
        val names = listOf("PT001", "a name with spaces", "x".repeat(15))
        val dbf = ShpFormat.buildDbf(ByteArray(0), names, "Name", 15)
        assertEquals(names.size, ShpFormat.dbfHeader(dbf).numRecords)
        val rows = ShpFormat.readDbfRows(dbf)
        assertEquals(names.size, rows.size)
        // max-length survives
        assertEquals("x".repeat(15), rows[2].values[0])
        // spaces: buildDbf filters? spaces are printable (code 32) so preserved, but read trims both ends.
        // "a name with spaces" has no leading/trailing spaces, so survives.
        assertEquals("PT001", rows[0].values[0])
        assertEquals("a name with spaces".take(15), rows[1].values[0])
    }

    @Test
    fun dbfFieldsRoundTripsMultipleFields() {
        val fields = listOf("Name" to 15, "TYPE" to 8, "NOTE" to 40)
        val rows = listOf(
            listOf("PT001", "TREE", "a note"),
            listOf("PT002", "SHRUB", "another note with spaces"),
        )
        val dbf = ShpFormat.buildDbfFields(fields, rows)
        val readRows = ShpFormat.readDbfRows(dbf)
        assertEquals(rows.size, readRows.size)
        val dbfH = ShpFormat.dbfHeader(dbf)
        assertEquals(fields.size, dbfH.fields.size)
        assertEquals("NAME", dbfH.fields[0].name)
        assertEquals("TYPE", dbfH.fields[1].name)
        assertEquals("NOTE", dbfH.fields[2].name)
        for (i in rows.indices) {
            assertEquals("PT00" + (i + 1), readRows[i].values[0].trim().take(5)) // sanity
        }
        // values round-trip (truncated to field length)
        assertEquals("PT001", readRows[0].values[0])
        assertEquals("TREE", readRows[0].values[1])
        assertEquals("a note", readRows[0].values[2])
        assertEquals("PT002", readRows[1].values[0])
        assertEquals("SHRUB", readRows[1].values[1])
    }

    @Test
    fun dbfHeaderCountsConsistent() {
        val fields = listOf("Name" to 15, "TYPE" to 8)
        val rows = listOf(listOf("A", "B"), listOf("C", "D"))
        val dbf = ShpFormat.buildDbfFields(fields, rows)
        val h = ShpFormat.dbfHeader(dbf)
        val expectedRecordLen = 1 + 15 + 8
        val expectedHeaderLen = 32 + 32 * fields.size + 1
        // Use raw reads
        val rawHeaderLen = (dbf[8].toInt() and 0xFF) or ((dbf[9].toInt() and 0xFF) shl 8)
        val rawRecordLen = (dbf[10].toInt() and 0xFF) or ((dbf[11].toInt() and 0xFF) shl 8)
        val rawNumRecords = (dbf[4].toInt() and 0xFF) or ((dbf[5].toInt() and 0xFF) shl 8) or
            ((dbf[6].toInt() and 0xFF) shl 16) or ((dbf[7].toInt() and 0xFF) shl 24)
        assertEquals(expectedHeaderLen, rawHeaderLen)
        assertEquals(expectedRecordLen, rawRecordLen)
        assertEquals(rows.size, rawNumRecords)
        assertEquals(rows.size, h.numRecords)
    }
}
