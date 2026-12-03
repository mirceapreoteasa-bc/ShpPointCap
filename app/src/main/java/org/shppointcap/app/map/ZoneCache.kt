package org.shppointcap.app.map

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Remembers one expensive answer (the first layer's UTM zone) so the main
 * thread never rebuilds it from a cold folder listing.
 *
 * - [invalidate] marks the answer out of date (folder switched, layer added or
 *   edited). It does not discard it.
 * - [get] on the main thread never waits: when out of date it starts a refresh
 *   in the background and returns the last known answer meanwhile.
 * - [get] with `exact = true`, or from any other thread, waits for a fresh
 *   answer. Use that where the zone decides which coordinates get written.
 */
class ZoneCache(
    private val compute: () -> Int?,
    private val onMainThread: () -> Boolean,
    private val background: (Runnable) -> Unit,
    private val onRefreshed: () -> Unit = {},
) {
    private val generation = AtomicInteger(0)
    @Volatile private var doneGeneration = -1
    @Volatile private var value: Int? = null
    private val refreshing = AtomicBoolean(false)

    fun invalidate() {
        generation.incrementAndGet()
    }

    fun get(exact: Boolean = false): Int? {
        if (doneGeneration != generation.get()) {
            if (exact || !onMainThread()) refreshNow() else scheduleRefresh()
        }
        return value
    }

    /** Recompute here and now (callers are on a worker thread, or need the exact answer). */
    fun refreshNow() {
        val g = generation.get()
        value = compute()
        doneGeneration = g
    }

    private fun scheduleRefresh() {
        if (!refreshing.compareAndSet(false, true)) return
        try {
            background(Runnable {
                try {
                    refreshNow()
                    onRefreshed()
                } finally {
                    refreshing.set(false)
                }
            })
        } catch (e: Exception) {
            refreshing.set(false)
        }
    }
}
