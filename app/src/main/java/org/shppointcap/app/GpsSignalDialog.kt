package org.shppointcap.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.shppointcap.app.map.GnssReport
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Settings → GPS signal: a live report of the satellites the phone sees, by system, how high in the
 * sky, how strong, and the precision to expect. Listens only while the box is open.
 */
object GpsSignalDialog {

    private fun colorFor(constellation: Int): Int = when (constellation) {
        1 -> 0xFF1565C0.toInt() // GPS blue
        3 -> 0xFFC62828.toInt() // GLONASS red
        5 -> 0xFFEF6C00.toInt() // BeiDou orange
        6 -> 0xFF2E7D32.toInt() // Galileo green
        4 -> 0xFF6A1B9A.toInt() // QZSS purple
        else -> 0xFF616161.toInt()
    }

    private fun colorWord(constellation: Int): String = when (constellation) {
        1 -> "blue"; 3 -> "red"; 5 -> "orange"; 6 -> "green"; 4 -> "purple"; else -> "grey"
    }

    /** North-up sky plot: centre = straight overhead, rings at 60° and 30°, edge = horizon. */
    private class SkyPlot(context: Context) : View(context) {
        var sats: List<GnssReport.Sat> = emptyList()
            set(v) { field = v; invalidate() }
        private val d = resources.displayMetrics.density
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF9E9E9E.toInt(); strokeWidth = d }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF424242.toInt(); textSize = 11 * d; textAlign = Paint.Align.CENTER }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val side = minOf(w, (260 * d).toInt())
            setMeasuredDimension(w, side)
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val r = minOf(width, height) / 2f - 16 * d
            canvas.drawCircle(cx, cy, r, ring)
            canvas.drawCircle(cx, cy, r * 2f / 3f, ring) // 30° above the horizon
            canvas.drawCircle(cx, cy, r / 3f, ring)      // 60°
            canvas.drawLine(cx - r, cy, cx + r, cy, ring)
            canvas.drawLine(cx, cy - r, cx, cy + r, ring)
            canvas.drawText("N", cx, cy - r - 3 * d, text)
            canvas.drawText("S", cx, cy + r + 12 * d, text)
            canvas.drawText("E", cx + r + 8 * d, cy + 4 * d, text)
            canvas.drawText("W", cx - r - 8 * d, cy + 4 * d, text)
            canvas.drawText("30°", cx + 4 * d, cy - r * 2f / 3f + 12 * d, text)
            canvas.drawText("60°", cx + 4 * d, cy - r / 3f + 12 * d, text)
            for (s in sats) {
                val rr = r * (90f - s.elevation.coerceIn(0f, 90f)) / 90f
                val a = Math.toRadians(s.azimuth.toDouble())
                val x = cx + (rr * sin(a)).toFloat()
                val y = cy - (rr * cos(a)).toFloat()
                dot.color = colorFor(s.constellation)
                val size = (3f + (s.cn0.coerceIn(0f, 50f) / 50f) * 5f) * d
                if (s.usedInFix) {
                    dot.style = Paint.Style.FILL
                } else {
                    dot.style = Paint.Style.STROKE; dot.strokeWidth = 1.5f * d
                }
                canvas.drawCircle(x, y, size, dot)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun show(activity: AppCompatActivity) {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(activity, "Location permission is off: open the map once and allow location", Toast.LENGTH_LONG).show()
            return
        }
        val lm = activity.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(activity, "Location (GPS) is switched off in the phone settings", Toast.LENGTH_LONG).show()
            return
        }
        val d = activity.resources.displayMetrics.density
        val plot = SkyPlot(activity)
        val report = TextView(activity).apply { textSize = 13f; setPadding(0, (8 * d).toInt(), 0, 0) }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * d).toInt(); setPadding(p, (8 * d).toInt(), p, p)
            addView(plot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(report)
        }
        val scroll = ScrollView(activity).apply { addView(box) }

        var sats: List<GnssReport.Sat> = emptyList()
        var accuracy: Double? = null
        var firstFixMs: Int? = null
        val opened = System.currentTimeMillis()
        report.text = "Listening to the satellites… (the first report can take up to a minute after a cold start)"

        fun refresh() {
            plot.sats = sats
            report.text = render(sats, accuracy, firstFixMs, opened)
        }

        val status = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(st: GnssStatus) {
                sats = (0 until st.satelliteCount).map { i ->
                    val hz = if (Build.VERSION.SDK_INT >= 26 && st.hasCarrierFrequencyHz(i)) st.getCarrierFrequencyHz(i).toDouble() else 0.0
                    GnssReport.Sat(st.getConstellationType(i), st.getSvid(i), st.getCn0DbHz(i),
                        st.getElevationDegrees(i), st.getAzimuthDegrees(i), st.usedInFix(i), hz)
                }
                refresh()
            }
            override fun onFirstFix(ttffMillis: Int) { firstFixMs = ttffMillis; refresh() }
        }
        // Every method implemented: on Android 9 the platform calls the old ones and a missing one crashes.
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                accuracy = if (loc.hasAccuracy()) loc.accuracy.toDouble() else null
                refresh()
            }
            @Deprecated("Required on API < 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) { accuracy = null; refresh() }
        }
        @Suppress("DEPRECATION")
        lm.registerGnssStatusCallback(status)
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)

        AlertDialog.Builder(activity)
            .setTitle("GPS signal")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .setOnDismissListener {
                lm.unregisterGnssStatusCallback(status)
                lm.removeUpdates(listener)
            }
            .show()
    }

    private fun render(sats: List<GnssReport.Sat>, accuracy: Double?, firstFixMs: Int?, opened: Long): String {
        if (sats.isEmpty()) {
            val waited = (System.currentTimeMillis() - opened) / 1000
            return "No satellites heard yet ($waited s). Go outside, away from buildings; the first report can take up to a minute."
        }
        val s = GnssReport.summarize(sats, accuracy)
        val sb = StringBuilder()
        sb.append("PRECISION TO EXPECT\n").append(s.expected).append("\n\n")
        sb.append("SATELLITES: ${s.used} used of ${s.inView} in view")
        if (s.used > 0) sb.append(String.format(Locale.ROOT, ", average %.0f dB-Hz (%s)", s.meanCn0Used, GnssReport.strengthWord(s.meanCn0Used)))
        sb.append("\n")
        val byName = sats.groupBy { GnssReport.systemName(it.constellation) }
        for (row in s.systems) {
            val c = byName[row.name]?.firstOrNull()?.constellation ?: 0
            sb.append("• ${row.name} [${colorWord(c)}]: ${row.used} used / ${row.inView} seen")
            if (row.used > 0) sb.append(String.format(Locale.ROOT, ", %.0f dB-Hz", row.meanCn0Used))
            if (row.l5 > 0) sb.append(", ${row.l5} on L5/E5a")
            sb.append("\n")
        }
        val b = s.usedByElevation
        sb.append("\nHEIGHT IN THE SKY (satellites used)\n")
        sb.append("• Overhead, 60–90°: ${b[0]}\n")
        sb.append("• High, 30–60°: ${b[1]}\n")
        sb.append("• Low, 15–30°: ${b[2]}\n")
        sb.append("• Near the horizon, under 15°: ${b[3]}\n")
        sb.append("\nSky plot: centre = overhead, rings at 60° and 30°, edge = horizon, north up. ")
        sb.append("Filled dot = used in the position, ring = seen but not used; bigger = stronger signal.\n")
        if (firstFixMs != null) sb.append(String.format(Locale.ROOT, "First fix after %.0f s.\n", firstFixMs / 1000.0))
        sb.append("\nStrongest satellites:\n")
        sats.groupBy { it.constellation to it.svid }.values.map { g -> g.maxByOrNull { it.cn0 }!! }
            .sortedByDescending { it.cn0 }.take(12).forEach { t ->
                sb.append(String.format(Locale.ROOT, "  %-8s #%-3d %3.0f dB-Hz  elev %2.0f°  az %3.0f°%s\n",
                    GnssReport.systemName(t.constellation).substringBefore(' '), t.svid, t.cn0, t.elevation, t.azimuth,
                    if (t.usedInFix) "  used" else ""))
            }
        return sb.toString().trimEnd()
    }
}
