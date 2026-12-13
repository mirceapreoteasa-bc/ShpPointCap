package org.shppointcap.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.gcap.core.NtsSheets
import org.gcap.core.ShpAuxiliaryExporter
import org.gcap.core.ShpFormat
import org.shppointcap.app.map.Albers
import org.shppointcap.app.map.Lambert
import org.shppointcap.app.map.Mercator
import org.shppointcap.app.map.Ntv2
import org.shppointcap.app.map.FileMapDir
import org.shppointcap.app.map.FixAge
import org.shppointcap.app.map.GpsAverager
import org.shppointcap.app.map.TrackJournal
import org.shppointcap.app.map.GpsQuality
import org.shppointcap.app.map.GpxExport
import org.shppointcap.app.map.LayerImport
import org.shppointcap.app.map.LayerStyle
import org.shppointcap.app.map.MapCanvasView
import org.shppointcap.app.map.MapFileDir
import org.shppointcap.app.map.LayerVerification
import org.shppointcap.app.map.SafMapDir
import org.shppointcap.app.map.Utm
import org.shppointcap.app.map.ZoneCache
import org.shppointcap.app.map.ViewShift
import org.shppointcap.app.map.raster.AndroidJpegDecoder
import org.shppointcap.app.map.raster.GeoTiffLayer
import org.shppointcap.app.map.raster.PfdByteSource
import org.shppointcap.app.map.raster.MbTilesReader
import org.shppointcap.app.map.raster.RasterConfig
import org.shppointcap.app.map.raster.RasterCrs
import org.shppointcap.app.map.raster.RasterLayer
import org.shppointcap.app.map.raster.TileCache
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Forest Point Collector — main page (point_collector_ODS.ods).
 *
 * 6x4 function grid (24 buttons) over a north-oriented UTM canvas, shapefile
 * layers from GPS_MAP, tap-to-add / select / delete point editing saved back
 * to the editable layer, live GPS fix with WGS84->UTM projection, 17 readout
 * overlays, pan mode, Go to…, track recording (shp polyline + GPX), undo.
 *
 * What v1 deliberately leaves out (next steps): the P1/P2/P3 sample capture
 * form, background-map tiles.
 */
class MapActivity : AppCompatActivity() {

    companion object {
        const val EDITABLE_DEFAULT = "xgv_mp"
        const val LABEL_FIELD = "NAME"
    }

    /** General settings, reloaded on every map start (see Settings page). */
    private var settings = LayerStyle.Settings()

    /** Active project doc text: data-folder file first, pristine assets fallback. */
    private fun projectDocText(): String? =
        app.projectText() ?: try {
            assets.open("mirshp.json").readBytes().toString(Charsets.UTF_8)
        } catch (e: Exception) { null }

    private fun loadSettings(): LayerStyle.Settings =
        LayerStyle.parseSettings(projectDocText() ?: "{}")

    /**
     * Working UTM zone for conversions: explicit zone, WGS84/live auto, else first layer.
     * Waits for an up-to-date answer, so use it wherever the zone decides which
     * coordinates get read or written. The first layer is only looked up when the
     * earlier rules (explicit zone, live GPS fix) do not already settle it.
     */
    private fun workingZone(): Int =
        LayerStyle.resolveWorkingZone(settings.workingCrs, latestLoc?.longitude) { zoneCache.get(exact = true) }

    /** Same zone for GPS readings and on-screen readouts: never makes the main thread wait. */
    private fun workingZoneQuick(): Int =
        LayerStyle.resolveWorkingZone(settings.workingCrs, latestLoc?.longitude) { zoneCache.get() }

    /**
     * First layer's UTM zone from its .prj, remembered in memory. Working it out
     * means a folder listing plus project and .prj reads — seconds on a slow
     * phone — so it is only redone (in the background) after something that can
     * change it: Start_MAP, a different data folder or project, a layer added,
     * created, healed or re-ordered. Merely returning to the map does not.
     */
    private val zoneCache = ZoneCache(
        compute = { computeFirstLayerZone() },
        onMainThread = { Looper.myLooper() == Looper.getMainLooper() },
        background = { zoneLoader.execute(it) },
        onRefreshed = { runOnUiThread { if (!isDestroyed && !isFinishing) updateOverlays() } },
    )
    private val zoneLoader = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var seenLayersStamp = -1L
    private var ntv2Grid: org.shppointcap.app.map.Ntv2.Grid? = null

    private fun computeFirstLayerZone(): Int? = try {
        val files = mapDir.listFiles().filter { it.endsWith(".shp", true) }
        val specs = loadSpecs()
        val first = LayerStyle.match(files, specs).ordered.firstOrNull()?.file
        first?.let { prjFor(it) }?.let { prj ->
            prj.split("UTM_Zone").getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()
        }
    } catch (e: Exception) { null }

    private fun invalidateFirstZone() = zoneCache.invalidate()

    /** Active editable point layer (Add_Point target). Default XGV_MP; the
     *  "Editable layer" switcher (settings phase) will change this at runtime. */
    private var editableName = EDITABLE_DEFAULT

    private val LAYER_COLORS = listOf(
        0xFF444444.toInt(), 0xFF3366CC.toInt(), 0xFFCC6600.toInt(),
        0xFF8A2BE2.toInt(), 0xFF00897B.toInt(), 0xFFA63D40.toInt(),
    )

    private lateinit var app: CollectorApp
    private lateinit var mapDir: MapFileDir
    private lateinit var mapView: MapCanvasView

    private var mapStarted = false
        set(v) { field = v; refreshToggleButtons() }
    private var mapDirKey: String? = null
    /** Last raster archive path processed (guards repeat skip toasts). */
    private var loadedRasterPath: String? = null
    private var rasterOomReported = false
    private var grantPromptShown = false
    private var editing = false
        set(v) { field = v; refreshToggleButtons() }
    private var addArm = false
    /** Select feature is on (a tool, like ArcMap's / QGIS's): taps and rectangles select until it is turned off. */
    private var selectArm = false
        set(v) {
            field = v
            if (::mapView.isInitialized) mapView.rectSelect = v
            refreshToggleButtons()
        }
    private var dirty = false
    private var loadSeq = 0L
    private var lastLoadedE = Double.NEGATIVE_INFINITY
    private var lastLoadedN = Double.NEGATIVE_INFINITY

    private var origEditable: List<ShpFormat.Shape> = emptyList()
    private var editableLabels: List<String> = emptyList()
    private val addedPoints = mutableListOf<EditPoint>()
    private val deletedIdx = mutableSetOf<Int>()

    private var latestLoc: android.location.Location? = null
    private var locListener: LocationListener? = null
    private var gnssCallback: android.location.GnssStatus.Callback? = null
    private var satCount = -1

    /** Go-to target picked from the settings layer (bearing/distance source). */
    private var goToPoint: DoubleArray? = null
    private var goToLabel = ""

    /** Centre pinned on a Go to… pick (map stops following the fix until
     *  Center at your location / another Go to / map close). */
    private var viewPinned = false
        set(v) { field = v; refreshToggleButtons() }

    /** Undo stack for edit-buffer changes (Undo last edit). */
    private val undoStack = ArrayDeque<UndoOp>()

    /** Start_MAP builds every layer's header + .prj through SAF — dozens of
     *  provider queries. On a slow phone that is tens of seconds on the main
     *  thread (ANR), so it runs on this single background thread. */
    private val layerLoader = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** loadViewport reads a FULL shapefile per layer; cap concurrency so a slow
     *  phone is not thrashed by simultaneous multi-MB reads (2 threads halves
     *  peak parse memory vs 4 on 3 GB devices). */
    private val shapeLoader = java.util.concurrent.Executors.newFixedThreadPool(2)

    /** Start_MAP layer build in progress (Start_MAP ignored while true). */
    private var mapLoading = false

    /** Initial shape-load progress (startMap only): toast "Map ready" at 100%. */
    private var initialLoadSeq = -1L
    private var initialLoadTotal = 0
    private var initialLoadDone = 0

    /** Cached go-to file (keyed by settings value) to avoid SAF per viewport. */
    private var goToFileCache: Pair<String, String?>? = null

    private sealed class UndoOp {
        data class Added(val point: EditPoint) : UndoOp()
        data class DeletedOrig(val index: Int) : UndoOp()
        data class DeletedAdded(val point: EditPoint) : UndoOp()
        /** Several points deleted at once (a rectangle selection); undone together. */
        data class Batch(val ops: List<UndoOp>) : UndoOp()
    }

    /** Track recording (Record track / Stop recording track). */
    private var trackRecording = false
        set(v) { field = v; refreshToggleButtons() }
    private val trackPts = mutableListOf<DoubleArray>()

    /** True while a shapefile write runs on a worker thread. */
    private var writeBusy = false
    private var trackTick: Runnable? = null

    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())

    data class EditPoint(val e: Double, val n: Double, val name: String)

    /** Add layer: pick one or more files (a .shp plus its sidecars). */
    private val openLayers = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val intent = res.data ?: return@registerForActivityResult
        val uris = ArrayList<Uri>()
        intent.data?.let { uris.add(it) }
        val clip = intent.clipData
        if (clip != null) for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let { uris.add(it) }
        if (uris.isNotEmpty()) importLayers(uris.distinct())
    }

    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startLocationListener()
        else Toast.makeText(this, "Location permission denied - enter UTM by hand", Toast.LENGTH_LONG).show()
    }

    /**
     * Surface a crash from the previous run. Field crashes are hard to
     * reproduce, so the recorded summary is shown once on the next launch
     * instead of being lost in logcat.
     */
    private fun showCrashIfAny() {
        val summary = app?.consumeCrash() ?: return
        val where = app?.crashFile()?.absolutePath ?: "unavailable"
        Handler(Looper.getMainLooper()).postDelayed({
            StyledBuilder(this)
                .setTitle("The app closed unexpectedly")
                .setMessage("$summary\n\nFull log:\n$where")
                .setPositiveButton("OK", null)
                .show()
        }, 900)
    }

    // ---- layout roots, reparented on rotation (see relayout) ---------------
    private var rootLayout: LinearLayout? = null
    private var leftPanel: LinearLayout? = null

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        // Handled via android:configChanges so a rotation does NOT recreate the
        // activity: without it every rotation threw away mapStarted, the layer
        // list, the recorded-track buffer and the undo stack, and the app came
        // back on "Press Start_MAP" as if it had never run.
        super.onConfigurationChanged(newConfig)
        // The activity survives, so the view tree must be re-flowed by hand:
        // landscape puts the function buttons in a left column beside a much
        // wider map; portrait keeps the stacked layout.
        relayout()
    }

    /**
     * Portrait: buttons above the map (unchanged). Landscape: buttons in a left
     * column, map filling the rest. In landscape the 6 button rows share the
     * full screen height, so they stay finger-sized instead of collapsing to
     * ~20 px slivers.
     */
    private var gridPanel: LinearLayout? = null

    private fun relayout() {
        val root = rootLayout ?: return
        val left = leftPanel ?: return
        val landscape = resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        (left.parent as? ViewGroup)?.removeView(left)
        (mapView.parent as? ViewGroup)?.removeView(mapView)
        root.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        // Portrait only: in landscape the rows already fill the screen's height beside the map.
        // Rows keep the height they had in the 6-row grid; with fewer rows the map gets the room.
        val scale = if (landscape) 1f
            else ButtonScale.forModel(android.os.Build.MODEL) * MainButtons.GRID.size / ButtonScale.DESIGN_ROWS
        (gridPanel?.layoutParams as? LinearLayout.LayoutParams)?.let { it.weight = scale; gridPanel?.layoutParams = it }
        root.addView(
            left,
            if (landscape) {
                // Weights are proportional, so 0.66 : 1 gives the buttons ~40%
                // of the width. At 0.44 : 1 they got 31% and long labels broke
                // mid-word ("Delete_Poi nt").
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.66f)
            } else {
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, ButtonScale.portraitColumnWeight(scale))
            },
        )
        root.addView(
            mapView,
            if (landscape) {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = applicationContext as CollectorApp
        // Restore in-memory edits across configuration changes / recreate().
        savedInstanceState?.let { b ->
            val es = b.getDoubleArray("addedE") ?: doubleArrayOf()
            val ns = b.getDoubleArray("addedN") ?: doubleArrayOf()
            val names = b.getStringArray("addedNames") ?: arrayOf()
            addedPoints.clear()
            for (i in es.indices) {
                addedPoints.add(EditPoint(es[i], ns.getOrElse(i) { 0.0 }, names.getOrElse(i) { "" } ?: ""))
            }
            dirty = b.getBoolean("dirty", false)
            editing = b.getBoolean("editing", editing)
        }
        initMapDir()
        showCrashIfAny()
        if (!grantPromptShown && app.safTreeUri != null && !app.isGrantValid()) {
            grantPromptShown = true
            StyledBuilder(this)
                .setTitle("Data folder permission lost")
                .setMessage("The saved data folder permission is no longer available. Re-pick the folder in Settings, or use internal storage.")
                .setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                .setNegativeButton("Use internal storage") { _, _ ->
                    app.clearDataFolder()
                    app.clearStorageCache()
                    initMapDir()
                }
                .show()
        }

        supportActionBar?.hide()
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = LinearLayout(this).apply { setPadding(4, 4, 4, 4) }
        rootLayout = root
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val sys = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            v.setPadding(sys.left + 4, sys.top + 4, sys.right + 4, sys.bottom + 4)
            insets
        }

        // ---- title row: app name, yellow on dark blue, 70% height ------------
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Palette.TITLE_FILL)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val titleText = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Palette.TITLE_TEXT)
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(8, 2, 8, 2)
        }
        titleRow.addView(titleText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val titleParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, ButtonScale.TITLE_WEIGHT)

        // ---- title row: the app name only (the action bar; spec row 1) -------

        // ---- function grid: 6 rows x 4 columns (point_collector_ODS.ods) ----
        // Each start shares its cell with its stop (Start MAP / Close MAP, Start EDIT / Stop EDIT,
        // Record track / Stop track recording); the layout is MainButtons.GRID, Pan alone on the
        // last row.
        val actions: Map<String, () -> Unit> = mapOf(
            "start_map" to { if (mapStarted) closeMap() else startMapFlow() },
            "layer_settings" to { startActivity(Intent(this, LayerSettingsActivity::class.java)) },
            "select" to { armSelect() },
            "start_edit" to { if (editing) stopEditing() else startEditing() },
            "add_layer" to { pickLayer() },
            "unselect" to { unselect() },
            "settings" to { startActivity(Intent(this, SettingsActivity::class.java)) },
            "remove_layer" to { removeLayer() },
            "add_point" to { armAddPoint() },
            "exit" to { exitApp() },
            "go_to" to { goToDialog() },
            "delete_point" to { deletePoint() },
            "undo" to { undoLastEdit() },
            "pan" to { panMode() },
            "record_track" to { if (trackRecording) stopTrack() else startTrack() },
            "save_edits" to { saveEdits() },
            "centre" to { centerAtGps() },
            "zoom_in" to { zoomIn() },
            "zoom_out" to { zoomOut() },
            "mob" to { mob() },
        )
        toggleButtons.clear(); toggleDrawn.clear()
        // Buttons take ~30% of the screen, the map the remaining ~66%.
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (ids in MainButtons.GRID) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (id in ids) {
                // width 0 + weight: columns share the row; height fills the
                // row (the row height comes from the grid weight below).
                val cell: android.view.View = if (id == null) android.view.View(this)
                    else mapBtn(id, actions.getValue(id)).also {
                        if (id in MainButtons.TOGGLES || id in MainButtons.MODE_BUTTONS) toggleButtons[id] = it
                    }
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply { setMargins(2, 1, 2, 1) })
            }
            // Rows enlarged to 180% of previous height for easier tapping.
            val rowWeight = 1.8f
            grid.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, rowWeight))
        }
        // The grid lives in a left column that relayout() parents either above
        // the map (portrait) or beside it (landscape).
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(titleRow, titleParams)
        left.addView(grid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        leftPanel = left
        gridPanel = grid

        // ---- canvas ------------------------------------------------------------
        mapView = MapCanvasView(this)
        mapView.showP1P2P3 = false
        mapView.onSelectedChanged = { refreshToggleButtons() }
        mapView.onMapRect = { e0, n0, e1, n1 -> if (selectArm) selectInRect(e0, n0, e1, n1) }
        mapView.onMapTap = { e, n ->
            when {
                addArm -> placePoint(e, n)
                selectArm -> selectFeatureAt(e, n)
            }
        }
        // Panning reloads only after a meaningful move (loadViewport threshold).
        mapView.onPan = { loadViewport(false); updateOverlays() }
        // Two fingers zoom and pan in every mode. Moving the map while it follows the GPS stops the
        // following (like a Go-to pin) without turning Pan on, so Add_Point / Select still work.
        mapView.followingGps = { !mapView.panning && !viewPinned }
        mapView.onGesturePan = {
            viewPinned = true
            Toast.makeText(this, "Map moved - 'Center at your location' follows the GPS again", Toast.LENGTH_SHORT).show()
        }
        mapView.onGestureEnd = {
            if (mapStarted && !mapLoading) loadViewport(true)
            updateOverlays()
        }
        mapView.overlayProject = "Project: ${app.activeProject}"
        relayout()
        setContentView(root)
        startLocationListener()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val es = DoubleArray(addedPoints.size)
        val ns = DoubleArray(addedPoints.size)
        val names = arrayOfNulls<String>(addedPoints.size)
        addedPoints.forEachIndexed { i, p ->
            es[i] = p.e
            ns[i] = p.n
            names[i] = p.name
        }
        outState.putDoubleArray("addedE", es)
        outState.putDoubleArray("addedN", ns)
        outState.putStringArray("addedNames", names)
        outState.putBoolean("dirty", dirty)
        outState.putBoolean("editing", editing)
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelGpsAverage()
        autosaveStop()
        uiHandler.removeCallbacks(overlayTick)
        // Never throw a recording away here (Android may be closing the screen, not the user): stop the
        // timer and keep the journal, so the track is offered back at the next Start_MAP.
        if (trackRecording) suspendTrack()
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        locListener?.let { lm.removeUpdates(it) }
        locListener = null
        gnssCallback?.let { lm.unregisterGnssStatusCallback(it) }
        gnssCallback = null
    }

    // ---- autosave (Save Edits every N seconds, silent; blank = off) ----------

    private val autosaveHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var autosaveTick: Runnable? = null

    private fun autosaveStart() {
        autosaveStop()
        val s = settings.autosaveSeconds ?: return
        if (s <= 0) return
        val tick = object : Runnable {
            override fun run() {
                if (editing && dirty && !writeBusy) commitEdits(quiet = true)
                autosaveTick = this
                autosaveHandler.postDelayed(this, s * 1000L)
            }
        }
        autosaveTick = tick
        autosaveHandler.postDelayed(tick, s * 1000L)
    }

    private fun autosaveStop() {
        autosaveTick?.let { autosaveHandler.removeCallbacks(it) }
        autosaveTick = null
    }

    /** 1 s ticker: refreshes the Date/Time overlays (the other readouts move
     *  with the fix, the viewport, or a Go to… pick). */
    private val overlayTick = object : Runnable {
        override fun run() {
            if (mapStarted && ::mapView.isInitialized) updateOverlays()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onResume() {
        super.onResume()
        settings = loadSettings()
        // Another screen (Settings, Layer settings, healing) changed layers or the
        // project: refresh the remembered zone. Plain returns keep it.
        if (app.layersStamp != seenLayersStamp) {
            seenLayersStamp = app.layersStamp
            invalidateFirstZone()
        }
        autosaveStart()
        uiHandler.removeCallbacks(overlayTick)
        uiHandler.postDelayed(overlayTick, 1000L)
        // Settings → Layers folder → Change… may have swapped the backend.
        if (initMapDir() && mapStarted) {
            Toast.makeText(
                this,
                "Layers folder changed — Close MAP then Start MAP to load it",
                Toast.LENGTH_LONG,
            ).show()
        }
        if (::mapView.isInitialized) {
            mapView.overlayProject = "Project: ${app.activeProject}"
            updateOverlays()
        }
    }

    override fun onPause() {
        autosaveStop()
        uiHandler.removeCallbacks(overlayTick)
        super.onPause()
    }

    /** Re-resolves the layer folder; returns true when it changed since last time. */
    private fun initMapDir(): Boolean {
        val key = app.safTreeUri?.toString() ?: "file"
        val changed = key != mapDirKey
        if (changed) invalidateFirstZone()
        mapDirKey = key
        // No SAF folder picked yet: private empty dir (never the old BAF_cap
        // Download/ForestPoints) so the "pick a folder" hints show instead of
        // silently loading stale files.
        mapDir = app.safTreeUri?.let { SafMapDir(this, it) }
            ?: FileMapDir(File(cacheDir, "no-folder-picked"))
        return changed
    }

    /** The buttons that change with state (shared start/stop cells, Center, Pan), by id. */
    private val toggleButtons = mutableMapOf<String, Button>()
    /** The state each of [toggleButtons] was last drawn in, so a refresh only redraws what changed. */
    private val toggleDrawn = mutableMapOf<String, Boolean>()

    /** Whether the thing a shared start/stop cell controls is running, or Center / Pan's mode is on. */
    private fun toggleOn(id: String): Boolean = when (id) {
        "start_map" -> mapStarted
        "start_edit" -> editing
        "record_track" -> trackRecording
        "pan" -> mapStarted && ::mapView.isInitialized && mapView.panning
        "centre" -> mapStarted && ::mapView.isInitialized && !mapView.panning && !viewPinned
        "select" -> selectArm
        // Select works on the editable layer only, so anything selected while editing can be deleted
        "delete_point" -> editing && ::mapView.isInitialized && mapView.selected.isNotEmpty()
        else -> false
    }

    /**
     * Show Close MAP / Stop EDIT / Stop track recording while their activity runs, the start otherwise;
     * the red dot on Center while the map follows the GPS, the red hand on Pan while Pan mode is on.
     */
    private fun refreshToggleButtons() {
        for ((id, b) in toggleButtons) {
            val on = toggleOn(id)
            if (toggleDrawn[id] == on) continue
            toggleDrawn[id] = on
            styleMapBtn(b, MainButtons.look(id, on))
        }
    }

    /**
     * One main-page button.
     *
     * Coloured by what it does, matching Forest Navigator so a crew who knows one app
     * knows this one; several are pictures instead of words (MainButtons.look).
     */
    private fun mapBtn(id: String, onClick: () -> Unit): Button {
        // No default button style: it inflates a ripple background and a press-shadow animator for each
        // of the buttons (about 11 ms apiece on the BV5200 at start), and both are replaced below.
        val b = Button(this, null, 0, 0).apply {
            gravity = android.view.Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            isAllCaps = false
            setPadding(2, 2, 2, 2)
            backgroundTintList = null
            setOnClickListener { onClick() }
        }
        val on = toggleOn(id)
        toggleDrawn[id] = on
        styleMapBtn(b, MainButtons.look(id, on))
        return b
    }

    private fun styleMapBtn(b: Button, look: MainButtons.Look) {
        val d = resources.displayMetrics.density
        b.text = look.label
        b.contentDescription = look.description
        // Text grows as far as it can while staying inside the button (never cut off), at most two lines.
        b.maxLines = 2
        b.setAutoSizeTextTypeUniformWithConfiguration(8, if (look.bigText) 30 else 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        b.setTextColor(look.text)
        val face = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = (4 * d).toInt().toFloat()
            val w = if (look.thinBorder) d.toInt().coerceAtLeast(1) else (2 * d).toInt().coerceAtLeast(2)
            setColor(look.fill); setStroke(w, look.border)
        }
        b.background = look.icon?.let { IconFace(face, getDrawable(it)!!, look.iconFraction) } ?: face
    }

    // ---- GPS -----------------------------------------------------------------

    @SuppressLint("MissingPermission")
    fun startLocationListener() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        latestLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        if (gnssCallback == null) {
            val cb = object : android.location.GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: android.location.GnssStatus) {
                    satCount = status.satelliteCount
                    if (::mapView.isInitialized) updateOverlays()
                }
            }
            gnssCallback = cb
            @Suppress("DEPRECATION")
            lm.registerGnssStatusCallback(cb)
        }
        if (locListener != null) return
        // Every abstract method must be implemented, not just onLocationChanged.
        // On API 28 (Android 9) LocationListener also declares abstract
        // onProviderEnabled/onProviderDisabled/onStatusChanged; a class that
        // omits them throws AbstractMethodError the moment the platform calls
        // one - which happens whenever GPS is toggled or power saving disables
        // the provider. That is a hard crash in the field, not a silent no-op.
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: android.location.Location) {
                latestLoc = loc
                onFix(loc)
                feedGpsAverage(loc)
            }

            @Deprecated("Required on API < 29; the platform no longer calls it.")
            override fun onStatusChanged(
                provider: String?,
                status: Int,
                extras: android.os.Bundle?,
            ) {
            }

            override fun onProviderEnabled(provider: String) {
                android.util.Log.i("GPS", "provider enabled: $provider")
            }

            override fun onProviderDisabled(provider: String) {
                // No fix will arrive until the user re-enables GPS. Say so
                // rather than leaving a stale marker on the map.
                android.util.Log.i("GPS", "provider disabled: $provider")
                latestLoc = null
                if (::mapView.isInitialized) {
                    mapView.setGpsMarker(0.0, 0.0, 0.0, false)
                    updateOverlays()
                }
            }
        }
        locListener = listener
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
        lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 0f, listener)
    }

    private fun onFix(loc: android.location.Location) {
        // Working zone, never the fix's natural zone: across a zone boundary
        // natural-zone metres land hundreds of km off on a working-zone map.
        val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, workingZoneQuick())
        if (mapStarted && ::mapView.isInitialized && !mapView.panning && !viewPinned) {
            // GPS wobble while standing still is not a move: the marker moves, the map waits until the fix
            // has drifted a visible distance (each move used to re-render every layer, every second)
            val (we, _) = mapView.windowMeters()
            if (ViewShift.shouldFollow(mapView.centerE, mapView.centerN, e, n, we / mapView.width.coerceAtLeast(1),
                    mapView.width, mapView.height)) {
                mapView.centerE = e
                mapView.centerN = n
                loadViewport(false)
            }
        }
        // The cross keeps moving while the map is panned or pinned (two-finger moves make that common):
        // a frozen cross would show you where you were, not where you are.
        if (mapStarted && ::mapView.isInitialized) mapView.setGpsMarker(e, n, loc.accuracy.toDouble(), true)
        updateOverlays()
    }

    /**
     * MOB: capture the live fix into the fixed POINTS.shp layer with an
     * auto DDHHMM name the user may change before saving. When POINTS is the
     * active editable layer the point joins the edit buffer (saved with Save
     * Edits); otherwise it is appended to POINTS.shp straight away so an
     * unrelated edit session can never clobber it.
     */
    private fun mob() {
        if (!mapStarted) { Toast.makeText(this, "Start MAP first", Toast.LENGTH_SHORT).show(); return }
        val loc = latestLoc
        if (loc == null) { Toast.makeText(this, "No GPS fix yet", Toast.LENGTH_LONG).show(); return }
        if (refuseStaleFix("record the MOB point")) return
        if (!GpsQuality.accuracyOk(loc.accuracy, settings.gpsAccuracyThresholdM)) {
            Toast.makeText(this, "GPS accuracy ${loc.accuracy.toInt()} m exceeds threshold ${settings.gpsAccuracyThresholdM.toInt()} m - not recorded", Toast.LENGTH_LONG).show()
            return
        }
        val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, workingZone())
        mapView.centerE = e
        mapView.centerN = n
        if (stem(editableName).equals("points", true)) {
            if (!editing) { Toast.makeText(this, "Start EDIT first", Toast.LENGTH_SHORT).show(); return }
            placePoint(e, n, Utm.mobAutoName(System.currentTimeMillis()))
        } else {
            mobDirect(e, n)
        }
    }

    private fun mobDirect(e: Double, n: Double) {
        val input = EditText(this).apply {
            setText(Utm.mobAutoName(System.currentTimeMillis()))
            setSingleLine(true)
            textSize = 12f
            setSelectAllOnFocus(true)
        }
        StyledBuilder(this)
            .setTitle("MOB point")
            .setMessage("Name stored in POINTS.shp (Name, up to 15 chars)")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { Utm.mobAutoName(System.currentTimeMillis()) }
                // Off the UI thread: 5 SAF writes cost ~20 s on a slow phone.
                runWrite("Saving MOB point…") { appendPointsFile(name, e, n) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Append one named point to POINTS.shp/.shx/.dbf, preserving existing rows.
     * Coordinates are stored in the file's native CRS: a WGS84 (global) file
     * gets degrees (converted from working-zone metres), otherwise metres.
     * A WGS84 sidecar is never rewritten to UTM.
     */
    private fun appendPointsFile(name: String, e: Double, n: Double): String {
        val base = "points"
        val shpFile = mapDir.listFiles().firstOrNull { stem(it).equals(base, true) && it.endsWith(".shp", true) }
        // A POINTS.shp that does not exist yet is created as WGS 84 degrees
        // (the MOB feed's CRS). An existing file keeps its own CRS, and its
        // .prj is never touched — the data below is written in that same CRS,
        // so the .prj and the coordinates can never disagree.
        val isNew = shpFile == null
        val fileCrs = shpFile?.let { Utm.classifyCrs(prjFor(it)) } ?: Utm.Crs.WGS84_DEGREES
        val coords = ArrayList<DoubleArray>()
        val names = ArrayList<String>()
        val existingGnssRows = ArrayList<List<String>>()
        if (shpFile != null) {
            try {
                val bytes = mapDir.readFile(shpFile)
                if (bytes != null) {
                    for (s in ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18)) {
                        val c = s.parts.firstOrNull()?.firstOrNull() ?: continue
                        coords.add(doubleArrayOf(c[0], c[1]))
                    }
                }
            } catch (ex: Exception) { }
            names.addAll(pointsDbfNames())
            existingGnssRows.addAll(pointsDbfRows())
        }
        if (fileCrs == Utm.Crs.WGS84_DEGREES) {
            val (lat, lon) = Utm.utmToLatLon(e, n, workingZone())
            coords.add(doubleArrayOf(lon, lat))
        } else {
            coords.add(doubleArrayOf(e, n))
        }
        names.add(name)
        val gnssRows = ArrayList<List<String>>()
        for (i in 0 until coords.size - 1) {
            val er = existingGnssRows.getOrNull(i)
            gnssRows.add(listOf(
                names.getOrNull(i).orEmpty(),
                er?.getOrNull(1).orEmpty(),
                er?.getOrNull(2).orEmpty(),
                er?.getOrNull(3).orEmpty(),
            ))
        }
        val sat = if (satCount < 0) 0 else satCount
        val locForMeta = latestLoc
        val newMeta = if (locForMeta != null) GpsQuality.capture(locForMeta, sat) else GpsQuality.GnssMeta(0.0, "UNKNOWN", sat)
        val newRow = mutableListOf(name)
        newRow.addAll(GpsQuality.rowValues(newMeta))
        gnssRows.add(newRow)
        val dbfFields = listOf(
            ShpFormat.DbfField("Name", 'C', 15, 0),
            ShpFormat.DbfField("HDOP", 'N', 6, 2),
            ShpFormat.DbfField("FIX_TYPE", 'C', 8, 0),
            ShpFormat.DbfField("SATS", 'N', 3, 0),
        )
        var ok = writeMapFile("$base.shp", ShpFormat.buildPointShp(coords))
        ok = writeMapFile("$base.shx", ShpFormat.buildPointShx(coords)) && ok
        ok = writeMapFile("$base.dbf", ShpFormat.buildDbfFields(dbfFields, gnssRows)) && ok
        if (ok) {
            // Sidecars: only for a brand-new file, and always as WGS 84 so the
            // .prj matches the degrees just written. Rewriting them on every
            // MOB cost seconds of SAF writes; rewriting them for an existing
            // file would relabel it and corrupt it.
            if (isNew) {
                ShpAuxiliaryExporter.writeCrsSidecars(
                    mapAuxStorage(),
                    base,
                    ShpAuxiliaryExporter.PRJ_WGS84,
                )
            }
            runOnUiThread { refreshPointsLayer() }
            return "MOB saved: $name"
        }
        return "MOB save failed - check folder write permission"
    }

    /** Existing NAME values of POINTS.shp (empty when absent/unreadable). */
    private fun pointsDbfNames(): List<String> {
        val dbfName = shpFileFor("points")?.let { listFileFor(it, ".dbf") } ?: return emptyList()
        val db = try { mapDir.readFile(dbfName) } catch (ex: Exception) { null } ?: return emptyList()
        return try {
            val fields = ShpFormat.dbfHeader(db).fields
            val idx = fields.indexOfFirst { it.name.equals("Name", ignoreCase = true) }
            if (idx < 0) emptyList()
            else ShpFormat.readDbfRows(db).map { it.values.getOrNull(idx) ?: "" }
        } catch (ex: Exception) { emptyList() }
    }
    /** Existing POINTS.dbf rows as [Name, HDOP, FIX_TYPE, SATS], blanks for missing columns. */
    private fun pointsDbfRows(): List<List<String>> {
        val dbfName = shpFileFor("points")?.let { listFileFor(it, ".dbf") } ?: return emptyList()
        val db = try { mapDir.readFile(dbfName) } catch (ex: Exception) { null } ?: return emptyList()
        return try {
            val fields = ShpFormat.dbfHeader(db).fields
            val nameIdx = fields.indexOfFirst { it.name.equals("Name", ignoreCase = true) }
            val hdopIdx = fields.indexOfFirst { it.name.equals("HDOP", ignoreCase = true) }
            val fixIdx = fields.indexOfFirst { it.name.equals("FIX_TYPE", ignoreCase = true) }
            val satsIdx = fields.indexOfFirst { it.name.equals("SATS", ignoreCase = true) }
            ShpFormat.readDbfRows(db).map { row ->
                val vals = row.values
                listOf(
                    if (nameIdx < 0) "" else vals.getOrNull(nameIdx).orEmpty(),
                    if (hdopIdx < 0) "" else vals.getOrNull(hdopIdx).orEmpty(),
                    if (fixIdx < 0) "" else vals.getOrNull(fixIdx).orEmpty(),
                    if (satsIdx < 0) "" else vals.getOrNull(satsIdx).orEmpty(),
                )
            }
        } catch (ex: Exception) { emptyList() }
    }

    /** Re-read POINTS.shp into its display layer after a direct MOB append. */
    private fun refreshPointsLayer() {
        var layer = mapView.layers.firstOrNull { it.name.equals("points", true) }
        if (layer == null) {
            // POINTS.shp was just created by MOB (absent at Start_MAP): add the
            // layer so the saved point shows without a map restart.
            showImportedLayer("points")
            layer = mapView.layers.firstOrNull { it.name.equals("points", true) } ?: return
            if (layer.labelField == null) layer.labelField = "Name"
        }
        val file = shpFileFor("points") ?: return
        val bytes = try { mapDir.readFile(file) } catch (ex: Exception) { null } ?: return
        val raw = try {
            ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18)
        } catch (ex: Exception) { emptyList() }
        // WGS84 (global) file: project to working-zone metres like loadViewport
        // does, or degrees plot as metres until the next viewport reload.
        val shapes = if (Utm.classifyCrs(prjFor(file)) == Utm.Crs.WGS84_DEGREES) {
            toUtm(raw, workingZone())
        } else raw
        val labels = fieldLabels(file, "Name")
        layer.shapes = shapes.mapIndexed { i, s ->
            s.copy(label = labels.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: "POINTS_${i + 1}")
        }
        mapView.invalidate()
    }

    // ---- layers ---------------------------------------------------------------

    private fun stem(name: String): String = name.substringBeforeLast('.')

    /** The .shp that is exactly layer [name] (any case); never one whose name merely contains it. */
    private fun shpFileFor(name: String): String? = LayerImport.findShp(mapDir.listFiles(), name)

    /** Shape type -> canvas kind; shared with the Layer settings page. */
    private fun kindFor(shapeType: Int?): MapCanvasView.MapLayer.Kind =
        LayerStyle.kindFor(shapeType)

    /** Sidecar .prj text for a shapefile (tries .prj/.PRJ/.Prj), or null. */
    private fun prjFor(shpName: String): String? {
        val stem = stem(shpName)
        for (ext in listOf("prj", "PRJ", "Prj")) {
            val hit = mapDir.listFiles().firstOrNull { it.equals("$stem.$ext", false) }
            if (hit != null) {
                try {
                    return LayerImport.decodePrj(mapDir.readFile(hit))
                } catch (e: Exception) { /* fall through */ }
            }
        }
        return null
    }

    /** Geographic (degrees) shapes projected into the working UTM zone, with fresh bbox. */
    private fun toUtm(shapes: List<ShpFormat.Shape>, zone: Int): List<ShpFormat.Shape> =
        shapes.map { s ->
            val parts = s.parts.map { part ->
                part.map { pt ->
                    val (e, n) = Utm.wgs84ToUtmZone(pt[1], pt[0], zone)
                    doubleArrayOf(e, n)
                }
            }
            val xs = parts.flatten().map { it[0] }
            val ys = parts.flatten().map { it[1] }
            if (xs.isEmpty()) s else s.copy(
                parts = parts,
                xmin = xs.min(), ymin = ys.min(), xmax = xs.max(), ymax = ys.max(),
            )
        }

    /**
     * File-native shapes → working-zone UTM metres. UTM passes through;
     * WGS84 goes direct; Albers (VRI/BC-wide) routes via lat/lon using the
     * layer's own .prj parameters. Unparseable Albers yields nothing (never
     * garbage) — the layer simply stays empty with its toast already shown.
     */
    private fun projectShapes(
        shapes: List<ShpFormat.Shape>,
        crs: Utm.Crs,
        file: String?,
        southern: Boolean = false,
        linearScale: Double = 1.0,
    ): List<ShpFormat.Shape> {
        val zone = workingZone()
        val prjText = file?.let { prjFor(it) }
        val datum = Ntv2.detectDatum(prjText)
        return when (crs) {
            Utm.Crs.WGS84_DEGREES -> toUtm(shapes.map { s ->
                s.copy(parts = s.parts.map { part ->
                    part.map { pt ->
                        val (sLon, sLat) = Ntv2.transform(pt[0], pt[1], datum, Ntv2.Datum.WGS84, ntv2Grid)
                        doubleArrayOf(sLon, sLat)
                    }
                })
            }, zone)
            Utm.Crs.UTM_METERS -> {
                if (linearScale != 1.0) {
                    shapes.map { s ->
                        s.copy(parts = s.parts.map { part ->
                            part.map { pt -> doubleArrayOf(pt[0] * linearScale, pt[1] * linearScale) }
                        }, xmin = s.xmin * linearScale, ymin = s.ymin * linearScale,
                        xmax = s.xmax * linearScale, ymax = s.ymax * linearScale)
                    }
                } else shapes
            }
            Utm.Crs.ALBERS -> {
                val params = file?.let { prjFor(it) }?.let { Albers.params(it) }
                    ?: return emptyList()
                toUtm(shapes.map { s ->
                    s.copy(parts = s.parts.map { part ->
                        part.map { pt ->
                            val (lat, lon) = Albers.toWgs84(pt[0] * linearScale, pt[1] * linearScale, params)
                            val (sLon, sLat) = Ntv2.transform(lon, lat, datum, Ntv2.Datum.WGS84, ntv2Grid)
                            doubleArrayOf(sLon, sLat)
                        }
                    })
                }, zone)
            }
            Utm.Crs.LAMBERT -> {
                val params = file?.let { prjFor(it) }?.let { Lambert.params(it) }
                    ?: return emptyList()
                toUtm(shapes.map { s ->
                    s.copy(parts = s.parts.map { part ->
                        part.map { pt ->
                            val (lat, lon) = Lambert.toWgs84(pt[0] * linearScale, pt[1] * linearScale, params)
                            val (sLon, sLat) = Ntv2.transform(lon, lat, datum, Ntv2.Datum.WGS84, ntv2Grid)
                            doubleArrayOf(sLon, sLat)
                        }
                    })
                }, zone)
            }
            Utm.Crs.MERCATOR -> {
                toUtm(shapes.map { s ->
                    s.copy(parts = s.parts.map { part ->
                        part.map { pt ->
                            val (lat, lon) = Mercator.toWgs84(pt[0] * linearScale, pt[1] * linearScale)
                            val (sLon, sLat) = Ntv2.transform(lon, lat, datum, Ntv2.Datum.WGS84, ntv2Grid)
                            doubleArrayOf(sLon, sLat)
                        }
                    })
                }, zone)
            }
            else -> shapes
        }
    }

    /**
     * Working-zone UTM metres → file-native coords for saves. Mirrors
     * [projectShapes]; UTM passes through.
     */
    private fun unprojectPoint(e: Double, n: Double, crs: Utm.Crs, file: String?, southern: Boolean = false, linearScale: Double = 1.0): DoubleArray {
        val zone = workingZone()
        return when (crs) {
            Utm.Crs.WGS84_DEGREES -> {
                val (lat, lon) = Utm.utmToLatLon(e, n, zone, southern)
                doubleArrayOf(lon, lat)
            }
            Utm.Crs.UTM_METERS -> {
                doubleArrayOf(e / linearScale, n / linearScale)
            }
            Utm.Crs.ALBERS -> {
                val params = file?.let { prjFor(it) }?.let { Albers.params(it) }
                    ?: return doubleArrayOf(e, n)
                val (lat, lon) = Utm.utmToLatLon(e, n, zone, southern)
                val (ae, an) = Albers.fromWgs84(lat, lon, params)
                doubleArrayOf(ae / linearScale, an / linearScale)
            }
            Utm.Crs.LAMBERT -> {
                val params = file?.let { prjFor(it) }?.let { Lambert.params(it) }
                    ?: return doubleArrayOf(e, n)
                val (lat, lon) = Utm.utmToLatLon(e, n, zone, southern)
                val (le, ln) = Lambert.fromWgs84(lat, lon, params)
                doubleArrayOf(le / linearScale, ln / linearScale)
            }
            Utm.Crs.MERCATOR -> {
                val (lat, lon) = Utm.utmToLatLon(e, n, zone, southern)
                val (me, mn) = Mercator.fromWgs84(lat, lon)
                doubleArrayOf(me / linearScale, mn / linearScale)
            }
            else -> doubleArrayOf(e, n)
        }
    }

    /** Specs from the active project (fresh read every map start). */
    private fun loadSpecs(): List<LayerStyle.LayerSpec> {
        val text = projectDocText() ?: return emptyList()
        return try {
            LayerStyle.parseProject(text)
        } catch (e: Exception) { emptyList() }
    }

    private fun applySpec(
        layer: MapCanvasView.MapLayer,
        spec: LayerStyle.LayerSpec?,
        kind: MapCanvasView.MapLayer.Kind,
    ) {
        // Note: MapLayer.color is fixed at construction (resolved in
        // defaultLayers); this fills the remaining style fields only.
        layer.visible = spec?.visible ?: true
        when (kind) {
            MapCanvasView.MapLayer.Kind.POINT ->
                layer.pointSymbol = LayerStyle.pointSymbolOf(spec?.symbolRaw.orEmpty())
            MapCanvasView.MapLayer.Kind.LINE ->
                layer.lineSymbol = LayerStyle.lineSymbolOf(spec?.symbolRaw.orEmpty())
            MapCanvasView.MapLayer.Kind.POLYGON ->
                layer.polySymbol = LayerStyle.polySymbolOf(spec?.symbolRaw.orEmpty())
        }
        layer.symbolSizeDp = spec?.sizeDp ?: 2f
        layer.labelField = spec?.labelField
            ?: if (layer.name.equals("Ground_Call", true)) "Call_Num" else null
        layer.labelSizeSp = spec?.labelSizeSp ?: 7f
        layer.borderColor = spec?.colorRaw?.let { LayerStyle.borderOf(it) } ?: layer.color
    }

    private data class LayerBuild(
        val layers: List<MapCanvasView.MapLayer>,
        val skipped: List<String>,
        /** Union bbox in working-zone metres (UTM + projected WGS84), or null. */
        val dataBbox: DoubleArray?,
    )

    private fun defaultLayers(): LayerBuild {
        val specs = loadSpecs()
        val files = mapDir.listFiles().filter { it.endsWith(".shp", true) }
        val match = LayerStyle.match(files, specs)
        // Active editable: XGV_MP when eligible, else POINTS, else first eligible.
        editableName = match.activeEditable?.let { stem(it) } ?: EDITABLE_DEFAULT
        val skipped = mutableListOf<String>()
        val out = mutableListOf<MapCanvasView.MapLayer>()
        var ci = 0
        var bx0 = Double.MAX_VALUE; var by0 = Double.MAX_VALUE
        var bx1 = -Double.MAX_VALUE; var by1 = -Double.MAX_VALUE
        var haveBbox = false
        fun expandBbox(x0: Double, y0: Double, x1: Double, y1: Double) {
            if (!x0.isFinite() || !y0.isFinite() || !x1.isFinite() || !y1.isFinite()) return
            if (x0 > x1 || y0 > y1) return
            // Plausible UTM North metres; rejects empty (0,0,0,0) and garbage.
            if (x0 < 100000 || x1 > 900000 || y0 < 0 || y1 > 10000000) return
            bx0 = minOf(bx0, x0); by0 = minOf(by0, y0)
            bx1 = maxOf(bx1, x1); by1 = maxOf(by1, y1)
            haveBbox = true
        }
        // Canvas draws in list order (later = on top): reverse display order.
        for (entry in match.ordered.reversed()) {
            val f = entry.file
            val spec = entry.spec
            val isEditable = stem(f).equals(editableName, true)
            // OFF layers (and only they) skip header/.prj reads entirely —
            // with most of 21 layers off, this is the bulk of Start_MAP I/O.
            // The active editable file always gets its stub/row.
            if (!isEditable && spec?.visible == false) continue
            // Header only — reading the whole (possibly multi-MB) layer here was
            // the main lag on slow devices; shapes load later in loadViewport.
            val bytes = try { mapDir.readHeader(f, 100) } catch (e: Exception) { null }
            if (bytes == null) {
                // Editable file may not exist on disk yet: styled stub.
                if (!isEditable) continue
                val color = if (spec?.colorRaw?.isNotBlank() == true) LayerStyle.colorOf(spec.colorRaw) else 0xFF2E7D32.toInt()
                out.add(MapCanvasView.MapLayer(stem(f), color, 10f, MapCanvasView.MapLayer.Kind.POINT, true).apply {
                    file = f
                    applySpec(this, spec, MapCanvasView.MapLayer.Kind.POINT)
                    if (labelField == null) labelField = LABEL_FIELD
                })
                continue
            }
            // Single-UTM-zone policy: non-UTM layers are skipped with a warning
            // instead of drawing garbage. Geographic (WGS84) layers convert.
            // Use saved CRS override if present, otherwise read from .prj
            val layerCrs = spec?.let { LayerStyle.toLayerCrs(it) } ?: Utm.classify(prjFor(f))
            val crs = layerCrs.kind
            if (crs == Utm.Crs.OTHER) {
                skipped.add(stem(f))
                continue
            }
            val kind = try {
                val info = ShpFormat.shpHeader(bytes)
                // Union working-zone bbox for data-aware centering (empty and
                // garbage bboxes rejected inside expandBbox).
                if (info != null) {
                    when (crs) {
                        Utm.Crs.UTM_METERS -> expandBbox(info.xmin, info.ymin, info.xmax, info.ymax)
                        Utm.Crs.WGS84_DEGREES -> {
                            val zone = workingZone()
                            val corners = listOf(
                                Utm.wgs84ToUtmZone(info.ymin, info.xmin, zone),
                                Utm.wgs84ToUtmZone(info.ymin, info.xmax, zone),
                                Utm.wgs84ToUtmZone(info.ymax, info.xmin, zone),
                                Utm.wgs84ToUtmZone(info.ymax, info.xmax, zone),
                            )
                            expandBbox(
                                corners.minOf { it.first }, corners.minOf { it.second },
                                corners.maxOf { it.first }, corners.maxOf { it.second },
                            )
                        }
                        else -> {}
                    }
                }
                kindFor(info?.shapeType)
            } catch (e: Exception) { MapCanvasView.MapLayer.Kind.LINE }
            val color = if (spec?.colorRaw?.isNotBlank() == true) LayerStyle.colorOf(spec.colorRaw)
            else LAYER_COLORS[ci++ % LAYER_COLORS.size]
            out.add(MapCanvasView.MapLayer(stem(f), color, 2f, kind, isEditable).apply {
                file = f
                this.crs = crs
                this.southern = layerCrs.southern
                this.linearScale = layerCrs.linearScale
                applySpec(this, spec, kind)
            })
        }
        // Toasts need the main thread (this runs on layerLoader): the caller
        // reports skipped layers.
        return LayerBuild(
            out,
            skipped,
            if (haveBbox) doubleArrayOf(bx0, by0, bx1, by1) else null,
        )
    }

    private fun fieldLabels(shpFile: String, field: String): List<String> {
        val dbfName = listFileFor(shpFile, ".dbf") ?: return emptyList()
        val dbfBytes = mapDir.readFile(dbfName) ?: return emptyList()
        return try {
            val fields = ShpFormat.dbfHeader(dbfBytes).fields
            val idx = fields.indexOfFirst { it.name.equals(field, ignoreCase = true) }
            if (idx < 0) emptyList()
            else ShpFormat.readDbfRows(dbfBytes).map { it.values.getOrNull(idx) ?: "" }
        } catch (e: Exception) { emptyList() }
    }

    /**
     * Start_MAP entry: with several project files present, let the user pick
     * which map (project) to open first; a single project starts directly.
     */
    private fun startMapFlow() {
        if (mapView.layers.isNotEmpty()) {
            Toast.makeText(this, "Map already started", Toast.LENGTH_SHORT).show()
            return
        }
        // Listing the data folder can take seconds on a slow phone: do it on a
        // worker behind the blocking box, then carry on from the main thread.
        ProgressRun.run(this, "Start MAP", "Looking for map projects…", { _ ->
            try { app.listProjects() } catch (e: Exception) { emptyList() }
        }) { result ->
            chooseProjectThenStart(result.getOrNull().orEmpty())
        }
    }

    private fun chooseProjectThenStart(projects: List<String>) {
        if (mapView.layers.isNotEmpty() || mapLoading) {
            Toast.makeText(this, "Map already started", Toast.LENGTH_SHORT).show()
            return
        }
        if (projects.size <= 1) {
            if (projects.size == 1) app.setActiveProject(projects[0])
            startMap()
            return
        }
        var picked = projects.indexOf(app.activeProject).takeIf { it >= 0 } ?: 0
        // Backups are listed so a project file can be brought back, but marked: they are
        // something to restore from, not something to work on.
        val labels = projects.map { name ->
            val n = app.backupIndexOf(name)
            if (n == null) name else "$name  (backup $n - open to restore)"
        }.toTypedArray()
        StyledBuilder(this)
            .setTitle("Open map")
            .setSingleChoiceItems(labels, picked) { _, which -> picked = which }
            .setPositiveButton("Open") { dialog, _ ->
                app.setActiveProject(projects[picked])
                dialog.dismiss()
                startMap()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startMap() {
        if (mapView.layers.isNotEmpty() || mapLoading) {
            Toast.makeText(this, "Map already started", Toast.LENGTH_SHORT).show()
            return
        }
        mapLoading = true
        mapStarted = true
        mapView.started = true
        mapView.panning = false
        viewPinned = false
        loadSeq++
        settings = loadSettings()
        invalidateFirstZone()
        mapView.scaleDenominator = settings.defaultScale.coerceIn(settings.zoomMin, settings.zoomMax)
        mapView.minScale = settings.zoomMin
        mapView.maxScale = settings.zoomMax
        Toast.makeText(this, "Map started — loading layers…", Toast.LENGTH_SHORT).show()
        layerLoader.execute {
            try {
                // Fresh answer for this session (files may have been copied in since
                // last time), worked out here so the main thread never has to.
                runCatching { zoneCache.refreshNow() }
                // On a worker, before anything reads the project file: a fresh folder gets
                // a project file, and one whose layers changed gets brought into line.
                // Only ever called with a folder that was actually read, so a failed read
                // can never be mistaken for a folder that has no layers.
                runCatching {
                    val stems = mapDir?.listFiles().orEmpty()
                        .filter { it.endsWith(".shp", true) }
                        .map { it.substringBeforeLast('.') }
                    if (stems.isNotEmpty()) app.ensureProject(stems)
                }
                val build = defaultLayers()
                // Raster basemap (Phase 6): load behind the feature flag.
                val rasterConfig = RasterConfig.parse(projectDocText() ?: "{}")
                var rasterLayerToSet: RasterLayer? = null
                var geoTiffToSet: GeoTiffLayer? = null
                var rasterEnabledToSet = false
                var rasterToast: String? = null
                if (rasterConfig.enabled && !rasterConfig.file.isNullOrBlank()) {
                    val path = rasterConfig.file!!
                    val ext = path.substringAfterLast('.').lowercase()
                    if (ext == "mbtiles") {
                        val reader = MbTilesReader.open(path)
                        if (reader == null) {
                            if (loadedRasterPath != path) rasterToast = "Raster basemap could not be opened"
                        } else {
                            val prjText = rasterConfig.crs ?: try {
                                val prjPath = path.substringBeforeLast('.') + ".prj"
                                java.io.File(prjPath).takeIf { it.exists() }?.readText()
                            } catch (_: Exception) { null }
                            val crs = RasterCrs.classify(reader.format, reader.metadata, prjText, workingZone())
                            if (crs != RasterCrs.WEB_MERCATOR && crs != RasterCrs.UTM_MATCH) {
                                reader.close()
                                if (loadedRasterPath != path) rasterToast = "Raster basemap skipped: unclassifiable CRS"
                            } else {
                                rasterLayerToSet = RasterLayer(reader, TileCache(20 * 1024 * 1024), reader.minZoom, reader.maxZoom, workingZone())
                                rasterEnabledToSet = true
                            }
                        }
                        loadedRasterPath = path
                    } else if (ext == "tif" || ext == "tiff") {
                        // read in place, a few tiles at a time: the basemap can be hundreds of MB
                        val opened = openGeoTiff(path, rasterConfig.crs)
                        if (opened.layer != null) {
                            geoTiffToSet = opened.layer
                            rasterEnabledToSet = true
                        }
                        if (loadedRasterPath != path) rasterToast = opened.message
                        loadedRasterPath = path
                    }
                }
                val layers = build.layers
                // Editable CRS comes from the layer list (canvas layers not added yet).
                val editableCrs = layers.firstOrNull { it.name.equals(editableName, true) }?.crs
                    ?: Utm.Crs.UTM_METERS
                val editable = loadEditableData(editableCrs)
                runOnUiThread {
                    // Guard on mapStarted/isDestroyed only — loadViewport has its
                    // own seq counter, and a GPS fix during the load must not
                    // invalidate this apply.
                    mapLoading = false
                    if (!mapStarted || isDestroyed) { geoTiffToSet?.close(); return@runOnUiThread }
                    if (rasterToast != null) {
                        Toast.makeText(this, rasterToast, Toast.LENGTH_LONG).show()
                    }
                    mapView.rasterLayer = rasterLayerToSet
                    mapView.geoTiffLayer?.close()
                    mapView.geoTiffLayer = geoTiffToSet?.apply {
                        onReady = { mapView.invalidate() }
                        onFailed = {
                            if (!rasterOomReported) {
                                rasterOomReported = true
                                Toast.makeText(this@MapActivity, "The basemap could not be drawn here (${it.javaClass.simpleName}). Zoom in, or switch the basemap off in Settings.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    mapView.rasterEnabled = rasterEnabledToSet
                    if (build.skipped.isNotEmpty()) {
                        Toast.makeText(
                            this,
                            "Skipped (not UTM Zone 10N): ${build.skipped.joinToString()}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    // CRS conflict check
                    val crsKinds = build.layers.map { it.crs }.distinct()
                    if (crsKinds.size > 1) {
                        Toast.makeText(
                            this,
                            "CRS conflict: layers use different projections (${crsKinds.joinToString()})",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    for (d in layers) {
                        val f = shpFileFor(d.name)
                        if (f == null) {
                            // Editable layer may not exist on disk yet; keep it with no shapes.
                            if (d.editable) mapView.addLayer(d)
                            continue
                        }
                        d.file = f
                        // NOTE: do NOT touch d.visible here — defaultLayers() already set it
                        // from project.json (a previous `= true` stomped OFF layers visible).
                        mapView.addLayer(d)
                    }
            mapView.editableLayerName = editableName
            val loc = latestLoc
            if (loc != null) {
                val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, workingZone())
                mapView.centerE = e; mapView.centerN = n
            }
            loadNtv2Grid()
        loadViewport(force = true, trackInitial = true)
                    applyEditableData(editable)
                    Toast.makeText(this, "Map started", Toast.LENGTH_SHORT).show()
                    if (!trackRecording) TrackJournal.parse(readJournal())?.let { offerRecoveredTrack(it) }
                }
            } catch (e: Exception) {
                android.util.Log.e("Perf", "startMap background task failed", e)
                runOnUiThread { mapLoading = false }
            }
        }
    }

    private fun shutdownMap() {
        mapStarted = false
        mapLoading = false
        loadSeq++
        try { mapDir.clearCaches() } catch (e: Exception) { }
        try { mapView.releaseCaches() } catch (e: Exception) { }
        try { mapView.rasterLayer?.reader?.close() } catch (e: Exception) { }
        mapView.rasterLayer = null
        mapView.geoTiffLayer?.close()
        mapView.geoTiffLayer = null
        mapView.rasterEnabled = false
        mapView.started = false
        mapView.editing = false
        mapView.layers.clear()
        mapView.selected = emptyList()
        editing = false; addArm = false; selectArm = false; cancelGpsAverage()
        app.editingActive = false
        addedPoints.clear(); deletedIdx.clear(); undoStack.clear(); dirty = false
        mapView.panning = false
        viewPinned = false
        goToPoint = null
        goToLabel = ""
        mapView.setGoToMarker(0.0, 0.0, "", false)
        mapView.overlayLeft = emptyList()
        mapView.overlayRight = emptyList()
        mapView.invalidate()
    }

    private fun closeMap() {
        if (editing && dirty) promptSaveEdits { shutdownMap() }
        else shutdownMap()
    }

    private class OpenedGeoTiff(val layer: GeoTiffLayer?, val message: String)

    /**
     * Worker thread. [path] is the content:// address Settings stored when the file was picked, or (older
     * projects) a plain file path. The CRS comes from Settings, else the .prj beside the file (looked for in
     * the data folder too), else the GeoTIFF's own EPSG code; the basemap must be in the working UTM zone.
     */
    private fun openGeoTiff(path: String, crsSetting: String?): OpenedGeoTiff {
        val name = if (path.startsWith("content://"))
            Uri.decode(Uri.parse(path).lastPathSegment ?: path).substringAfterLast('/').substringAfterLast(':')
        else File(path).name
        // A project file copied from another phone names the basemap by an address this install was never given
        // the right to read: the same file name in the layers folder (which it can read) is used instead.
        val pfd = runCatching {
            if (path.startsWith("content://")) contentResolver.openFileDescriptor(Uri.parse(path), "r")
            else android.os.ParcelFileDescriptor.open(File(path), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
            ?: runCatching { mapDir?.openReadDescriptor(name) }.getOrNull()
            ?: return OpenedGeoTiff(null, "GeoTIFF basemap $name could not be opened: put it in the layers folder or pick it again in Settings")
        val src = PfdByteSource(pfd, pfd.statSize)
        try {
            val pyramid = org.gcap.core.raster.GeoTiffPyramid.open(src, AndroidJpegDecoder())
                ?: run { src.close(); return OpenedGeoTiff(null, "GeoTIFF basemap could not be read: $name") }
            pyramid.unsupported()?.let { src.close(); return OpenedGeoTiff(null, "GeoTIFF basemap not supported: ${it.reason}") }
            if (pyramid.worldBounds() == null) {
                src.close(); return OpenedGeoTiff(null, "GeoTIFF basemap has no georeference: $name")
            }
            val prjName = name.substringBeforeLast('.') + ".prj"
            val prjText = crsSetting
                ?: runCatching { mapDir?.readFile(prjName)?.toString(Charsets.UTF_8) }.getOrNull()
                ?: runCatching { if (!path.startsWith("content://")) File(File(path).parentFile, prjName).takeIf { it.exists() }?.readText() else null }.getOrNull()
                ?: pyramid.epsgCode?.let { "EPSG:$it" }
            val crs = RasterCrs.classify("tiff", emptyMap(), prjText, workingZone())
            if (crs != RasterCrs.UTM_MATCH) {
                src.close()
                return OpenedGeoTiff(null, "GeoTIFF basemap skipped: it must be in the working UTM zone ($name)")
            }
            val levels = pyramid.levels.size - 1
            return OpenedGeoTiff(GeoTiffLayer(path, pyramid, src), "Basemap $name" + if (levels > 0) " ($levels overviews)" else " (no overviews: slow when zoomed out)")
        } catch (e: Exception) {
            src.close()
            return OpenedGeoTiff(null, "GeoTIFF basemap error: ${e.message}")
        }
    }

    private fun zoomIn() {
        if (!requireLayersReady()) return
        // Pan mode (Pan button) is the free-form drag; zoom keeps the centre.
        mapView.scaleDenominator = maxOf(mapView.scaleDenominator / 2, settings.zoomMin)
        loadViewport(true)
    }

    private fun zoomOut() {
        if (!requireLayersReady()) return
        mapView.scaleDenominator = minOf(mapView.scaleDenominator * 2, settings.zoomMax)
        loadViewport(true)
    }

    /** Scan the data folder for a .gsb NTv2 grid and load it (graceful fallback). */
    private fun loadNtv2Grid() {
        try {
            val gsbFiles = mapDir?.listFiles().orEmpty()
            val preferred = Ntv2.discoverGsb(gsbFiles)
            if (preferred == null) { ntv2Grid = null; return }
            val bytes = mapDir?.readFile(preferred)
            ntv2Grid = if (bytes != null) Ntv2.load(bytes) else null
        } catch (e: Exception) {
            ntv2Grid = null
        }
    }

    private fun loadViewport(force: Boolean, trackInitial: Boolean = false) {
        if (!mapStarted) return
        val (w, h) = mapView.windowMeters()
        val cx = mapView.centerE; val cy = mapView.centerN
        if (!force && kotlin.math.abs(cx - lastLoadedE) < w * 0.4 &&
            kotlin.math.abs(cy - lastLoadedN) < h * 0.4
        ) return
        lastLoadedE = cx; lastLoadedN = cy
        val seq = ++loadSeq
        val x0 = cx - w / 2 - 50; val x1 = cx + w / 2 + 50
        val y0 = cy - h / 2 - 50; val y1 = cy + h / 2 + 50
        // Go-to file cached (shpFileFor is a SAF listing, not per-frame work).
        val goToKey = settings.goToLayer
        if (goToFileCache?.first != goToKey) {
            goToFileCache = goToKey to try { shpFileFor(goToKey) } catch (e: Exception) { null }
        }
        val goToFile = goToFileCache?.second
        // Field-tested load order: navigation first (Ground_Call), then the
        // small working layers (Transect, Access), then the active editable /
        // go-to / visible XGV_* crew layers, then Roads; the rest follow
        // Layer-settings order (unmatched bulk files sort last by match()).
        // Invisible (OFF) layers are skipped outright — no read, no parse.
        fun loadPriority(layer: MapCanvasView.MapLayer): Int {
            val n = layer.name
            return when {
                n.equals("Ground_Call", true) -> 0
                n.equals("Transect", true) || n.equals("Access", true) -> 1
                n.equals(editableName, true) -> 2
                goToFile != null && stem(goToFile).equals(n, true) -> 2
                n.startsWith("XGV_", true) && layer.visible -> 2
                n.equals("Roads", true) -> 3
                else -> 4
            }
        }
        val snapshot = mapView.layers
            .filter { !it.name.equals(editableName, true) && it.visible }
            .sortedWith(compareBy({ loadPriority(it) }, { it.file != goToFile },
                { it.kind != MapCanvasView.MapLayer.Kind.POINT }))
        if (trackInitial) {
            initialLoadSeq = seq
            initialLoadTotal = snapshot.size
            initialLoadDone = 0
            if (snapshot.isEmpty()) initialLoadSeq = -1L
        }
        // Bounded pool: a big file (21 MB Delineation) must never stall small
        // layers behind it, but a dozen simultaneous multi-MB reads thrash a
        // slow phone. The seq guard discards stale loads after Close_MAP / re-zoom.
        for (layer in snapshot) {
            shapeLoader.execute {
                if (mapStarted && seq == loadSeq) {
                    try {
                        val bytes = mapDir.readFile(layer.file) ?: return@execute
                        // Geographic / conic layers parse in native units, so the
                        // metre-viewport cull must not apply: read-all, project,
                        // then cull in metres.
                        val geo = layer.crs == Utm.Crs.WGS84_DEGREES || layer.crs == Utm.Crs.ALBERS
                        val raw = try {
                            if (geo) ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18)
                            else ShpFormat.readShp(bytes, x0, y0, x1, y1)
                        } catch (e: Exception) { emptyList() }
                        val shapes = if (geo) {
                            projectShapes(raw, layer.crs, layer.file, layer.southern, layer.linearScale)
                                .filterNot { it.xmax < x0 || it.xmin > x1 || it.ymax < y0 || it.ymin > y1 }
                        } else raw
                        val labelled = if (layer.labelField != null) {
                            val labels = fieldLabels(layer.file, layer.labelField!!)
                            if (labels.isEmpty()) shapes else shapes.map { it.copy(label = labels.getOrNull(it.recordIndex).orEmpty()) }
                        } else shapes
                        runOnUiThread {
                            if (!mapStarted || seq != loadSeq) return@runOnUiThread
                            val cur = mapView.layers.firstOrNull { it.name == layer.name } ?: return@runOnUiThread
                            cur.shapes = labelled
                            mapView.invalidate()
                            if (seq == initialLoadSeq) {
                                initialLoadDone++
                                mapView.loadProgress = "Loading layers… $initialLoadDone/$initialLoadTotal"
                                if (initialLoadDone >= initialLoadTotal) {
                                    initialLoadSeq = -1L
                                    mapView.loadProgress = ""
                                    Toast.makeText(this, "Map ready (${initialLoadTotal} layers)", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    } catch (e: OutOfMemoryError) {
                        android.util.Log.e("Load", "OOM loading ${layer.file}, skipped", e)
                        runOnUiThread {
                            if (seq == initialLoadSeq) {
                                initialLoadDone++
                                if (initialLoadDone >= initialLoadTotal) {
                                    initialLoadSeq = -1L
                                    Toast.makeText(
                                        this,
                                        "Map ready (${initialLoadTotal} layers, ${layer.name} too large)",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            } else {
                                Toast.makeText(
                                    this,
                                    "${layer.name} too large to load",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("Load", "failed loading ${layer.file}", e)
                    }
                }
            }
        }
    }

    // ---- editing ---------------------------------------------------------------

    private fun editableCrs(): Utm.Crs =
        mapView.layers.firstOrNull { it.name.equals(editableName, true) }?.crs
            ?: Utm.Crs.UTM_METERS

    private fun editableSouthern(): Boolean =
        mapView.layers.firstOrNull { it.name.equals(editableName, true) }?.southern
            ?: false

    private fun editableLinearScale(): Double =
        mapView.layers.firstOrNull { it.name.equals(editableName, true) }?.linearScale
            ?: 1.0

    /**
     * DBF label field for an editable file: POINTS.shp always uses Name/15
     * (crew rule, fits "motel_2027"/"parking10june"); other layers keep their
     * existing first field (e.g. XGV_MP GCALL_ID/10) so values survive a save,
     * else NAME/15 for brand-new files.
     */
    private fun labelFieldSpec(shpFile: String?): Pair<String, Int> {
        if (shpFile != null && stem(shpFile).equals("points", true)) return "Name" to 15
        val dbName = shpFile?.let { listFileFor(it, ".dbf") }
        val db = dbName?.let { try { mapDir.readFile(it) } catch (e: Exception) { null } }
        val field = db?.let {
            try { ShpFormat.dbfHeader(it).fields.firstOrNull() } catch (e: Exception) { null }
        }
        if (field != null) return field.name to field.len
        return LABEL_FIELD to 15
    }

    private data class EditableData(val shapes: List<ShpFormat.Shape>, val labels: List<String>)

    /** Read the editable layer's shapes + dbf labels (I/O — bg-thread safe). */
    private fun loadEditableData(crs: Utm.Crs): EditableData {
        val file = shpFileFor(editableName)
        if (file == null) return EditableData(emptyList(), emptyList())
        val bytes = mapDir.readFile(file)
        val raw = try {
            ShpFormat.readShp(bytes ?: ByteArray(0), -1e18, -1e18, 1e18, 1e18)
        } catch (e: Exception) { emptyList() }
        // Geographic/conic editable layers edit in UTM metres on canvas.
        val shapes = projectShapes(raw, crs, file, editableSouthern(), editableLinearScale())
        val dbName = listFileFor(file, ".dbf")
        val db = if (dbName != null) mapDir.readFile(dbName) else null
        val (labelField, _) = labelFieldSpec(file)
        val labels = if (db != null) {
            try {
                val fields = ShpFormat.dbfHeader(db).fields
                val idx = fields.indexOfFirst { it.name.equals(labelField, ignoreCase = true) }
                if (idx < 0) emptyList()
                else ShpFormat.readDbfRows(db).map { it.values.getOrNull(idx) ?: "" }
            } catch (e: Exception) { emptyList() }
        } else emptyList()
        return EditableData(shapes, labels)
    }

    private fun applyEditableData(data: EditableData) {
        origEditable = data.shapes
        editableLabels = data.labels
        deletedIdx.clear(); addedPoints.clear(); undoStack.clear(); dirty = false
        reloadEditableView()
    }

    private fun loadEditable() {
        applyEditableData(loadEditableData(editableCrs()))
    }

    private fun editableDisplayShapes(): List<ShpFormat.Shape> {
        val out = ArrayList<ShpFormat.Shape>()
        for ((i, s) in origEditable.withIndex()) if (i !in deletedIdx) {
            val lbl = editableLabels.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: "${editableName}_${i + 1}"
            out.add(s.copy(label = lbl))
        }
        var idx = origEditable.size
        for (p in addedPoints) {
            out.add(ShpFormat.Shape(idx++, ShpFormat.TYPE_POINT, listOf(listOf(doubleArrayOf(p.e, p.n))), p.e, p.n, p.e, p.n, p.name))
        }
        return out
    }

    private fun reloadEditableView() {
        mapView.layers.firstOrNull { it.name.equals(editableName, true) }?.let {
            it.shapes = editableDisplayShapes()
        }
        mapView.invalidate()
    }

    private fun currentEditPoints(): List<EditPoint> {
        val out = ArrayList<EditPoint>()
        for ((i, s) in origEditable.withIndex()) if (i !in deletedIdx) {
            val c = s.parts.firstOrNull()?.firstOrNull() ?: continue
            val lbl = editableLabels.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() } ?: "${editableName}_${i + 1}"
            out.add(EditPoint(c[0], c[1], lbl))
        }
        out.addAll(addedPoints)
        return out
    }

    private fun nextAutoName(): String {
        val taken = currentEditPoints().map { it.name }.toSet()
        var n = taken.size + 1
        while ("PT%03d".format(n) in taken) n++
        return "PT%03d".format(n)
    }

    /** Map started AND layers fully loaded (background build finished). */
    private fun requireLayersReady(): Boolean {
        if (!mapStarted) { Toast.makeText(this, "Start MAP first", Toast.LENGTH_SHORT).show(); return false }
        if (mapLoading) { Toast.makeText(this, "Map still loading layers…", Toast.LENGTH_SHORT).show(); return false }
        return true
    }

    /**
     * Start EDIT: say which layer will be edited ("Editable layer: xgv_mp.shp") and let the crew KEEP it
     * or REPLACE it with another loaded point layer, then start editing. This replaced the main page's
     * Editable layer button (2026-12-13).
     */
    private fun startEditing() {
        if (!requireLayersReady()) return
        if (editing) { Toast.makeText(this, "Already editing", Toast.LENGTH_SHORT).show(); return }
        StyledBuilder(this, navy = setOf("REPLACE"))
            .setTitle("Start EDIT")
            .setMessage("Editable layer: $editableName.shp")
            .setPositiveButton("KEEP") { _, _ -> beginEditing() }
            .setNegativeButton("REPLACE") { _, _ -> editableLayerDialog { beginEditing() } }
            .show()
    }

    private fun beginEditing() {
        if (!requireLayersReady()) return
        if (editing) return
        if (mapView.layers.none { it.name.equals(editableName, true) }) {
            val msg = if (shpFileFor(editableName) == null)
                "$editableName.shp not found in the Layers folder"
            else
                "$editableName skipped (not UTM Zone 10N?) - see Layer settings"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }
        editing = true; addArm = false
        app.editingActive = true
        mapView.editing = true
        Toast.makeText(this, "Editing $editableName", Toast.LENGTH_SHORT).show()
    }

    private fun saveEdits() {
        if (!editing) { Toast.makeText(this, "Start EDIT first", Toast.LENGTH_SHORT).show(); return }
        commitEdits()
    }

    private fun commitEdits(quiet: Boolean = false) {
        if (writeBusy) return
        val pts = currentEditPoints()
        if (pts.any { it.name.isBlank() }) {
            if (!quiet) Toast.makeText(this, "Cannot save: a point Name is blank", Toast.LENGTH_LONG).show()
            return
        }
        if (pts.any { it.name.length > LayerVerification.NAME_MAX_LEN }) {
            if (!quiet) Toast.makeText(this, "Warning: a point Name exceeds ${LayerVerification.NAME_MAX_LEN} characters", Toast.LENGTH_LONG).show()
        }
        // Non-UTM editable layers persist in native coords: the canvas edits
        // in UTM metres, convert back on write (working zone).
        val file = shpFileFor(editableName)
        val crs = editableCrs()
        val outPts = pts.map { p ->
            val c = unprojectPoint(p.e, p.n, crs, file, editableSouthern(), editableLinearScale())
            EditPoint(c[0], c[1], p.name)
        }
        val coords = outPts.map { doubleArrayOf(it.e, it.n) }
        val shpBytes = ShpFormat.buildPointShp(coords)
        val shxBytes = ShpFormat.buildPointShx(coords)
        val (labelField, labelLen) = labelFieldSpec(shpFileFor(editableName))
        val dbfBytes = ShpFormat.buildDbf(ByteArray(0), pts.map { it.name }, labelField, labelLen)
        // Sidecars only for a layer with no .prj at all: a .prj that is there says what the coordinates
        // just written are (WGS84 POINTS from MOB, zone 9/11, Albers…) and must never be relabelled.
        // With none, the layer is drawn as UTM zone Utm.ASSUMED_ZONE, which is what writeAuxFiles writes.
        val needsAuxWrite = !hasPrj(editableName)
        runWrite("Saving edits…", silent = quiet) {
            var ok = writeMapFile("$editableName.shp", shpBytes)
            ok = writeMapFile("$editableName.shx", shxBytes) && ok
            ok = writeMapFile("$editableName.dbf", dbfBytes) && ok
            if (ok) {
                if (needsAuxWrite) {
                    // Sidecars take the .shp's own case (e.g. XGV_MP.prj, not
                    // xgv_mp.prj). Android storage is case-insensitive so the two
                    // land on the same file anyway, but matching the data file keeps
                    // the folder readable on case-sensitive media (USB, desktop).
                    val auxStem = shpFileFor(editableName)?.let { stem(it) } ?: editableName
                    ShpAuxiliaryExporter.writeAuxFiles(mapAuxStorage(), auxStem)
                }
                runOnUiThread {
                    if (!isDestroyed && !isFinishing) {
                        loadEditable()
                        dirty = false
                        app.editingActive = false
                    }
                }
                if (quiet) "" else "Saved ${pts.size} points to $editableName"
            } else {
                "Save failed - check folder write permission"
            }
        }
    }

    /** True when [base] has a .prj beside it (any case: the aux stem may differ in case from the .shp). */
    private fun hasPrj(base: String): Boolean {
        val stem = base.substringBeforeLast('.')
        return mapDir.listFiles().any {
            it.substringBeforeLast('.').equals(stem, true) && it.endsWith(".prj", true)
        }
    }

    /** Write through createFile so the first save works when POINTS.* is absent. */
    private fun writeMapFile(name: String, bytes: ByteArray): Boolean {
        val existing = mapDir.listFiles().firstOrNull { it.equals(name, true) }
        return if (existing != null) mapDir.overwriteFile(existing, bytes)
        else mapDir.createFile(name, bytes)
    }

    /** Adapter: aux files (.prj/.cpg/.shp.xml/.apl) land next to the shapefiles. */
    private fun mapAuxStorage(): org.gcap.core.GCapStorage = object : org.gcap.core.GCapStorage {
        override fun listDatNames() = emptyList<String>()
        // ShpAuxiliaryExporter asks for "GPS_MAP/<name>": look the bare name up in any case, or its
        // "only if missing" checks never find the file and a good .prj gets replaced
        override fun readBytes(name: String): ByteArray? {
            val bare = name.substringAfterLast('/')
            val real = mapDir.listFiles().firstOrNull { it.equals(bare, true) } ?: return null
            return mapDir.readFile(real)
        }
        override fun writeBytes(name: String, bytes: ByteArray) = writeMapFile(name, bytes)
        override fun writeSubFolderBytes(subFolder: String, name: String, bytes: ByteArray) = writeMapFile(name, bytes)
        override fun delete(name: String) {}
        override fun describe() = "GPS_MAP"
    }

    private fun listFileFor(shpName: String, ext: String): String? {
        val stem = shpName.substringBeforeLast('.')
        return mapDir.listFiles().firstOrNull { it.substringBeforeLast('.').equals(stem, true) && it.endsWith(ext, true) }
    }

    private fun stopEditing() {
        if (!editing) { Toast.makeText(this, "Not editing", Toast.LENGTH_SHORT).show(); return }
        promptSaveEdits { }
    }

    private fun stopEditingNow() {
        editing = false; addArm = false; cancelGpsAverage()
        app.editingActive = false
        mapView.editing = false
        Toast.makeText(this, "Editing stopped", Toast.LENGTH_SHORT).show()
    }

    private fun promptSaveEdits(after: () -> Unit) {
        StyledBuilder(this)
            .setTitle("Save edits?")
            .setMessage("Stop editing the $editableName shapefile? Save the last edits, discard them, or cancel.")
            .setPositiveButton("Yes, save") { _, _ -> commitEdits(); stopEditingNow(); after() }
            .setNegativeButton("No, discard") { _, _ -> loadEditable(); stopEditingNow(); after() }
            .setNeutralButton("Cancel", null)
            .show()
    }

    /** Add_Point: first ask where the point goes, then the name dialog (placePoint). */
    private fun armAddPoint() {
        if (!requireLayersReady()) return
        if (!editing) { Toast.makeText(this, "Start EDIT first", Toast.LENGTH_SHORT).show(); return }
        val n = settings.gpsAverageReadings
        val gpsLabel = if (n <= 1) "At GPS location" else "At GPS location (average of $n readings)"
        StyledBuilder(this)
            .setTitle("Add point to $editableName")
            .setItems(arrayOf(gpsLabel, "Tap the screen to location")) { _, which ->
                if (which == 0) startGpsAverage() else armTapPoint()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun armTapPoint() {
        if (refuseWhilePanning("add points")) return
        addArm = true; selectArm = false
        Toast.makeText(this, "Tap the map to place the point", Toast.LENGTH_LONG).show()
    }

    // ---- Add_Point at GPS location: average N readings -------------------------------------------

    private var gpsAverage: GpsAverager? = null
    private var gpsAverageDialog: AlertDialog? = null
    /** Zone the readings are converted to, fixed when collecting starts (coordinates to be written: workingZone()). */
    private var gpsAverageZone = Utm.ASSUMED_ZONE
    /** elapsedRealtime of the last satellite reading while collecting (0 = none yet). */
    private var gpsAverageLastGps = 0L
    private var gpsAverageStarted = 0L
    /** Redraws the box every second, so "no satellite reading for 40 s" counts up while the GPS is silent. */
    private val gpsAverageTick = object : Runnable {
        override fun run() {
            if (gpsAverage == null) return
            updateGpsAverageDialog()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    /**
     * Collect Settings' "at least … GPS readings" fixes where the user stands, then open the name
     * dialog at their average. Works in Pan mode too (nothing to tap). The screen stays on meanwhile,
     * so the phone does not sleep through a long collection.
     */
    private fun startGpsAverage() {
        addArm = false; selectArm = false
        cancelGpsAverage()
        gpsAverageZone = workingZone()
        gpsAverageLastGps = 0L
        gpsAverageStarted = android.os.SystemClock.elapsedRealtime()
        val avg = GpsAverager(settings.gpsAverageReadings, settings.gpsAccuracyThresholdM)
        gpsAverage = avg
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dlg = StyledBuilder(this)
            .setTitle("Collecting GPS point")
            .setMessage(gpsAverageText(avg))
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancelGpsAverage() }
            // replaced below so a tap with no readings yet does not close the box
            .setPositiveButton("Use now", null)
            .create()
        dlg.setOnShowListener {
            DialogLook.styleButtons(dlg)
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { finishGpsAverage(early = true) }
            updateGpsAverageDialog()
        }
        gpsAverageDialog = dlg
        dlg.show()
        uiHandler.removeCallbacks(gpsAverageTick)
        uiHandler.postDelayed(gpsAverageTick, 1000L)
    }

    private fun gpsAverageText(a: GpsAverager): String {
        val sb = StringBuilder()
        sb.append("Stay on the point.\n\n")
        sb.append("Readings: ${a.count} of ${a.target}\n")
        val acc = a.lastAccuracyM
        sb.append("Last accuracy: ").append(if (acc.isNaN()) "waiting for GPS…" else "${"%.1f".format(Locale.ROOT, acc)} m").append('\n')
        // the GPS can go silent (canopy, indoors): say so instead of looking stuck
        val since = (android.os.SystemClock.elapsedRealtime() - (if (gpsAverageLastGps > 0) gpsAverageLastGps else gpsAverageStarted)) / 1000
        if (since >= FixAge.STALE_S) {
            sb.append(if (gpsAverageLastGps > 0) "No satellite reading for $since s" else "No satellite reading yet ($since s)")
                .append(": the GPS has lost the signal here. Move into the open, or Use now.\n")
        }
        if (a.count >= 2) sb.append("Spread of readings: ${"%.1f".format(Locale.ROOT, a.spreadM())} m\n")
        if (a.rejected > 0) {
            sb.append("Not used: ${a.rejected} (accuracy over ${settings.gpsAccuracyThresholdM.toInt()} m or not a satellite fix)\n")
        }
        return sb.toString().trimEnd()
    }

    private fun updateGpsAverageDialog() {
        val a = gpsAverage ?: return
        val dlg = gpsAverageDialog ?: return
        dlg.setMessage(gpsAverageText(a))
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            isEnabled = a.count > 0
            alpha = if (a.count > 0) 1f else 0.45f   // the button look does not grey out by itself
            text = if (a.count > 0) "Use now (${a.count})" else "Use now"
        }
    }

    private fun feedGpsAverage(loc: android.location.Location) {
        val a = gpsAverage ?: return
        val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, gpsAverageZone)
        val acc = if (loc.hasAccuracy()) loc.accuracy.toDouble() else Double.POSITIVE_INFINITY
        val fromGps = loc.provider == LocationManager.GPS_PROVIDER
        if (fromGps) gpsAverageLastGps = android.os.SystemClock.elapsedRealtime()
        a.add(e, n, acc, loc.time, fromGps)
        updateGpsAverageDialog()
        if (a.done) finishGpsAverage(early = false)
    }

    private fun finishGpsAverage(early: Boolean) {
        val a = gpsAverage ?: return
        val m = a.mean() ?: return
        val count = a.count; val spread = a.spreadM()
        cancelGpsAverage()
        if (!editing) { Toast.makeText(this, "Editing stopped - point not added", Toast.LENGTH_LONG).show(); return }
        val note = if (count >= 2) "Average of $count readings, spread ${"%.1f".format(Locale.ROOT, spread)} m"
        else "1 reading"
        Toast.makeText(this, if (early) "$note (stopped early)" else note, Toast.LENGTH_LONG).show()
        placePoint(m[0], m[1])
    }

    private fun cancelGpsAverage() {
        gpsAverage = null
        uiHandler.removeCallbacks(gpsAverageTick)
        gpsAverageDialog?.let { if (it.isShowing) it.dismiss() }
        gpsAverageDialog = null
        window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /**
     * Pan mode consumes every touch, so a tap can never reach onMapTap (see
     * MapCanvasView.onTouchEvent: the tap branch is `if (!panning)`). Arming
     * anyway produced a prompt the user could not satisfy: "Tap the map to
     * place the point", and tapping did nothing. The only ways out of pan mode
     * are "Center at your location" and a Go-to, both of which clear it, so
     * the message names that button rather than saying "turn pan off".
     */
    private fun refuseWhilePanning(what: String): Boolean {
        if (!mapView.panning) return false
        Toast.makeText(
            this,
            "Cannot $what while panning — tap 'Center at your location' first, then $what again",
            Toast.LENGTH_LONG,
        ).show()
        return true
    }

    private fun placePoint(e: Double, n: Double, defaultName: String? = null) {
        addArm = false
        val (fieldName, _) = labelFieldSpec(shpFileFor(editableName))
        val input = EditText(this).apply {
            setText(defaultName ?: nextAutoName())
            setSingleLine(true)
            textSize = 12f
            setSelectAllOnFocus(true)
        }
        StyledBuilder(this)
            .setTitle("Add point")
            .setMessage("Name stored in $editableName.dbf ($fieldName)")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { nextAutoName() }
                val p = EditPoint(e, n, name)
                addedPoints.add(p)
                undoStack.addLast(UndoOp.Added(p))
                dirty = true
                reloadEditableView()
                Toast.makeText(this, "Point added: $name", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Select feature, made to work like ArcMap's / QGIS's Select Features by rectangle, on the editable
     * layer only: while it is on, drag one finger across the map to select every editable-layer feature
     * the rectangle touches, or tap one feature. Each new tap or rectangle replaces the selection; a tap
     * on nothing clears it. Tapping Select again, Unselect feature, Pan or Add point turns it off.
     */
    private fun armSelect() {
        if (!requireLayersReady()) return
        if (selectArm) {
            selectArm = false
            Toast.makeText(this, "Select feature off", Toast.LENGTH_SHORT).show()
            return
        }
        if (refuseWhilePanning("select features")) return
        if (editableLayerIndex() < 0) {
            Toast.makeText(this, "$editableName is not on the map - nothing to select", Toast.LENGTH_LONG).show()
            return
        }
        selectArm = true; addArm = false
        Toast.makeText(this, "Select in $editableName: drag a rectangle over the features, or tap one", Toast.LENGTH_LONG).show()
    }

    /** Index of the editable layer in mapView.layers, or -1. Select works on this layer only. */
    private fun editableLayerIndex(): Int = mapView.layers.indexOfFirst { it.name.equals(editableName, true) }

    private fun selectAt(e: Double, n: Double): Pair<Int, ShpFormat.Shape>? {
        val li = editableLayerIndex()
        val layer = mapView.layers.getOrNull(li) ?: return null
        val (w, h) = mapView.windowMeters()
        val mppxE = w / mapView.width.toDouble()
        val mppxN = h / mapView.height.toDouble()
        var best: Pair<Int, ShpFormat.Shape>? = null
        var bestPx = 28.0
        for (s in layer.shapes) {
            val de = maxOf(s.xmin - e, 0.0, e - s.xmax)
            val dn = maxOf(s.ymin - n, 0.0, n - s.ymax)
            val dpx = kotlin.math.hypot(de / mppxE, dn / mppxN)
            if (dpx > bestPx) continue
            for (part in s.parts) for (pt in part) {
                val px = kotlin.math.hypot((pt[0] - e) / mppxE, (pt[1] - n) / mppxN)
                if (px < bestPx) { bestPx = px; best = li to s }
            }
        }
        // a tap inside an editable polygon selects it too
        if (best == null && layer.kind == MapCanvasView.MapLayer.Kind.POLYGON) {
            best = layer.shapes.lastOrNull { org.shppointcap.app.map.RectSelect.insidePolygon(it, e, n) }?.let { li to it }
        }
        return best
    }

    private fun selectFeatureAt(e: Double, n: Double) {
        val hit = selectAt(e, n)
        if (hit == null) {
            val had = mapView.selected.isNotEmpty()
            mapView.selected = emptyList()
            Toast.makeText(this, if (had) "Nothing here - selection cleared" else "No $editableName feature here", Toast.LENGTH_SHORT).show()
            return
        }
        mapView.selected = listOf(hit)
        Toast.makeText(this, "1 feature selected in $editableName", Toast.LENGTH_SHORT).show()
    }

    /** Select every editable-layer feature the rectangle touches (RectSelect, as ArcMap and QGIS do). */
    private fun selectInRect(e0: Double, n0: Double, e1: Double, n1: Double) {
        val li = editableLayerIndex()
        val layer = mapView.layers.getOrNull(li)
        if (layer == null) { Toast.makeText(this, "$editableName is not on the map", Toast.LENGTH_SHORT).show(); return }
        val polygon = layer.kind == MapCanvasView.MapLayer.Kind.POLYGON
        val hits = layer.shapes.filter { org.shppointcap.app.map.RectSelect.hits(it, polygon, e0, n0, e1, n1) }.map { li to it }
        mapView.selected = hits
        Toast.makeText(this,
            when (hits.size) {
                0 -> "No $editableName features in the rectangle"
                1 -> "1 feature selected in $editableName"
                else -> "${hits.size} features selected in $editableName"
            }, Toast.LENGTH_SHORT).show()
    }

    /** Delete point: delete every selected feature (one Undo brings them all back). Several ask first. */
    private fun deletePoint() {
        val sel = mapView.selected
        if (sel.isEmpty()) { Toast.makeText(this, "Select a feature first", Toast.LENGTH_SHORT).show(); return }
        if (!editing) { Toast.makeText(this, "Start EDIT first", Toast.LENGTH_SHORT).show(); return }
        val mine = sel.filter { (li, _) -> mapView.layers.getOrNull(li)?.name.equals(editableName, true) }
        if (mine.isEmpty()) { Toast.makeText(this, "Only $editableName points can be deleted", Toast.LENGTH_LONG).show(); return }
        if (mine.size == 1) { deleteSelected(mine); return }
        StyledBuilder(this)
            .setTitle("Delete points")
            .setMessage("Delete the ${mine.size} selected points from $editableName? Undo last edit brings them all back.")
            .setPositiveButton("Delete") { _, _ -> deleteSelected(mine) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteSelected(sel: List<Pair<Int, ShpFormat.Shape>>) {
        val ops = ArrayList<UndoOp>()
        // added points by position, highest first, so removing one does not shift the next
        val idxs = sel.map { it.second.recordIndex }.distinct()
        for (idx in idxs.filter { it < origEditable.size }) {
            if (deletedIdx.add(idx)) ops.add(UndoOp.DeletedOrig(idx))
        }
        for (idx in idxs.filter { it >= origEditable.size }.sortedDescending()) {
            val k = idx - origEditable.size
            if (k in addedPoints.indices) {
                ops.add(UndoOp.DeletedAdded(addedPoints[k]))
                addedPoints.removeAt(k)
            }
        }
        if (ops.isEmpty()) return
        undoStack.addLast(if (ops.size == 1) ops[0] else UndoOp.Batch(ops))
        dirty = true
        mapView.selected = emptyList()
        reloadEditableView()
        if (ops.size > 1) Toast.makeText(this, "${ops.size} points deleted", Toast.LENGTH_SHORT).show()
    }

    /** Unselect feature: clear the selection and turn Select feature off. */
    private fun unselect() {
        mapView.selected = emptyList()
        selectArm = false
    }

    // ---- main-page functions (point_collector_ODS.ods rows 1-6) ------------

    /** EXIT: flush open edits, then leave the app. */
    private fun exitApp() {
        if (trackRecording) {
            StyledBuilder(this)
                .setTitle("Save track?")
                .setMessage("A track is being recorded (${trackPts.size} points). Save it before leaving?")
                .setCancelable(false)
                .setPositiveButton("Save and exit") { _, _ -> stopTrack(save = true) { exitApp() } }
                .setNegativeButton("Discard") { _, _ ->
                    StyledBuilder(this)
                        .setTitle("Discard the track?")
                        .setMessage("The ${trackPts.size} points are deleted for good.")
                        .setPositiveButton("Discard") { _, _ -> stopTrack(save = false); exitApp() }
                        .setNegativeButton("Keep recording", null)
                        .show()
                }
                .setNeutralButton("Cancel", null)
                .show()
            return
        }
        if (editing && dirty) {
            promptSaveEdits { finishAffinity() }
            return
        }
        finishAffinity()
    }

    /** Pan mode: a finger drag translates the map, north stays up. */
    private fun panMode() {
        if (!mapStarted) { Toast.makeText(this, "Start MAP first", Toast.LENGTH_SHORT).show(); return }
        mapView.panning = true
        selectArm = false
        viewPinned = false
        Toast.makeText(this, "Pan on - drag the map (north stays up)", Toast.LENGTH_LONG).show()
        updateOverlays()
    }

    /** Leave pan mode and re-centre the map on the live GPS fix. */
    private fun centerAtGps() {
        if (!mapStarted) { Toast.makeText(this, "Start MAP first", Toast.LENGTH_SHORT).show(); return }
        val loc = latestLoc
        if (loc == null) { Toast.makeText(this, "No GPS fix yet", Toast.LENGTH_SHORT).show(); return }
        mapView.panning = false
        viewPinned = false
        mapView.setGoToMarker(0.0, 0.0, "", false)
        val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, workingZoneQuick())
        mapView.centerE = e
        mapView.centerN = n
        mapView.setGpsMarker(e, n, (if (loc.hasAccuracy()) loc.accuracy else 0f).toDouble(), true)
        loadViewport(true)
        updateOverlays()
        Toast.makeText(this, "Centred on your location", Toast.LENGTH_SHORT).show()
    }

    /** Go to…: pick a row by the settings layer/column, centre the map on it. */
    private fun goToDialog() {
        if (!requireLayersReady()) return
        val file = shpFileFor(settings.goToLayer)
        if (file == null) {
            Toast.makeText(this, "${settings.goToLayer}.shp not found in GPS_MAP", Toast.LENGTH_LONG).show()
            return
        }
        val crs = Utm.classifyCrs(prjFor(file))
        if (crs == Utm.Crs.OTHER) {
            Toast.makeText(this, "Cannot project ${settings.goToLayer}.prj into the working zone", Toast.LENGTH_LONG).show()
            return
        }
        val bytes = try { mapDir.readFile(file) } catch (e: Exception) { null }
        if (bytes == null) { Toast.makeText(this, "Cannot read $file", Toast.LENGTH_LONG).show(); return }
        val raw = try { ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18) } catch (e: Exception) { emptyList() }
        if (raw.isEmpty()) { Toast.makeText(this, "No features in ${settings.goToLayer}", Toast.LENGTH_SHORT).show(); return }
        val shapes = projectShapes(raw, crs, file, editableSouthern(), editableLinearScale())
        val labels = fieldLabels(file, settings.goToColumn)
        val items = shapes.mapIndexed { i, _ ->
            val l = labels.getOrNull(i)?.trim().orEmpty()
            if (l.isEmpty()) "${settings.goToColumn} #${i + 1}" else l
        }.toTypedArray()
        StyledBuilder(this)
            .setTitle("Go to… (${settings.goToLayer}.${settings.goToColumn})")
            .setItems(items) { _, i ->
                val c = shapes[i].parts.firstOrNull()?.firstOrNull() ?: return@setItems
                // Pan mode ends here: the view is pinned on the target instead
                // of following the fix (bearing/distance stay meaningful).
                mapView.panning = false
                viewPinned = true
                mapView.centerE = c[0]
                mapView.centerN = c[1]
                goToPoint = doubleArrayOf(c[0], c[1])
                goToLabel = items[i]
                mapView.setGoToMarker(c[0], c[1], items[i], true)
                loadViewport(true)
                updateOverlays()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- track recording (Record track / Stop recording track) -------------

    private fun startTrack() {
        if (!mapStarted) { Toast.makeText(this, "Start MAP first", Toast.LENGTH_SHORT).show(); return }
        if (trackRecording) { Toast.makeText(this, "Already recording a track", Toast.LENGTH_SHORT).show(); return }
        if (latestLoc == null) { Toast.makeText(this, "No GPS fix yet - cannot start the track", Toast.LENGTH_SHORT).show(); return }
        if (refuseStaleFix("start the track")) return
        val older = TrackJournal.parse(readJournal())
        if (older != null && older.fixes.size >= 2) {
            // never overwrite a track that was not saved
            offerRecoveredTrack(older, thenStart = true)
            return
        }
        trackRecording = true
        trackPts.clear()
        trackJournalLayer = settings.trackLayer
        writeJournal(TrackJournal.header(trackJournalLayer), append = false)
        TrackRecordingService.start(this, trackJournalLayer)
        askNotificationPermission()
        addTrackFix(force = true)
        val interval = ((settings.trackIntervalSeconds ?: 10).coerceAtLeast(1)) * 1000L
        val tick = object : Runnable {
            override fun run() {
                if (!trackRecording) return
                addTrackFix(force = false)
                uiHandler.postDelayed(this, interval)
            }
        }
        trackTick = tick
        uiHandler.postDelayed(tick, interval)
        Toast.makeText(this, "Recording track → ${settings.trackLayer}", Toast.LENGTH_LONG).show()
        updateOverlays()
    }

    /** One fix into the track, honouring the settings minimum-distance gate and
     *  the max-distance outlier rejection (QField-style: a jump beyond it is a
     *  GPS glitch, not a track segment). */
    private fun addTrackFix(force: Boolean) {
        val loc = latestLoc ?: return
        if (!GpsQuality.accuracyOk(loc.accuracy, settings.gpsAccuracyThresholdM)) return
        if (!loc.hasAccuracy() && !force) return
        if (FixAge.isStale(fixAgeS(loc))) return // signal lost: the old position is not where we are now
        val zone = workingZone()
        val (e, n) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, zone)
        if (!force && trackPts.isNotEmpty()) {
            val last = trackPts.last()
            val dist = kotlin.math.hypot(e - last[0], n - last[1])
            if (dist < settings.trackMinDistanceM) return
            if (dist > settings.trackMaxDistanceM) {
                android.util.Log.i("Track", "outlier rejected: ${dist.toInt()} m jump")
                return
            }
        }
        trackPts.add(doubleArrayOf(e, n))
        // on disk at once: a kill or EXIT loses at most this one point
        writeJournal(TrackJournal.line(System.currentTimeMillis(), loc.latitude, loc.longitude), append = true)
    }

    /**
     * [after] runs on the main thread once the track is written (or there was nothing to write), and
     * not at all if the write could not start. The journal is deleted only after a successful write,
     * so a failed save is offered again at the next Start_MAP.
     */
    private fun stopTrack(save: Boolean = true, after: (() -> Unit)? = null) {
        if (!trackRecording) {
            if (save) Toast.makeText(this, "Not recording a track", Toast.LENGTH_SHORT).show()
            return
        }
        trackRecording = false
        trackTick?.let { uiHandler.removeCallbacks(it) }
        trackTick = null
        TrackRecordingService.stop(this)
        if (!save) { trackPts.clear(); deleteJournal(); updateOverlays(); return }
        if (trackPts.size < 2) {
            Toast.makeText(this, "Track too short (${trackPts.size} point) - nothing saved", Toast.LENGTH_LONG).show()
            trackPts.clear()
            deleteJournal()
            updateOverlays()
            after?.invoke()
            return
        }
        // Snapshot on the UI thread (the GPS ticker owns trackPts), then write
        // on a worker so the 6 SAF operations can't block the main thread.
        val pts = trackPts.toList()
        trackPts.clear()
        updateOverlays()
        if (writeBusy) {
            // runWrite would refuse it: keep the journal so nothing is lost, and say so
            Toast.makeText(this, "Still saving - the track is kept and offered again at the next Start MAP", Toast.LENGTH_LONG).show()
            return
        }
        runWrite("Saving track…", after = after) { writeTrack(pts, trackJournalLayer.ifBlank { settings.trackLayer }) { deleteJournal() } }
    }

    // ---- track journal: every kept point on disk, so a track survives EXIT, a crash or a kill ------

    private var trackJournalLayer = ""
    private fun journalFile() = File(filesDir, "track_journal.txt")

    private fun writeJournal(text: String, append: Boolean) {
        try {
            if (append) journalFile().appendText(text) else journalFile().writeText(text)
        } catch (e: Exception) {
            android.util.Log.w("Track", "journal write failed: ${e.message}")
        }
    }

    private fun readJournal(): String? = try { journalFile().takeIf { it.exists() }?.readText() } catch (e: Exception) { null }

    private fun deleteJournal() { try { journalFile().delete() } catch (e: Exception) { } }

    /** The screen is going away while recording: stop the timer, keep the journal for the next start. */
    private fun suspendTrack() {
        trackRecording = false
        trackTick?.let { uiHandler.removeCallbacks(it) }
        trackTick = null
        TrackRecordingService.stop(this)
    }

    /** A recorded track that was never saved (EXIT, crash, killed while locked): offer it back. */
    private fun offerRecoveredTrack(r: TrackJournal.Recovered, thenStart: Boolean = false) {
        if (r.fixes.size < 2) { deleteJournal(); if (thenStart) startTrack(); return }
        val layer = r.layer.ifBlank { settings.trackLayer }
        val started = r.startMs?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it)) } ?: "?"
        val dlg = StyledBuilder(this)
            .setTitle("Unsaved track")
            .setMessage("A track recorded from $started (${r.fixes.size} points, layer $layer) was never saved. Save it now?")
            .setCancelable(false)
            .setPositiveButton("Save it") { _, _ ->
                val zone = workingZone()
                val pts = r.fixes.map { f -> Utm.wgs84ToUtmZone(f.lat, f.lon, zone).let { doubleArrayOf(it.first, it.second) } }
                if (writeBusy) {
                    Toast.makeText(this, "Still saving - the track is kept, try again in a moment", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                runWrite("Saving track…", after = { if (thenStart) startTrack() }) { writeTrack(pts, layer) { deleteJournal() } }
            }
            .setNegativeButton("Discard") { _, _ ->
                StyledBuilder(this)
                    .setTitle("Discard the track?")
                    .setMessage("The ${r.fixes.size} points are deleted for good.")
                    .setPositiveButton("Discard") { _, _ -> deleteJournal(); if (thenStart) startTrack() }
                    .setNegativeButton("Keep it", null)
                    .show()
            }
        if (!thenStart) dlg.setNeutralButton("Later", null)
        else dlg.setNeutralButton("Cancel", null)
        dlg.show()
    }

    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Android 13+ hides the "Recording track" notification without it; recording works either way. */
    private fun askNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) {
            try { notifyPermission.launch("android.permission.POST_NOTIFICATIONS") } catch (e: Exception) { }
        }
    }

    // ---- GPS fix age -------------------------------------------------------------------------------

    private fun fixAgeS(loc: android.location.Location): Long =
        FixAge.seconds(loc.elapsedRealtimeNanos, android.os.SystemClock.elapsedRealtimeNanos())

    /** True (and says why) when the last fix is too old to record: the signal has been lost meanwhile. */
    private fun refuseStaleFix(what: String): Boolean {
        val loc = latestLoc ?: return false
        val age = fixAgeS(loc)
        if (!FixAge.isStale(age)) return false
        Toast.makeText(this, "GPS fix is ${FixAge.label(age).removePrefix("STALE ")} (signal lost?) - cannot $what. " +
            "Wait until 'GPS fix' shows now.", Toast.LENGTH_LONG).show()
        return true
    }

    /**
     * Run a shapefile write off the UI thread. A save is 5-8 SAF operations and
     * costs ~20 s on a slow phone; done inline it blocks the main thread long
     * enough for Android to ANR/low-memory-kill the process, which is what
     * made "Record track" appear to make the map die. [work] returns the toast
     * text.
     */
    private fun runWrite(label: String, silent: Boolean = false, after: (() -> Unit)? = null, work: () -> String) {
        if (writeBusy) {
            // Reject rather than interleave: two threads rewriting the same
            // .shp/.dbf would corrupt it. Say clearly that nothing was saved.
            Toast.makeText(this, "Still saving the previous change — nothing written, try again", Toast.LENGTH_LONG).show()
            return
        }
        writeBusy = true
        mapView.loadProgress = label
        mapView.invalidate()
        Thread {
            val msg = try { work() } catch (e: Throwable) {
                android.util.Log.e("Write", "write failed", e)
                "Save failed: ${e.javaClass.simpleName}: ${e.message}"
            }
            runOnUiThread {
                writeBusy = false
                mapView.loadProgress = ""
                mapView.invalidate()
                if (!isDestroyed && !isFinishing) {
                    if (!(silent && msg.trim().isEmpty())) {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }
                    updateOverlays()
                }
                after?.invoke()
            }
        }.start()
    }

    /**
     * Append the recorded path to <trackLayer>.shp (one polyline part) + GPX.
     * Runs on a worker thread via [runWrite]; returns the toast text.
     */
    private fun writeTrack(pts: List<DoubleArray>, layerName: String = settings.trackLayer, onSaved: () -> Unit = {}): String {
        val file = shpFileFor(layerName)
        // A track layer created here for the first time is written as WGS 84
        // degrees with a matching .prj, like POINTS. It previously defaulted to
        // UTM metres AND wrote no .prj at all, leaving the file with no CRS for
        // QGIS or ArcGIS to read. An existing track layer keeps its own CRS and
        // its .prj is never touched.
        val isNew = file == null
        val crs = if (isNew) Utm.Crs.WGS84_DEGREES else Utm.classifyCrs(prjFor(file))
        if (crs == Utm.Crs.OTHER) {
            return "Cannot append to $layerName.shp (unsupported .prj)"
        }
        val existing: List<ShpFormat.Shape> = try {
            file?.let { mapDir.readFile(it) }
                ?.let { ShpFormat.readShp(it, -1e18, -1e18, 1e18, 1e18) }
                ?: emptyList()
        } catch (e: Exception) { emptyList() }
        val parts = existing.flatMap { it.parts }.filter { it.size >= 2 }.toMutableList()
        val newPart: List<DoubleArray> = pts.map { p ->
            unprojectPoint(p[0], p[1], crs, file, editableSouthern(), editableLinearScale())
        }
        parts.add(newPart)
        var ok = writeMapFile("$layerName.shp", ShpFormat.buildPolylineShp(parts))
        ok = writeMapFile("$layerName.shx", ShpFormat.buildPolylineShx(parts)) && ok
        val names = parts.mapIndexed { i, _ -> "TRK%03d".format(i + 1) }
        ok = writeMapFile("$layerName.dbf", ShpFormat.buildDbf(ByteArray(0), names, "Name", 15)) && ok
        // A brand-new track layer gets its WGS 84 CRS sidecars, so the .prj
        // always matches the degrees just written. Never for an existing layer.
        var sidecarsOk = true
        if (ok && isNew) {
            sidecarsOk = ShpAuxiliaryExporter.writeCrsSidecars(mapAuxStorage(), layerName, ShpAuxiliaryExporter.PRJ_WGS84)
            android.util.Log.i("ForestNav", "track CRS sidecars written=$sidecarsOk")
        }
        // GPX is always WGS84; one file per recording session.
        val stamp = Utm.mobAutoName(System.currentTimeMillis())
        ok = writeMapFile("${layerName}_$stamp.gpx", gpxBytes("${layerName}_$stamp", pts)) && ok
        return if (ok) {
            onSaved()
            runOnUiThread { refreshLayerFromDisk(layerName) }
            "Track saved: ${pts.size} points → $layerName.shp + ${layerName}_$stamp.gpx" +
                if (sidecarsOk) "" else " (WARNING: $layerName.prj could not be written)"
        } else {
            "Track save failed - check folder write permission"
        }
    }

    /**
     * GPX 1.1 track (working zone -> WGS84) built from the points passed in —
     * the saved copy of the recording, never the live recorder list, which is
     * cleared as soon as Stop is pressed.
     */
    private fun gpxBytes(name: String, pts: List<DoubleArray>): ByteArray =
        GpxExport.build(name, pts, workingZone()).toByteArray(Charsets.UTF_8)

    /** Re-read a shapefile from disk into its canvas layer (after a write). */
    private fun refreshLayerFromDisk(name: String) {
        val file = shpFileFor(name) ?: return
        val layer = mapView.layers.firstOrNull { it.name.equals(name, true) } ?: return
        val bytes = try { mapDir.readFile(file) } catch (e: Exception) { null } ?: return
        val shapes = try { ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18) } catch (e: Exception) { emptyList() }
        layer.shapes = projectShapes(shapes, layer.crs, file, layer.southern, layer.linearScale)
        loadViewport(true)
    }

    /** REPLACE (from Start EDIT): pick another point layer as the Add point / Delete point target, then [then]. */
    private fun editableLayerDialog(then: () -> Unit) {
        if (!requireLayersReady()) return
        if (editing) { Toast.makeText(this, "Stop editing first", Toast.LENGTH_SHORT).show(); return }
        val points = mapView.layers.filter { it.kind == MapCanvasView.MapLayer.Kind.POINT }
        if (points.isEmpty()) { Toast.makeText(this, "No point layers loaded", Toast.LENGTH_SHORT).show(); return }
        val items = points.map {
            it.name + if (it.name.equals(editableName, true)) "  (current)" else ""
        }.toTypedArray()
        StyledBuilder(this)
            .setTitle("Editable layer")
            .setItems(items) { _, i ->
                if (editing) { Toast.makeText(this, "Stop editing first", Toast.LENGTH_LONG).show(); return@setItems }
                editableName = points[i].name
                mapView.editableLayerName = editableName
                mapView.selected = emptyList() // the selection belonged to the old editable layer
                loadEditable()
                updateOverlays()
                then()
            }
            .setNeutralButton("Cancel", null)
            .show()
    }

    /** Undo last edit: revert the newest add/delete in the edit buffer. */
    private fun undoLastEdit() {
        if (!editing) { Toast.makeText(this, "Start EDIT first", Toast.LENGTH_SHORT).show(); return }
        if (undoStack.isEmpty()) { Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show(); return }
        applyUndo(undoStack.removeLast())
        dirty = true
        mapView.selected = emptyList()
        reloadEditableView()
        Toast.makeText(this, "Last edit undone", Toast.LENGTH_SHORT).show()
    }

    private fun applyUndo(op: UndoOp) {
        when (op) {
            is UndoOp.Added -> {
                val k = addedPoints.indexOfFirst { it == op.point }
                if (k >= 0) addedPoints.removeAt(k)
            }
            is UndoOp.DeletedOrig -> deletedIdx.remove(op.index)
            is UndoOp.DeletedAdded -> addedPoints.add(op.point)
            is UndoOp.Batch -> op.ops.asReversed().forEach { applyUndo(it) }
        }
    }

    // ---- map overlays (the 17 texts of point_collector_ODS.ods) ------------

    /**
     * Zone readout with cross-zone banner: when the live fix sits in a
     * different UTM zone than the working zone, the crew is across the line
     * (positions still convert correctly — this is awareness, not an error).
     */
    private fun zoneLabel(zone: Int, loc: android.location.Location?): String {
        val fixZone = loc?.let { Utm.meridianZone(it.longitude) }
        return if (fixZone != null && fixZone != zone) "${zone}N (fix ${fixZone}N)"
        else "${zone}N"
    }

    private fun updateOverlays() {
        if (!::mapView.isInitialized || !mapStarted) return
        val loc = latestLoc
        val zone = workingZoneQuick()
        val now = Date()
        val (lat, lon) = Utm.utmToLatLon(mapView.centerE, mapView.centerN, zone)
        mapView.overlayLeft = listOf(
            "Mapsheet" to (NtsSheets.mapsheetFor(mapView.centerE, mapView.centerN, zone) ?: "-"),
            "Satellites" to (if (satCount >= 0) "$satCount" else "-"),
            "Precision" to (loc?.let { if (it.hasAccuracy()) "${it.accuracy.toInt()} m" else "-" } ?: "-"),
            "GPS fix" to (loc?.let { FixAge.label(fixAgeS(it)) } ?: "-"),
            "Date" to SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now),
            "Time" to SimpleDateFormat("HH:mm:ss", Locale.US).format(now),
            "UTM Zone" to zoneLabel(zone, loc),
            "Easting" to Utm.fmt(mapView.centerE),
            "Northing" to Utm.fmt(mapView.centerN),
            "Elevation" to (loc?.let { if (it.hasAltitude()) "${it.altitude.toInt()} m" else "-" } ?: "-"),
            "Scale" to "1:${mapView.scaleDenominator}",
            "Latitude" to String.format(Locale.US, "%.5f", lat),
            "Longitude" to String.format(Locale.US, "%.5f", lon),
        )
        val right = mutableListOf("Go to:" to goToLabel.ifEmpty { "-" })
        val target = goToPoint
        if (target != null && loc != null) {
            val (fe, fn) = Utm.wgs84ToUtmZone(loc.latitude, loc.longitude, zone)
            val de = target[0] - fe
            val dn = target[1] - fn
            val dist = kotlin.math.hypot(de, dn)
            val bearing = (Math.toDegrees(kotlin.math.atan2(de, dn)) + 360.0) % 360.0
            right.add("Bearing" to "${bearing.toInt()}°")
            right.add("Distance" to if (dist >= 1000.0) String.format(Locale.US, "%.2f km", dist / 1000.0)
            else "${dist.toInt()} m")
        } else {
            right.add("Bearing" to "-")
            right.add("Distance" to "-")
        }
        mapView.overlayRight = right
        mapView.overlayProject = "Project: ${app.activeProject}"
        mapView.showNorthArrow = true
        mapView.invalidate()
    }

    /**
     * Remove layer (ODS: "Remove layer from map"): the layer stops drawing and
     * its ON/OFF box goes off in Layer settings — the same state, persisted to
     * project.json, so it stays hidden after Close_MAP/Start_MAP until turned
     * on there. Files are never touched; the editable layer is never offered.
     */
    private fun removeLayer() {
        if (!requireLayersReady()) return
        val names = mapView.layers
            .filter { !it.name.equals(editableName, true) && it.visible }
            .map { it.name }.toTypedArray()
        if (names.isEmpty()) { Toast.makeText(this, "No removable layers", Toast.LENGTH_SHORT).show(); return }
        StyledBuilder(this)
            .setTitle("Remove layer")
            .setItems(names) { _, i ->
                if (editing) { Toast.makeText(this, "Stop editing first", Toast.LENGTH_LONG).show(); return@setItems }
                hideLayer(names[i])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun hideLayer(name: String) {
        mapView.layers.firstOrNull { it.name == name }?.visible = false
        mapView.invalidate()
        val ok = persistLayerOff(name)
        Toast.makeText(
            this,
            if (ok) "$name hidden (files kept — Layer settings shows OFF)"
            else "$name hidden for this map — project.json not updated",
            Toast.LENGTH_SHORT,
        ).show()
    }

    /** Tick the layer's row OFF in the project model (creating the row if the
     *  file has none yet) and save it, so Layer settings and the map agree. */
    private fun persistLayerOff(name: String): Boolean = try {
        val specs = loadSpecs().toMutableList()
        // Match by normalized row name, not object identity: if project.json
        // ever holds the same row twice, update the first instead of adding
        // a third.
        val norm = name.trim().trimEnd('.').lowercase()
        val i = specs.indexOfFirst { it.name.trim().trimEnd('.').lowercase() == norm }
        if (i >= 0) {
            specs[i] = specs[i].copy(visible = false)
        } else {
            specs.add(LayerStyle.LayerSpec(name = name, visible = false))
        }
        app.writeProject(app.activeProject, LayerStyle.docWithLayers(app.projectText(), specs))
    } catch (e: Exception) {
        false
    }

    private fun pickLayer() {
        openLayers.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        })
    }

    /** A picked file: only its name and address. Its bytes are never loaded here. */
    private class Picked(val name: String, val uri: Uri)

    private fun pickedFrom(uri: Uri): Picked {
        val name = (uri.lastPathSegment?.substringAfterLast('/') ?: "layer").substringBefore('?')
        return Picked(name, uri)
    }

    /** One file to copy: where it comes from and the name it gets in the Layers folder. */
    private class CopyItem(val uri: Uri, val target: String)

    /** How a picked .shp relates to what the Layers folder already holds. */
    private enum class Clash { NONE, SAME, DIFFERENT }

    /** What the copy produced: the toast text plus what the map must do next. */
    private class CopyOutcome(val message: String, val prep: MapPrep?)

    /** Map changes worked out on the worker, applied on the main thread. */
    private class MapPrep(
        val newLayer: MapCanvasView.MapLayer? = null,
        val message: String? = null,
        val editableData: EditableData? = null,
        val reloadName: String? = null,
    )

    private fun sizeText(bytes: Long): String =
        if (bytes >= 1024 * 1024) String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        else "${(bytes + 1023) / 1024} KB"

    /** Size the provider reports for a picked file, or -1 when it does not say. */
    private fun querySize(uri: Uri): Long = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    } catch (e: Exception) { -1L }

    /**
     * Add layer: copy every picked `.shp` and the sidecars travelling with it
     * (same stem in the selection, else next to the picked file where a grant
     * allows) into the Layers folder, so the layer outlives the session and
     * shows up in Layer settings like any other layer.
     *
     * Nothing is read or written on the main thread: each file is checked and
     * then copied in small chunks behind a blocking progress box.
     */
    private fun importLayers(uris: List<Uri>) {
        val picked = uris.map { pickedFrom(it) }
        val shps = picked.filter { LayerImport.isShp(it.name) }
        if (shps.isEmpty()) {
            val msg = if (picked.any { LayerImport.isSidecar(it.name) })
                "Pick the .shp file (dbf/shx travel with it)"
            else "Not a shapefile (.shp): ${picked.first().name}"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }
        importNext(picked, shps)
    }

    /** Handle the first queued .shp, then the rest (each may ask about replacing). */
    private fun importNext(picked: List<Picked>, queue: List<Picked>) {
        val shp = queue.firstOrNull() ?: return
        val rest = queue.drop(1)
        val name = LayerImport.stemOf(shp.name)
        ProgressRun.run(this, "Add layer", "Checking $name…", { _ -> checkClash(shp) }) { result ->
            val clash = result.getOrNull()
            when (clash) {
                null -> {
                    Toast.makeText(this, "Cannot check $name: ${failureText(result.exceptionOrNull())}", Toast.LENGTH_LONG).show()
                    importNext(picked, rest)
                }
                Clash.NONE -> copyLayer(shp, picked) { importNext(picked, rest) }
                Clash.SAME -> {
                    Toast.makeText(this, "$name is already in the Layers folder", Toast.LENGTH_SHORT).show()
                    if (mapStarted) showExistingOnMap(name) { importNext(picked, rest) }
                    else importNext(picked, rest)
                }
                Clash.DIFFERENT -> StyledBuilder(this, navy = setOf("Cancel"))
                    .setTitle("Add layer")
                    .setMessage("$name is already in the Layers folder. Replace it with the picked file?")
                    .setPositiveButton("Replace") { _, _ -> copyLayer(shp, picked) { importNext(picked, rest) } }
                    .setNegativeButton("Cancel") { _, _ -> importNext(picked, rest) }
                    .setOnCancelListener { importNext(picked, rest) }
                    .show()
            }
        }
    }

    private fun failureText(t: Throwable?): String =
        if (t is OutOfMemoryError) "the file is too big for this phone's memory"
        else t?.message ?: t?.javaClass?.simpleName ?: "unknown problem"

    /** Worker: is a layer of this name already in the folder, and is it the same file? */
    private fun checkClash(shp: Picked): Clash {
        val name = LayerImport.stemOf(shp.name)
        val clash = mapDir.listFiles()
            .firstOrNull { LayerImport.stemOf(it).equals(name, true) && it.endsWith(".shp", true) }
            ?: return Clash.NONE
        val have = mapDir.fileSize(clash)
        val want = querySize(shp.uri)
        if (have >= 0 && want >= 0 && have != want) return Clash.DIFFERENT
        val existing = mapDir.openRead(clash) ?: return Clash.DIFFERENT
        existing.use { a ->
            val picked = contentResolver.openInputStream(shp.uri) ?: return Clash.DIFFERENT
            picked.use { b ->
                return if (org.shppointcap.app.map.StreamCopy.sameContent(a, b)) Clash.SAME else Clash.DIFFERENT
            }
        }
    }

    /** Show an already-present layer on the running map (prepared off the main thread). */
    private fun showExistingOnMap(name: String, then: () -> Unit) {
        val onMap = mapView.layers.any { it.name.equals(name, true) }
        val colorIndex = mapView.layers.size
        val stopped = !editing
        ProgressRun.run(this, "Add layer", "Preparing $name for the map…",
            { _ -> prepareForMap(name, colorIndex, onMap, stopped) }) { result ->
            result.getOrNull()?.let { applyMapPrep(it) }
            then()
        }
    }

    /**
     * Copy the .shp and its sidecars one file at a time, naming each file in
     * the progress box, then work out (still off the main thread) how the map
     * should show the result.
     */
    private fun copyLayer(shp: Picked, picked: List<Picked>, then: () -> Unit) {
        val name = LayerImport.stemOf(shp.name)
        val mapRunning = mapStarted
        val onMap = mapRunning && mapView.layers.any { it.name.equals(name, true) }
        val colorIndex = mapView.layers.size
        val editStopped = !editing
        ProgressRun.run(this, "Add layer", "Looking for the files of $name…",
            { report -> copyAll(shp, picked, report, mapRunning, onMap, colorIndex, editStopped) }) { result ->
            // Only now is the folder's new content real, so only now refresh the zone.
            invalidateFirstZone()
            val outcome = result.getOrNull()
            if (outcome == null) {
                Toast.makeText(this, "Add layer failed: ${failureText(result.exceptionOrNull())}", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, outcome.message, Toast.LENGTH_LONG).show()
                outcome.prep?.let { applyMapPrep(it) }
            }
            then()
        }
    }

    private fun copyAll(
        shp: Picked,
        picked: List<Picked>,
        report: (String) -> Unit,
        mapRunning: Boolean,
        onMap: Boolean,
        colorIndex: Int,
        editStopped: Boolean,
    ): CopyOutcome {
        val existing = mapDir.listFiles()
        // Lowercased to the folder's one-stem-per-layer convention; an existing
        // file's own casing still wins, so re-adding never makes a case-twin.
        val shpTarget = existingName(existing, shp.name) ?: shp.name.lowercase()
        val items = ArrayList<CopyItem>()
        items.add(CopyItem(shp.uri, shpTarget))
        val missing = mutableListOf<String>()
        // .cpg is optional; losing .shx/.dbf/.prj is what deserves a warning.
        val essential = setOf("shx", "dbf", "prj")
        for (cands in LayerImport.sidecarCandidates(shp.name)) {
            val inSet = cands.firstNotNullOfOrNull { n -> picked.firstOrNull { it.name.equals(n, true) } }
            val source = inSet?.uri ?: cands.firstNotNullOfOrNull { n -> siblingUri(shp.uri, n) }
            val ext = cands.first().substringAfterLast('.')
            if (source == null) {
                if (ext in essential) missing += ext
                continue
            }
            val preferred = inSet?.name ?: cands.first()
            items.add(CopyItem(source, existingName(existing, preferred) ?: preferred.lowercase()))
        }

        val copied = mutableListOf<String>()
        for ((i, item) in items.withIndex()) {
            val label = "Copying file ${i + 1} of ${items.size}: ${item.target}"
            report(label)
            val total = querySize(item.uri)
            val of = if (total > 0) " of ${sizeText(total)}" else ""
            var lastReport = 0L
            val ok = try {
                contentResolver.openInputStream(item.uri)?.use { input ->
                    mapDir.copyIn(item.target, input) { done ->
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastReport > 300) {
                            lastReport = now
                            report("$label\n${sizeText(done)}$of")
                        }
                    }
                } ?: false
            } catch (e: Exception) { false }
            if (ok) copied += item.target
            else if (i == 0) {
                return CopyOutcome(
                    "Cannot write ${shp.name} — is GPS_MAP present in the picked folder?", null,
                )
            } else missing += item.target.substringAfterLast('.', "")
        }

        // Toasts ellipsize past ~2 lines: keep both facts inside that budget.
        val message = if (missing.isEmpty()) {
            "Layer ${LayerImport.stemOf(shp.name)} copied to Layers folder (${copied.size} files)"
        } else {
            "Layer ${LayerImport.stemOf(shp.name)} copied (${copied.size} file) — missing " +
                "${missing.joinToString()}: labels/CRS limited"
        }
        val prep = if (mapRunning) {
            report("Preparing ${LayerImport.stemOf(shp.name)} for the map…")
            prepareForMap(LayerImport.stemOf(shp.name), colorIndex, onMap, editStopped)
        } else null
        return CopyOutcome(message, prep)
    }

    /** Name already used in the folder for `preferred` (same stem + ext), else null. */
    private fun existingName(existing: List<String>, preferred: String): String? {
        val stem = LayerImport.stemOf(preferred)
        val ext = preferred.substringAfterLast('.', "")
        return existing.firstOrNull {
            LayerImport.stemOf(it).equals(stem, true) &&
                it.substringAfterLast('.', "").equals(ext, true)
        }
    }

    /**
     * Address of `name` sitting beside a picked file, or null when it cannot be
     * opened. A plain document URI is not covered by the Layers-folder tree
     * grant, so files under that tree are tried through
     * `buildDocumentUriUsingTree` first, then the plain form. Only checks that
     * the file opens; the bytes are copied later, in chunks.
     */
    private fun siblingUri(picked: Uri, name: String): Uri? {
        val docId = LayerImport.siblingDocId(picked.toString(), name) ?: return null
        val authority = picked.authority ?: return null
        val candidates = ArrayList<Uri>(2)
        val tree = app.safTreeUri
        if (tree != null && tree.authority == authority) {
            val treeId = try { DocumentsContract.getTreeDocumentId(tree) } catch (e: Exception) { null }
            if (treeId != null && (docId == treeId || docId.startsWith("$treeId/"))) {
                candidates.add(DocumentsContract.buildDocumentUriUsingTree(tree, docId))
            }
        }
        candidates.add(DocumentsContract.buildDocumentUri(authority, docId))
        for (uri in candidates) {
            try {
                contentResolver.openInputStream(uri)?.use { return uri }
            } catch (e: Exception) {
                // try the next URI form
            }
        }
        return null
    }

    /**
     * Worker side of showing a just-copied layer: everything that reads files.
     * A layer already on the map is reloaded by the normal background viewport
     * load; a new one is built from its 100-byte header, never the whole file.
     */
    private fun prepareForMap(name: String, colorIndex: Int, onMap: Boolean, editStopped: Boolean): MapPrep {
        if (onMap) {
            if (name.equals(editableName, true)) {
                if (!editStopped) {
                    return MapPrep(message = "$name replaced — stop editing and reopen it to see the new version")
                }
                return MapPrep(editableData = loadEditableData(editableCrs()))
            }
            return MapPrep(reloadName = name)
        }
        val f = shpFileFor(name) ?: return MapPrep()
        val header = try { mapDir.readHeader(f, 100) } catch (e: Exception) { null } ?: return MapPrep()
        val crs = Utm.classifyCrs(prjFor(f))
        if (crs == Utm.Crs.OTHER) return MapPrep(message = "Skipped $name (not UTM Zone 10N)")
        val kind = try {
            kindFor(ShpFormat.shpHeader(header)?.shapeType)
        } catch (e: Exception) { MapCanvasView.MapLayer.Kind.LINE }
        val spec = try {
            LayerStyle.match(listOf(f), loadSpecs()).ordered.firstOrNull()?.spec
        } catch (e: Exception) { null }
        val color = if (spec?.colorRaw?.isNotBlank() == true) LayerStyle.colorOf(spec.colorRaw)
        else LAYER_COLORS[colorIndex % LAYER_COLORS.size]
        val layer = MapCanvasView.MapLayer(LayerImport.stemOf(f), color, 2f, kind, false).apply {
            file = f
            this.crs = crs
            applySpec(this, spec, kind)
        }
        return MapPrep(newLayer = layer)
    }

    /** Main-thread side: cheap in-memory changes only; heavy reading stays in loadViewport's pool. */
    private fun applyMapPrep(p: MapPrep) {
        p.message?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        p.editableData?.let { applyEditableData(it) }
        if (p.newLayer != null) {
            mapView.addLayer(p.newLayer)
            loadViewport(true)
        }
        p.reloadName?.let { n ->
            mapView.layers.firstOrNull { it.name.equals(n, true) }?.shapes = emptyList()
            mapView.invalidate()
            loadViewport(true)
        }
    }

    /** Draw a layer that was just created by MOB (small files, new layer only). */
    private fun showImportedLayer(name: String) {
        invalidateFirstZone()
        val onMap = mapView.layers.any { it.name.equals(name, true) }
        applyMapPrep(prepareForMap(name, mapView.layers.size, onMap, !editing))
    }
}
