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
}
