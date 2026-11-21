# Testing Patterns

**Analysis Date:** 2026-11-20

## Test Framework

**Runner:**
- `:app` module: JUnit 4.13.2 (`testImplementation(libs.junit)`), standard Android unit-test task
- `:gcap-core` module: JUnit Jupiter 5.10.2 (`testImplementation(libs.junit.jupiter)`) with `useJUnitPlatform()` in `gcap-core/build.gradle.kts`
- JUnit Platform Launcher (runtime) for `:gcap-core`

**Assertion Library:**
- `:app`: `org.junit.Assert.*` (assertEquals, assertTrue, assertNull, assertNotNull, assertFalse)
- `:gcap-core`: `org.junit.jupiter.api.Assertions.*` (assertEquals, assertTrue, assertArrayEquals, etc.), with wildcard imports common

**Run Commands:**
```bash
./gradlew :app:testStandardDebugUnitTest        # app module JVM unit tests
./gradlew :gcap-core:test                      # core module JVM unit tests
./gradlew test                                # both modules
```
(AGENTS.md also documents `./gradlew :app:testStandardDebugUnitTest`.)

## Test File Organization

**Location:**
- `:app`: `app/src/test/java/org/shppointcap/app/map/*Test.kt` (JUnit 4, JVM, no Android instrumentation)
- `:gcap-core`: `gcap-core/src/test/kotlin/org/gcap/core/*Test.kt` (JUnit 5, pure JVM)
- Tests are co-located by package under the module's test source set; no separate `test/` resource dirs beyond `samples.dir` system property

**Naming:**
- File: `*Test.kt` in PascalCase matching the subject (`UtmCrsTest.kt`, `LayerStyleTest.kt`, `ShpPolylineTest.kt`)
- Class: same name as file, one class per file
- Test method: camelCase descriptive (`exactMatchWinsOverPrefix`, `shpRoundTripsMultiPartPolyline`) or backtick-quoted sentence (`end to end xlsx and shp export to tmp e2e`)

**Structure:**
```
<module>/src/test/<lang>/<package>/*Test.kt
```
- `:app` tests live under `java/` (compiled by the Android Gradle Plugin's unit-test source set)
- `:gcap-core` tests live under `kotlin/` (compiled by the Kotlin JVM plugin)

## Test Structure

**Suite Organization:**
```kotlin
package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UtmCrsTest {

    @Test
    fun forwardMatchesPyprojAnchor() {
        val (e, n) = Utm.wgs84ToUtm(50.96648, -124.92504)
        assertTrue("easting $e", abs(e - 364828.576) < 1.0)
        assertEquals(10, Utm.meridianZone(-124.92504))
    }
}
```

**Patterns:**
- Arrange-act-assert within a single test method; no `@BeforeEach`/`@AfterEach` (none used)
- Helper factory functions as `private fun` inside the test class (`spec(...)`, `header(...)`, `be(...)`)
- Shared test data as `private val` properties (`lineA`, `lineB`, `anchors`)
- In-memory fakes declared as nested classes inside the test that needs them (e.g. `ExportEndToEndTest.MemStorage : GCapStorage`)
- Shared cross-test helpers as a top-level `object` in a test file (e.g. `object TestUtil { fun minimalHeader() }` in `FieldReadyTest.kt`)
- `Triple`/`Pair` used to table-drive cases inside a single `@Test` with a `for` loop (no `@ParameterizedTest` except `DatRoundTripTest`)
- One `@ParameterizedTest` + `@ValueSource` example in `DatRoundTripTest` is the only parameterized usage

## Mocking

**Framework:** None. No MockK/Mockito. Android APIs are not mocked in these JVM unit tests; pure logic is tested directly.

**Patterns:**
- Fakes implement the real interface (`MemStorage : GCapStorage`) with an in-memory `mutableMapOf<String, ByteArray>`
- Android-dependent code (`MapActivity`, `CollectorApp`) is not unit-tested; only pure helpers in `:app.map` and `:gcap-core` are
- No mocking of file system, network, or GPS — those paths are covered by on-emulator/manual testing

**What to Mock:**
- Nothing mocked; prefer in-memory fakes implementing the domain interface

**What NOT to Mock:**
- `ShpFormat`, `LayerStyle`, `Utm`, `Albers`, `LayerImport` are pure objects — test them directly
- Do not mock Android framework classes; move testable logic into pure helpers instead

## Fixtures and Factories

**Test Data:**
```kotlin
private fun spec(
    name: String,
    visible: Boolean = true,
    editable: Boolean = false,
    symbol: String = "",
    color: String = "",
) = LayerStyle.LayerSpec(name, visible, editable, symbol, color)

private val lineA = listOf(
    doubleArrayOf(100.0, 200.0),
    doubleArrayOf(110.0, 210.0),
    doubleArrayOf(120.0, 205.0),
)
```

**Location:**
- Fixtures are inlined in each test class; there is no shared fixture directory
- Binary/sample data comes from a real folder pointed to by the `samples.dir` system property (default `~/GroundCallsCapture511/Groundcalls`), used by `DatRoundTripTest` and `ExportEndToEndTest`-style tests
- Temp output for manual inspection is written to `/tmp/e2e` (`ExportEndToEndTest`)
- `TestUtil.minimalHeader()` provides a 149-line `.dat` header skeleton for forestry round-trip tests

## Coverage

**Requirements:** None enforced (no JaCoCo/coverage gate in Gradle).

**View Coverage:**
```bash
# Not configured; run tests with --tests filter for a subset:
./gradlew :gcap-core:test --tests "org.gcap.core.ShpPolylineTest"
./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.LayerStyleTest"
```

## Test Types

**Unit Tests:**
- Pure-function tests of projection math (`UtmCrsTest`, `AlbersTest`), styling/matching (`LayerStyleTest`), import helpers (`LayerImportTest`), shapefile parse/write (`ShpPolylineTest`, `ShpReaderTypesTest`, `ShpDbfFieldsTest`), and `.dat` round-trips (`DatRoundTripTest`, `FieldReadyTest`)
- Anchored against external reference values (pyproj for UTM/Albers) with tight tolerances (`< 1.0` m, `< 1e-6` deg)

**Integration Tests:**
- `ExportEndToEndTest`: drives the real exporter entry points (`OdsExporter.write`, `AllXgvShpExporter.generate`) against an in-memory `GCapStorage` and writes bytes to `/tmp/e2e` for external validation
- `CorrectionsRegressionTest`, `AllXgvMappingTest`: end-to-end mapping/export checks

**E2E Tests:**
- Not automated. On-device/emulator verification is manual (see README "Proven on emulator" notes). No Espresso/Robolectric/Instrumentation tests present.

**Fuzz/Robustness Tests:**
- `ShpParserFuzzTest`: 7 tests feeding attacker-controlled counts/lengths to the shapefile reader, asserting no OOM, no out-of-bounds reads, no NaN propagation

## Common Patterns

**Async Testing:**
- Not applicable — tests target synchronous pure functions; no coroutines/Flow in the test surface

**Error Testing:**
```kotlin
// Assert a helper rejects bad input by returning null:
assertNull(LayerImport.cleanLayerName("   "))
assertNull(LayerImport.cleanLayerName("a/b"))
// Assert parsing degrades gracefully:
assertTrue(ShpFormat.readShp(empty, -1e18, -1e18, 1e18, 1e18).isEmpty())
```

**Message-bearing assertions (preferred for table-driven loops):**
```kotlin
assertEquals(headerCount, parsedCount,
    "${f.name}: header L${96 + i * 3} count != parsed point ${i + 1} count")
```

**Tolerance-based numeric assertions:**
```kotlin
assertTrue("easting $e", abs(e - 364828.576) < 1.0)
assertEquals(100.0, shapes[0].parts[0][0][0], 1e-9)
```

**Byte-level helpers (big/little-endian readers in tests):**
```kotlin
private fun be(b: ByteArray, o: Int): Int =
    ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
        ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
```

---

*Testing analysis: 2026-11-20*
*Update when test patterns change*
