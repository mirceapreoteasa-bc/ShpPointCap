package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DecodeGuardTest {

    private fun tinyPng(): ByteArray {
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    @Test
    fun tinyPngDecodesNonNull() {
        val bmp = DecodeGuard.decode(tinyPng())
        assertNotNull(bmp)
        bmp?.recycle()
    }

    @Test
    fun oversizedDimensionReturnsNull() {
        val res = DecodeGuard.decode(tinyPng(), maxPixels = 1)
        assertNull(res)
    }

}
