package org.shppointcap.app.map

/**
 * GPX 1.1 track writer. It is handed the recorded points explicitly, so it can
 * never read a list that someone else has since cleared or refilled — which is
 * how a stopped track used to end up as an empty GPX file.
 */
object GpxExport {
    /** [points] are working-zone UTM metres ([easting, northing]); output is WGS 84 degrees. */
    fun build(name: String, points: List<DoubleArray>, zone: Int): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"ForestPointCollector\" ")
        append("xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("  <trk><name>").append(escape(name)).append("</name><trkseg>\n")
        for (p in points) {
            val (lat, lon) = Utm.utmToLatLon(p[0], p[1], zone)
            append("    <trkpt lat=\"").append(lat).append("\" lon=\"").append(lon).append("\"/>\n")
        }
        append("  </trkseg></trk>\n</gpx>\n")
    }

    private fun escape(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
