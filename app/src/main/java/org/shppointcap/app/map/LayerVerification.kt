package org.shppointcap.app.map

import org.gcap.core.ShpFormat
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

    fun scan(layers: List<LayerInput>): ScanReport {
        val reports = layers.map { inspectLayer(it.name, it.visible, it.prjText, it.shpBytes, it.dbfBytes) }
        val visibleUtmZones = reports.filter { it.visible && it.crsKind == Utm.Crs.UTM_METERS }.map { it.utmZone }
        val workingZone = if (visibleUtmZones.isNotEmpty()) {
            visibleUtmZones.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        } else {
            reports.firstOrNull { it.visible }?.utmZone
        }
        return ScanReport(reports, workingZone)
    }
}
