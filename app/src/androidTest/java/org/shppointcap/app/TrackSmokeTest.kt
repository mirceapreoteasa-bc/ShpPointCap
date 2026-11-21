package org.shppointcap.app

import android.Manifest
import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Modifier

@RunWith(AndroidJUnit4::class)
class TrackSmokeTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    private lateinit var ctx: Context
    private lateinit var dir: File
    private lateinit var lm: LocationManager

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        FixtureBuilder.provision(ctx)
        dir = File(ctx.cacheDir, "no-folder-picked")
        lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm.addTestProvider(
                LocationManager.GPS_PROVIDER, false, false, false, false,
                true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE
            )
        } catch (_: Exception) { }
        try { lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true) } catch (_: Exception) { }
        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 51.0
            longitude = -125.0
            accuracy = 5f
            time = System.currentTimeMillis()
        }
        try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc) } catch (_: Exception) { }
    }

    @After
    fun teardown() {
        try { lm.removeTestProvider(LocationManager.GPS_PROVIDER) } catch (_: Exception) { }
        dir.deleteRecursively()
    }

    private fun waitScenario(scenario: ActivityScenario<MapActivity>, timeoutMs: Long, cond: (MapActivity) -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        var ok = false
        while (System.currentTimeMillis() < end) {
            scenario.onActivity { act -> ok = cond(act) }
            if (ok) return true
            Thread.sleep(250)
        }
        scenario.onActivity { act -> ok = cond(act) }
        return ok
    }

    private fun mutateSettings(activity: MapActivity) {
        try {
            val sf = activity::class.java.getDeclaredField("settings")
            sf.isAccessible = true
            val settings = sf.get(activity)
            for (fname in listOf("trackIntervalSeconds", "trackMinDistanceM")) {
                val f = settings::class.java.getDeclaredField(fname)
                f.isAccessible = true
                val mods = Field::class.java.getDeclaredField("modifiers")
                mods.isAccessible = true
                mods.setInt(f, f.modifiers and Modifier.FINAL.inv())
                if (fname == "trackIntervalSeconds") f.set(settings, 1) else f.setDouble(settings, 0.0)
            }
        } catch (e: Exception) {
            // best effort
        }
    }

    @Test
    fun trackRecordsAndWritesGpx() {
        val beforeFiles = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            Thread.sleep(1000)

            scenario.onActivity { act -> FixtureBuilder.invokeNoArg(act, "startMap") }
            val started = waitScenario(scenario, 15000) { act ->
                FixtureBuilder.getBoolean(act, "mapStarted") && !FixtureBuilder.getBoolean(act, "mapLoading")
            }
            assertThat(started).isTrue()

            waitScenario(scenario, 5000) { act ->
                FixtureBuilder.getField(act, "latestLoc") != null
            }

            scenario.onActivity { act -> mutateSettings(act) }
            Thread.sleep(200)

            scenario.onActivity { act -> FixtureBuilder.invokeNoArg(act, "startTrack") }
            Thread.sleep(500)
            scenario.onActivity { act ->
                val m = act::class.java.getDeclaredMethod("addTrackFix", Boolean::class.javaPrimitiveType)
                m.isAccessible = true
                m.invoke(act, true)
            }
            Thread.sleep(500)

            scenario.onActivity { act ->
                val m = act::class.java.getDeclaredMethod("stopTrack", Boolean::class.javaPrimitiveType)
                m.isAccessible = true
                m.invoke(act, true)
            }
            // wait for writeBusy false (runWrite sets it)
            waitScenario(scenario, 20000) { act ->
                !FixtureBuilder.getBoolean(act, "writeBusy")
            }
            Thread.sleep(500)
        }

        val afterFiles = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val newFiles = afterFiles - beforeFiles
        val newShp = newFiles.firstOrNull { it.endsWith(".shp", true) && it.contains("track", true) }
        val newGpx = newFiles.firstOrNull { it.endsWith(".gpx", true) }
        assertThat(newShp).isNotNull()
        assertThat(newGpx).isNotNull()

        val shpBytes = File(dir, newShp!!).readBytes()
        val shapes = org.gcap.core.ShpFormat.readShp(shpBytes, -1e18, -1e18, 1e18, 1e18)
        assertThat(shapes.isNotEmpty()).isTrue()
        assertThat(shapes.first().parts.size).isAtLeast(1)
    }
}
