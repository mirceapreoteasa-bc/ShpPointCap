package org.shppointcap.app.map

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * NTv2 (National Transformation Version 2) datum grid shift reader.
 *
 * Parses standard NTv2 binary .gsb files and provides bilinear interpolation
 * of longitude/latitude shifts. Falls back gracefully when no grid is loaded.
 */
object Ntv2 {

    /** A single sub-grid with its header and shift data. */
    data class SubGrid(
        val name: String,
        val parent: String,
        val southLat: Double,
        val northLat: Double,
        val eastLong: Double,
        val westLong: Double,
        val latInc: Double,
        val longInc: Double,
        val gsCount: Int,
        val shifts: FloatArray, // 4 floats per point: lon_shift, lat_shift, lon_acc, lat_acc
    )

    /** Parsed NTv2 grid with overview header and sub-grids. */
    data class Grid(
        val numOgr: Int,
        val gsType: String,
        val subGrids: List<SubGrid>,
    )

    /** Datum identifiers detected from .prj WKT text. */
    enum class Datum { NAD27, NAD83, NAD83_CSRS, WGS84, UNKNOWN }

    /**
     * Detect datum from .prj WKT text.
     */
    fun detectDatum(prjText: String?): Datum {
        if (prjText.isNullOrBlank()) return Datum.UNKNOWN
        val t = prjText.uppercase()
        return when {
            t.contains("NAD_1927") || t.contains("NAD27") || t.contains("NORTH_AMERICAN_1927") -> Datum.NAD27
            t.contains("NAD_1983_CSRS") || t.contains("NAD83_CSRS") || t.contains("NORTH_AMERICAN_1983_CSRS") -> Datum.NAD83_CSRS
            t.contains("NAD_1983") || t.contains("NAD83") || t.contains("NORTH_AMERICAN_1983") -> Datum.NAD83
            t.contains("WGS_1984") || t.contains("WGS84") || t.contains("WGS 84") -> Datum.WGS84
            else -> Datum.UNKNOWN
        }
    }

    /**
     * Load an NTv2 grid from raw bytes. Returns null on failure.
     * Handles both little-endian and big-endian byte orders.
     */
    fun load(bytes: ByteArray): Grid? {
        if (bytes.size < 176) return null // Need at least header
        return try {
            // Detect byte order: read first 4 bytes as int32 in both orders
            val leVal = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val beVal = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.BIG_ENDIAN).int
            val littleEndian = leVal in 1..10000 && (beVal !in 1..10000 || leVal <= beVal)
            val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN

            val buf = ByteBuffer.wrap(bytes).order(order)
            val numOgr = buf.getInt(0)
            if (numOgr < 1 || numOgr > 1000) return null

            // GS_TYPE: 8 chars at offset 16
            val gsTypeBytes = ByteArray(8)
            buf.position(16)
            buf.get(gsTypeBytes)
            val gsType = String(gsTypeBytes).trim('\u0000', ' ')

            // Parse sub-grids
            val subGrids = mutableListOf<SubGrid>()
            var offset = 176 // After header
            for (i in 0 until numOgr) {
                if (offset + 176 > bytes.size) break
                val sub = parseSubGrid(bytes, offset, order)
                if (sub != null) {
                    subGrids.add(sub)
                    offset += 176 + sub.gsCount * 16
                } else {
                    break
                }
            }

            if (subGrids.isEmpty()) return null
            Grid(numOgr, gsType, subGrids)
        } catch (e: Exception) {
            null
        }
    }

    private fun parseSubGrid(bytes: ByteArray, offset: Int, order: ByteOrder): SubGrid? {
        return try {
            val buf = ByteBuffer.wrap(bytes, offset, bytes.size - offset).order(order)

            // Record 0: SUB_NAME (8 chars) + PARENT (8 chars)
            val nameBytes = ByteArray(8)
            val parentBytes = ByteArray(8)
            buf.get(nameBytes)
            buf.get(parentBytes)
            val name = String(nameBytes).trim('\u0000', ' ')
            val parent = String(parentBytes).trim('\u0000', ' ')

            // Record 1: CREATED (8 chars) + UPDATED (8 chars) — skip
            buf.position(buf.position() + 16)

            // Record 2: S_LAT (double) + N_LAT (double)
            val southLat = buf.double
            val northLat = buf.double

            // Record 3: E_LONG (double) + W_LONG (double)
            val eastLong = buf.double
            val westLong = buf.double

            // Record 4: LAT_INC (double) + LONG_INC (double)
            val latInc = buf.double
            val longInc = buf.double

            // Record 5: GS_COUNT (double → int)
            val gsCount = buf.double.toInt()

            if (gsCount < 0 || gsCount > 10_000_000) return null
            if (latInc <= 0 || longInc <= 0) return null
            if (northLat <= southLat || eastLong <= westLong) return null

            // Read grid shift data
            val dataOffset = offset + 176
            if (dataOffset + gsCount * 16 > bytes.size) return null
            val shifts = FloatArray(gsCount * 4)
            val dataBuf = ByteBuffer.wrap(bytes, dataOffset, gsCount * 16).order(order)
            dataBuf.asFloatBuffer().get(shifts)

            SubGrid(name, parent, southLat, northLat, eastLong, westLong, latInc, longInc, gsCount, shifts)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Compute the grid shift for a given lon/lat using bilinear interpolation.
     * Returns (deltaLon, deltaLat) in degrees, or null if out of bounds / no grid.
     */
    fun shift(grid: Grid?, lon: Double, lat: Double): Pair<Double, Double>? {
        if (grid == null) return null
        // Find the best sub-grid (most specific that contains the point)
        val sub = findSubGrid(grid, lon, lat) ?: return null
        return interpolate(sub, lon, lat)
    }

    private fun findSubGrid(grid: Grid, lon: Double, lat: Double): SubGrid? {
        // Prefer child sub-grids (those with a non-empty parent) that contain the point
        var best: SubGrid? = null
        for (sub in grid.subGrids) {
            if (lat >= sub.southLat && lat <= sub.northLat &&
                lon >= sub.westLong && lon <= sub.eastLong) {
                // Prefer child grids (more specific)
                if (best == null || sub.parent.isNotEmpty()) {
                    best = sub
                }
            }
        }
        return best
    }

    private fun interpolate(sub: SubGrid, lon: Double, lat: Double): Pair<Double, Double>? {
        val nLon = ((sub.eastLong - sub.westLong) / sub.longInc).toInt() + 1
        val nLat = ((sub.northLat - sub.southLat) / sub.latInc).toInt() + 1

        // Grid indices
        val iLon = ((lon - sub.westLong) / sub.longInc).toInt()
        val iLat = ((lat - sub.southLat) / sub.latInc).toInt()

        if (iLon < 0 || iLon >= nLon - 1 || iLat < 0 || iLat >= nLat - 1) {
            return null // Out of bounds within grid
        }

        // Fractional position
        val fracLon = (lon - sub.westLong) / sub.longInc - iLon
        val fracLat = (lat - sub.southLat) / sub.latInc - iLat

        // Four corner indices
        val idx00 = (iLat * nLon + iLon) * 4
        val idx10 = (iLat * nLon + (iLon + 1)) * 4
        val idx01 = ((iLat + 1) * nLon + iLon) * 4
        val idx11 = ((iLat + 1) * nLon + (iLon + 1)) * 4

        if (idx11 + 3 >= sub.shifts.size) return null

        // Bilinear interpolation of lon_shift and lat_shift
        // Shifts are in arc-seconds; convert to degrees (1 arc-sec = 1/3600 degree)
        val lonShift00 = sub.shifts[idx00] / 3600.0
        val latShift00 = sub.shifts[idx00 + 1] / 3600.0
        val lonShift10 = sub.shifts[idx10] / 3600.0
        val latShift10 = sub.shifts[idx10 + 1] / 3600.0
        val lonShift01 = sub.shifts[idx01] / 3600.0
        val latShift01 = sub.shifts[idx01 + 1] / 3600.0
        val lonShift11 = sub.shifts[idx11] / 3600.0
        val latShift11 = sub.shifts[idx11 + 1] / 3600.0

        val lonShift = (1 - fracLon) * (1 - fracLat) * lonShift00 +
            fracLon * (1 - fracLat) * lonShift10 +
            (1 - fracLon) * fracLat * lonShift01 +
            fracLon * fracLat * lonShift11

        val latShift = (1 - fracLon) * (1 - fracLat) * latShift00 +
            fracLon * (1 - fracLat) * latShift10 +
            (1 - fracLon) * fracLat * latShift01 +
            fracLon * fracLat * latShift11

        return lonShift to latShift
    }

    /**
     * Transform coordinates between datums using a loaded grid.
     * If no grid is loaded, returns input unchanged (zero shift).
     *
     * @param lon longitude in degrees
     * @param lat latitude in degrees
     * @param from source datum
     * @param to target datum
     * @param grid loaded NTv2 grid (null = no shift)
     * @return (lon, lat) in target datum
     */
    /** Discover the preferred .gsb file name from a list of file names. */
    fun discoverGsb(fileNames: List<String>): String? {
        val gsb = fileNames.filter { it.endsWith(".gsb", ignoreCase = true) }
        if (gsb.isEmpty()) return null
        return gsb.firstOrNull { it.equals("BC_93_05.GSB", ignoreCase = true) }
            ?: gsb.firstOrNull { it.equals("NTV2_0.GSB", ignoreCase = true) }
            ?: gsb.first()
    }

    fun transform(lon: Double, lat: Double, from: Datum, to: Datum, grid: Grid?): Pair<Double, Double> {
        if (from == to || grid == null) return lon to lat
        // Only apply shifts for NAD27 ↔ NAD83/WGS84 conversions
        val needsShift = (from == Datum.NAD27 && (to == Datum.NAD83 || to == Datum.WGS84 || to == Datum.NAD83_CSRS)) ||
            ((from == Datum.NAD83 || from == Datum.WGS84 || from == Datum.NAD83_CSRS) && to == Datum.NAD27)
        if (!needsShift) return lon to lat

        val (deltaLon, deltaLat) = shift(grid, lon, lat) ?: return lon to lat

        // Apply shift (sign depends on direction)
        val sign = if (from == Datum.NAD27) 1.0 else -1.0
        return (lon + sign * deltaLon) to (lat + sign * deltaLat)
    }
}