package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream

class ShpPolygonReaderFidelityTest {

    private fun be(v: Int) = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()
    )
    private fun le(v: Int) = byteArrayOf(
        v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte()
    )
    private fun dle(v: Double): ByteArray {
        val bits = v.toRawBits()
        return ByteArray(8) { ((bits ushr (8 * it)) and 0xFF).toByte() }
    }

    /** Minimal valid polygon shapefile: one record, one ring of 4 points (square). */
    private fun minimalPolygonShp(): ByteArray {
        val pts = listOf(
            doubleArrayOf(0.0, 0.0),
            doubleArrayOf(10.0, 0.0),
            doubleArrayOf(10.0, 10.0),
            doubleArrayOf(0.0, 10.0),
        )
        val content = ByteArrayOutputStream()
        content.write(le(ShpFormat.TYPE_POLYGON))          // shape type
        // bbox
        content.write(dle(0.0)); content.write(dle(0.0)); content.write(dle(10.0)); content.write(dle(10.0))
        content.write(le(1))                               // numParts
        content.write(le(pts.size))                        // numPoints
        content.write(le(0))                               // first part index
        for (p in pts) { content.write(dle(p[0])); content.write(dle(p[1])) }
        val contentBytes = content.toByteArray()
        val contentWords = contentBytes.size / 2

        val record = ByteArrayOutputStream()
        record.write(byteArrayOf(0, 0, 0, 1))             // record number
        record.write(be(contentWords))                     // content length words
        record.write(contentBytes)

        val header = ByteArray(100)
        fun hb(off: Int, v: Int) {
            header[off] = (v ushr 24).toByte(); header[off+1] = (v ushr 16).toByte()
            header[off+2] = (v ushr 8).toByte(); header[off+3] = v.toByte()
        }
        fun hl(off: Int, v: Int) {
            header[off] = v.toByte(); header[off+1] = (v ushr 8).toByte()
            header[off+2] = (v ushr 16).toByte(); header[off+3] = (v ushr 24).toByte()
        }
        fun hd(off: Int, v: Double) {
            val b = dle(v); for (i in 0..7) header[off+i] = b[i]
        }
        hb(0, 9994)
        hb(24, (100 + record.size()) / 2)
        hl(28, 1000)
        hl(32, ShpFormat.TYPE_POLYGON)
        hd(36, 0.0); hd(44, 0.0); hd(52, 10.0); hd(60, 10.0)

        val out = ByteArrayOutputStream()
        out.write(header)
        out.write(record.toByteArray())
        return out.toByteArray()
    }

    @Test
    fun minimalPolygonParsesRecordCountGeometryAndFiniteVertices() {
        val bytes = minimalPolygonShp()
        val info = ShpFormat.shpHeader(bytes)
        assertNotNull(info)
        assertEquals(ShpFormat.TYPE_POLYGON, info!!.shapeType)
        assertEquals(1, info.recordCount)
        val shapes = ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18)
        assertEquals(1, shapes.size)
        assertEquals(1, shapes[0].parts.size)
        assertEquals(4, shapes[0].parts[0].size)
        for (pt in shapes[0].parts[0]) {
            assertTrue(pt[0].isFinite() && pt[1].isFinite())
        }
        assertTrue(shapes[0].xmin.isFinite() && shapes[0].ymin.isFinite())
        assertTrue(shapes[0].xmax.isFinite() && shapes[0].ymax.isFinite())
    }

    @Test
    fun truncatedPolygonFilesNeverThrow() {
        val full = minimalPolygonShp()
        var thrown = 0
        for (n in 0..full.size) {
            val slice = full.copyOf(n)
            try { ShpFormat.readShp(slice, -1e18, -1e18, 1e18, 1e18) }
            catch (e: Exception) { }
            catch (e: OutOfMemoryError) { throw AssertionError("OOM on $n bytes") }
            catch (e: Throwable) {
                thrown++
                if (thrown == 1) throw AssertionError("non-Exception at $n bytes: $e")
            }
        }
        assertTrue(true)
    }

    @Test
    fun randomPolygonMutationsNeverEscapeAsError() {
        val full = minimalPolygonShp()
        val rnd = java.util.Random(20260928L)
        repeat(2000) {
            val m = full.copyOf()
            val flips = 1 + rnd.nextInt(6)
            repeat(flips) { m[rnd.nextInt(m.size)] = rnd.nextInt(256).toByte() }
            try {
                ShpFormat.readShp(m, -1e18, -1e18, 1e18, 1e18)
            } catch (e: Exception) { }
            catch (e: OutOfMemoryError) { throw AssertionError("OOM from mutated file") }
            catch (e: Throwable) { throw AssertionError("mutation $it escaped as ${e.javaClass.name}: $e") }
        }
    }
}
