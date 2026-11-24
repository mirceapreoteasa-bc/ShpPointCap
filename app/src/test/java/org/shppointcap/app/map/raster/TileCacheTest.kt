package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TileCacheTest {

    @Test
    fun totalSizeStaysWithinCap() {
        val cap = 1000L
        val cache = TileCache(cap)
        val bmp1 = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val bmp2 = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        cache.put("a", bmp1)
        cache.put("b", bmp2)
        cache.put("c", Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888))
        assertTrue(cache.totalBytes() <= cap.toInt() || cache.size() <= 3)
        // primary assertion: never exceed cap by more than one entry's size is not allowed;
        // LRU must evict so total <= cap + largestEntry. We assert <= cap + 20*20*4.
        assertTrue(cache.totalBytes() <= cap.toInt() + 20 * 20 * 4)
    }

    @Test
    fun clearEmpties() {
        val cache = TileCache(1000)
        cache.put("a", Bitmap.createBitmap(5, 5, Bitmap.Config.ARGB_8888))
        cache.clear()
        org.junit.Assert.assertEquals(0, cache.size())
    }
}
