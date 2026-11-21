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
import org.shppointcap.app.map.Utm
import java.io.File

@RunWith(AndroidJUnit4::class)
class MobSmokeTest {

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

    @Test
    fun mobAppendsPointAndCreatesSidecars() {
        val originalCount = FixtureBuilder.countShpRecords(File(dir, "points.shp"))

        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            Thread.sleep(1000)

            scenario.onActivity { act -> FixtureBuilder.invokeNoArg(act, "startMap") }
            val started = waitScenario(scenario, 15000) { act ->
                FixtureBuilder.getBoolean(act, "mapStarted") && !FixtureBuilder.getBoolean(act, "mapLoading")
            }
            assertThat(started).isTrue()

            // wait for latestLoc to be non-null (best effort)
            waitScenario(scenario, 5000) { act ->
                FixtureBuilder.getField(act, "latestLoc") != null
            }

            scenario.onActivity { act ->
                // invoke workingZone() method
                val m = act::class.java.getDeclaredMethod("workingZone")
                m.isAccessible = true
                val z = m.invoke(act) as Int
                val (e, n) = Utm.wgs84ToUtmZone(51.0, -125.0, z)
                val append = act::class.java.getDeclaredMethod(
                    "appendPointsFile", String::class.java,
                    Double::class.javaPrimitiveType, Double::class.javaPrimitiveType
                )
                append.isAccessible = true
                append.invoke(act, "MOB001", e, n)
            }
            Thread.sleep(1000)
        }

        val newCount = FixtureBuilder.countShpRecords(File(dir, "points.shp"))
        assertThat(newCount).isEqualTo(originalCount + 1)

        for (ext in listOf("shp", "shx", "dbf")) {
            assertThat(File(dir, "points.$ext").exists()).isTrue()
        }
        // points.shp existed (empty) before MOB, so .prj is left untouched;
        // record count +1 is the verified outcome above.
    }
}
