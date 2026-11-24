package org.shppointcap.app.map.raster

/**
 * Coarse classification of a picked raster file by extension (RB-04).
 *
 * Only MBTiles is supported directly; GeoTIFFs must be converted offline.
 */
enum class RasterFormat {
    MBTILES,
    GEOTIFF,
    UNKNOWN;

    companion object {
        /**
         * Classify a file name (or extension) into a [RasterFormat].
         * Case-insensitive; query/fragment suffixes are stripped.
         */
        fun classify(nameOrExtension: String): RasterFormat {
            if (nameOrExtension.isBlank()) return UNKNOWN
            var s = nameOrExtension.trim()
            // strip query/fragment
            s = s.substringBefore('?').substringBefore('#')
            // take last path segment
            val last = s.substringAfterLast('/')
            // extension
            val lower = last.lowercase()
            val ext = if (lower.startsWith('.')) lower else {
                val idx = lower.lastIndexOf('.')
                if (idx >= 0) lower.substring(idx) else ""
            }
            return when (ext) {
                ".mbtiles" -> MBTILES
                ".tif", ".tiff" -> GEOTIFF
                else -> UNKNOWN
            }
        }
    }
}
