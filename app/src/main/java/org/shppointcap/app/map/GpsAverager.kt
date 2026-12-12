package org.shppointcap.app.map

import kotlin.math.sqrt

/**
 * Add_Point "At GPS location": collect [target] GPS readings at one spot and use their average.
 * Plain maths, JVM-testable. Positions are working-zone UTM metres (E, N), so the average is a
 * plain mean in metres.
 *
 * A reading counts only when it is a real satellite fix (not the network provider), it is new
 * (a fix repeated with the same time is not a second reading), and its accuracy is within
 * [maxAccuracyM]; the others are counted as [rejected] so the screen can say why it is waiting.
 */
class GpsAverager(target: Int, private val maxAccuracyM: Double) {

    val target: Int = target.coerceAtLeast(1)

    var count = 0
        private set
    var rejected = 0
        private set
    /** Accuracy of the last satellite reading, in metres (NaN before the first); network fixes do not change it. */
    var lastAccuracyM = Double.NaN
        private set

    private var sumE = 0.0
    private var sumN = 0.0
    private var sumE2 = 0.0
    private var sumN2 = 0.0
    private var lastTime = Long.MIN_VALUE

    val done: Boolean get() = count >= target

    /** Offer one reading; true when it was counted. Readings after [done] are ignored. */
    fun add(e: Double, n: Double, accuracyM: Double, timeMs: Long, fromGps: Boolean): Boolean {
        if (done) return false
        if (fromGps) lastAccuracyM = accuracyM
        if (timeMs == lastTime) return false // the same fix delivered again
        lastTime = timeMs
        if (!fromGps || !e.isFinite() || !n.isFinite() || !(accuracyM <= maxAccuracyM)) {
            rejected++
            return false
        }
        // offset from a fixed origin so the squares stay small (UTM northings are ~5.5 million)
        val de = e - originE(e); val dn = n - originN(n)
        sumE += de; sumN += dn; sumE2 += de * de; sumN2 += dn * dn
        count++
        return true
    }

    private var oE = Double.NaN
    private var oN = Double.NaN
    private fun originE(e: Double): Double { if (oE.isNaN()) oE = e; return oE }
    private fun originN(n: Double): Double { if (oN.isNaN()) oN = n; return oN }

    /** Average position (E, N), or null before the first counted reading. */
    fun mean(): DoubleArray? =
        if (count == 0) null else doubleArrayOf(oE + sumE / count, oN + sumN / count)

    /**
     * How scattered the readings are: the root-mean-square distance of the readings from their
     * average, in metres (0 for one reading).
     */
    fun spreadM(): Double {
        if (count < 2) return 0.0
        val me = sumE / count; val mn = sumN / count
        val v = (sumE2 / count - me * me) + (sumN2 / count - mn * mn)
        return sqrt(v.coerceAtLeast(0.0))
    }
}
