package org.shppointcap.app.map

import android.location.Location

object GpsQuality {
    fun accuracyOk(accuracyM: Float, thresholdM: Double): Boolean =
        accuracyM.toDouble() <= thresholdM

    data class GnssMeta(val hdop: Double, val fixType: String, val sats: Int)

    fun capture(loc: Location, satCount: Int): GnssMeta {
        val extras = loc.extras
        val hdop = if (extras != null && extras.containsKey("hdop")) {
            extras.getFloat("hdop").toDouble()
        } else {
            0.0
        }
        val provider = loc.provider.orEmpty()
        val fixType = when {
            provider.contains("gps", ignoreCase = true) -> "GPS"
            provider.contains("network", ignoreCase = true) -> "NETWORK"
            provider.isNotBlank() -> provider
            else -> "UNKNOWN"
        }
        return GnssMeta(hdop = hdop, fixType = fixType, sats = satCount)
    }

    fun rowValues(meta: GnssMeta): List<String> =
        listOf(meta.hdop.toString(), meta.fixType, meta.sats.toString())
}
