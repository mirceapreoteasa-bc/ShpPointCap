package org.shppointcap.app.map

import org.gcap.core.ShpFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Settings → Point layer report: every point of a collection layer (the Add_Point layer, the MOB
 * layer) as a text table, written beside the layer as `<layer>_report.txt`. Plain code, JVM-testable.
 *
 * Each point: its name (the layer's naming field, the one the Add point dialog writes), x, y in the
 * layer's own coordinate system, z, and the UTM zone. For a layer that is not in UTM (WGS84 degrees,
 * BC Albers, Lambert) the UTM easting / northing in the point's own zone are added, so every point can
 * be found on a UTM map.
 */
object PointReport {

    /** Height fields tried, in order, when the shapes carry no Z of their own. */
    val Z_FIELDS = listOf("Z", "ELEV", "ELEVATION", "ELEV_M", "ALT", "ALTITUDE", "HEIGHT")

    data class Point(val record: Int, val name: String, val x: Double, val y: Double, val z: Double?)

    data class Result(val text: String, val points: Int, val deleted: Int, val noGeometry: Int)

    /** The naming field the app uses for this layer: Name for POINTS, else the first DBF field. */
    fun namingField(stem: String, fields: List<ShpFormat.DbfField>): String? =
        if (stem.equals("points", true)) fields.firstOrNull { it.name.equals("Name", true) }?.name ?: fields.firstOrNull()?.name
        else fields.firstOrNull()?.name

    /** Z per record from a POINTZ file (null for other types, null shapes or a cut record). */
    fun pointZ(shp: ByteArray): Map<Int, Double> {
        val out = HashMap<Int, Double>()
        if (shp.size < 100) return out
        val le = ByteBuffer.wrap(shp).order(ByteOrder.LITTLE_ENDIAN)
        val be = ByteBuffer.wrap(shp).order(ByteOrder.BIG_ENDIAN)
        var p = 100; var rec = 0
        while (p + 8 <= shp.size) {
            val len = be.getInt(p + 4).toLong() * 2
            p += 8
            if (len < 4 || p + len > shp.size) break
            val type = le.getInt(p)
            if (type == ShpFormat.TYPE_POINTZ && len >= 28) {
                val z = le.getDouble(p + 20)
                if (z.isFinite() && z > -1e38) out[rec] = z // ESRI "no data" is below -1e38
            }
            p += len.toInt(); rec++
        }
        return out
    }

    fun crsText(crs: Utm.LayerCrs, hasPrj: Boolean): String {
        val base = when (crs.kind) {
            Utm.Crs.UTM_METERS -> "UTM zone ${crs.utmZone}${if (crs.southern) "S" else "N"}, metres"
            Utm.Crs.WGS84_DEGREES -> "WGS84 latitude / longitude, degrees"
            Utm.Crs.ALBERS -> "BC Albers, metres"
            Utm.Crs.LAMBERT -> "Lambert Conformal Conic, metres"
            Utm.Crs.MERCATOR -> "Web Mercator, metres"
            else -> "not recognised"
        }
        return if (hasPrj) base else "$base (no .prj: the app assumes this)"
    }

    /** Latitude, longitude of a point in the layer's own coordinates, or null when it cannot be worked out. */
    private fun toLatLon(x: Double, y: Double, crs: Utm.LayerCrs, prjText: String?): Pair<Double, Double>? = try {
        val s = crs.linearScale.takeIf { it > 0 } ?: 1.0
        when (crs.kind) {
            Utm.Crs.WGS84_DEGREES -> y to x
            Utm.Crs.UTM_METERS -> Utm.utmToLatLon(x * s, y * s, crs.utmZone, crs.southern)
            Utm.Crs.ALBERS -> prjText?.let { Albers.params(it) }?.let { Albers.toWgs84(x * s, y * s, it) }
            Utm.Crs.LAMBERT -> prjText?.let { Lambert.params(it) }?.let { Lambert.toWgs84(x * s, y * s, it) }
            Utm.Crs.MERCATOR -> Mercator.toWgs84(x, y)
            else -> null
        }
    } catch (e: Exception) { null }

    fun build(shpName: String, shp: ByteArray, dbf: ByteArray?, prjText: String?, writtenAt: String): Result {
        val stem = LayerImport.stemOf(shpName)
        val crs = Utm.classify(prjText)
        val info = ShpFormat.shpHeader(shp)
        val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
        val zs = pointZ(shp)
        val fields = dbf?.let { runCatching { ShpFormat.dbfHeader(it).fields }.getOrNull() }.orEmpty()
        val rows = dbf?.let { runCatching { ShpFormat.readDbfRows(it) }.getOrNull() }.orEmpty()
        val nameField = namingField(stem, fields)
        val nameIdx = fields.indexOfFirst { it.name == nameField }
        val zIdx = Z_FIELDS.firstNotNullOfOrNull { want -> fields.indexOfFirst { it.name.equals(want, true) }.takeIf { it >= 0 } }

        val byRecord = shapes.associateBy { it.recordIndex }
        val total = maxOf(info?.recordCount ?: 0, rows.size, (shapes.maxOfOrNull { it.recordIndex } ?: -1) + 1)
        val points = ArrayList<Point>()
        var deleted = 0; var noGeom = 0
        for (r in 0 until total) {
            val row = rows.getOrNull(r)
            if (row?.deleted == true) { deleted++; continue }
            val s = byRecord[r]
            val pt = s?.parts?.firstOrNull()?.firstOrNull()
            if (pt == null) { noGeom++; continue }
            val name = if (nameIdx >= 0) row?.values?.getOrNull(nameIdx).orEmpty() else ""
            val z = zs[r] ?: zIdx?.let { row?.values?.getOrNull(it)?.trim()?.toDoubleOrNull() }
            points.add(Point(r + 1, name, pt[0], pt[1], z))
        }

        val geo = crs.kind == Utm.Crs.WGS84_DEGREES
        val addUtm = crs.kind != Utm.Crs.UTM_METERS
        val fmtXY: (Double) -> String = { v -> if (geo) String.format(Locale.ROOT, "%.8f", v) else String.format(Locale.ROOT, "%.3f", v) }
        val head = mutableListOf("No.", nameField ?: "Name", if (geo) "X (lon)" else "X", if (geo) "Y (lat)" else "Y", "Z", "UTM zone")
        if (addUtm) { head.add("UTM E"); head.add("UTM N") }
        val table = ArrayList<List<String>>()
        table.add(head)
        for ((i, p) in points.withIndex()) {
            val ll = toLatLon(p.x, p.y, crs, prjText)
            val zone = when {
                crs.kind == Utm.Crs.UTM_METERS -> "${crs.utmZone}${if (crs.southern) "S" else "N"}"
                ll != null -> "${Utm.meridianZone(ll.second)}${if (ll.first < 0) "S" else "N"}"
                else -> "-"
            }
            val row = mutableListOf(
                "${i + 1}", p.name.ifBlank { "(blank)" }, fmtXY(p.x), fmtXY(p.y),
                p.z?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "-", zone,
            )
            if (addUtm) {
                val utm = ll?.let { Utm.wgs84ToUtmZone(it.first, it.second, Utm.meridianZone(it.second)) }
                row.add(utm?.let { String.format(Locale.ROOT, "%.3f", it.first) } ?: "-")
                row.add(utm?.let { String.format(Locale.ROOT, "%.3f", it.second) } ?: "-")
            }
            table.add(row)
        }
        val widths = head.indices.map { c -> table.maxOf { it[c].length } }

        val sb = StringBuilder()
        sb.append("Point layer report: $shpName\n")
        sb.append("Written: $writtenAt by Forest Point Collector\n")
        sb.append("Coordinate system: ${crsText(crs, prjText != null)}\n")
        sb.append("Naming field: ${nameField ?: "(no .dbf: names not available)"}\n")
        sb.append("Z: ").append(when {
            zs.isNotEmpty() -> "from the shapes (PointZ)"
            zIdx != null -> "from the ${fields[zIdx].name} field"
            else -> "not stored in this layer"
        }).append('\n')
        if (info != null && info.shapeType != ShpFormat.TYPE_POINT && info.shapeType != ShpFormat.TYPE_POINTZ) {
            sb.append("Note: this is not a point layer (shape type ${info.shapeType}); the first vertex of each shape is listed.\n")
        }
        sb.append("Points: ${points.size}")
        val extra = mutableListOf<String>()
        if (deleted > 0) extra.add("$deleted deleted record${if (deleted == 1) "" else "s"} left out")
        if (noGeom > 0) extra.add("$noGeom record${if (noGeom == 1) "" else "s"} without a position left out")
        if (extra.isNotEmpty()) sb.append(" (").append(extra.joinToString(", ")).append(')')
        sb.append("\n\n")
        for ((ri, row) in table.withIndex()) {
            sb.append(row.mapIndexed { c, v -> v.padEnd(widths[c]) }.joinToString("  ").trimEnd()).append('\n')
            if (ri == 0) sb.append(widths.joinToString("  ") { "-".repeat(it) }).append('\n')
        }
        return Result(sb.toString(), points.size, deleted, noGeom)
    }
}
