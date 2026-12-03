package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import org.shppointcap.app.map.raster.RasterCrs
import kotlin.math.abs

/**
 * Pure, JVM-testable completeness/accuracy verifier for loaded shapefile layers.
 *
 * All rule logic lives here; MapActivity only orchestrates file reads and
 * renders the resulting [ScanReport]. No Android dependencies.
 */
object LayerVerification {

    data class Issue(val code: String, val message: String, val count: Int = 1)

    data class LayerReport(
        val name: String,
        val visible: Boolean,
        val crsKind: Utm.Crs,
        val utmZone: Int,
        val recordCount: Int,
        val issues: List<Issue>,
    ) {
        val ok: Boolean get() = issues.isEmpty()
    }

    data class ScanReport(
        val layers: List<LayerReport>,
        val workingZone: Int?,
    ) {
        val layerCount: Int get() = layers.size
        val okLayers: Int get() = layers.count { it.ok }
        val issueLayers: Int get() = layers.count { !it.ok }
    }

    data class LayerInput(
        val name: String,
        val visible: Boolean = true,
        val prjText: String? = null,
        val shpBytes: ByteArray? = null,
        val dbfBytes: ByteArray? = null,
    )

    // Thresholds (agent's discretion; generous BC defaults).
    const val UTM_EAST_MIN = 100000.0
    const val UTM_EAST_MAX = 900000.0
    const val UTM_NORTH_MIN = 5000000.0
    const val UTM_NORTH_MAX = 7000000.0
    const val WGS_LON_MIN = -140.0
    const val WGS_LON_MAX = -114.0
    const val WGS_LAT_MIN = 48.0
    const val WGS_LAT_MAX = 60.0
    const val ALBERS_MIN = 0.0
    const val ALBERS_MAX = 2000000.0
    const val NAME_MAX_LEN = 15

    fun inspectLayer(
        name: String,
        visible: Boolean,
        prjText: String?,
        shpBytes: ByteArray?,
        dbfBytes: ByteArray?,
    ): LayerReport {
        val issues = mutableListOf<Issue>()
        val crs = Utm.classify(prjText)
        val crsKind = crs.kind
        val utmZone = crs.utmZone

        if (prjText.isNullOrBlank()) {
            issues += Issue("prj-missing", "Missing .prj; assumed zone $utmZone")
        }
        if (crsKind == Utm.Crs.OTHER) {
            issues += Issue("crs-unknown", "Unrecognized CRS (not UTM/WGS84/Albers)")
        }
        if (crsKind == Utm.Crs.UTM_METERS && utmZone !in 7..11) {
            issues += Issue("zone-oob", "UTM zone $utmZone outside BC (7-11)")
        }

        val info = shpBytes?.let { ShpFormat.shpHeader(it) }
        val shapes = if (shpBytes != null) {
            ShpFormat.readShp(shpBytes, -1e18, -1e18, 1e18, 1e18)
        } else emptyList()
        val recordCount = info?.recordCount ?: shapes.size

        val dbf = dbfBytes?.let { ShpFormat.dbfHeader(it) }
        val rows = if (dbfBytes != null) ShpFormat.readDbfRows(dbfBytes) else emptyList()

        if (shpBytes != null && dbfBytes != null && info != null && info.recordCount != rows.size) {
            issues += Issue("record-mismatch", "Shape/DBF record count mismatch (${info.recordCount} vs ${rows.size})")
        }

        if (dbfBytes != null) {
            val nameIdx = dbf?.fields?.indexOfFirst { it.name.equals("Name", ignoreCase = true) } ?: -1
            if (nameIdx < 0) {
                issues += Issue("name-field", "Missing required field 'Name'")
            } else {
                val missing = rows.count { it.values.getOrNull(nameIdx).orEmpty().isBlank() }
                val tooLong = rows.count { (it.values.getOrNull(nameIdx).orEmpty().length) > NAME_MAX_LEN }
                if (missing > 0) issues += Issue("name-missing", "Missing Name", missing)
                if (tooLong > 0) issues += Issue("name-long", "Name longer than $NAME_MAX_LEN chars", tooLong)
            }
        }

        val nanPts = if (shpBytes != null) countNonFinite(shpBytes) else 0
        var oobPts = 0
        var degreeLikePts = 0
        for (s in shapes) {
            for (part in s.parts) for (pt in part) {
                val x = pt.getOrElse(0) { Double.NaN }
                val y = pt.getOrElse(1) { Double.NaN }
                if (crsKind == Utm.Crs.UTM_METERS && (abs(x) < 180.0 || abs(y) < 90.0)) {
                    degreeLikePts++
                }
                val oob = when (crsKind) {
                    Utm.Crs.UTM_METERS -> x < UTM_EAST_MIN || x > UTM_EAST_MAX || y < UTM_NORTH_MIN || y > UTM_NORTH_MAX
                    Utm.Crs.WGS84_DEGREES -> x < WGS_LON_MIN || x > WGS_LON_MAX || y < WGS_LAT_MIN || y > WGS_LAT_MAX
                    Utm.Crs.ALBERS -> x < ALBERS_MIN || x > ALBERS_MAX || y < ALBERS_MIN || y > ALBERS_MAX
                    Utm.Crs.LAMBERT -> x < ALBERS_MIN || x > ALBERS_MAX || y < ALBERS_MIN || y > ALBERS_MAX
                    Utm.Crs.MERCATOR -> x < -20037508.34 || x > 20037508.34 || y < -20037508.34 || y > 20037508.34
                    else -> false
                }
                if (oob) oobPts++
            }
        }
        if (nanPts > 0) issues += Issue("nan", "NaN/invalid coordinates", nanPts)
        if (degreeLikePts > 0) issues += Issue("crs-mismatch", "Coordinates look like degrees in a UTM layer", degreeLikePts)
        if (oobPts > 0) issues += Issue("oob", "Coordinates outside declared CRS extent", oobPts)

        if (crsKind == Utm.Crs.WGS84_DEGREES) {
            val zones = shapes.flatMap { s ->
                s.parts.flatMap { p -> p.map { Utm.meridianZone(it.getOrElse(0) { 0.0 }) } }
            }
            val distinct = zones.distinct()
            if (distinct.size > 1) {
                issues += Issue("mixed-zone", "Mixed UTM zones in WGS84 layer: $distinct")
            }
        }

        return LayerReport(name, visible, crsKind, utmZone, recordCount, issues)
    }

    private fun countNonFinite(shpBytes: ByteArray): Int {
        if (shpBytes.size < 100) return 0
        var count = 0
        var p = 100
        while (p + 8 <= shpBytes.size) {
            val contentLen = readIntBe(shpBytes, p + 4) * 2
            if (contentLen < 4 || p + 8 + contentLen > shpBytes.size) break
            val shapeType = readIntLe(shpBytes, p + 8)
            if (shapeType == 1 || shapeType == 11) {
                val x = readDoubleLe(shpBytes, p + 8 + 4)
                val y = readDoubleLe(shpBytes, p + 8 + 12)
                if (!x.isFinite() || !y.isFinite()) count++
            } else if (shapeType == 3 || shapeType == 5 || shapeType == 13 || shapeType == 15) {
                val numParts = readIntLe(shpBytes, p + 8 + 36)
                val numPoints = readIntLe(shpBytes, p + 8 + 40)
                if (numParts in 0..(contentLen / 4) && numPoints >= 0) {
                    val pointsOffset = p + 8 + 44 + numParts * 4
                    for (pt in 0 until numPoints) {
                        val off = pointsOffset + pt * 16
                        if (off + 16 > shpBytes.size) break
                        val x = readDoubleLe(shpBytes, off)
                        val y = readDoubleLe(shpBytes, off + 8)
                        if (!x.isFinite() || !y.isFinite()) count++
                    }
                }
            }
            p += 8 + contentLen
        }
        return count
    }

    private fun readIntBe(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)
    }

    private fun readIntLe(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return ((b[o + 3].toInt() and 0xFF) shl 24) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            (b[o].toInt() and 0xFF)
    }

    private fun readDoubleLe(b: ByteArray, o: Int): Double {
        if (o < 0 || o + 8 > b.size) return 0.0
        var v = 0L
        for (i in 0..7) v = v or ((b[o + i].toInt() and 0xFF).toLong() shl (i * 8))
        return Double.fromBits(v)
    }

    fun scan(layers: List<LayerInput>): ScanReport =
        summarize(layers.map { inspectLayer(it.name, it.visible, it.prjText, it.shpBytes, it.dbfBytes) })

    /** A layer to check: [key] is how the reader finds it (its .shp file name). */
    data class LayerRef(val key: String, val name: String, val visible: Boolean)

    /**
     * Inspect layers strictly one after another: read one layer's files, produce
     * its small report, hand the bytes back via [release], then move on. Peak
     * memory is that of the biggest single layer, however many layers there are.
     * A layer that runs out of memory or cannot be understood is flagged in its
     * own report; it never stops the others from being checked.
     * [onLayer] is told (1-based index, total, name) before each layer.
     */
    fun inspectOneAtATime(
        refs: List<LayerRef>,
        readPrj: (LayerRef) -> String?,
        readShp: (LayerRef) -> ByteArray?,
        readDbf: (LayerRef) -> ByteArray?,
        release: (LayerRef) -> Unit,
        onLayer: (index: Int, total: Int, name: String) -> Unit = { _, _, _ -> },
    ): List<LayerReport> {
        val reports = ArrayList<LayerReport>(refs.size)
        for ((i, ref) in refs.withIndex()) {
            onLayer(i + 1, refs.size, ref.name)
            val prj = try { readPrj(ref) } catch (e: Exception) { null }
            reports += try {
                val shp = readShp(ref)
                val dbf = readDbf(ref)
                inspectLayer(ref.name, ref.visible, prj, shp, dbf)
            } catch (oom: OutOfMemoryError) {
                tooLargeReport(ref.name, ref.visible, prj)
            } catch (e: Exception) {
                unreadableReport(ref.name, ref.visible, prj, e.message)
            } finally {
                release(ref)
            }
        }
        return reports
    }

    /**
     * Roll finished per-layer reports into a [ScanReport]. Lets a caller inspect
     * one layer at a time, drop its bytes, and keep only the small report.
     */
    fun summarize(reports: List<LayerReport>): ScanReport {
        val visibleUtmZones = reports.filter { it.visible && it.crsKind == Utm.Crs.UTM_METERS }.map { it.utmZone }
        val workingZone = if (visibleUtmZones.isNotEmpty()) {
            visibleUtmZones.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        } else {
            reports.firstOrNull { it.visible }?.utmZone
        }
        return ScanReport(reports, workingZone)
    }

    /**
     * Report for a layer that could not be examined because its files do not fit
     * in this phone's memory. The layer is flagged instead of the whole check dying.
     */
    fun tooLargeReport(name: String, visible: Boolean, prjText: String?): LayerReport =
        flaggedReport(
            name, visible, prjText, "too-large",
            "Too large to check on this phone (not enough memory) — open it in QGIS to verify",
        )

    /** Report for a layer that could not be read or understood; one bad layer never hides the rest. */
    fun unreadableReport(name: String, visible: Boolean, prjText: String?, why: String?): LayerReport =
        flaggedReport(name, visible, prjText, "unreadable", "Could not be checked: ${why ?: "unreadable file"}")

    private fun flaggedReport(name: String, visible: Boolean, prjText: String?, code: String, message: String): LayerReport {
        val crs = Utm.classify(prjText)
        return LayerReport(name, visible, crs.kind, crs.utmZone, 0, listOf(Issue(code, message)))
    }

    // ---- CRS conflict detection (H4) ----------------------------------------

    /**
     * A CRS conflict between two layers (or a layer and a raster).
     */
    data class CrsConflict(
        val layerA: String,
        val layerB: String,
        val crsA: String,
        val crsB: String,
        val message: String,
    )

    /**
     * Human-readable CRS description for a layer report.
     */
    fun crsLabel(kind: Utm.Crs, zone: Int): String = when (kind) {
        Utm.Crs.UTM_METERS -> "UTM Zone $zone"
        Utm.Crs.WGS84_DEGREES -> "WGS84 (lat/lon)"
        Utm.Crs.ALBERS -> "BC Albers"
        Utm.Crs.LAMBERT -> "Lambert Conformal Conic"
        Utm.Crs.MERCATOR -> "Web Mercator"
        Utm.Crs.OTHER -> "Unknown CRS"
    }

    /**
     * Human-readable CRS description for a raster.
     */
    fun rasterCrsLabel(crs: RasterCrs): String = when (crs) {
        RasterCrs.WEB_MERCATOR -> "Web Mercator (EPSG:3857)"
        RasterCrs.UTM_MATCH -> "UTM (matching zone)"
        RasterCrs.UTM_MISMATCH -> "UTM (zone mismatch)"
        RasterCrs.UNKNOWN -> "Unknown CRS"
    }

    /**
     * Detect CRS conflicts among visible layers and optionally a raster basemap.
     *
     * Returns a list of conflicts. Empty list means no conflicts.
     * Each conflict clearly states which layers disagree and their CRS/zone.
     */
    fun detectConflicts(
        layers: List<LayerInput>,
        rasterCrs: RasterCrs? = null,
        rasterName: String? = null,
    ): List<CrsConflict> =
        conflictsOf(
            layers.map { inspectLayer(it.name, it.visible, it.prjText, it.shpBytes, it.dbfBytes) },
            rasterCrs, rasterName,
        )

    /** Conflicts from finished per-layer reports (no file bytes needed). */
    fun conflictsOf(
        reports: List<LayerReport>,
        rasterCrs: RasterCrs? = null,
        rasterName: String? = null,
    ): List<CrsConflict> {
        val conflicts = mutableListOf<CrsConflict>()
        val visibleReports = reports.filter { it.visible }

        // Check all pairs of visible vector layers
        for (i in visibleReports.indices) {
            for (j in i + 1 until visibleReports.size) {
                val a = visibleReports[i]
                val b = visibleReports[j]
                val labelA = crsLabel(a.crsKind, a.utmZone)
                val labelB = crsLabel(b.crsKind, b.utmZone)

                // Different CRS kinds → conflict
                if (a.crsKind != b.crsKind) {
                    conflicts += CrsConflict(
                        layerA = a.name,
                        layerB = b.name,
                        crsA = labelA,
                        crsB = labelB,
                        message = "${a.name} is $labelA but ${b.name} is $labelB",
                    )
                } else if (a.crsKind == Utm.Crs.UTM_METERS && a.utmZone != b.utmZone) {
                    val zoneDiff = kotlin.math.abs(a.utmZone - b.utmZone)
                    if (zoneDiff == 1) {
                        // Adjacent zones: informational note, not a hard conflict
                        conflicts += CrsConflict(
                            layerA = a.name,
                            layerB = b.name,
                            crsA = labelA,
                            crsB = labelB,
                            message = "INFO: Auto-reprojecting ${a.name} (UTM Zone ${a.utmZone}) → working zone (UTM Zone ${b.utmZone}) — adjacent zone, no distortion expected",
                        )
                    } else {
                        // Non-adjacent zones: hard conflict
                        conflicts += CrsConflict(
                            layerA = a.name,
                            layerB = b.name,
                            crsA = labelA,
                            crsB = labelB,
                            message = "${a.name} is UTM Zone ${a.utmZone} but ${b.name} is UTM Zone ${b.utmZone} (${zoneDiff} zones apart — significant distortion possible)",
                        )
                    }
                }
            }
        }

        // Check raster vs vector layers
        if (rasterCrs != null && rasterName != null && visibleReports.isNotEmpty()) {
            when (rasterCrs) {
                RasterCrs.UTM_MISMATCH -> {
                    val workingZone = visibleReports.firstOrNull { it.crsKind == Utm.Crs.UTM_METERS }?.utmZone
                    conflicts += CrsConflict(
                        layerA = rasterName,
                        layerB = visibleReports.firstOrNull()?.name ?: "vector layers",
                        crsA = "UTM (zone mismatch)",
                        crsB = workingZone?.let { "UTM Zone $it" } ?: "Unknown",
                        message = "Raster basemap $rasterName is in a different UTM zone than the vector layers (working zone ${workingZone ?: "?"})",
                    )
                }
                RasterCrs.UNKNOWN -> {
                    conflicts += CrsConflict(
                        layerA = rasterName,
                        layerB = visibleReports.firstOrNull()?.name ?: "vector layers",
                        crsA = "Unknown CRS",
                        crsB = crsLabel(visibleReports.first().crsKind, visibleReports.first().utmZone),
                        message = "Raster basemap $rasterName has an unrecognized CRS",
                    )
                }
                RasterCrs.WEB_MERCATOR -> {
                    // Web Mercator is expected for rasters — no conflict
                }
                RasterCrs.UTM_MATCH -> {
                    // UTM in matching zone — no conflict
                }
            }
        }

        return conflicts
    }

    // ---- Raster-shapefile alignment verification (L5) -----------------------

    /**
     * Bounding box in a common coordinate space (working UTM).
     */
    data class Bounds(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
        val width: Double get() = maxX - minX
        val height: Double get() = maxY - minY
        val area: Double get() = width * height

        fun isEmpty(): Boolean = width <= 0 || height <= 0

        fun intersects(other: Bounds): Boolean {
            if (isEmpty() || other.isEmpty()) return false
            return minX < other.maxX && maxX > other.minX &&
                minY < other.maxY && maxY > other.minY
        }

        fun contains(other: Bounds): Boolean {
            if (isEmpty() || other.isEmpty()) return false
            return minX <= other.minX && maxX >= other.maxX &&
                minY <= other.minY && maxY >= other.maxY
        }

        fun intersection(other: Bounds): Bounds? {
            if (!intersects(other)) return null
            return Bounds(
                maxOf(minX, other.minX),
                maxOf(minY, other.minY),
                minOf(maxX, other.maxX),
                minOf(maxY, other.maxY),
            )
        }
    }

    /**
     * Result of raster-vector alignment check.
     */
    data class AlignmentResult(
        val status: Status,
        val message: String,
        val rasterBounds: Bounds?,
        val vectorBounds: Bounds?,
        val overlapFraction: Double, // 0.0 to 1.0, fraction of vector area covered by raster
    ) {
        enum class Status { FULL_OVERLAP, PARTIAL_OVERLAP, NO_OVERLAP, NO_RASTER, NO_VECTORS }
    }

    /**
     * Check spatial alignment between a raster basemap and vector layers.
     *
     * Both bounds must be in the same coordinate space (working UTM).
     *
     * @param rasterBounds raster extent in working UTM (null if no raster)
     * @param vectorBounds vector extent in working UTM (null if no vectors)
     * @return alignment result with status and human-readable message
     */
    fun checkRasterVectorAlignment(
        rasterBounds: Bounds?,
        vectorBounds: Bounds?,
    ): AlignmentResult {
        if (rasterBounds == null) {
            return AlignmentResult(
                AlignmentResult.Status.NO_RASTER,
                "No raster basemap loaded — cannot verify alignment",
                null, vectorBounds, 0.0,
            )
        }
        if (vectorBounds == null || vectorBounds.isEmpty()) {
            return AlignmentResult(
                AlignmentResult.Status.NO_VECTORS,
                "No vector layers loaded — cannot verify alignment",
                rasterBounds, null, 0.0,
            )
        }

        if (!rasterBounds.intersects(vectorBounds)) {
            return AlignmentResult(
                AlignmentResult.Status.NO_OVERLAP,
                "Raster and vector layers have NO spatial overlap. " +
                    "Raster: (${rasterBounds.minX.toInt()}, ${rasterBounds.minY.toInt()}) to " +
                    "(${rasterBounds.maxX.toInt()}, ${rasterBounds.maxY.toInt()}). " +
                    "Vectors: (${vectorBounds.minX.toInt()}, ${vectorBounds.minY.toInt()}) to " +
                    "(${vectorBounds.maxX.toInt()}, ${vectorBounds.maxY.toInt()}). " +
                    "Check mapsheet, CRS, or datum.",
                rasterBounds, vectorBounds, 0.0,
            )
        }

        val intersection = rasterBounds.intersection(vectorBounds)!!
        val overlapArea = intersection.area
        val vectorArea = vectorBounds.area
        val fraction = if (vectorArea > 0) (overlapArea / vectorArea).coerceIn(0.0, 1.0) else 0.0

        return if (fraction >= 0.999) {
            AlignmentResult(
                AlignmentResult.Status.FULL_OVERLAP,
                "Raster fully covers all vector layers (${(fraction * 100).toInt()}% coverage)",
                rasterBounds, vectorBounds, fraction,
            )
        } else {
            AlignmentResult(
                AlignmentResult.Status.PARTIAL_OVERLAP,
                "Raster partially covers vector layers (${(fraction * 100).toInt()}% coverage). " +
                    "Part of the work area has no basemap coverage. " +
                    "Raster: (${rasterBounds.minX.toInt()}, ${rasterBounds.minY.toInt()}) to " +
                    "(${rasterBounds.maxX.toInt()}, ${rasterBounds.maxY.toInt()}). " +
                    "Vectors: (${vectorBounds.minX.toInt()}, ${vectorBounds.minY.toInt()}) to " +
                    "(${vectorBounds.maxX.toInt()}, ${vectorBounds.maxY.toInt()}).",
                rasterBounds, vectorBounds, fraction,
            )
        }
    }
}
