package org.gcap.core.raster

/** What to decode for one screen of basemap: which level of the pyramid, and at what size. */
class BasemapWindow(val level: GeoTiff, val width: Int, val height: Int) {
    companion object {
        /**
         * [world] is the screen in map units (minX, minY, maxX, maxY), [screenW] x [screenH] its size in pixels.
         * Zoomed out, the coarsest overview still as sharp as the screen is read, so a whole-region view reads
         * kilobytes instead of the full image. Zoomed in past the raster's own pixels, the window is decoded at
         * its own size and the canvas enlarges it with filtering, instead of decoding a screen of hard squares.
         */
        fun plan(pyramid: GeoTiffPyramid, world: DoubleArray, screenW: Int, screenH: Int): BasemapWindow? {
            if (screenW <= 0 || screenH <= 0 || world[2] <= world[0] || world[3] <= world[1]) return null
            val level = pyramid.levelFor((world[2] - world[0]) / screenW)
            val ownW = ((world[2] - world[0]) / level.pixelScaleX).toInt() + 2
            val dw = ownW.coerceIn(1, screenW)
            val dh = if (dw < screenW) (screenH.toLong() * dw / screenW).toInt().coerceAtLeast(1) else screenH
            return BasemapWindow(level, dw, dh)
        }
    }
}
