package org.shppointcap.app.map

import java.util.Locale

/**
 * A track being recorded, kept on disk point by point so it survives EXIT, a crash or Android killing
 * the app while the phone is locked. Plain text, one fix per line, in WGS84 degrees (so it does not
 * depend on the map's working zone):
 *
 *     SPC-TRACK 1 <layer name>
 *     <time ms>,<latitude>,<longitude>
 *     ...
 *
 * A kill can cut the last line short; [parse] ignores a line it cannot read.
 */
object TrackJournal {

    private const val MAGIC = "SPC-TRACK 1"

    data class Fix(val timeMs: Long, val lat: Double, val lon: Double)
    data class Recovered(val layer: String, val fixes: List<Fix>) {
        val startMs: Long? get() = fixes.firstOrNull()?.timeMs
    }

    fun header(layer: String): String = "$MAGIC ${layer.replace('\n', ' ').trim()}\n"

    fun line(timeMs: Long, lat: Double, lon: Double): String =
        String.format(Locale.ROOT, "%d,%.8f,%.8f\n", timeMs, lat, lon)

    /** The journal's layer and fixes, or null when the text is not a journal at all. */
    fun parse(text: String?): Recovered? {
        if (text.isNullOrEmpty()) return null
        val lines = text.split('\n')
        val head = lines.first().trimEnd('\r')
        if (!head.startsWith(MAGIC)) return null
        val layer = head.removePrefix(MAGIC).trim()
        val fixes = ArrayList<Fix>()
        for (raw in lines.drop(1)) {
            val p = raw.trim().split(',')
            if (p.size != 3) continue
            val t = p[0].toLongOrNull() ?: continue
            val lat = p[1].toDoubleOrNull() ?: continue
            val lon = p[2].toDoubleOrNull() ?: continue
            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            fixes.add(Fix(t, lat, lon))
        }
        return Recovered(layer, fixes)
    }
}

/**
 * How old the last GPS fix is. Under canopy the signal can drop for minutes while the last position
 * stays on screen with a good-looking precision; anything that records a position must not use it.
 */
object FixAge {
    /** From this age (seconds) a fix is stale: not used for MOB or a track, and shown as STALE. */
    const val STALE_S = 10L

    /** Age in whole seconds, from the fix's and the clock's elapsed-realtime nanoseconds (never negative). */
    fun seconds(fixElapsedNanos: Long, nowElapsedNanos: Long): Long =
        ((nowElapsedNanos - fixElapsedNanos) / 1_000_000_000L).coerceAtLeast(0L)

    fun isStale(ageS: Long): Boolean = ageS >= STALE_S

    /** "now", "5 s ago", "STALE 21 s ago", "STALE 3 min ago". */
    fun label(ageS: Long): String {
        val text = when {
            ageS < 2 -> return "now"
            ageS < 120 -> "$ageS s ago"
            ageS < 7200 -> "${ageS / 60} min ago"
            else -> "${ageS / 3600} h ago"
        }
        return if (isStale(ageS)) "STALE $text" else text
    }
}
