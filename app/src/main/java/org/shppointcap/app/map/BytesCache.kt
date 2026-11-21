package org.shppointcap.app.map

/**
 * Bounded LRU cache of raw file bytes keyed to a total-byte budget (D-04).
 * Evicts least-recently-used entries when the budget is exceeded, but never
 * removes the single remaining entry even if it alone exceeds the budget.
 */
class BytesCache(private val budgetBytes: Long) {
    private val map = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var total: Long = 0L

    @Synchronized
    fun get(key: String): ByteArray? = map[key]

    @Synchronized
    fun put(key: String, value: ByteArray) {
        val previous = map.put(key, value)
        if (previous != null) total -= previous.size.toLong()
        total += value.size.toLong()
        evict()
    }

    @Synchronized
    fun remove(key: String) {
        val previous = map.remove(key)
        if (previous != null) total -= previous.size.toLong()
    }

    @Synchronized
    fun clear() {
        map.clear()
        total = 0L
    }

    @Synchronized
    fun containsKey(key: String): Boolean = map.containsKey(key)

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun totalBytes(): Long = total

    private fun evict() {
        val iterator = map.entries.iterator()
        while (map.size > 1 && total > budgetBytes && iterator.hasNext()) {
            val entry = iterator.next()
            total -= entry.value.size.toLong()
            iterator.remove()
        }
    }
}
