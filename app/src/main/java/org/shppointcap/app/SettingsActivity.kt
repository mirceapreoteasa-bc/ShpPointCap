package org.shppointcap.app

import android.net.Uri
import android.provider.OpenableColumns
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.view.View
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.gcap.core.ShpAuxiliaryExporter
import org.gcap.core.ShpFormat
import org.json.JSONObject
import org.shppointcap.app.map.FileMapDir
import org.shppointcap.app.map.IntegrityManifest
import org.shppointcap.app.map.LayerImport
import org.shppointcap.app.map.LayerHealing
import org.shppointcap.app.map.LayerStyle
import org.shppointcap.app.map.LayerVerification
import org.shppointcap.app.map.MapCanvasView
import org.shppointcap.app.map.MapFileDir
import org.shppointcap.app.map.AutosaveCoerce
import org.shppointcap.app.map.SafMapDir
import org.shppointcap.app.map.Utm
import org.shppointcap.app.map.raster.RasterConfig
import org.shppointcap.app.map.raster.RasterFormat
import java.io.File

/**
 * General Settings page (see settings_1.ods): data folder, working
 * coordinate system, autosave + track intervals, zoom range/limits, default
 * scale, go-to layer/column, and default Add-Point / MOB / track layers.
 * Persists into data-folder project.json next to "layers".
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var app: CollectorApp
    private lateinit var mapDir: MapFileDir
    private var healDialog: AlertDialog? = null

    private var workingCrs = ""
    private var autosave = ""
    private var trackInterval = ""
    private var trackMinDist = "5"
    private var zoomMin = 500
    private var zoomMax = 400000
    private var defaultScale = 10000
    private var goToLayer = "Ground_Call"
    private var goToColumn = "Call_Num"
    private var addPointLayer = "XGV_MP"
    private var mobLayer = "POINTS"
    private var trackLayer = "track"
    private var gpsAccuracyThresholdM = "10"
    private var gpsAverageReadings = LayerStyle.DEFAULT_GPS_AVERAGE_READINGS.toString()

    // Raster basemap (Phase 6)
    private var rasterEnabledState = false
    private var rasterFile: String? = null
    private var rasterCrs: String? = null

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            Thread {
                app.setDataFolder(uri)
                runOnUiThread { recreate() }
            }.start()
        }
    }

    private var rasterFileLabel: TextView? = null
    private val pickRaster = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment ?: ""
        val format = RasterFormat.classify(displayName)
        if (format == RasterFormat.GEOTIFF) {
            // read in place (it can be hundreds of MB): keep the right to open it after a restart
            try {
                contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Toast.makeText(this, "This file cannot be kept open across restarts; pick it from the phone's storage", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            rasterFile = uri.toString()
            rasterCrs = null
            rasterFileLabel?.text = rasterLabelOf(rasterFile)
            Toast.makeText(this, "Basemap set: $displayName", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        if (format != RasterFormat.MBTILES) {
            Toast.makeText(this, "Unsupported raster format", Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        Thread {
            val cacheFile = File(cacheDir, "raster/basemap.mbtiles")
            cacheFile.parentFile?.mkdirs()
            var ok = true
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    cacheFile.outputStream().use { output -> input.copyTo(output) }
                } ?: run { ok = false }
            } catch (e: Exception) {
                ok = false
            }
            runOnUiThread {
                if (ok) {
                    rasterFile = cacheFile.absolutePath
                    rasterCrs = null
                    rasterFileLabel?.text = rasterLabelOf(rasterFile)
                    Toast.makeText(this, "Raster file copied", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Raster copy failed", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    /** The file name, without a storage query (Settings is drawn on the main thread). */
    private fun rasterLabelOf(file: String?): String = when {
        file == null -> "(none)"
        file.startsWith("content://") ->
            Uri.decode(Uri.parse(file).lastPathSegment ?: file).substringAfterLast('/').substringAfterLast(':')
        else -> file
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = applicationContext as CollectorApp
        mapDir = app.safTreeUri?.let { SafMapDir(this, it) }
            ?: FileMapDir(File(cacheDir, "no-folder-picked"))

        // Everything that touches the Layers folder (project file, folder name,
        // every layer's header) is read on a worker behind a short blocking box;
        // the page itself is built afterwards from what was read.
        ProgressRun.run(this, "SETTINGS", "Reading the Layers folder…", { _ -> preload() }) { result ->
            val pre = result.getOrNull()
            if (pre == null) {
                // Never show a page of defaults: saving it would overwrite the real settings.
                Toast.makeText(this, "Cannot read the settings: ${result.exceptionOrNull()?.message ?: "unknown problem"}", Toast.LENGTH_LONG).show()
                finish()
            } else {
                buildPage(pre)
            }
        }
    }

    /** What the Settings page needs from the Layers folder, gathered off the main thread. */
    private class Preloaded(
        val doc: String?,
        val folderName: String,
        val pointFiles: List<String>,
        val lineFiles: List<String>,
    )

    private fun preload(): Preloaded {
        val doc = projectDocText()
        val name = app.storageDescription()
        val (points, lines) = layerFilesByKind()
        return Preloaded(doc, name, points, lines)
    }

    private fun buildPage(pre: Preloaded) {
        val cur = LayerStyle.parseSettings(pre.doc ?: "{}")
        workingCrs = cur.workingCrs
        autosave = cur.autosaveSeconds?.toString().orEmpty()
        trackInterval = cur.trackIntervalSeconds?.toString().orEmpty()
        trackMinDist = cur.trackMinDistanceM.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
        zoomMin = cur.zoomMin
        zoomMax = cur.zoomMax
        defaultScale = cur.defaultScale
        goToLayer = cur.goToLayer
        goToColumn = cur.goToColumn
        addPointLayer = cur.addPointLayer
        mobLayer = cur.mobLayer
        trackLayer = cur.trackLayer
        gpsAccuracyThresholdM = cur.gpsAccuracyThresholdM.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
        gpsAverageReadings = cur.gpsAverageReadings.toString()

        val rasterCfg = RasterConfig.parse(pre.doc ?: "{}")
        rasterEnabledState = rasterCfg.enabled
        rasterFile = rasterCfg.file
        rasterCrs = rasterCfg.crs

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 12, 12, 12)
        }
        root.addView(TextView(this).apply {
            text = "SETTINGS"
            textSize = 22f
        })
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(commandButton("Save").apply { DialogLook.style(this, DialogLook.Kind.GO); setOnClickListener { saveAndClose() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(actionButton("Cancel").apply { DialogLook.style(this, DialogLook.Kind.STOP); setOnClickListener { finish() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar)

        // Two columns (settings_1.ods): A = setting rows, B = project commands.
        val scroller = ScrollView(this)
        val cols = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        list.addView(settingRow(
            "Layers folder",
            "Folder holding SHP_cap layers and project files on this device.",
            TextView(this).apply { text = pre.folderName; textSize = 13f },
            actionButton("Change…").apply {
                setOnClickListener {
                    pickFolder.launch(Uri.parse("content://com.android.externalstorage.documents/"))
                }
            },
        ))

        list.addView(settingRow(
            "Create new layer",
            "Empty point/line template (.shp/.shx/.dbf/.prj/.cpg) in the Layers folder.",
            actionButton("Create…").apply {
                setOnClickListener { createLayerDialog(null, 0, 0, null, null) }
            },
        ))

        list.addView(settingRow(
            "Verify layers",
            "Check every .shp for sidecars, readable header, known CRS and project match.",
            actionButton("Verify…").apply {
                setOnClickListener { verifyLayers() }
            },
        ))

        list.addView(settingRow(
            "Verify data",
            "Read-only check of every map layer (sidecars, header, CRS, project match). Moved here from the map page.",
            actionButton("Verify…").apply {
                setOnClickListener { verifyData() }
            },
        ))

        list.addView(settingRow(
            "Heal layers",
            "Detect problems and offer a confirmed fix per issue (write missing .prj/.cpg, drop duplicate rows, normalize stem case).",
            actionButton("Heal…").apply {
                setOnClickListener { healLayers() }
            },
        ))

        list.addView(settingRow(
            "Point layer report",
            "Text list of every point in the layers points are collected in (Add_Point layer and MOB layer): " +
                "name, x, y, z, UTM zone or other CRS. Written beside each layer as <layer>_report.txt.",
            actionButton("Report…").apply {
                setOnClickListener { pointLayerReport() }
            },
        ))

        list.addView(settingRow(
            "GPS signal",
            "Live report: satellites used and seen per system (GPS, Galileo, GLONASS, BeiDou…), how high " +
                "in the sky, signal strength, and the precision to expect here.",
            actionButton("Check…").apply {
                setOnClickListener { GpsSignalDialog.show(this@SettingsActivity) }
            },
        ))

        // Display labels; persisted values are "" / "WGS84" / "UTM Zone NN".
        val crsOptions = listOf("Auto (first layer)", "WGS84 (auto zone)") +
            LayerStyle.CRS_OPTIONS.filter { it != "WGS84" }
        list.addView(settingRow(
            "Default Coordinate System",
            "Working system for conversions next session. Default: first layer (XGV_MP or other XGV crew layer).",
            spinner(crsOptions, crsToUi(workingCrs, crsOptions)) { workingCrs = uiToCrs(it, crsOptions) },
        ))

        list.addView(settingRow(
            "Save Edits every … seconds",
            "Autosave interval for edits (blank = no autosave). Default 40.",
            numEdit(autosave, "40 (blank = off)") { autosave = it },
        ))

        list.addView(settingRow(
            "Record track interval … seconds",
            "Time between consecutive recorded track nodes (with min distance). Default 10.",
            numEdit(trackInterval, "10") { trackInterval = it },
        ))

        list.addView(settingRow(
            "Minimum distance … meters in track",
            "Min distance between track nodes, avoids overcrowding. Default 5.",
            numEdit(trackMinDist, "5") { trackMinDist = it },
        ))

        list.addView(settingRow(
            "GPS accuracy threshold (metres)",
            "Refuse to record a point when the fix accuracy exceeds this value. Default 10.",
            numEdit(gpsAccuracyThresholdM, "10") { gpsAccuracyThresholdM = it },
        ))

        list.addView(settingRow(
            "GPS point collected uses at least … GPS readings",
            "Add_Point → At GPS location: stay on the spot until this many GPS readings are in " +
                "(each within the accuracy threshold above); the point is saved at their average. " +
                "About one reading per second. 1 = a single reading. Default ${LayerStyle.DEFAULT_GPS_AVERAGE_READINGS}.",
            numEdit(gpsAverageReadings, LayerStyle.DEFAULT_GPS_AVERAGE_READINGS.toString()) { gpsAverageReadings = it },
        ))

        val scaleLabels = LayerStyle.FIXED_SCALES.map { "1:$it" }
        list.addView(settingRow(
            "Available scales for zoom functions",
            "Zoom_IN / Zoom_OUT clamp range (default whole interval).",
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(spinner(scaleLabels, scaleLabels.indexOf("1:$zoomMin").takeIf { it >= 0 } ?: 0) {
                    zoomMin = LayerStyle.FIXED_SCALES[it]
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(spinner(scaleLabels, scaleLabels.indexOf("1:$zoomMax").takeIf { it >= 0 } ?: (scaleLabels.size - 1)) {
                    zoomMax = LayerStyle.FIXED_SCALES[it]
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            },
        ))

        list.addView(settingRow(
            "Default Scale",
            "Map scale on start.",
            spinner(scaleLabels, scaleLabels.indexOf("1:$defaultScale").takeIf { it >= 0 } ?: 9) {
                defaultScale = LayerStyle.FIXED_SCALES[it]
            },
        ))

        val pointFiles = pre.pointFiles
        val lineFiles = pre.lineFiles
        list.addView(settingRow(
            "Default layer for “Go to …”",
            "Point layer searched by Go to (default Ground_Call.shp).",
            layerSpinner(pointFiles, goToLayer) { goToLayer = it },
        ))
        list.addView(settingRow(
            "Search value in .dbf “Go to…” layer",
            "DBF column shown in the Go-to point picker.",
            textEdit(goToColumn, "Call_Num") { goToColumn = it },
        ))
        list.addView(settingRow(
            "Add Point layer",
            "Default target for Add_Point (default XGV_MP.shp).",
            layerSpinner(pointFiles, addPointLayer) { addPointLayer = it },
        ))
        list.addView(settingRow(
            "MOB point collection layer",
            "Fixed target for MOB captures (default POINTS.shp).",
            layerSpinner(pointFiles, mobLayer) { mobLayer = it },
        ))
        list.addView(settingRow(
            "Track line collection layer",
            "Target for recorded tracks (default track.shp).",
            layerSpinner(lineFiles, trackLayer) { trackLayer = it },
        ))

        // Raster basemap (Phase 6)
        list.addView(settingRow(
            "Raster basemap enabled",
            "Show an offline basemap (GeoTIFF or MBTiles) under vector layers.",
            android.widget.CheckBox(this).apply {
                isChecked = rasterEnabledState
                setOnCheckedChangeListener { _, v -> rasterEnabledState = v }
            },
        ))
        val rasterLabel = TextView(this).apply {
            text = rasterLabelOf(rasterFile)
            textSize = 12f
        }
        rasterFileLabel = rasterLabel
        list.addView(settingRow(
            "Raster basemap file",
            "Pick a GeoTIFF in the working UTM zone (read in place, with its .prj in the data folder) or an .mbtiles archive (copied to app cache).",
            rasterLabel,
            actionButton("Pick…").apply {
                setOnClickListener {
                    pickRaster.launch(arrayOf("application/octet-stream", "*/*"))
                }
            },
        ))

        // Column A holds the setting rows, column B the project commands.
        cols.addView(list, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3f))
        cols.addView(
            projectSection(),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f),
        )
        scroller.addView(cols)
        root.addView(
            scroller,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            ),
        )
        fitToSystemBars(root)
        setContentView(root)
    }

    private fun settingRow(title: String, desc: String, vararg views: android.view.View): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 10, 4, 10)
        }
        box.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = desc
            textSize = 12f
            setTextColor(0xFF4A4A4A.toInt())
        })
        for (v in views) box.addView(v)
        box.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (6 * resources.displayMetrics.density).toInt(),
            )
            setBackgroundColor(0xFFE0E0E0.toInt())
        })
        return box
    }

    private fun spinner(options: List<String>, selected: Int, onPos: (Int) -> Unit): Spinner =
        Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_item,
                options,
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(selected.coerceIn(options.indices))
            onItemSelectedListener = SimpleSelected(onPos)
        }

    private fun numEdit(value: String, hint: String, set: (String) -> Unit): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            addTextChangedListener(SimpleWatcher { s -> set(s) })
        }

    private fun textEdit(value: String, hint: String, set: (String) -> Unit): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            setSingleLine(true)
            addTextChangedListener(SimpleWatcher { s -> set(s) })
        }

    private fun layerSpinner(files: List<String>, current: String, set: (String) -> Unit): Spinner {
        val options = if (files.any { it.equals(current, true) }) files else listOf(current) + files
        return spinner(options, options.indexOfFirst { it.equals(current, true) }.takeIf { it >= 0 } ?: 0) {
            set(options[it])
        }
    }

    /** Point and line layer names, from one pass over every layer's 100-byte header. */
    private fun layerFilesByKind(): Pair<List<String>, List<String>> {
        val points = mutableListOf<String>()
        val lines = mutableListOf<String>()
        for (f in mapDir.listFiles().filter { it.endsWith(".shp", true) }) {
            val bytes = try { mapDir.readHeader(f, 100) } catch (e: Exception) { null } ?: continue
            val k = try {
                LayerStyle.kindFor(ShpFormat.shpHeader(bytes)?.shapeType)
            } catch (e: Exception) { continue }
            when (k) {
                MapCanvasView.MapLayer.Kind.POINT -> points.add(f.substringBeforeLast('.'))
                MapCanvasView.MapLayer.Kind.LINE -> lines.add(f.substringBeforeLast('.'))
                else -> {}
            }
        }
        return points.sorted() to lines.sorted()
    }

    private fun crsToUi(persisted: String, options: List<String>): Int = when {
        persisted.isBlank() -> 0
        persisted == "WGS84" -> 1
        else -> options.indexOf(persisted).takeIf { it >= 0 } ?: 0
    }

    private fun uiToCrs(pos: Int, options: List<String>): String = when (pos) {
        0 -> ""
        1 -> "WGS84"
        else -> options[pos]
    }

    private fun projectDocText(): String? =
        app.projectText() ?: try {
            assets.open("mirshp.json").readBytes().toString(Charsets.UTF_8)
        } catch (e: Exception) { null }

    private fun currentSettings(): LayerStyle.Settings =
        LayerStyle.parseSettings(projectDocText() ?: "{}")

    private fun saveAndClose() {
        if (defaultScale != defaultScale.coerceIn(minOf(zoomMin, zoomMax), maxOf(zoomMin, zoomMax))) {
            Toast.makeText(this, "Default scale clamped into zoom range", Toast.LENGTH_SHORT).show()
        }
        if (saveFormToActive(stay = false)) finish()
    }

    // ---- project file commands (second column of the spec sheet) --------------

    private fun projectSection(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 10, 4, 10)
        }
        box.addView(TextView(this).apply {
            text = "Project file"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = "Current map name: ${app.activeProject} (default “mirshp”)"
            textSize = 13f
        })
        box.addView(commandButton("Save Map Settings").apply {
            setOnClickListener { saveFormToActive(stay = true) }
        })
        val nameInput = EditText(this).apply {
            hint = "new map name"
            setText(app.activeProject)
            setSingleLine(true)
        }
        box.addView(nameInput)
        box.addView(commandButton("Save Map As").apply {
            setOnClickListener {
                val name = CollectorApp.sanitizeProjectName(nameInput.text.toString())
                if (name == null) {
                    Toast.makeText(this@SettingsActivity, "Enter a map name first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (name == app.activeProject) {
                    Toast.makeText(
                        this@SettingsActivity,
                        "Enter a new map name first (currently $name)",
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@setOnClickListener
                }
                if (saveFormTo(name)) {
                    app.setActiveProject(name)
                    Toast.makeText(this@SettingsActivity, "Saved as $name", Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    Toast.makeText(this@SettingsActivity, "Save failed", Toast.LENGTH_LONG).show()
                }
            }
        })
        box.addView(actionButton("Restore default settings").apply {
            setOnClickListener {
                StyledBuilder(this@SettingsActivity, navy = setOf("Cancel"))
                    .setTitle("Restore defaults?")
                    .setMessage("Overwrite ${app.activeProject} with the shipped default settings? Layer list is kept.")
                    .setPositiveButton("Restore") { _, _ ->
                        if (restoreDefaults()) recreate() else Toast.makeText(
                            this@SettingsActivity, "Restore failed", Toast.LENGTH_LONG).show()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        })
        box.addView(commandButton("Write integrity manifest").apply {
            setOnClickListener { writeIntegrityManifest() }
        })
        return box
    }

    /** Collect the form into a Settings value (shared by Save paths). */
    private fun formSettings(): LayerStyle.Settings {
        val lo = minOf(zoomMin, zoomMax)
        val hi = maxOf(zoomMin, zoomMax)
        return LayerStyle.Settings(
            workingCrs = workingCrs,
            autosaveSeconds = AutosaveCoerce.coerce(autosave),
            trackIntervalSeconds = trackInterval.toIntOrNull(),
            trackMinDistanceM = trackMinDist.toDoubleOrNull() ?: 5.0,
            zoomMin = lo,
            zoomMax = hi,
            defaultScale = defaultScale.coerceIn(lo, hi),
            goToLayer = goToLayer,
            goToColumn = goToColumn,
            addPointLayer = addPointLayer,
            mobLayer = mobLayer,
            trackLayer = trackLayer,
            gpsAccuracyThresholdM = gpsAccuracyThresholdM.toDoubleOrNull() ?: 10.0,
            gpsAverageReadings = (gpsAverageReadings.trim().toDoubleOrNull()?.toInt()
                ?: LayerStyle.DEFAULT_GPS_AVERAGE_READINGS).coerceIn(1, LayerStyle.MAX_GPS_AVERAGE_READINGS),
        )
    }

    /** Save the form into the active file. [stay]=true keeps the page open. */
    private fun saveFormToActive(stay: Boolean): Boolean {
        val ok = try {
            val base = LayerStyle.docWithSettings(projectDocText(), formSettings())
            val withRaster = RasterConfig.toJson(
                RasterConfig(rasterEnabledState, rasterFile, rasterCrs), base,
            )
            app.writeProject(app.activeProject, withRaster)
        } catch (e: Exception) {
            false
        }
        Toast.makeText(
            this,
            if (ok) "Settings saved to ${app.activeProject}" else "Save failed",
            Toast.LENGTH_LONG,
        ).show()
        return ok
    }

    /** Save the form under another project name (layers carried over). */
    private fun saveFormTo(name: String): Boolean {
        // Carry the layers over from the current doc (or pristine defaults).
        val layersText = try {
            val cur = projectDocText()
            if (cur != null) org.json.JSONObject(cur).optJSONArray("layers")?.toString()
            else null
        } catch (e: Exception) {
            null
        } ?: try {
            assets.open("mirshp.json").readBytes().toString(Charsets.UTF_8).let {
                org.json.JSONObject(it).optJSONArray("layers")?.toString()
            }
        } catch (e: Exception) {
            null
        }
        return try {
            val root = org.json.JSONObject()
            root.put("layers", org.json.JSONArray(layersText ?: "[]"))
            root.put("settings", LayerStyle.settingsToJson(formSettings()))
            val withRaster = RasterConfig.toJson(RasterConfig(rasterEnabledState, rasterFile, rasterCrs), root.toString(1))
            app.writeProject(name, withRaster)
        } catch (e: Exception) {
            false
        }
    }

    /** Overwrite the active file's settings with shipped defaults (layers kept). */
    private fun restoreDefaults(): Boolean {
        return try {
            val doc = LayerStyle.docWithSettings(projectDocText(), LayerStyle.Settings())
            val withRaster = RasterConfig.toJson(RasterConfig(rasterEnabledState, rasterFile, rasterCrs), doc)
            app.writeProject(app.activeProject, withRaster)
        } catch (e: Exception) {
            false
        }
    }

    private fun writeIntegrityManifest() {
        ProgressRun.run(this, "Integrity manifest", "Listing the files…", { progress ->
            val names = mapDir.listFiles()
            // Streamed through the hash in chunks: a huge layer costs no extra memory.
            val json = IntegrityManifest.buildStreaming(names, { n -> mapDir.openRead(n) }) { i, total, name ->
                progress("Hashing file $i of $total: $name")
            }
            progress("Writing integrity.json…")
            val bytes = json.toByteArray(Charsets.UTF_8)
            val existing = mapDir.listFiles().firstOrNull { it.equals("integrity.json", true) }
            val ok = if (existing != null) mapDir.overwriteFile(existing, bytes) else mapDir.createFile("integrity.json", bytes)
            if (ok) "Integrity manifest written" else "Failed to write integrity.json"
        }) { result ->
            val msg = result.getOrNull()
                ?: "Failed: ${result.exceptionOrNull()?.javaClass?.simpleName}: ${result.exceptionOrNull()?.message}"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    // ---- new-layer templates ---------------------------------------------------

    /** Adapter so ShpAuxiliaryExporter writes .prj/.cpg/.xml/.apl next to the shapefiles. */
    private fun mapAuxStorage(): org.gcap.core.GCapStorage = object : org.gcap.core.GCapStorage {
        override fun listDatNames() = emptyList<String>()
        override fun readBytes(name: String): ByteArray? {
            val bare = name.substringAfterLast('/')
            val real = mapDir.listFiles().firstOrNull { it.equals(bare, true) } ?: return null
            return mapDir.readFile(real)
        }
        override fun writeBytes(name: String, bytes: ByteArray): Boolean {
            val existing = mapDir.listFiles().firstOrNull { it.equals(name, true) }
            return if (existing != null) mapDir.overwriteFile(existing, bytes)
            else mapDir.createFile(name, bytes)
        }
        override fun writeSubFolderBytes(subFolder: String, name: String, bytes: ByteArray) =
            writeBytes(name, bytes)
        override fun delete(name: String) {}
        override fun describe() = "GPS_MAP"
    }

    private fun lbl(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 13f
    }

    private fun typeRadio(type: Int): RadioGroup {
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val point = RadioButton(this).apply { text = "Point"; id = 0 }
        val line = RadioButton(this).apply { text = "Line"; id = 1 }
        group.addView(point)
        group.addView(line)
        group.check(type)
        return group
    }

    private fun crsRadio(crs: Int): RadioGroup {
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val utm = RadioButton(this).apply { text = "UTM Zone 10N"; id = 0 }
        val wgs = RadioButton(this).apply { text = "WGS 84"; id = 1 }
        group.addView(utm)
        group.addView(wgs)
        group.check(crs)
        return group
    }

    /**
     * New-layer form (name, point/line, UTM/WGS84, two dbf fields). Invalid
     * input re-opens the form with the entered values kept.
     */
    private fun createLayerDialog(
        nameD: String?,
        typeD: Int,
        crsD: Int,
        f1D: String?,
        f2D: String?,
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 16)
        }
        val nameInput = EditText(this).apply {
            setText(nameD.orEmpty())
            setSingleLine(true)
            hint = "e.g. NEW_POINTS"
            textSize = 14f
        }
        val typeGroup = typeRadio(typeD)
        val crsGroup = crsRadio(crsD)
        val f1Input = EditText(this).apply {
            setText(f1D ?: "NAME")
            setSingleLine(true)
            textSize = 14f
        }
        val f2Input = EditText(this).apply {
            setText(f2D ?: "NOTE")
            setSingleLine(true)
            hint = "blank for one field"
            textSize = 14f
        }
        box.addView(lbl("Layer name"))
        box.addView(nameInput)
        box.addView(lbl("Type"))
        box.addView(typeGroup)
        box.addView(lbl("Coordinate system"))
        box.addView(crsGroup)
        box.addView(lbl("Field 1 (text, 15 chars)"))
        box.addView(f1Input)
        box.addView(lbl("Field 2 (text, 15 chars)"))
        box.addView(f2Input)
        StyledBuilder(this)
            .setTitle("Create new layer")
            .setView(box)
            .setPositiveButton("Create") { _, _ ->
                val type = typeGroup.checkedRadioButtonId
                val crs = crsGroup.checkedRadioButtonId
                createNewLayer(
                    nameInput.text.toString(),
                    f1Input.text.toString(),
                    f2Input.text.toString(),
                    type,
                    crs,
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createNewLayer(
        rawName: String,
        rawF1: String,
        rawF2: String,
        type: Int,
        crs: Int,
    ) {
        val stem = LayerImport.cleanLayerName(rawName)
        if (stem == null) {
            Toast.makeText(this, "Use letters, numbers, _ or - (no / \\ ? % * : | \" < >)", Toast.LENGTH_LONG).show()
            createLayerDialog(rawName, type, crs, rawF1, rawF2)
            return
        }
        if (mapDir.listFiles().any { LayerImport.stemOf(it).equals(stem, true) }) {
            Toast.makeText(this, "$stem already exists in the Layers folder", Toast.LENGTH_LONG).show()
            createLayerDialog(stem, type, crs, rawF1, rawF2)
            return
        }
        val f1 = LayerImport.cleanDbfField(rawF1)
        if (f1 == null) {
            Toast.makeText(this, "Field 1: 1–10 chars, A–Z 0–9 _, starts with a letter", Toast.LENGTH_LONG).show()
            createLayerDialog(stem, type, crs, rawF1, rawF2)
            return
        }
        val f2 = if (rawF2.trim().isEmpty()) null else LayerImport.cleanDbfField(rawF2)
        if (rawF2.trim().isNotEmpty() && f2 == null) {
            Toast.makeText(this, "Field 2: 1–10 chars, A–Z 0–9 _, starts with a letter", Toast.LENGTH_LONG).show()
            createLayerDialog(stem, type, crs, rawF1, rawF2)
            return
        }
        if (f2 != null && f2.equals(f1, true)) {
            Toast.makeText(this, "Field 1 and Field 2 must differ", Toast.LENGTH_LONG).show()
            createLayerDialog(stem, type, crs, rawF1, rawF2)
            return
        }
        val fields = if (f2 != null) listOf(f1 to 15, f2 to 15) else listOf(f1 to 15)
        val kindName: String
        val shpBytes: ByteArray
        val shxBytes: ByteArray
        if (type == 0) {
            shpBytes = ShpFormat.buildPointShp(emptyList())
            shxBytes = ShpFormat.buildPointShx(emptyList())
            kindName = "point"
        } else {
            shpBytes = ShpFormat.buildPolylineShp(emptyList())
            shxBytes = ShpFormat.buildPolylineShx(emptyList())
            kindName = "line"
        }
        val dbfBytes = ShpFormat.buildDbfFields(fields, emptyList())
        if (!mapDir.createFile("$stem.shp", shpBytes)) {
            Toast.makeText(
                this,
                "Cannot write $stem.shp — is GPS_MAP present in the picked folder?",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        mapDir.createFile("$stem.shx", shxBytes)
        mapDir.createFile("$stem.dbf", dbfBytes)
        val prj = if (crs == 0) null else ShpAuxiliaryExporter.PRJ_WGS84
        if (prj != null) ShpAuxiliaryExporter.writeAuxFiles(mapAuxStorage(), stem, prj)
        else ShpAuxiliaryExporter.writeAuxFiles(mapAuxStorage(), stem)
        app.noteLayersChanged()
        val crsName = if (crs == 0) "UTM Zone 10N" else "WGS 84"
        val fieldNames = fields.joinToString { it.first }
        Toast.makeText(
            this,
            "Layer $stem created ($kindName, $crsName, $fieldNames). " +
                "Restart the map (Close MAP, then Start MAP) to show it.",
            Toast.LENGTH_LONG,
        ).show()
    }

    // ---- verify layers ---------------------------------------------------------

    /**
     * Check every .shp in the Layers folder (sidecars, header, CRS, project
     * match) on a background thread, then report per layer. Read-only: fixes
     * nothing, so a scary report can't break data.
     */
    private fun verifyData() {
        ProgressRun.run(this, "Check data", "Looking at the layers…", { progress -> checkAllData(progress) }) { result ->
            val data = result.getOrNull()
            if (data == null) {
                Toast.makeText(this, "Check data failed: ${result.exceptionOrNull()?.message ?: "unknown problem"}", Toast.LENGTH_LONG).show()
            } else {
                showDataVerificationDialog(data.first, data.second)
            }
        }
    }

    /**
     * One layer at a time: read its files, inspect them, keep only the small
     * report, and let go of the bytes before the next layer starts. Memory use
     * is that of the biggest single layer, however many layers there are.
     */
    private fun checkAllData(progress: (String) -> Unit): Pair<LayerVerification.ScanReport, List<LayerVerification.CrsConflict>> {
        val files = mapDir.listFiles().filter { it.endsWith(".shp", true) }
        val specs = projectDocText()?.let {
            try { LayerStyle.parseProject(it) } catch (e: Exception) { emptyList() }
        } ?: emptyList()
        val refs = LayerStyle.match(files, specs).ordered.map {
            LayerVerification.LayerRef(it.file, it.file.substringBeforeLast('.'), it.spec?.visible != false)
        }
        val reports = LayerVerification.inspectOneAtATime(
            refs,
            readPrj = { prjSidecarFor(it.key) },
            readShp = { try { mapDir.readFile(it.key) } catch (ex: Exception) { null } },
            readDbf = { r -> sidecarFor(r.key, ".dbf")?.let { try { mapDir.readFile(it) } catch (ex: Exception) { null } } },
            // The folder reader keeps recent files for speed; a long check must not.
            release = { r ->
                mapDir.dropCached(r.key)
                sidecarFor(r.key, ".dbf")?.let { mapDir.dropCached(it) }
            },
            onLayer = { i, total, name -> progress("Checking layer $i of $total: $name") },
        )
        return LayerVerification.summarize(reports) to LayerVerification.conflictsOf(reports)
    }

    private fun sidecarFor(shpName: String, ext: String): String? {
        val stem = shpName.substringBeforeLast('.')
        return mapDir.listFiles().firstOrNull {
            it.substringBeforeLast('.').equals(stem, true) && it.endsWith(ext, true)
        }
    }

    private fun prjSidecarFor(shpName: String): String? {
        val stem = shpName.substringBeforeLast('.')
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

    private fun showDataVerificationDialog(report: LayerVerification.ScanReport, conflicts: List<LayerVerification.CrsConflict> = emptyList()) {
        val sb = StringBuilder()
        sb.append("Layers: ${report.layerCount}  OK: ${report.okLayers}  Issues: ${report.issueLayers}\n")
        if (report.workingZone != null) sb.append("Working zone: ${report.workingZone}\n")
        sb.append("\n")
        if (conflicts.isNotEmpty()) {
            sb.append("=== CRS CONFLICTS ===\n")
            for (c in conflicts) {
                sb.append("[!!] ${c.message}\n")
            }
            sb.append("\n")
        }
        for (lr in report.layers) {
            sb.append("${if (lr.ok) "[OK]" else "[!!]"} ${lr.name} (${lr.crsKind}, zone ${lr.utmZone}, ${lr.recordCount} recs)\n")
            if (lr.issues.isEmpty()) {
                sb.append("  no issues\n")
            } else {
                for (iss in lr.issues) {
                    val count = if (iss.count > 1) " (x${iss.count})" else ""
                    sb.append("  - ${iss.code}: ${iss.message}$count\n")
                }
            }
        }
        val tv = TextView(this).apply { text = sb.toString(); setPadding(16, 16, 16, 16) }
        val sv = ScrollView(this).apply { addView(tv) }
        StyledBuilder(this)
            .setTitle("Verification report")
            .setView(sv)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun verifyLayers() {
        ProgressRun.run(this, "Verify layers", "Looking at the layers…", { progress -> buildVerifyReport(progress) }) { result ->
            val report = result.getOrNull()
            if (report == null) {
                Toast.makeText(this, "Verify layers failed: ${result.exceptionOrNull()?.message ?: "unknown problem"}", Toast.LENGTH_LONG).show()
            } else {
                showVerifyReport(report)
            }
        }
    }

    private fun buildVerifyReport(progress: (String) -> Unit = {}): String {
        val out = StringBuilder()
        val files: List<String>
        try {
            files = mapDir.listFiles().filter { it.endsWith(".shp", true) }.sorted()
        } catch (e: Exception) {
            return "Cannot list the Layers folder: ${e.message}"
        }
        if (files.isEmpty()) return "No .shp files in the Layers folder."
        val specs = try {
            LayerStyle.parseProject(projectDocText() ?: "{\"layers\":[]}")
        } catch (e: Exception) { emptyList() }
        val match = try {
            LayerStyle.match(files, specs)
        } catch (e: Exception) { null }
        var ok = 0; var warn = 0; var skip = 0; var err = 0
        for ((idx, f) in files.withIndex()) {
            val stem = LayerImport.stemOf(f)
            progress("Checking layer ${idx + 1} of ${files.size}: $stem")
            val problems = mutableListOf<String>()
            // Sidecars.
            val names = try { mapDir.listFiles() } catch (e: Exception) { emptyList() }
            fun has(ext: String) = names.any {
                LayerImport.stemOf(it).equals(stem, true) && it.endsWith(".$ext", true)
            }
            if (!has("shx")) problems.add("no .shx")
            if (!has("dbf")) problems.add("no .dbf (no labels/attributes)")
            val prjName = names.firstOrNull {
                LayerImport.stemOf(it).equals(stem, true) &&
                    (it.endsWith(".prj", true) || it.endsWith(".PRJ", true))
            }
            // Header + CRS.
            var kind = "?"
            var crsNote = ""
            try {
                val head = mapDir.readHeader(f, 100)
                if (head == null || head.size < 100) {
                    problems.add("unreadable header")
                } else {
                    val t = try { ShpFormat.shpHeader(head)?.shapeType } catch (e: Exception) { null }
                    kind = when (t) {
                        ShpFormat.TYPE_POINT, ShpFormat.TYPE_POINTZ -> "point"
                        ShpFormat.TYPE_POLYLINE, ShpFormat.TYPE_POLYLINEZ -> "line"
                        5, 15, 25 -> "polygon"
                        else -> "type $t?"
                    }
                }
            } catch (e: Exception) {
                problems.add("unreadable (${e.message})")
            }
            if (prjName == null) {
                crsNote = "no .prj (assumed UTM)"
            } else {
                val prj = try {
                    LayerImport.decodePrj(mapDir.readFile(prjName))
                } catch (e: Exception) { null }
                crsNote = when (Utm.classifyCrs(prj)) {
                    Utm.Crs.UTM_METERS -> "UTM"
                    Utm.Crs.WGS84_DEGREES -> "WGS84"
                    Utm.Crs.ALBERS -> "Albers"
                    Utm.Crs.LAMBERT -> "Lambert"
                    Utm.Crs.MERCATOR -> "Web Mercator"
                    Utm.Crs.OTHER -> {
                        problems.add("unrecognized CRS — will be skipped")
                        "CRS?"
                    }
                }
            }
            // Project match.
            val spec = match?.ordered?.firstOrNull {
                LayerImport.stemOf(it.file).equals(stem, true)
            }?.spec
            val rowNote = if (spec == null) "no project row (defaults)"
            else "${if (spec.visible) "ON" else "OFF"}${if (spec.editable) ", editable" else ""}"
            // Verdict.
            val status = when {
                problems.any { it.startsWith("unreadable") || it.startsWith("unrecognized") } -> { skip++; "SKIP" }
                problems.isNotEmpty() -> { warn++; "WARN" }
                else -> { ok++; "OK" }
            }
            out.append("$f [$kind, $crsNote, $rowNote] $status")
            if (problems.isNotEmpty()) out.append(" — ${problems.joinToString("; ")}")
            out.append("\n")
        }
        out.append("\n${files.size} layers: $ok OK, $warn warnings, $skip skipped, $err errors.")
        return out.toString()
    }

    private fun showVerifyReport(report: String) {
        val scroll = ScrollView(this)
        val text = TextView(this).apply {
            text = report
            textSize = 12f
            setPadding(24, 16, 24, 16)
            setTextIsSelectable(true)
        }
        scroll.addView(text)
        StyledBuilder(this)
            .setTitle("Layers compatibility")
            .setView(scroll)
            .setPositiveButton("OK", null)
            .show()
    }
    // ---- point layer report ---------------------------------------------------

    /** Settings → Point layer report: <layer>_report.txt for the Add_Point and MOB layers. */
    private fun pointLayerReport() {
        val wanted = listOf(addPointLayer, mobLayer).map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        ProgressRun.run(this, "Point layer report", "Reading the layers…", { progress ->
            val names = mapDir.listFiles()
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
            val done = ArrayList<Pair<String, org.shppointcap.app.map.PointReport.Result>>()
            val missing = ArrayList<String>()
            for ((i, layer) in wanted.withIndex()) {
                val shp = LayerImport.findShp(names, layer)
                if (shp == null) { missing.add(layer); continue }
                val stem = LayerImport.stemOf(shp)
                progress("Layer ${i + 1} of ${wanted.size}: $stem")
                fun side(ext: String) = names.firstOrNull { LayerImport.stemOf(it).equals(stem, true) && it.endsWith(".$ext", true) }
                val shpBytes = mapDir.readFile(shp) ?: throw java.io.IOException("cannot read $shp")
                val dbf = side("dbf")?.let { mapDir.readFile(it) }
                val prj = side("prj")?.let { mapDir.readFile(it)?.toString(Charsets.US_ASCII) }
                val r = org.shppointcap.app.map.PointReport.build(shp, shpBytes, dbf, prj, stamp)
                val out = "${stem}_report.txt"
                val bytes = r.text.toByteArray(Charsets.UTF_8)
                val existing = mapDir.listFiles().firstOrNull { it.equals(out, true) }
                val ok = if (existing != null) mapDir.overwriteFile(existing, bytes) else mapDir.createFile(out, bytes)
                if (!ok) throw java.io.IOException("cannot write $out")
                done.add(out to r)
            }
            done to missing
        }) { result ->
            val res = result.getOrNull()
            if (res == null) {
                Toast.makeText(this, "Point layer report failed: ${result.exceptionOrNull()?.message ?: "unknown problem"}", Toast.LENGTH_LONG).show()
                return@run
            }
            val (done, missing) = res
            val head = StringBuilder()
            for ((file, r) in done) head.append("$file: ${r.points} point${if (r.points == 1) "" else "s"}\n")
            for (m in missing) head.append("$m: no such layer in the Layers folder\n")
            if (done.isEmpty() && missing.isEmpty()) head.append("No Add_Point or MOB layer is set.\n")
            val body = done.joinToString("\n\n") { it.second.text }
            val tv = TextView(this).apply {
                text = (head.toString() + if (body.isNotEmpty()) "\nWritten to the Layers folder.\n\n$body" else "").trimEnd()
                textSize = 11f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextIsSelectable(true)
                setPadding(24, 16, 24, 16)
            }
            val h = android.widget.HorizontalScrollView(this).apply { addView(tv) }
            StyledBuilder(this)
                .setTitle("Point layer report")
                .setView(ScrollView(this).apply { addView(h) })
                .setPositiveButton("Close", null)
                .show()
        }
    }

    // ---- heal layers ----------------------------------------------------------

    private fun healLayers() {
        if (app.editingActive) {
            Toast.makeText(this, "Stop editing first", Toast.LENGTH_LONG).show()
            return
        }
        ProgressRun.run(this, "Heal layers", "Looking at the layers…", { progress ->
            val fileSets = buildHealFileSets(progress)
            LayerHealing.scan(fileSets, projectDocText())
        }) { result ->
            val report = result.getOrNull()
            if (report == null) {
                // Never say "No issues found" when the layers could not even be read.
                Toast.makeText(this, "Heal layers could not read the folder: ${result.exceptionOrNull()?.message ?: "unknown problem"}", Toast.LENGTH_LONG).show()
            } else {
                showHealDialog(report)
            }
        }
    }

    private fun buildHealFileSets(progress: (String) -> Unit = {}): List<LayerHealing.FileSet> {
        val shpFiles = mapDir.listFiles().filter { it.endsWith(".shp", true) }.sorted()
        val allNames = mapDir.listFiles()
        return shpFiles.mapIndexed { i, f ->
            val stem = LayerImport.stemOf(f)
            progress("Checking layer ${i + 1} of ${shpFiles.size}: $stem")
            val present = allNames.filter { LayerImport.stemOf(it).equals(stem, true) }
                .map { it.substringAfterLast('.').lowercase() }.toSet()
            val header = mapDir.readHeader(f, 100)
            val prjName = allNames.firstOrNull {
                LayerImport.stemOf(it).equals(stem, true) && it.endsWith(".prj", true)
            }
            val prjText = prjName?.let { mapDir.readFile(it)?.toString(Charsets.US_ASCII) }
            LayerHealing.FileSet(f, present, header, prjText)
        }
    }

    private fun showHealDialog(report: LayerHealing.Report) {
        val scroll = ScrollView(this)
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
        var any = false
        for (lh in report.layers) {
            if (lh.issues.isEmpty()) continue
            any = true
            val hdr = TextView(this).apply { text = lh.name; textSize = 14f; setPadding(0, 12, 0, 4) }
            container.addView(hdr)
            for (iss in lh.issues) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 4, 0, 4) }
                val tv = TextView(this).apply { text = "• ${iss.message} (${iss.code})"; textSize = 12f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                row.addView(tv)
                if (iss.fixable && iss.fix != null) {
                    val fixBtn = Button(this).apply { text = "Fix"; textSize = 13f; DialogLook.style(this, DialogLook.Kind.GO) }
                    fixBtn.setOnClickListener {
                        confirmFix(iss) { ok ->
                            if (ok) {
                                Toast.makeText(this, "Fixed", Toast.LENGTH_SHORT).show()
                                healDialog?.dismiss()
                                healDialog = null
                                healLayers()
                            } else {
                                Toast.makeText(this, "Fix failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    row.addView(fixBtn)
                }
                container.addView(row)
            }
        }
        for (iss in report.projectIssues) {
            any = true
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 4, 0, 4) }
            val tv = TextView(this).apply { text = "• ${iss.message} (${iss.code})"; textSize = 12f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            row.addView(tv)
            if (iss.fixable && iss.fix != null) {
                val fixBtn = Button(this).apply { text = "Fix"; textSize = 13f; DialogLook.style(this, DialogLook.Kind.GO) }
                fixBtn.setOnClickListener {
                    confirmFix(iss) { ok ->
                        if (ok) {
                            Toast.makeText(this, "Fixed", Toast.LENGTH_SHORT).show()
                            healDialog?.dismiss()
                            healDialog = null
                            healLayers()
                        } else {
                            Toast.makeText(this, "Fix failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                row.addView(fixBtn)
            }
            container.addView(row)
        }
        if (!any) {
            container.addView(TextView(this).apply { text = "No issues found."; textSize = 13f })
        }
        scroll.addView(container)
        healDialog = StyledBuilder(this)
            .setTitle("Heal layers")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun confirmFix(issue: LayerHealing.Issue, onDone: (Boolean) -> Unit) {
        StyledBuilder(this)
            .setTitle("Confirm fix")
            .setMessage(fixQuestion(issue))
            .setPositiveButton("Fix") { _, _ ->
                ProgressRun.run(this, "Heal layers", "Applying fix: ${issue.code}…", { _ -> applyFix(issue) }) { result ->
                    onDone(result.getOrNull() == true)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun fixQuestion(issue: LayerHealing.Issue): String {
        val stem = issue.target ?: ""
        return when (issue.fix) {
            LayerHealing.FixKind.WRITE_CPG -> "Write $stem.cpg (text encoding UTF-8)? No other file is changed."
            LayerHealing.FixKind.WRITE_PRJ_ASSUMED ->
                "Write $stem.prj as NAD83 / UTM Zone ${org.shppointcap.app.map.Utm.ASSUMED_ZONE}N?\n\n" +
                    "The map already draws this layer that way. Only do this if that is where it shows up " +
                    "correctly; if the layer came with its own .prj, copy that file in instead."
            else -> "Apply fix: ${issue.code} ($stem)?"
        }
    }

    private fun applyFix(issue: LayerHealing.Issue): Boolean {
        val ok = applyFixNow(issue)
        if (ok) app.noteLayersChanged()
        return ok
    }

    private fun applyFixNow(issue: LayerHealing.Issue): Boolean {
        return when (issue.fix) {
            LayerHealing.FixKind.WRITE_CPG, LayerHealing.FixKind.WRITE_PRJ_ASSUMED -> {
                // creates the one missing file; a file already there (any case) is left alone
                val (name, bytes) = LayerHealing.sidecarToWrite(issue, mapDir.listFiles()) ?: return true
                mapDir.createFile(name, bytes)
            }
            LayerHealing.FixKind.DEDUPE_ROWS -> {
                try {
                    val text = projectDocText() ?: "{}"
                    val specs = LayerStyle.parseProject(text)
                    val deduped = LayerStyle.dedupeSpecs(specs)
                    val newText = LayerStyle.docWithLayers(text, deduped)
                    app.writeProject(app.activeProject, newText)
                } catch (e: Exception) { false }
            }
            LayerHealing.FixKind.NORMALIZE_STEM_CASE -> {
                val stem = issue.target ?: return false
                normalizeStemCase(stem)
            }
            else -> false
        }
    }

    private fun normalizeStemCase(stem: String): Boolean {
        val targets = mapDir.listFiles().filter { LayerImport.stemOf(it).equals(stem, true) }
        val lower = stem.lowercase()
        // conflict guard
        if (targets.any { LayerImport.stemOf(it) == lower && LayerImport.stemOf(it) != stem }) return false
        for (name in targets) {
            val ext = name.substringAfterLast('.')
            val tmp = "$lower.$ext.__tmp__"
            if (!mapDir.renameFile(name, tmp)) return false
            if (!mapDir.renameFile(tmp, "$lower.$ext")) return false
        }
        return true
    }

}
