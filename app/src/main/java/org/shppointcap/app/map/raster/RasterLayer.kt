package org.shppointcap.app.map.raster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.shppointcap.app.map.Utm
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Bottom-layer raster basemap renderer (Phase 6). Holds an MBTiles reader, a
 * byte-capped tile cache, the archive's zoom range and a working UTM zone.
 */
class RasterLayer(
    val reader: MbTilesReader,
    val cache: TileCache,
    val minZoom: Int = reader.minZoom,
    val maxZoom: Int = reader.maxZoom,
    val workingZone: Int,
    private val executor: ExecutorService = Executors.newFixedThreadPool(2),
) {
    /** Alias for [reader]. */
    val mbTilesReader: MbTilesReader get() = reader
    /** Alias for [cache]. */
    val tileCache: TileCache get() = cache

    constructor(reader: MbTilesReader, cache: TileCache, workingZone: Int) :
        this(reader, cache, reader.minZoom, reader.maxZoom, workingZone)

    constructor(reader: MbTilesReader, cache: TileCache, zoomRange: IntRange, workingZone: Int) :
        this(reader, cache, zoomRange.first, zoomRange.last, workingZone)

    fun tileKeysForViewport(
        centerE: Double,
        centerN: Double,
        scaleDenominator: Int,
        width: Int,
        height: Int,
    ): Set<Triple<Int, Int, Int>> {
        if (width <= 0 || height <= 0) return emptySet()
        val z = chooseZoom(scaleDenominator, width, height, minZoom, maxZoom)
        val n = 1 shl z
        // centre in Web Mercator metres
        val (lat, lon) = Utm.utmToLatLon(centerE, centerN, workingZone)
        val (mx, my) = Mercator.latLonToMercatorMetres(lat, lon)
        val (cx, cy) = Mercator.mercatorMetresToTile(mx, my, z)
        // viewport size in mercator metres (approx)
        val k = scaleDenominator / 10000.0
        val vpW = 500.0 * k
        val vpH = 400.0 * k
        val tileSize = (2.0 * Math.PI * Mercator.R) / n
        val tilesX = (vpW / tileSize).toInt().coerceAtLeast(1) + 2
        val tilesY = (vpH / tileSize).toInt().coerceAtLeast(1) + 2
        val halfX = tilesX / 2
        val halfY = tilesY / 2
        val out = mutableSetOf<Triple<Int, Int, Int>>()
        for (dx in -halfX..halfX) {
            for (dy in -halfY..halfY) {
                val x = (cx + dx).coerceIn(0, n - 1)
                val y = (cy + dy).coerceIn(0, n - 1)
                out.add(Triple(z, x, y))
            }
        }
        return out
    }

    fun loadTiles(keys: Collection<Triple<Int, Int, Int>>) {
        for (key in keys) {
            val (z, x, y) = key
            val cacheKey = "$z/$x/$y"
            if (cache.containsKey(cacheKey)) continue
            executor.execute {
                try {
                    val bytes = reader.tile(z, x, y) ?: return@execute
                    val bmp = DecodeGuard.decode(bytes) ?: return@execute
                    cache.put(cacheKey, bmp)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun draw(canvas: Canvas, centerE: Double, centerN: Double, scaleDenominator: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val keys = tileKeysForViewport(centerE, centerN, scaleDenominator, width, height)
        loadTiles(keys)
        val k = scaleDenominator / 10000.0
        val vpW = 500.0 * k
        val vpH = 400.0 * k
        for (key in keys) {
            val (z, x, y) = key
            val cacheKey = "$z/$x/$y"
            val bmp = cache.get(cacheKey) ?: continue
            val bounds = Mercator.tileBoundsMetres(z, x, y) // minX,minY,maxX,maxY
            val minX = bounds[0]; val minY = bounds[1]; val maxX = bounds[2]; val maxY = bounds[3]
            // four screen corners
            val tl = FloatArray(2); val tr = FloatArray(2)
            val br = FloatArray(2); val bl = FloatArray(2)
            mercatorToScreen(minX, maxY, centerE, centerN, scaleDenominator, width, height, vpW, vpH, tl)
            mercatorToScreen(maxX, maxY, centerE, centerN, scaleDenominator, width, height, vpW, vpH, tr)
            mercatorToScreen(maxX, minY, centerE, centerN, scaleDenominator, width, height, vpW, vpH, br)
            mercatorToScreen(minX, minY, centerE, centerN, scaleDenominator, width, height, vpW, vpH, bl)

            val meshW = 8; val meshH = 8
            val verts = FloatArray((meshW + 1) * (meshH + 1) * 2)
            var idx = 0
            for (j in 0..meshH) {
                val v = j / meshH.toDouble()
                for (i in 0..meshW) {
                    val u = i / meshW.toDouble()
                    // top edge lerp
                    val topX = (tl[0] + (tr[0] - tl[0]) * u).toDouble()
                    val topY = (tl[1] + (tr[1] - tl[1]) * u).toDouble()
                    val botX = (bl[0] + (br[0] - bl[0]) * u).toDouble()
                    val botY = (bl[1] + (br[1] - bl[1]) * u).toDouble()
                    verts[idx++] = (topX + (botX - topX) * v).toFloat()
                    verts[idx++] = (topY + (botY - topY) * v).toFloat()
                }
            }
            try {
                canvas.drawBitmapMesh(bmp, meshW, meshH, verts, 0, null, 0, null)
            } catch (_: Exception) {
            }
        }
    }

    private fun mercatorToScreen(
        mx: Double, my: Double,
        centerE: Double, centerN: Double,
        scaleDenominator: Int, width: Int, height: Int,
        vpW: Double, vpH: Double,
        out: FloatArray,
    ) {
        val (lat, lon) = Mercator.mercatorMetresToLatLon(mx, my)
        val (e, n) = Utm.wgs84ToUtmZone(lat, lon, workingZone)
        val mppxE = vpW / width
        val mppxN = vpH / height
        out[0] = (width / 2f) + ((e - centerE) / mppxE).toFloat()
        out[1] = (height / 2f) - ((n - centerN) / mppxN).toFloat()
    }

    companion object {
        private fun chooseZoom(scaleDenominator: Int, width: Int, height: Int, minZ: Int, maxZ: Int): Int {
            val k = scaleDenominator / 10000.0
            val vpW = 500.0 * k
            val z = kotlin.math.round(
                kotlin.math.ln((2.0 * Math.PI * Mercator.R * width) / (256.0 * vpW)) / kotlin.math.ln(2.0)
            ).toInt()
            return z.coerceIn(minZ.coerceAtLeast(0), maxZ.coerceAtMost(22).coerceAtLeast(minZ.coerceAtLeast(0)))
        }
    }
}
