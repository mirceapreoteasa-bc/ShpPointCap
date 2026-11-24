package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Size- and bit-depth-guarded tile decoder (D-04).
 *
 * Android has no 8-bit-per-channel RGB config, so RGB_565 (2 bytes/px) is the
 * closest 8-bit-friendly basemap config and is used for basemap tiles. A 50 MB
 * (at 4 bytes/px) decoded-pixel guard prevents OOM on hostile/corrupt archives.
 */
object DecodeGuard {
    /** 50 MB expressed in pixels at 4 bytes/px. */
    const val MAX_DECODED_PIXELS = 50 * 1024 * 1024 / 4

    fun decode(bytes: ByteArray, maxPixels: Int = MAX_DECODED_PIXELS): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
            val pixels = boundsOpts.outWidth.toLong() * boundsOpts.outHeight.toLong()
            if (pixels > maxPixels) return null

            val sampleSize = computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxPixels)
            val decodeOpts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inSampleSize = sampleSize
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (e: Exception) {
            null
        }
    }

    private fun computeSampleSize(w: Int, h: Int, maxPixels: Int): Int {
        var sample = 1
        while (w.toLong() * h.toLong() / (sample.toLong() * sample.toLong()) > maxPixels && sample < 64) {
            sample *= 2
        }
        return sample
    }
}
