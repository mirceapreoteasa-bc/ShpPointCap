package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import org.gcap.core.raster.BasemapWindow
import org.gcap.core.raster.GeoTiffPyramid
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * A GeoTIFF basemap in the working UTM zone, read in place from the phone's storage.
 *
 * Decoding one screen takes up to a few seconds on the field phones, so it never runs in onDraw: the canvas
 * keeps drawing the last decoded screen, moved and scaled to where it now belongs, while one worker decodes
 * the newest view. A view that has already been left by the time its turn comes is skipped.
 */
class GeoTiffLayer(
    val path: String,
    val pyramid: GeoTiffPyramid,
    private val source: Closeable,
) : Closeable {

    /** Called on the main thread when a newly decoded screen is ready to draw. */
    var onReady: (() -> Unit)? = null
    /** Called on the main thread when a screen could not be decoded (the phone ran out of memory). */
    var onFailed: ((Throwable) -> Unit)? = null

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "geotiff-decode").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private val ticket = AtomicInteger()
    private var requested: String? = null
    private var shown: Bitmap? = null
    private var shownWorld: DoubleArray? = null
    private val dst = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    @Volatile private var closed = false

    /** Main thread. [world] is the screen in UTM metres: minE, minN, maxE, maxN. */
    fun draw(canvas: Canvas, world: DoubleArray, width: Int, height: Int) {
        if (closed || width <= 0 || height <= 0) return
        val bmp = shown
        val bw = shownWorld
        if (bmp != null && bw != null) {
            val sx = width / (world[2] - world[0])
            val sy = height / (world[3] - world[1])
            dst.set(
                ((bw[0] - world[0]) * sx).toFloat(), ((world[3] - bw[3]) * sy).toFloat(),
                ((bw[2] - world[0]) * sx).toFloat(), ((world[3] - bw[1]) * sy).toFloat(),
            )
            canvas.drawBitmap(bmp, null, dst, paint)
        }
        val key = String.format(Locale.ROOT, "%.1f,%.1f,%.1f,%.1f,%d,%d", world[0], world[1], world[2], world[3], width, height)
        if (key != requested) {
            requested = key
            // a drag or a GPS follow moves the view many times a second: decode once it has been still
            val w = world.copyOf()
            main.removeCallbacks(pending)
            pending = Runnable { if (!closed) request(w, width, height) }
            main.postDelayed(pending, org.shppointcap.app.map.ViewShift.SETTLE_MS)
        }
    }

    private var pending = Runnable {}

    private fun request(world: DoubleArray, width: Int, height: Int) {
        val mine = ticket.incrementAndGet()
        worker.execute {
            if (closed || mine != ticket.get()) return@execute
            try {
                val plan = BasemapWindow.plan(pyramid, world, width, height) ?: return@execute
                val px = IntArray(plan.width * plan.height)
                if (!plan.level.decodeWindow(world, plan.width, plan.height, px)) return@execute
                if (closed || mine != ticket.get()) return@execute
                val bmp = Bitmap.createBitmap(px, plan.width, plan.height, Bitmap.Config.ARGB_8888)
                main.post {
                    if (closed || mine != ticket.get()) { bmp.recycle(); return@post }
                    val old = shown
                    shown = bmp
                    shownWorld = world
                    old?.recycle()
                    onReady?.invoke()
                }
            } catch (t: Throwable) {
                if (t !is Exception && t !is OutOfMemoryError) throw t
                // not retried for the same view (onDraw runs every GPS fix); the next pan or zoom tries again
                main.post { if (!closed) onFailed?.invoke(t) }
            }
        }
    }

    /** Main thread. */
    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(pending)
        worker.shutdownNow()
        shown?.recycle()
        shown = null
        runCatching { source.close() }
    }
}
