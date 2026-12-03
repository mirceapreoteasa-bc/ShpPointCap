package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneCacheTest {
    private class Rig(var answer: Int? = 10) {
        var computeCalls = 0
        var whileComputing: (() -> Unit)? = null
        var onMain = true
        val queued = ArrayList<Runnable>()
        var refreshedCalls = 0
        val cache = ZoneCache(
            compute = { computeCalls++; whileComputing?.invoke(); answer },
            onMainThread = { onMain },
            background = { queued.add(it) },
            onRefreshed = { refreshedCalls++ },
        )
        fun runBackground() { val q = ArrayList(queued); queued.clear(); q.forEach { it.run() } }
    }

    @Test fun mainThreadNeverComputesItself() {
        val r = Rig()
        assertNull(r.cache.get())          // nothing known yet, answer comes later
        assertEquals(0, r.computeCalls)
        assertEquals(1, r.queued.size)
    }

    @Test fun backgroundRefreshFillsTheCacheThenItIsReused() {
        val r = Rig(answer = 9)
        r.cache.get()
        r.runBackground()
        assertEquals(1, r.computeCalls)
        assertEquals(1, r.refreshedCalls)
        repeat(50) { assertEquals(9, r.cache.get()) }
        assertEquals("no more lookups once remembered", 1, r.computeCalls)
        assertTrue(r.queued.isEmpty())
    }

    @Test fun repeatedMainThreadAskingQueuesOnlyOneRefresh() {
        val r = Rig()
        repeat(20) { r.cache.get() }
        assertEquals(1, r.queued.size)
    }

    @Test fun invalidateKeepsLastAnswerUntilRefreshed() {
        val r = Rig(answer = 10)
        r.cache.get(); r.runBackground()
        r.answer = 11
        r.cache.invalidate()
        assertEquals("last known answer is still served", 10, r.cache.get())
        assertEquals(1, r.queued.size)
        r.runBackground()
        assertEquals(11, r.cache.get())
    }

    @Test fun exactAskWaitsForAFreshAnswer() {
        val r = Rig(answer = 10)
        r.cache.get(); r.runBackground()
        r.answer = 8
        r.cache.invalidate()
        assertEquals(8, r.cache.get(exact = true))
        assertEquals(2, r.computeCalls)
        assertTrue(r.queued.isEmpty())
    }

    @Test fun workerThreadsComputeDirectly() {
        val r = Rig(answer = 7)
        r.onMain = false
        assertEquals(7, r.cache.get())
        assertEquals(1, r.computeCalls)
        assertTrue(r.queued.isEmpty())
    }

    @Test fun changeDuringALookupTriggersAnotherLookup() {
        val r = Rig(answer = 10)
        r.cache.get()                                  // queues a refresh
        var once = true
        r.whileComputing = {                           // the folder changes mid-lookup
            if (once) { once = false; r.answer = 12; r.cache.invalidate() }
        }
        r.runBackground()
        assertEquals("that lookup may have missed the change", 1, r.computeCalls)
        r.cache.get()                                  // so the cache asks again
        assertEquals(1, r.queued.size)
        r.runBackground()
        assertEquals(2, r.computeCalls)
        assertEquals(12, r.cache.get())
        assertTrue(r.queued.isEmpty())
    }

    @Test fun unknownAnswerIsRememberedToo() {
        val r = Rig(answer = null)
        r.cache.get(); r.runBackground()
        assertNull(r.cache.get())
        assertEquals("a layer-less folder is not re-listed every second", 1, r.computeCalls)
    }

    @Test fun refusedBackgroundJobCanBeRetried() {
        var refuse = true
        var runs = 0
        val cache = ZoneCache(
            compute = { runs++; 10 },
            onMainThread = { true },
            background = { if (refuse) throw java.util.concurrent.RejectedExecutionException() else it.run() },
        )
        assertNull(cache.get())
        refuse = false
        cache.get()
        assertEquals(1, runs)
    }
}
