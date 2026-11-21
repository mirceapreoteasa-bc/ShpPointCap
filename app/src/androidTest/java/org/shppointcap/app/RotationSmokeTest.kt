package org.shppointcap.app

import android.Manifest
import android.content.Context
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

@RunWith(AndroidJUnit4::class)
class RotationSmokeTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    private lateinit var ctx: Context
    private lateinit var dir: File

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        FixtureBuilder.provision(ctx)
        dir = File(ctx.cacheDir, "no-folder-picked")
    }

    @After
    fun teardown() {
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
    fun inMemoryEditSurvivesRecreate() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            Thread.sleep(500)

            scenario.onActivity { act -> FixtureBuilder.invokeNoArg(act, "startMap") }
            val started = waitScenario(scenario, 15000) { act ->
                FixtureBuilder.getBoolean(act, "mapStarted") && !FixtureBuilder.getBoolean(act, "mapLoading")
            }
            assertThat(started).isTrue()

            scenario.onActivity { act -> FixtureBuilder.invokeNoArg(act, "startEditing") }
            Thread.sleep(300)

            scenario.onActivity { act -> FixtureBuilder.addPoint(act, 500005.0, 5600005.0, "PTROT") }
            Thread.sleep(200)

            scenario.onActivity { act ->
                val size = (FixtureBuilder.getField(act, "addedPoints") as List<*>).size
                assertThat(size).isEqualTo(1)
                assertThat(FixtureBuilder.getBoolean(act, "dirty")).isTrue()
            }

            scenario.recreate()
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            Thread.sleep(500)

            scenario.onActivity { act ->
                val size = (FixtureBuilder.getField(act, "addedPoints") as List<*>).size
                assertThat(size).isEqualTo(1)
                assertThat(FixtureBuilder.getBoolean(act, "dirty")).isTrue()
            }
        }
    }
}
