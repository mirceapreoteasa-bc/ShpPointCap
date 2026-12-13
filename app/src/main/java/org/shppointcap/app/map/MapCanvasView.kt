package org.shppointcap.app.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.gcap.core.ShpFormat
import org.shppointcap.app.map.raster.RasterLayer

/**
 * North-oriented UTM map canvas. The viewport always shows a fixed
 * ground rectangle whose extent doubles per zoom step:
 * scale 1:10000 -> 500m x 400m (default); 1:5000/2500 zoom in (halves),
 * 1:20000/40000 zoom out (doubles). Centred on the live GPS fix unless
 * [panning] is armed (finger drag translates the map, north stays up).
 *
 * Draws the 17 readout overlays of point_collector_ODS.ods over the map.
 */
class MapCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    class MapLayer(
        val name: String,
        val color: Int,
        val widthPx: Float,
        val kind: Kind,
        val editable: Boolean,
    ) {
        /** Working CRS; WGS84 layers are converted to UTM metres at load. */
        var crs: org.shppointcap.app.map.Utm.Crs = org.shppointcap.app.map.Utm.Crs.UTM_METERS
        /** True if the layer is in the southern hemisphere (UTM false northing 10,000,000). */
        var southern: Boolean = false
        /** Linear unit scale factor to meters (1.0 = meters, 0.3048 = feet). */
        var linearScale: Double = 1.0
        enum class Kind { LINE, POINT, POLYGON }
        var file: String = name
        private var _visible: Boolean = true
        var visible: Boolean
            get() = _visible
            set(v) { if (_visible != v) { _visible = v; dirty = true } }
        private var _shapes: List<ShpFormat.Shape> = emptyList()
        var shapes: List<ShpFormat.Shape>
            get() = _shapes
            set(v) { _shapes = v; dirty = true }
        var showAsBusy: Boolean = false
        var labelField: String? = null
        var labelColor: Int = 0xFF1B1B1B.toInt()
        // Layer-settings styling (see LayerStyle): symbols, sizes in dp
        // (points: radius; lines/polygons: stroke width), label size in sp.
        var pointSymbol: PointSymbol = PointSymbol.CIRCLE
        var lineSymbol: LineSymbol = LineSymbol.SIMPLE
        var polySymbol: PolySymbol = PolySymbol.FILL
        var symbolSizeDp: Float = 2f
        var labelSizeSp: Float = 7f
        var borderColor: Int = color
        // Dirty-layer render cache (QField-style): only layers whose shapes,
        // style or viewport changed re-render; the rest blit their bitmap.
        var dirty: Boolean = true
            set(v) { field = v; if (v) dirtyStamp++ }
        /** Counts every time [dirty] is set, so a background render knows if the layer changed meanwhile. */
        var dirtyStamp: Int = 0
            private set
        var cache: Bitmap? = null
        /** The view [cache] was rendered for: a move at the same scale shifts the bitmap instead. */
        var cacheE: Double = Double.NaN
        var cacheN: Double = Double.NaN
        var cacheScale: Int = 0
        /** LRU stamp for [CACHE_BYTE_BUDGET] eviction. */
        var lastDrawn: Long = 0L
    }

    enum class PointSymbol { CIRCLE, TRIANGLE, SQUARE, DIAMOND }
    enum class LineSymbol { SIMPLE, DASH, DOT, DOUBLE_ROAD }
    enum class PolySymbol { FILL, HATCH_45, HATCH_NEG45, HATCH_V, HATCH_H, DOT, NOFILL }

    private val bgPaint = Paint().apply { color = 0xFFF7F5F0.toInt() }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFF444444.toInt(); strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF222222.toInt(); textSize = 26f }
    private val smallText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF444444.toInt(); textSize = 18f }
    private val labelHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1B1B1B.toInt(); textSize = 7f * resources.displayMetrics.scaledDensity
    }
    /** Per-frame allocations hoisted: onDraw runs at 1 Hz plus every fix and
     *  command, and allocating Paints/Paths there churns the GC on slow phones. */
    private val northStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1B1B1B.toInt(); style = Paint.Style.STROKE
    }
    private val northFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1B1B.toInt() }
    private val northTri = Path()
    private val hlStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW; style = Paint.Style.STROKE; strokeWidth = 6f
    }
    private val hlFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD700.toInt(); style = Paint.Style.FILL
    }
    private val hlPath = Path()
    private val rectFill = Paint().apply { color = 0x3300B0FF; style = Paint.Style.FILL }
    private val rectStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0050A0.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 8f), 0f)
    }
    private val markerPaint = Paint().apply { color = Color.BLUE }
    private val markerText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLUE }
    private val gpsOvalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2200CC00; style = Paint.Style.FILL
    }
    /** Go-to target marker (blue ring + label, distinct from the red fix cross). */
    private val goToPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLUE; style = Paint.Style.STROKE; strokeWidth = 4f
    }
    private val goToFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x220000FF; style = Paint.Style.FILL
    }
    var goToShow: Boolean = false
    var goToE: Double = 0.0
    var goToN: Double = 0.0
    var goToText: String = ""

    fun setGoToMarker(e: Double, n: Double, label: String, show: Boolean) {
        goToE = e; goToN = n; goToText = label; goToShow = show; invalidate()
    }
    private val gpsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = 4f }
    private val barFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }

    var started: Boolean = false
        set(v) { field = v; invalidate() }
    var editing: Boolean = false
    var editableLayerName: String? = null
        set(v) { field = v; invalidate() }

    var centerE: Double = 0.0
    var centerN: Double = 0.0
    var scaleDenominator: Int = 10000
        set(v) { field = v; invalidate() }

    var gpsE: Double = 0.0
    var gpsN: Double = 0.0
    var gpsAcc: Double = 0.0
    var haveGps: Boolean = false

    private val pMarkers = mutableListOf<Triple<String, Double, Double>>()
    var showP1P2P3: Boolean = true

    /** Selected features as (layer index, shape), drawn in yellow. Select feature fills it (tap or rectangle). */
    var selected: List<Pair<Int, ShpFormat.Shape>> = emptyList()
        set(v) { field = v; invalidate(); onSelectedChanged?.invoke() }

    /** Fired whenever [selected] changes (Delete point shows whether there is something to delete). */
    var onSelectedChanged: (() -> Unit)? = null

    /**
     * Select feature is on: a one-finger drag draws a selection rectangle (handed to [onMapRect] when the
     * finger lifts) instead of doing nothing; a tap still goes to [onMapTap]. Ignored in [panning] mode.
     */
    var rectSelect: Boolean = false
        set(v) { field = v; if (!v) dragRect = null; invalidate() }

    /** The rectangle a Select-feature drag made, as two opposite corners in map units. */
    var onMapRect: ((e0: Double, n0: Double, e1: Double, n1: Double) -> Unit)? = null

    /** The selection rectangle being dragged, in screen pixels (left, top, right, bottom), or null. */
    private var dragRect: RectF? = null

    /**
     * Map readouts drawn over the canvas (point_collector_ODS.ods rows 7-18).
     * [overlayLeft] runs down the left edge, [overlayRight] down the right edge
     * under [overlayProject]; both are label/value pairs.
     */
    var overlayLeft: List<Pair<String, String>> = emptyList()
    var overlayRight: List<Pair<String, String>> = emptyList()
    var overlayProject: String = ""
    var showNorthArrow: Boolean = true

    /** Pan mode (Pan button): finger drag translates the map, north stays up. */
    var panning: Boolean = false

    /** "Loading layers… 7/23" during the initial Start_MAP batch, else "". */
    var loadProgress: String = ""

    /** Fired after each pan step so the host can reload the viewport. */
    var onPan: (() -> Unit)? = null
        set(v) { field = v; invalidate() }

    var onMapTap: ((e: Double, n: Double) -> Unit)? = null

    val layers = mutableListOf<MapLayer>()

    /** Optional raster basemap bottom layer (Phase 6). Null when disabled. */
    var rasterLayer: RasterLayer? = null
    var rasterEnabled: Boolean = false
    /** A GeoTIFF basemap in the working UTM zone; drawn instead of [rasterLayer] when set. */
    var geoTiffLayer: org.shppointcap.app.map.raster.GeoTiffLayer? = null

    /** Public world-to-screen transform for external layers (raster placement). */
    fun worldToScreenPublic(e: Double, n: Double, out: FloatArray) = worldToScreen(e, n, out)

    /** Layers with at least this many shapes get a cached bitmap (bounds memory). */
    private val CACHE_MIN_SHAPES = 30

    /**
     * Global cap on cached layer bitmaps. A full-screen ARGB_8888 layer is
     * ~5 MB at 1080x1200, so an unbounded per-layer cache OOM-kills a 3 GB
     * phone mid-pan (the process dies and the map comes back "not started").
     * Over budget, the least-recently-drawn caches are recycled; they simply
     * re-render on the next frame.
     */
    private val CACHE_BYTE_BUDGET = 40L * 1024 * 1024
    private var drawTick = 0L

    private fun cachedBytes(): Long =
        layers.sumOf { (it.cache?.allocationByteCount ?: 0).toLong() }

    private fun recycleLayer(l: MapLayer) {
        l.cache?.recycle()
        l.cache = null
    }

    /** Free cached bitmaps until the budget is met; never touches [keep]. */
    private fun trimCaches(keep: MapLayer? = null, keepAll: Set<MapLayer> = emptySet()) {
        var total = cachedBytes()
        if (total <= CACHE_BYTE_BUDGET) return
        for (l in layers.sortedBy { it.lastDrawn }) {
            if (total <= CACHE_BYTE_BUDGET) break
            if (l === keep || l in keepAll) continue
            val b = l.cache ?: continue
            total -= b.allocationByteCount.toLong()
            recycleLayer(l)
        }
    }

    /** Release every cached bitmap (Close_MAP, or leaving the map). */
    fun releaseCaches() {
        renderGen++
        for (l in layers) recycleLayer(l)
        for (st in stacks) { st.bitmap?.recycle(); st.bitmap = null; st.layers = emptyList() }
    }

    // ---- background layer rendering ------------------------------------------------------------
    // A big layer (CACHE_MIN_SHAPES or more) is rendered into its cache bitmap on one worker thread.
    // Until the new bitmap arrives the old one is drawn moved and scaled to where it now belongs, so a
    // zoom step or a layer reload never holds the main thread for the 100–400 ms a full render takes
    // on the field phones. The layer being edited still renders at once, so a new point shows at once.

    private val mainPainter = LayerPainter(resources.displayMetrics.density, resources.displayMetrics.scaledDensity)
    private val workerPainter = LayerPainter(resources.displayMetrics.density, resources.displayMetrics.scaledDensity)
    private val renderer = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "layer-render").apply { isDaemon = true }
    }
    private var renderBusy = false
    private var renderAgain = false
    /** Bumped when caches are released or the view leaves the screen: a render still running is dropped. */
    private var renderGen = 0
    private val placed = FloatArray(4)
    private val placedRect = RectF()
    private val scaledPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun currentView() = RenderView(centerE, centerN, scaleDenominator, width, height)

    /**
     * Visible layers in drawing order, cut at the layer being edited: the layers under it make one
     * stack, the layers over it another. Each stack is one image, so a frame layers two full-screen
     * images instead of one per layer (the GPU work that made idle, pan and zoom frames 20–40 ms).
     */
    private class Stack {
        var layers: List<MapLayer> = emptyList()
        var stamps: IntArray = IntArray(0)
        var bitmap: Bitmap? = null
        var e = Double.NaN
        var n = Double.NaN
        var scale = 0
    }
    private val stacks = arrayOf(Stack(), Stack())

    private fun isLive(l: MapLayer) = l.name.equals(editableLayerName, true)

    /** (under, the edited layer or null, over), visible layers only. */
    private fun splitLayers(): Triple<List<MapLayer>, MapLayer?, List<MapLayer>> {
        val under = ArrayList<MapLayer>(); val over = ArrayList<MapLayer>()
        var live: MapLayer? = null
        for (l in layers) {
            if (!l.visible) continue
            when {
                live == null && isLive(l) -> live = l
                live == null -> under.add(l)
                else -> over.add(l)
            }
        }
        return Triple(under, live, over)
    }

    private fun stackStale(st: Stack, members: List<MapLayer>): Boolean {
        if (members.isEmpty()) return false
        val b = st.bitmap
        if (b == null || b.width != width || b.height != height || st.scale != scaleDenominator) return true
        if (st.layers.size != members.size) return true
        for (i in members.indices) {
            if (st.layers[i] !== members[i] || st.stamps[i] != members[i].dirtyStamp) return true
        }
        return false
    }

    /** Main thread. Starts one background render of every stack that is out of date. */
    private fun requestRender() {
        if (renderBusy) { renderAgain = true; return }
        if (width <= 0 || height <= 0) return
        val (under, _, over) = splitLayers()
        val groups = listOf(under, over)
        val stale = stacks.indices.filter { stackStale(stacks[it], groups[it]) }
        if (stale.isEmpty()) return
        renderBusy = true
        val view = currentView()
        val gen = renderGen
        val work = stale.map { i ->
            val members = groups[i]
            StackJob(i, members, members.map { it.shapes }, IntArray(members.size) { members[it].dirtyStamp })
        }
        renderer.execute {
            val done = ArrayList<Pair<StackJob, Bitmap?>>(work.size)
            for (job in work) {
                if (gen != renderGen) break
                val bmp = try {
                    Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b ->
                        val c = Canvas(b)
                        for (k in job.layers.indices) workerPainter.render(c, job.layers[k], job.shapes[k], view)
                    }
                } catch (e: Throwable) {
                    if (e !is Exception && e !is OutOfMemoryError) throw e
                    null
                }
                done.add(job to bmp)
            }
            post { applyRendered(done, view, gen) }
        }
    }

    private class StackJob(val slot: Int, val layers: List<MapLayer>, val shapes: List<List<ShpFormat.Shape>>, val stamps: IntArray)

    private fun applyRendered(done: List<Pair<StackJob, Bitmap?>>, view: RenderView, gen: Int) {
        renderBusy = false
        val fresh = gen == renderGen && view.width == width && view.height == height
        for ((job, bmp) in done) {
            if (bmp == null) continue
            if (!fresh) { bmp.recycle(); continue }
            // applied even if a layer changed meanwhile: it is still newer than the old image, and the
            // changed layer's stamp no longer matches, so the stack is rendered again
            val st = stacks[job.slot]
            val old = st.bitmap
            st.bitmap = bmp
            st.layers = job.layers; st.stamps = job.stamps
            st.e = view.e; st.n = view.n; st.scale = view.scale
            old?.recycle()
        }
        invalidate()
        if (renderAgain) { renderAgain = false; requestRender() }
    }

    override fun onDetachedFromWindow() {
        renderGen++
        super.onDetachedFromWindow()
    }

    /** Draw [bmp], rendered for the view centred on (e, n) at scale 1:[scale], where it belongs now. */
    private fun drawPlaced(canvas: Canvas, bmp: Bitmap, e: Double, n: Double, scale: Int, mpp: Double) {
        if (scale == scaleDenominator) {
            val o = ViewShift.offset(e, n, centerE, centerN, mpp, mpp, shiftOffset)
            canvas.drawBitmap(bmp, o[0], o[1], null)
        } else {
            val cacheMpp = 500.0 * scale / 10000.0 / width
            ViewShift.placement(e, n, cacheMpp, centerE, centerN, mpp, width, height, placed)
            placedRect.set(placed[0], placed[1], placed[2], placed[3])
            canvas.drawBitmap(bmp, null, placedRect, scaledPaint)
        }
    }

    /** Draw one stack (its last image, moved and scaled); true when it must be rendered again. */
    private fun drawStack(canvas: Canvas, slot: Int, members: List<MapLayer>, mpp: Double): Boolean {
        val st = stacks[slot]
        if (members.isEmpty()) {
            st.bitmap?.recycle(); st.bitmap = null; st.layers = emptyList()
            return false
        }
        for (l in members) if (l.cache != null) recycleLayer(l) // was the edited layer before
        val b = st.bitmap
        if (b != null && b.width == width && b.height == height) drawPlaced(canvas, b, st.e, st.n, st.scale, mpp)
        return stackStale(st, members)
    }

    private var vpE = Double.NaN
    private var vpN = Double.NaN
    private var vpScale = 0
    private val shiftOffset = FloatArray(2)

    /** The view has been still for [ViewShift.SETTLE_MS]: render the shifted layers for where it now is. */
    private val settle = Runnable {
        for (l in layers) l.dirty = true
        invalidate()
    }

    fun addLayer(layer: MapLayer) { layers.add(layer); invalidate() }
    fun removeLayer(name: String) {
        val doomed = layers.filter { it.name == name }
        layers.removeAll(doomed)
        for (l in doomed) recycleLayer(l)
        invalidate()
    }
    fun setP1P2P3(markers: List<Triple<String, Double, Double>>) { pMarkers.clear(); pMarkers.addAll(markers); invalidate() }
    fun setGpsMarker(e: Double, n: Double, acc: Double, have: Boolean) {
        gpsE = e; gpsN = n; gpsAcc = acc; haveGps = have; invalidate()
    }

    fun windowMeters(): Pair<Double, Double> {
        val k = scaleDenominator / 10000.0
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val w = 500.0 * k
        val h = w * (safeH.toDouble() / safeW.toDouble())
        return w to h
    }

    private fun worldToScreen(e: Double, n: Double, out: FloatArray) {
        val (w, h) = windowMeters()
        val mppxE = w / width
        val mppxN = h / height
        out[0] = (width / 2f) + ((e - centerE) / mppxE).toFloat()
        out[1] = (height / 2f) - ((n - centerN) / mppxN).toFloat()
    }

    fun screenToWorld(x: Float, y: Float): DoubleArray {
        val (w, h) = windowMeters()
        val e = centerE + ((x - width / 2f) * (w / width))
        val n = centerN - ((y - height / 2f) * (h / height))
        return doubleArrayOf(e, n)
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val w = width.toFloat(); val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (!started) {
            canvas.drawText("  GPS_MAP  (Start MAP)", 16f, h / 2 - 30f, textPaint)
            canvas.drawText("  Press Start MAP to load the layers", 16f, h / 2 + 20f, smallText)
            return
        }

        // north-oriented frame
        canvas.drawRect(1f, 1f, w - 1f, h - 1f, framePaint)

        // Shared screen-point scratch for the overlay sections below.
        val p1 = FloatArray(2)

        val d = resources.displayMetrics.density
        val sp = resources.displayMetrics.scaledDensity
        // View rect in ground metres (+10 m for stroke widths); shapes fully
        // outside are skipped — at 1:10000 the viewport holds a fraction of a
        // big layer, and pathing everything every second saturates a slow phone.
        val (we, hn) = windowMeters()
        val vx0 = centerE - we / 2 - 10.0; val vx1 = centerE + we / 2 + 10.0
        val vy0 = centerN - hn / 2 - 10.0; val vy1 = centerN + hn / 2 + 10.0
        // QField-style dirty-layer cache: only layers whose shapes, style or
        // viewport changed re-render; the rest blit their bitmap. A viewport
        // change invalidates all. Small layers (< CACHE_MIN_SHAPES) skip the
        // cache (cheap to redraw) to bound memory on 3 GB phones.
        // A zoom shows the cached layers scaled and renders them again at once, in the background; a move
        // (pan, following the GPS) shifts them and renders once the view has been still for a moment.
        if (gestureActive) {
            removeCallbacks(settle) // rendered once the fingers lift (endGesture)
        } else if (scaleDenominator != vpScale) {
            removeCallbacks(settle)
        } else if (centerE != vpE || centerN != vpN) {
            removeCallbacks(settle)
            postDelayed(settle, ViewShift.SETTLE_MS)
        }
        vpE = centerE; vpN = centerN; vpScale = scaleDenominator
        val mppE = we / width
        val mppN = hn / height
        // Bottom-layer raster basemap (Phase 6): shares the 40 MB budget.
        val tiff = geoTiffLayer
        if (rasterEnabled && tiff != null && width > 0 && height > 0) {
            val (gw, gh) = windowMeters()
            tiff.draw(canvas, doubleArrayOf(centerE - gw / 2, centerN - gh / 2, centerE + gw / 2, centerN + gh / 2), width, height)
        } else if (rasterEnabled && rasterLayer != null && width > 0 && height > 0) {
            trimCaches()
            rasterLayer?.draw(canvas, centerE, centerN, scaleDenominator, width, height)
        }

        val now = currentView()
        val (under, live, over) = splitLayers()
        var wantRender = drawStack(canvas, 0, under, mppE)
        if (live != null) drawLive(canvas, live, now, mppE)
        if (drawStack(canvas, 1, over, mppE)) wantRender = true
        if (wantRender && !gestureActive) requestRender()

        // selected features: points ringed, lines and polygon edges traced, in yellow
        for ((li, sh) in selected) {
            val kind = layers.getOrNull(li)?.kind ?: continue
            if (kind == MapLayer.Kind.POINT) {
                for (part in sh.parts) for (pt in part) {
                    worldToScreen(pt[0], pt[1], p1)
                    canvas.drawCircle(p1[0], p1[1], 8f, hlFill)
                    canvas.drawCircle(p1[0], p1[1], 8f, hlStroke)
                }
            } else {
                hlPath.reset()
                for (part in sh.parts) {
                    part.forEachIndexed { i, pt ->
                        worldToScreen(pt[0], pt[1], p1)
                        if (i == 0) hlPath.moveTo(p1[0], p1[1]) else hlPath.lineTo(p1[0], p1[1])
                    }
                    if (kind == MapLayer.Kind.POLYGON) hlPath.close()
                }
                canvas.drawPath(hlPath, hlStroke)
            }
        }
        // the selection rectangle being dragged
        dragRect?.let { r ->
            canvas.drawRect(r, rectFill)
            canvas.drawRect(r, rectStroke)
        }

        // P1/P2/P3 markers
        if (showP1P2P3) {
            for ((label, e, n) in pMarkers) {
                worldToScreen(e, n, p1)
                canvas.drawCircle(p1[0], p1[1], 10f, markerPaint)
                canvas.drawText(label, p1[0] + 14f, p1[1] - 14f, markerText)
            }
        }

        // GPS marker + accuracy
        if (haveGps) {
            worldToScreen(gpsE, gpsN, p1)
            if (gpsAcc > 0) {
                val (we, hn) = windowMeters()
                val rE = ((gpsAcc) / (we / width)).toFloat()
                val rN = ((gpsAcc) / (hn / height)).toFloat()
                canvas.drawOval(RectF(p1[0] - rE, p1[1] - rN, p1[0] + rE, p1[1] + rN), gpsOvalPaint)
            }
            canvas.drawLine(p1[0] - 16f, p1[1], p1[0] + 16f, p1[1], gpsPaint)
            canvas.drawLine(p1[0], p1[1] - 16f, p1[0], p1[1] + 16f, gpsPaint)
        }

        // Go-to target marker
        if (goToShow) {
            worldToScreen(goToE, goToN, p1)
            canvas.drawCircle(p1[0], p1[1], 12f, goToFill)
            canvas.drawCircle(p1[0], p1[1], 12f, goToPaint)
            if (goToText.isNotEmpty()) {
                canvas.drawText(goToText, p1[0] + 16f, p1[1] - 12f, labelHalo)
                canvas.drawText(goToText, p1[0] + 16f, p1[1] - 12f, labelPaint)
            }
        }

        drawOverlays(canvas)
    }

    /** The layer being edited: drawn on the main thread, so a new point shows on the very next frame. */
    private fun drawLive(canvas: Canvas, layer: MapLayer, now: RenderView, mpp: Double) {
        val bmp = layer.cache
        layer.lastDrawn = ++drawTick
        if (layer.shapes.size < CACHE_MIN_SHAPES) {
            if (bmp != null) recycleLayer(layer)
            mainPainter.render(canvas, layer, layer.shapes, now)
        } else if (gestureActive && bmp != null && bmp.width == width && bmp.height == height) {
            // two fingers down: stretch and move the last image, render it again when they lift
            drawPlaced(canvas, bmp, layer.cacheE, layer.cacheN, layer.cacheScale, mpp)
        } else if (layer.dirty || bmp == null || bmp.width != width || bmp.height != height ||
            layer.cacheScale != scaleDenominator) {
            // Free room before allocating a new full-screen bitmap.
            trimCaches(keep = layer)
            val b = if (bmp != null && bmp.width == width && bmp.height == height) bmp
            else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            // Clear the cache bitmap before re-rendering, or a pan/zoom trails the old shapes.
            val bc = Canvas(b)
            bc.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
            mainPainter.render(bc, layer, layer.shapes, now)
            layer.cache = b
            layer.dirty = false
            layer.cacheE = centerE; layer.cacheN = centerN; layer.cacheScale = scaleDenominator
            canvas.drawBitmap(b, 0f, 0f, null)
        } else {
            drawPlaced(canvas, bmp, layer.cacheE, layer.cacheN, layer.cacheScale, mpp)
        }
    }

    /** Right-aligned twin of [smallText] for the right-hand readout column. */
    private val rightText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1B1B1B.toInt()
        textAlign = Paint.Align.RIGHT
    }

    /** Label/value columns + north arrow (the 17 map texts of the spec sheet). */
    private fun drawOverlays(canvas: Canvas) {
        if (!started) return
        val d = resources.displayMetrics.density
        val sp = resources.displayMetrics.scaledDensity
        smallText.textSize = 11f * sp
        smallText.color = 0xFF1B1B1B.toInt()
        rightText.textSize = 11f * sp
        rightText.color = 0xFF1B1B1B.toInt()
        val pad = 6f * d
        val lineH = smallText.textSize * 1.3f
        val w = width.toFloat()

        // Load progress banner, centred near the top — a 60 s load with no
        // feedback looks like a hang.
        if (loadProgress.isNotEmpty()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 15f * sp; color = 0xFF1B1B1B.toInt()
                textAlign = Paint.Align.CENTER
            }
            val tw = tp.measureText(loadProgress)
            val th = 22f * d
            val bx = (w - tw) / 2f - 8f * d
            val by = 26f * d
            canvas.drawRoundRect(bx, by, bx + tw + 16f * d, by + th, 6f * d, 6f * d, barFill)
            canvas.drawText(loadProgress, w / 2f, by + th * 0.72f, tp)
        }

        var y = pad + smallText.textSize
        for ((k, v) in overlayLeft) {
            canvas.drawText("$k  $v", pad, y, smallText)
            y += lineH
        }

        var yr = pad + smallText.textSize
        if (overlayProject.isNotEmpty()) {
            canvas.drawText(overlayProject, w - pad, yr, rightText)
            yr += lineH
        }
        if (showNorthArrow) {
            drawNorthArrow(canvas, w - pad - 12f * d, yr + 14f * d, 11f * d)
            // Keep Go to / Bearing / Distance clear of the arrow graphic.
            yr += 34f * d + 2 * lineH
        }
        for ((k, v) in overlayRight) {
            canvas.drawText("$k  $v", w - pad, yr, rightText)
            yr += lineH
        }

        // Editing state only while an edit session is open (not one of the 17).
        if (editing) {
            smallText.color = 0xFF1B6B1B.toInt()
            canvas.drawText("EDIT ${editableLayerName ?: "none"}", pad, height - 10f * d, smallText)
            smallText.color = 0xFF1B1B1B.toInt()
        }
    }

    /** North stays up: a small arrow with the letter N, under the project name. */
    private fun drawNorthArrow(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        northStroke.strokeWidth = 2f * resources.displayMetrics.density
        rightText.textAlign = Paint.Align.CENTER
        canvas.drawText("N", cx, cy - r - 6f, rightText)
        rightText.textAlign = Paint.Align.RIGHT
        northTri.rewind()
        northTri.moveTo(cx, cy - r)
        northTri.lineTo(cx - r * 0.55f, cy + r * 0.35f)
        northTri.lineTo(cx + r * 0.55f, cy + r * 0.35f)
        northTri.close()
        canvas.drawPath(northTri, northFill)
        canvas.drawLine(cx, cy + r * 0.45f, cx, cy + r * 1.5f, northStroke)
    }

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    /** Pointer the one-finger pan follows; changes when that finger lifts and another stays down. */
    private var panPointerId = MotionEvent.INVALID_POINTER_ID
    /** A second finger touched during this touch sequence: lifting the last finger is not a tap. */
    private var multiTouched = false

    /** Zoom limits for the two-finger zoom (Settings zoom min/max); the host sets them at Start_MAP. */
    var minScale: Int = 500
    var maxScale: Int = 400000

    /**
     * Fired once per gesture when two fingers move the map (not just zoom it) while it is following
     * the GPS: the host stops following, or the next fix would pull the map straight back.
     */
    var onGesturePan: (() -> Unit)? = null

    /** Fired when a two-finger gesture ends, so the host loads the layers for the new view. */
    var onGestureEnd: (() -> Unit)? = null

    /** The host follows the GPS (no Pan, no Go-to pin): a pinch zooms about the centre until the fingers move. */
    var followingGps: () -> Boolean = { false }

    // Two-finger gesture: the state it started from (re-based when it turns from a zoom into a pan).
    private var gesture = false
    private var gesturePanning = false
    private var gStartE = 0.0
    private var gStartN = 0.0
    private var gStartScale = 0
    private var gStartFx = 0f
    private var gStartFy = 0f
    private var gStartSpan = 0f

    /** While two fingers are down the layers are only moved and stretched, never rendered again. */
    private val gestureActive get() = gesture

    private fun midX(e: MotionEvent): Float = (e.getX(0) + e.getX(1)) / 2f
    private fun midY(e: MotionEvent): Float = (e.getY(0) + e.getY(1)) / 2f
    private fun span(e: MotionEvent): Float = kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun beginGesture(e: MotionEvent) {
        gesture = true
        gStartE = centerE; gStartN = centerN; gStartScale = scaleDenominator
        gStartFx = midX(e); gStartFy = midY(e); gStartSpan = span(e)
    }

    private fun moveGesture(e: MotionEvent) {
        if (e.pointerCount < 2) return
        val fx = midX(e); val fy = midY(e)
        val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        if (!gesturePanning && followingGps() &&
            kotlin.math.hypot(fx - gStartFx, fy - gStartFy) > slop) {
            // the pinch became a drag: stop following and carry on from where the map is now
            gesturePanning = true
            onGesturePan?.invoke()
            gStartE = centerE; gStartN = centerN; gStartScale = scaleDenominator
            gStartFx = fx; gStartFy = fy; gStartSpan = span(e)
        }
        val scale = PinchZoom.scaleFor(gStartScale, gStartSpan, span(e), minScale, maxScale)
        if (followingGps() && !gesturePanning) {
            scaleDenominator = scale // zoom about the centre, so the map stays on the GPS fix
        } else {
            val c = PinchZoom.centreFor(gStartE, gStartN, gStartScale, gStartFx, gStartFy, scale, fx, fy, width, height)
            centerE = c[0]; centerN = c[1]
            scaleDenominator = scale
        }
        invalidate()
        onPan?.invoke()
    }

    private fun endGesture() {
        if (!gesture) return
        gesture = false
        gesturePanning = false
        // the layers were only stretched and moved while the fingers were down: render them for the new view
        removeCallbacks(settle)
        settle.run()
        onGestureEnd?.invoke()
    }

    /** Start following [pointerIndex] for the one-finger Pan-mode drag. */
    private fun trackPointer(e: MotionEvent, pointerIndex: Int) {
        panPointerId = e.getPointerId(pointerIndex)
        lastX = e.getX(pointerIndex); lastY = e.getY(pointerIndex)
    }

    /**
     * One finger: a quick touch (no Pan mode) selects/adds; in [panning] mode a drag translates the map
     * and never taps. Outside Pan mode a one-finger drag does nothing, so a slipped tap never moves the map.
     * Two fingers, in every mode: spread/pinch zooms about the fingers, moving them pans, north stays up.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!started) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                multiTouched = false
                trackPointer(event, 0)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouched = true
                if (dragRect != null) { dragRect = null; invalidate() } // a second finger turns it into a zoom
                if (event.pointerCount == 2) beginGesture(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (gesture) { moveGesture(event); return true }
                if (event.pointerCount >= 2) { beginGesture(event); return true } // 3 fingers -> 2
                if (!panning && rectSelect && !multiTouched) {
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                    if (dragRect != null || kotlin.math.hypot(event.x - downX, event.y - downY) > slop) {
                        dragRect = RectF(minOf(downX, event.x), minOf(downY, event.y),
                            maxOf(downX, event.x), maxOf(downY, event.y))
                        invalidate()
                    }
                    return true
                }
                if (!panning) return true
                val i = event.findPointerIndex(panPointerId)
                if (i < 0) { trackPointer(event, 0); return true }
                val (we, hn) = windowMeters()
                centerE -= (event.getX(i) - lastX) * (we / width)
                centerN += (event.getY(i) - lastY) * (hn / height)
                lastX = event.getX(i); lastY = event.getY(i)
                invalidate()
                onPan?.invoke()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // the gesture uses the first two pointers; when one lifts it ends, and a Pan-mode drag
                // carries on with a finger still down (without jumping to it)
                endGesture()
                val up = event.actionIndex
                val keep = (0 until event.pointerCount).firstOrNull { it != up } ?: 0
                trackPointer(event, keep)
                return true
            }
            MotionEvent.ACTION_UP -> {
                endGesture()
                val r = dragRect
                if (r != null) {
                    dragRect = null
                    invalidate()
                    if (!panning && !multiTouched) {
                        val a = screenToWorld(r.left, r.top)
                        val b = screenToWorld(r.right, r.bottom)
                        onMapRect?.invoke(a[0], a[1], b[0], b[1])
                    }
                } else if (!panning && !multiTouched) {
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                    if (kotlin.math.hypot(event.x - downX, event.y - downY) <= slop) {
                        val w = screenToWorld(event.x, event.y)
                        onMapTap?.invoke(w[0], w[1])
                    }
                }
                panPointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                endGesture()
                if (dragRect != null) { dragRect = null; invalidate() }
                multiTouched = false
                panPointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
        }
        return true
    }
}