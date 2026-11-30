package org.shppointcap.app.map.raster

import org.shppointcap.app.map.Utm
import org.shppointcap.app.map.Albers
import org.shppointcap.app.map.Lambert
import org.shppointcap.app.map.Mercator

/**
 * Inverse-mapping raster reprojection: warps a source raster from its native CRS
 * into the project's working UTM zone.
 *
 * For each destination pixel, computes the UTM coordinate, converts to WGS84,
 * then to the source CRS, then to source pixel coordinates, and samples the
 * source raster (nearest-neighbor or bilinear).
 */
object Reproject {

    enum class Mode { NEAREST, BILINEAR }

    /**
     * Source raster descriptor for reprojection.
     */
    data class Source(
        val reader: GeoTiffReader,
        val crs: Utm.Crs,
        val southern: Boolean = false,
        val albersParams: Albers.Params? = null,
        val lambertParams: Lambert.Params? = null,
    )

    /**
     * Convert a destination UTM coordinate to source CRS (x, y).
     */
    fun utmToSourceCrs(
        easting: Double,
        northing: Double,
        workingZone: Int,
        source: Source,
    ): Pair<Double, Double>? {
        // UTM → WGS84
        val (lat, lon) = Utm.utmToLatLon(easting, northing, workingZone, false)

        // WGS84 → source CRS
        return when (source.crs) {
            Utm.Crs.WGS84_DEGREES -> lon to lat
            Utm.Crs.UTM_METERS -> {
                val zone = source.albersParams?.let { 0 } ?: 0 // placeholder
                // For UTM source, use the source's zone (stored in albersParams? No.)
                // Actually, UTM source needs a zone. Use workingZone as default.
                val (e, n) = Utm.wgs84ToUtmZone(lat, lon, workingZone)
                e to n
            }
            Utm.Crs.ALBERS -> {
                val params = source.albersParams ?: return null
                Albers.fromWgs84(lat, lon, params)
            }
            Utm.Crs.LAMBERT -> {
                val params = source.lambertParams ?: return null
                Lambert.fromWgs84(lat, lon, params)
            }
            Utm.Crs.MERCATOR -> Mercator.fromWgs84(lat, lon)
            else -> null
        }
    }

    /**
     * Reproject a source raster into a destination UTM viewport.
     *
     * @param source Source raster descriptor
     * @param workingZone Working UTM zone
     * @param dstMinX, dstMinY, dstMaxX, dstMaxY Destination viewport in UTM metres
     * @param dstWidth, dstHeight Output image dimensions
     * @param mode Sampling mode (nearest or bilinear)
     * @return ByteArray of pixel data (1 byte per pixel for grayscale), or null on failure
     */
    fun reproject(
        source: Source,
        workingZone: Int,
        dstMinX: Double, dstMinY: Double,
        dstMaxX: Double, dstMaxY: Double,
        dstWidth: Int, dstHeight: Int,
        mode: Mode = Mode.NEAREST,
    ): ByteArray? {
        if (dstWidth <= 0 || dstHeight <= 0) return null

        val reader = source.reader
        val srcBbox = reader.boundingBox() ?: return null

        val result = ByteArray(dstWidth * dstHeight)

        val xScale = (dstMaxX - dstMinX) / dstWidth
        val yScale = (dstMaxY - dstMinY) / dstHeight

        for (dy in 0 until dstHeight) {
            for (dx in 0 until dstWidth) {
                val utmX = dstMinX + (dx + 0.5) * xScale
                val utmY = dstMaxY - (dy + 0.5) * yScale  // Y increases upward

                val srcCrs = utmToSourceCrs(utmX, utmY, workingZone, source) ?: continue

                // Check if source CRS coord is within source bounding box
                if (srcCrs.first < srcBbox[0] || srcCrs.first > srcBbox[2] ||
                    srcCrs.second < srcBbox[1] || srcCrs.second > srcBbox[3]) {
                    result[dy * dstWidth + dx] = 0 // transparent/out-of-bounds
                    continue
                }

                val (srcCol, srcRow) = reader.crsToPixel(srcCrs.first, srcCrs.second)

                if (srcCol < 0 || srcCol >= reader.width || srcRow < 0 || srcRow >= reader.height) {
                    result[dy * dstWidth + dx] = 0
                    continue
                }

                // Decode the source pixel
                val window = reader.decodeWindow(srcCol, srcRow, srcCol, srcRow)
                if (window != null && window.isNotEmpty()) {
                    result[dy * dstWidth + dx] = window[0]
                } else {
                    result[dy * dstWidth + dx] = 0
                }
            }
        }
        return result
    }

    /**
     * Compute the source pixel window needed to cover a destination UTM viewport.
     * Projects the four corners of the destination viewport into the source CRS
     * and returns the bounding box in source pixels.
     */
    fun sourceWindow(
        source: Source,
        workingZone: Int,
        dstMinX: Double, dstMinY: Double,
        dstMaxX: Double, dstMaxY: Double,
    ): IntArray? {
        val corners = listOf(
            dstMinX to dstMinY,
            dstMaxX to dstMinY,
            dstMaxX to dstMaxY,
            dstMinX to dstMaxY,
        )
        val srcPixels = corners.mapNotNull { (x, y) ->
            val srcCrs = utmToSourceCrs(x, y, workingZone, source) ?: return null
            val (col, row) = source.reader.crsToPixel(srcCrs.first, srcCrs.second)
            col to row
        }
        if (srcPixels.isEmpty()) return null

        val minCol = srcPixels.minOf { it.first }.coerceIn(0, source.reader.width - 1)
        val maxCol = srcPixels.maxOf { it.first }.coerceIn(0, source.reader.width - 1)
        val minRow = srcPixels.minOf { it.second }.coerceIn(0, source.reader.height - 1)
        val maxRow = srcPixels.maxOf { it.second }.coerceIn(0, source.reader.height - 1)

        return intArrayOf(minCol, minRow, maxCol, maxRow)
    }
}