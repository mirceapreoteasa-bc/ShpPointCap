package org.shppointcap.app.map

import java.util.Locale
import kotlin.math.abs

/**
 * Settings → GPS signal: what the satellites look like right now, in words. Plain maths
 * (JVM-testable): the Android side only copies GnssStatus into [Sat] rows.
 */
object GnssReport {

    /**
     * One satellite as GnssStatus reports it. [constellation] uses GnssStatus's numbers
     * (1 GPS, 2 SBAS, 3 GLONASS, 4 QZSS, 5 BeiDou, 6 Galileo, 7 NavIC). [cn0] is signal strength in
     * dB-Hz, [elevation] degrees above the horizon, [azimuth] degrees from north, [carrierHz] 0 when
     * the phone does not say.
     */
    data class Sat(
        val constellation: Int,
        val svid: Int,
        val cn0: Float,
        val elevation: Float,
        val azimuth: Float,
        val usedInFix: Boolean,
        val carrierHz: Double = 0.0,
    )

    fun systemName(constellation: Int): String = when (constellation) {
        1 -> "GPS (USA)"
        2 -> "SBAS (WAAS/EGNOS corrections)"
        3 -> "GLONASS (Russia)"
        4 -> "QZSS (Japan)"
        5 -> "BeiDou (China)"
        6 -> "Galileo (EU)"
        7 -> "NavIC (India)"
        else -> "Other"
    }

    /** Second-frequency signals (L5 / E5a / B2a, ~1176 MHz): phones that use them get better accuracy. */
    fun isL5(carrierHz: Double): Boolean = carrierHz > 0 && abs(carrierHz - 1_176_450_000.0) < 5_000_000.0

    data class SystemRow(val name: String, val inView: Int, val used: Int, val meanCn0Used: Double, val l5: Int)

    data class Summary(
        val inView: Int,
        val used: Int,
        val systems: List<SystemRow>,
        /** Used satellites by height: 60°+, 30–60°, 15–30°, under 15°. */
        val usedByElevation: IntArray,
        val meanCn0Used: Double,
        /** Rough horizontal precision to expect, in words. */
        val expected: String,
    )

    /** Satellites from the same signal of the same satellite counted once (dual-frequency phones list both). */
    private fun distinct(sats: List<Sat>): List<Sat> =
        sats.groupBy { it.constellation to it.svid }.values.map { group ->
            group.firstOrNull { it.usedInFix } ?: group.maxByOrNull { it.cn0 }!!
        }

    fun summarize(sats: List<Sat>, accuracyM: Double?): Summary {
        val one = distinct(sats)
        val used = one.filter { it.usedInFix }
        val systems = one.groupBy { it.constellation }.toSortedMap().map { (c, list) ->
            val u = list.filter { it.usedInFix }
            val l5 = sats.count { it.constellation == c && isL5(it.carrierHz) }
            SystemRow(systemName(c), list.size, u.size, if (u.isEmpty()) 0.0 else u.map { it.cn0.toDouble() }.average(), l5)
        }
        val bins = IntArray(4)
        for (s in used) {
            val i = when {
                s.elevation >= 60f -> 0
                s.elevation >= 30f -> 1
                s.elevation >= 15f -> 2
                else -> 3
            }
            bins[i]++
        }
        val meanCn0 = if (used.isEmpty()) 0.0 else used.map { it.cn0.toDouble() }.average()
        val dual = sats.any { it.usedInFix && isL5(it.carrierHz) }
        return Summary(one.size, used.size, systems, bins, meanCn0, expected(used.size, meanCn0, bins, accuracyM, dual))
    }

    /**
     * What precision to expect. The phone's own figure (Location.accuracy: about 68 % of fixes fall
     * within it) comes first when there is one; the estimate from satellite count and strength is a
     * rule of thumb for a phone receiver, not a measurement.
     */
    fun expected(used: Int, meanCn0: Double, bins: IntArray, accuracyM: Double?, dualFrequency: Boolean): String {
        val sb = StringBuilder()
        if (used < 4) {
            sb.append("No position fix: $used satellite${if (used == 1) "" else "s"} used, 4 are needed. ")
            sb.append("Move into the open, away from buildings and dense canopy, and wait a minute.")
            return sb.toString()
        }
        val (lo, hi, word) = when {
            used >= 12 && meanCn0 >= 30 -> Triple(2, 4, "Good")
            used >= 8 && meanCn0 >= 25 -> Triple(3, 8, "Fair")
            used >= 6 -> Triple(5, 15, "Weak")
            else -> Triple(10, 30, "Poor")
        }
        if (accuracyM != null && accuracyM.isFinite() && accuracyM > 0) {
            sb.append(String.format(Locale.ROOT, "Phone reports ±%.1f m now", accuracyM))
            sb.append(String.format(Locale.ROOT, " (about 2 in 3 fixes within that; 19 in 20 within ±%.0f m).\n", accuracyM * 2))
        } else {
            sb.append("No position reported yet.\n")
        }
        sb.append("$word signal: expect about $lo–$hi m from $used satellites")
        sb.append(String.format(Locale.ROOT, " at %.0f dB-Hz average.", meanCn0))
        if (dualFrequency) sb.append(" Dual-frequency (L5/E5a) in use: usually better than this under trees.")
        val high = bins[0] + bins[1]
        if (high < 4) sb.append(" Few satellites high in the sky: buildings, slopes or canopy are blocking it.")
        if (bins[3] > used / 2) sb.append(" Many low satellites: their signal bounces, so expect the position to wander.")
        if (meanCn0 < 25) sb.append(" Signals are faint (under 25 dB-Hz): averaging more readings helps.")
        return sb.toString()
    }

    /** How strong a signal is, in words (dB-Hz). */
    fun strengthWord(cn0: Double): String = when {
        cn0 >= 35 -> "strong"
        cn0 >= 25 -> "usable"
        cn0 > 0 -> "weak"
        else -> "-"
    }
}
