package org.shppointcap.app.map.raster

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Web Mercator (EPSG:3857) math with no external dependencies.
 */
object Mercator {
    const val R = 6378137.0 // WGS84 semi-major axis (metres)

    /** Top-left corner of tile z/x/y in Web Mercator metres (x, y). */
    fun tileToMercatorMetres(z: Int, x: Int, y: Int): Pair<Double, Double> {
        val n = 1 shl z
        val minX = (x.toDouble() / n - 0.5) * 2.0 * PI * R
        val latTopDeg = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y / n))))
        val maxY = latToMercatorY(Math.toRadians(latTopDeg))
        return minX to maxY
    }

    /** Web Mercator metres -> (latDeg, lonDeg). */
    fun mercatorMetresToLatLon(mx: Double, my: Double): Pair<Double, Double> {
        val lonDeg = Math.toDegrees(mx / R)
        val latDeg = Math.toDegrees(atan(sinh(my / R)))
        return latDeg to lonDeg
    }

    /** (latDeg, lonDeg) -> Web Mercator metres. */
    fun latLonToMercatorMetres(latDeg: Double, lonDeg: Double): Pair<Double, Double> {
        val mx = Math.toRadians(lonDeg) * R
        val my = latToMercatorY(Math.toRadians(latDeg))
        return mx to my
    }

    /** Tile bounds in Web Mercator metres: doubleArrayOf(minX, minY, maxX, maxY). */
    fun tileBoundsMetres(z: Int, x: Int, y: Int): DoubleArray {
        val n = 1 shl z
        val minX = (x.toDouble() / n - 0.5) * 2.0 * PI * R
        val maxX = ((x + 1).toDouble() / n - 0.5) * 2.0 * PI * R
        val maxY = tileToMercatorMetres(z, x, y).second
        val minY = tileToMercatorMetres(z, x, y + 1).second
        return doubleArrayOf(minX, minY, maxX, maxY)
    }

    /** Web Mercator metres -> tile indices at zoom z. */
    fun mercatorMetresToTile(mx: Double, my: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val xTile = ((mx / (2.0 * PI * R)) + 0.5) * n
        val yTile = (1.0 - (my / R) / PI) / 2.0 * n
        return Math.floor(xTile + 1e-9).toInt().coerceIn(0, n - 1) to
            Math.floor(yTile + 1e-9).toInt().coerceIn(0, n - 1)
    }

    // aliases
    fun metresToTile(mx: Double, my: Double, z: Int): Pair<Int, Int> = mercatorMetresToTile(mx, my, z)

    private fun latToMercatorY(latRad: Double): Double = R * ln(tan(PI / 4.0 + latRad / 2.0))
}
