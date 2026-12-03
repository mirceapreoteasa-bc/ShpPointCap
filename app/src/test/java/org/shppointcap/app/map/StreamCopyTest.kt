package org.shppointcap.app.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class StreamCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun bytes(n: Int, seed: Int = 7): ByteArray =
        ByteArray(n) { ((it * 31 + seed) and 0xFF).toByte() }

    /** A stream that hands out at most [max] bytes per read, like a slow provider. */
    private class Trickle(private val data: ByteArray, private val max: Int) : InputStream() {
        private var pos = 0
        override fun read(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= data.size) return -1
            val n = minOf(len, max, data.size - pos)
            System.arraycopy(data, pos, b, off, n)
            pos += n
            return n
        }
    }

    @Test fun pumpCopiesEveryByteAndReportsProgress() {
        val src = bytes(200_000)
        val out = ByteArrayOutputStream()
        val seen = mutableListOf<Long>()
        val n = StreamCopy.pump(ByteArrayInputStream(src), out) { seen.add(it) }
        assertEquals(200_000L, n)
        assertArrayEquals(src, out.toByteArray())
        assertTrue(seen.size > 1)
        assertEquals(200_000L, seen.last())
        assertEquals(seen.sorted(), seen)
    }

    @Test fun pumpHandlesEmptyInput() {
        val out = ByteArrayOutputStream()
        assertEquals(0L, StreamCopy.pump(ByteArrayInputStream(ByteArray(0)), out))
        assertEquals(0, out.size())
    }

    @Test fun sameContentTrueForEqualEvenWithShortReads() {
        val a = bytes(150_000)
        assertTrue(StreamCopy.sameContent(ByteArrayInputStream(a), Trickle(a.copyOf(), 1000)))
    }

    @Test fun sameContentFalseForOneChangedByte() {
        val a = bytes(150_000)
        val b = a.copyOf().also { it[120_000] = (it[120_000] + 1).toByte() }
        assertFalse(StreamCopy.sameContent(ByteArrayInputStream(a), ByteArrayInputStream(b)))
    }

    @Test fun sameContentFalseForDifferentLength() {
        val a = bytes(70_000)
        assertFalse(StreamCopy.sameContent(ByteArrayInputStream(a), ByteArrayInputStream(a.copyOf(70_001))))
        assertFalse(StreamCopy.sameContent(ByteArrayInputStream(a.copyOf(65_536)), ByteArrayInputStream(a)))
    }

    @Test fun countBytesCountsEverything() {
        assertEquals(123_456L, StreamCopy.countBytes(Trickle(bytes(123_456), 4096)))
    }

    @Test fun fileMapDirCopyInCreatesAndReplaces() {
        val dir = FileMapDir(tmp.newFolder("layers"))
        val first = bytes(90_000, 1)
        assertTrue(dir.copyIn("roads.shp", ByteArrayInputStream(first)))
        assertEquals(90_000L, dir.fileSize("roads.shp"))
        assertArrayEquals(first, dir.openRead("roads.shp")!!.use { it.readBytes() })

        val second = bytes(40_000, 2)
        var last = 0L
        assertTrue(dir.copyIn("roads.shp", ByteArrayInputStream(second)) { last = it })
        assertEquals(40_000L, last)
        assertArrayEquals(second, dir.openRead("roads.shp")!!.use { it.readBytes() })
        // the working copy never lingers in the folder
        assertEquals(listOf("roads.shp"), dir.listFiles())
    }

    @Test fun fileMapDirCopyInDropsStaleCache() {
        val dir = FileMapDir(tmp.newFolder("layers2"))
        dir.createFile("a.dbf", bytes(10, 1))
        assertEquals(10, dir.readFile("a.dbf")!!.size)
        assertTrue(dir.copyIn("a.dbf", ByteArrayInputStream(bytes(25, 2))))
        assertEquals(25, dir.readFile("a.dbf")!!.size)
    }

    @Test fun fileMapDirCopyInFailureLeavesNoPartialFile() {
        val dir = FileMapDir(tmp.newFolder("layers3"))
        val broken = object : InputStream() {
            private var sent = 0
            override fun read(): Int = throw java.io.IOException("card pulled")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (sent > 0) throw java.io.IOException("card pulled")
                sent = 1
                return 1000.also { for (i in 0 until it) b[off + i] = 1 }
            }
        }
        assertFalse(dir.copyIn("bad.shp", broken))
        assertTrue(dir.listFiles().isEmpty())
        assertNull(dir.openRead("bad.shp"))
        assertEquals(-1L, dir.fileSize("bad.shp"))
    }

    private fun generated(size: Long) = object : InputStream() {
        private var pos = 0L
        override fun read(): Int = if (pos < size) ((pos++ * 13) and 0xFF).toInt() else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= size) return -1
            val n = minOf(len.toLong(), size - pos).toInt()
            for (i in 0 until n) b[off + i] = (((pos + i) * 13) and 0xFF).toByte()
            pos += n
            return n
        }
    }

    @Test fun twentyMegabyteLayerMovesInPiecesNoBiggerThanTheChunk() {
        // The 20 MB source is generated on the fly and the sink keeps nothing,
        // so this only passes if the copy handles it a small piece at a time.
        val size = 20L * 1024 * 1024
        var biggestPiece = 0
        var total = 0L
        val sink = object : java.io.OutputStream() {
            override fun write(b: Int) { total++ }
            override fun write(b: ByteArray, off: Int, len: Int) {
                biggestPiece = maxOf(biggestPiece, len)
                total += len
            }
        }
        assertEquals(size, StreamCopy.pump(generated(size), sink))
        assertEquals(size, total)
        assertTrue("largest piece was $biggestPiece", biggestPiece <= StreamCopy.CHUNK)
    }

    @Test fun twentyMegabyteLayerCopiesIntoAFolderIntact() {
        val size = 20L * 1024 * 1024
        val dir = FileMapDir(tmp.newFolder("big"))
        assertTrue(dir.copyIn("delineation.shp", generated(size)))
        assertEquals(size, dir.fileSize("delineation.shp"))
        // compare the stored file with a fresh copy of the same pattern, chunk by chunk
        val stored = File(tmp.root, "big/delineation.shp")
        assertTrue(stored.inputStream().use { StreamCopy.sameContent(it, generated(size)) })
        assertEquals(listOf("delineation.shp"), dir.listFiles())
    }
}
