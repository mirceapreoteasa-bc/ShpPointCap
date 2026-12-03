package org.shppointcap.app.map

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityManifestTest {

    @Test
    fun sha256KnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            IntegrityManifest.sha256("abc".toByteArray()),
        )
    }

    @Test
    fun buildProducesValidJson() {
        val json = IntegrityManifest.build(listOf("b.txt", "a.txt")) { name ->
            name.toByteArray()
        }
        val root = JSONObject(json)
        val files = root.getJSONObject("files")
        assertEquals(2, files.length())
        val a = files.getJSONObject("a.txt")
        assertEquals(IntegrityManifest.sha256("a.txt".toByteArray()), a.getString("sha256"))
        assertEquals("a.txt".toByteArray().size, a.getInt("size"))
        assertTrue(root.has("generated"))
    }

    @Test
    fun buildSkipsUnreadable() {
        val json = IntegrityManifest.build(listOf("ok.txt", "bad.txt")) { name ->
            if (name == "bad.txt") null else name.toByteArray()
        }
        val files = JSONObject(json).getJSONObject("files")
        assertEquals(1, files.length())
        assertTrue(files.has("ok.txt"))
        assertTrue(!files.has("bad.txt"))
    }

    private fun patterned(n: Int) = ByteArray(n) { ((it * 37 + 11) and 0xFF).toByte() }

    @Test
    fun hashStreamMatchesWholeFileHashAcrossChunkBoundaries() {
        for (size in listOf(0, 1, 65535, 65536, 65537, 300_001)) {
            val data = patterned(size)
            val (sha, n) = IntegrityManifest.hashStream(java.io.ByteArrayInputStream(data))
            assertEquals("size $size", IntegrityManifest.sha256(data), sha)
            assertEquals(size.toLong(), n)
        }
    }

    @Test
    fun streamingManifestHasTheSameFilesAsTheWholeFileOne() {
        val data = mapOf("a.shp" to patterned(200_000), "b.dbf" to patterned(10), "c.prj" to ByteArray(0))
        val whole = JSONObject(IntegrityManifest.build(data.keys.toList()) { data[it] }).getJSONObject("files")
        val streamed = JSONObject(
            IntegrityManifest.buildStreaming(data.keys.toList(), { java.io.ByteArrayInputStream(data[it]!!) }),
        ).getJSONObject("files")
        assertEquals(whole.toString(), streamed.toString())
    }

    @Test
    fun streamingManifestCountsFilesInSortedOrderAndSkipsUnreadable() {
        val told = ArrayList<Triple<Int, Int, String>>()
        val json = IntegrityManifest.buildStreaming(
            listOf("c.txt", "a.txt", "bad.txt", "b.txt"),
            { if (it == "bad.txt") null else java.io.ByteArrayInputStream(it.toByteArray()) },
            onFile = { i, n, name -> told += Triple(i, n, name) },
        )
        assertEquals(listOf("a.txt", "b.txt", "bad.txt", "c.txt"), told.map { it.third })
        assertEquals(listOf(1, 2, 3, 4), told.map { it.first })
        assertTrue(told.all { it.second == 4 })
        val files = JSONObject(json).getJSONObject("files")
        assertEquals(3, files.length())
        assertTrue(!files.has("bad.txt"))
    }

    @Test
    fun streamingManifestSurvivesAFileThatFailsMidRead() {
        val json = IntegrityManifest.buildStreaming(
            listOf("ok.txt", "dies.txt"),
            {
                if (it == "dies.txt") object : java.io.InputStream() {
                    override fun read(): Int = throw java.io.IOException("card pulled")
                    override fun read(b: ByteArray): Int = throw java.io.IOException("card pulled")
                } else java.io.ByteArrayInputStream(it.toByteArray())
            },
        )
        val files = JSONObject(json).getJSONObject("files")
        assertTrue(files.has("ok.txt"))
        assertTrue(!files.has("dies.txt"))
    }

    @Test
    fun aHugeFileIsHashedInSmallPieces() {
        // 300 MB generated on the fly; nothing keeps it, so this passes only if
        // hashing never needs the whole file in memory.
        val size = 300L * 1024 * 1024
        val src = object : java.io.InputStream() {
            var pos = 0L
            var biggestRead = 0
            override fun read(): Int = if (pos < size) 7 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= size) return -1
                val n = minOf(len.toLong(), size - pos).toInt()
                biggestRead = maxOf(biggestRead, len)
                pos += n
                return n
            }
        }
        val (_, n) = IntegrityManifest.hashStream(src)
        assertEquals(size, n)
        assertTrue("asked for ${src.biggestRead} bytes at once", src.biggestRead <= 64 * 1024)
    }
}
