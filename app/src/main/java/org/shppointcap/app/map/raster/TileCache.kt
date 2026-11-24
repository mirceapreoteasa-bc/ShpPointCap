package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Byte-capped LRU tile cache keyed by "z/x/y". Total byte size never exceeds
 * the configured cap (evicts LRU over the cap).
 */
class TileCache(capBytes: Long) {
    private val cache = object : LruCache<String, Bitmap>(capBytes.toInt().coerceAtLeast(1)) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            val b = value.allocationByteCount
            return if (b > 0) b else value.width * value.height * 4
        }
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun remove(key: String) {
        cache.remove(key)
    }

    fun clear() {
        cache.evictAll()
    }

    fun containsKey(key: String): Boolean = cache.get(key) != null

    /** Number of entries currently held. */
    fun size(): Int = cache.snapshot().size

    /** Current total byte size held by the cache. */
    fun totalBytes(): Int = cache.size()

    /** Alias for totalBytes(). */
    fun totalSize(): Int = cache.size()
}
