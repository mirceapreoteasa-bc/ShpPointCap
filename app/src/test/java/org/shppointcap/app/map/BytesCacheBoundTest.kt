package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BytesCacheBoundTest {
    @Test
    fun evictionKeepsTotalWithinBudget() {
        val cache = BytesCache(100)
        cache.put("a", ByteArray(60))
        cache.put("b", ByteArray(60))
        assertFalse(cache.containsKey("a"))
        assertTrue(cache.containsKey("b"))
        assertTrue(cache.totalBytes() <= 100)
    }

    @Test
    fun singleOversizedEntryRetained() {
        val cache = BytesCache(100)
        cache.put("big", ByteArray(200))
        assertTrue(cache.containsKey("big"))
        assertEquals(200L, cache.totalBytes())
    }

    @Test
    fun clearEmpties() {
        val cache = BytesCache(100)
        cache.put("a", ByteArray(10))
        cache.clear()
        assertEquals(0, cache.size())
        assertEquals(0L, cache.totalBytes())
        assertFalse(cache.containsKey("a"))
    }

    @Test
    fun lruEvictionOrder() {
        val cache = BytesCache(100)
        cache.put("a", ByteArray(40))
        cache.put("b", ByteArray(40))
        cache.get("a") // touch a, making b LRU
        cache.put("c", ByteArray(40)) // total 120 -> evict b
        assertFalse(cache.containsKey("b"))
        assertTrue(cache.containsKey("a"))
        assertTrue(cache.containsKey("c"))
    }
}
