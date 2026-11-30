# Phase 1: Verification Foundation - Pattern Map

**Mapped:** 2026-11-20
**Files analyzed:** 15 (new/modified)
**Analogs found:** 8 / 15

## File Classification

| New/Modified File | Role | Data Flow | Closest Analog | Match Quality |
|-------------------|------|-----------|----------------|---------------|
| `gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt` (NEW) | test | round-trip/CRUD | `gcap-core/src/test/kotlin/org/gcap/core/ShpPolylineTest.kt` | exact |
| `gcap-core/src/test/kotlin/org/gcap/core/ShpWriterFuzzTest.kt` (NEW) | test | property/fuzz | `gcap-core/src/test/kotlin/org/gcap/core/ShpParserFuzzTest.kt` | role-match |
| `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` (NEW) | test | file-I/O/sidecar | `gcap-core/src/test/kotlin/org/gcap/core/ExportEndToEndTest.kt` (MemStorage fake) | role-match |
| `app/src/test/java/org/shppointcap/app/map/CrsClassifyTest.kt` (NEW) | test | transform/classify | `app/src/test/java/org/shppointcap/app/map/UtmCrsTest.kt` | exact |
| `app/src/test/java/org/shppointcap/app/map/ShpWriterBridgeTest.kt` (NEW, optional) | test | round-trip | `app/src/test/java/org/shppointcap/app/map/LayerImportTest.kt` | role-match |
| `app/src/test/java/org/shppointcap/app/map/UtmCrsTest.kt` (MODIFY) | test | transform | (self — extend zones 7-11) | n/a |
| `app/src/test/java/org/shppointcap/app/map/AlbersTest.kt` (MODIFY) | test | transform | (self — extend round-trip) | n/a |
| `app/src/androidTest/java/org/shppointcap/app/SaveEditsSmokeTest.kt` (NEW) | test | integration | (none — no androidTest dir yet) | no-analog |
| `app/src/androidTest/java/org/shppointcap/app/MobSmokeTest.kt` (NEW) | test | integration | (none) | no-analog |
| `app/src/androidTest/java/org/shppointcap/app/TrackSmokeTest.kt` (NEW) | test | integration/file-I/O | (none) | no-analog |
| `app/src/androidTest/java/org/shppointcap/app/RotationSmokeTest.kt` (NEW) | test | integration | (none) | no-analog |
| `app/src/androidTest/java/org/shppointcap/app/AtomicWriteSmokeTest.kt` (NEW, optional, DI-04) | test | file-I/O | (none) | no-analog |
| `gcap-core/build.gradle.kts` (MODIFY) | config | n/a | (self) | n/a |
| `app/build.gradle.kts` (MODIFY) | config | n/a | (self) | n/a |
| `gradle/libs.versions.toml` (MODIFY) | config | n/a | (self) | n/a |

## Pattern Assignments

### `gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt` (test, round-trip)

**Analog:** `gcap-core/src/test/kotlin/org/gcap/core/ShpPolylineTest.kt`

**Imports pattern** (lines 1-5):
```kotlin
package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
```

**be() helper** (lines 18-20): big-endian int reader used for SHX/file-length checks:
```kotlin
private fun be(b: ByteArray, o: Int): Int =
    ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
        ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
```

**Core round-trip pattern** (lines 22-41): build bytes → header assertions → readShp → per-vertex equality:
```kotlin
@Test
fun shpRoundTripsMultiPartPolyline() {
    val shp = ShpFormat.buildPolylineShp(listOf(lineA, lineB))
    val info = ShpFormat.shpHeader(shp)
    assertNotNull(info)
    assertEquals(ShpFormat.TYPE_POLYLINE, info!!.shapeType)
    assertEquals(2, info.recordCount)
    ...
    val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
    assertEquals(2, shapes.size)
    assertEquals(lineA.size, shapes[0].parts[0].size)
    assertEquals(100.0, shapes[0].parts[0][0][0], 1e-9)
}
```

**SHX offset verification pattern** (lines 43-68): verify offset/length records and that they sum to file length:
```kotlin
var expectedOffset = 50
for (i in parts.indices) {
    val o = 100 + i * 8
    val offset = be(shx, o)
    val len = be(shx, o + 4)
    assertEquals(expectedOffset, offset, "record $i offset")
    ...
    expectedOffset += 4 + len
}
assertEquals(be(shp, 24), expectedOffset)
```

**Degenerate-input pattern** (lines 70-81): empty + single-point parts dropped safely:
```kotlin
val empty = ShpFormat.buildPolylineShp(emptyList())
assertEquals(100, empty.size)
assertTrue(ShpFormat.readShp(empty, -1e18, -1e18, 1e18, 1e18).isEmpty())
```

**DBF rows pattern** (lines 83-88):
```kotlin
val dbf = ShpFormat.buildDbf(ByteArray(0), listOf("t1", "t2"), "Name", 15)
assertEquals(2, ShpFormat.dbfHeader(dbf).numRecords)
assertEquals(listOf("t1", "t2"), ShpFormat.readDbfRows(dbf).map { it.values[0].trim() })
```

**Apply to point writer:** mirror the polyline test but call `buildPointShp`/`buildPointShx` and assert `TYPE_POINT`, recordCount = coords.size, per-vertex `parts[0][0][0/1]`, SHX offset = `50 + i*14` words? Actually point records are 10 words (20 bytes) content → offset increments by 14 (4 header + 10 content). Use `be(shx, 24)` file-length sanity like polyline test line 49.

---

### `gcap-core/src/test/kotlin/org/gcap/core/ShpWriterFuzzTest.kt` (test, property/fuzz)

**Analog:** `gcap-core/src/test/kotlin/org/gcap/core/ShpParserFuzzTest.kt`

**Imports pattern** (lines 1-5):
```kotlin
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
```

**Note:** jqwik property tests use `@Property`/`@ForAll`/`@Provide` (new dep `net.jqwik:jqwik:1.9.3`); see RESEARCH.md Pattern 3 for jqwik skeleton. The parser-fuzz analog provides the *robustness* idiom to mirror: no crash, bounded allocation, finite coords.

**Lying-count / OOM guard pattern** (lines 85-111): tiny file claiming huge counts must not allocate or throw:
```kotlin
val rec = polygonRecord(numParts = 50_000_000, numPoints = 1)
assertTrue(rec.size < 4096, "the attack file must stay tiny, was ${rec.size} bytes")
val bytes = header(rec.size) + rec
val before = usedHeap()
val shapes = parse(bytes)
val growth = usedHeap() - before
assertTrue(shapes.isEmpty() || shapes.all { it.parts.size < 1_000_000 }, ...)
assertTrue(growth < 32L * 1024 * 1024, "reader allocated $growth bytes")
```

**Non-finite drop pattern** (lines 171-188):
```kotlin
for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
    val rec = polygonRecord(numParts = 1, numPoints = 1, xmin = bad)
    val bytes = header(rec.size) + rec
    val shapes = try { parse(bytes) } catch (e: Exception) { emptyList() }
    for (s in shapes) {
        assertTrue(s.xmin.isFinite() && s.ymin.isFinite() && s.xmax.isFinite() && s.ymax.isFinite(), ...)
        for (part in s.parts) for (pt in part) {
            assertTrue(pt[0].isFinite() && pt[1].isFinite(), "non-finite vertex $bad leaked")
        }
    }
}
```

**Truncation pattern** (lines 190-206): parse every prefix length without escaping as Error/OOM:
```kotlin
for (n in 0..full.size) {
    val slice = full.copyOf(n)
    try { parse(slice) } catch (e: Exception) { /* acceptable */ }
      catch (e: OutOfMemoryError) { throw AssertionError("OOM on a ${n}-byte truncated file") }
      catch (e: Throwable) { thrown++; if (thrown == 1) throw AssertionError(...) }
}
```

**Random-mutation pattern** (lines 208-226): 3000 seeded mutations must not escape as Error:
```kotlin
val rnd = java.util.Random(20260928L)
repeat(3000) {
    val m = full.copyOf()
    repeat(1 + rnd.nextInt(6)) { m[rnd.nextInt(m.size)] = rnd.nextInt(256).toByte() }
    try { parse(m) } catch (e: Exception) { } catch (e: OutOfMemoryError) { ... } catch (e: Throwable) { ... }
}
```

**For the writer-fuzz tests**, invert the direction: generate arbitrary point sets / part lists / names with jqwik, call `buildPointShp`/`buildPolylineShp`/`buildDbf`/`buildDbfFields`, then `readShp`/`readDbfRows` and assert count equality + finite coords + no exception. Register arbitraries via `@Provide`; bound coords to [-1e6, 1e6] to avoid overflow/NaN (per RESEARCH.md Pitfall 3).

---

### `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` (test, file-I/O/sidecar)

**Analog:** `gcap-core/src/test/kotlin/org/gcap/core/ExportEndToEndTest.kt` and `AllXgvMappingTest.kt` (MemStorage fake)

**MemStorage fake pattern** (ExportEndToEndTest.kt lines 12-22):
```kotlin
class MemStorage : GCapStorage {
    val files = mutableMapOf<String, ByteArray>()
    override fun listDatNames(): List<String> = files.keys.map { it.removeSuffix(".dat") }
    override fun readBytes(name: String): ByteArray? = files[name]
    override fun writeBytes(name: String, bytes: ByteArray): Boolean { files[name] = bytes; return true }
    override fun writeSubFolderBytes(subFolder: String, name: String, bytes: ByteArray): Boolean {
        files["$subFolder/$name"] = bytes; return true
    }
    override fun delete(name: String) { files.remove(name) }
    override fun describe(): String = "mem"
}
```

**Assertion idiom** (ExportEndToEndTest lines 52-67): drive exporter, then assert on `st.files` keys/bytes:
```kotlin
val st = MemStorage()
assertTrue(OdsExporter.write(samples[0], st))
val xlsx = st.files["XGV_ODS_XLSX/054.xlsx"]!!
assertTrue(xlsx.size > 2000, "xlsx suspiciously small: ${xlsx.size}")
```

**Sidecar byte-identity sentinel:** capture `st.files["GPS_MAP/points.prj"]` before a second write, re-run `writeCrsSidecars`/`writeAuxFiles`, assert `assertArrayEquals(before, after)` (create-if-missing semantics — existing files must not be relabeled). Use `ShpAuxiliaryExporter.PRJ_CONTENT`/`PRJ_WGS84` constants as single source of truth (RESEARCH "Don't Hand-Roll"). Also assert `.prj`/`.cpg`/`.shp.xml`/`.apl` keys present after `writeAuxFiles`, and only `.prj`/`.cpg` after `writeCrsSidecars`.

---

### `app/src/test/java/org/shppointcap/app/map/CrsClassifyTest.kt` (test, transform/classify)

**Analog:** `app/src/test/java/org/shppointcap/app/map/UtmCrsTest.kt`

**Imports pattern** (lines 1-8):
```kotlin
package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
```

**classifyCrs variants pattern** (UtmCrsTest lines 48-81):
```kotlin
@Test
fun classifyCrsMatchesRealSidecars() {
    val utm10 = """PROJCS["NAD_1983_UTM_Zone_10N",...]"""
    assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(utm10))
    assertEquals(Utm.Crs.WGS84_DEGREES, Utm.classifyCrs(wgs84))
    assertEquals(Utm.Crs.ALBERS, Utm.classifyCrs(albers))
    assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(null))
    assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(""))
}
```

**Variant spellings pattern** (lines 60-72):
```kotlin
val variants = listOf(
    """PROJCS["NAD83 / UTM zone 10N",...]""",
    """PROJCS["WGS 84 / UTM zone 10N",...]""",
    """PROJCS["UTM_Zone_10N",...]""",
)
for (v in variants) assertEquals(v, Utm.Crs.UTM_METERS, Utm.classifyCrs(v))
```

**Zone extraction pattern** (lines 74-81) using central meridian:
```kotlin
val zm10 = """PROJCS["Custom_TM",...,PARAMETER["Central_Meridian",-123.0],...]"""
assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs(zm10))
```

**Apply to CrsClassifyTest:** extend coverage to zones 7-11 (central meridians -135, -129, -123, -117, -111), EPSG codes 32607..32611 via `Utm.zoneFromEpsg`, and `Utm.classify(prj).utmZone` (LayerCrs). Use `Utm.classify(prj).utmZone` assertions like research example: `assertEquals(11, Utm.classify("EPSG:32611").utmZone)`.

---

### `app/src/test/java/org/shppointcap/app/map/UtmCrsTest.kt` (MODIFY — extend zones 7-11)

**Analog:** itself. Add to `roundTripPreservesBcPoints`/new test using `Utm.wgs84ToUtmZone(lat, lon, zone)` + `Utm.utmToLatLon(e, n, zone)` within 1e-6 deg for a grid of BC points per zone. Anchor zone centers: zone*6-183 (e.g. zone 10 → -123). Follow research Pattern 4:
```kotlin
val zones = 7..11
for (zone in zones) {
    val (lat, lon) = zoneCenter(zone) // e.g. 51.0, zone*6-183.0
    val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
    val (rlat, rlon) = Utm.utmToLatLon(e, n, zone)
    assertTrue(abs(rlat - lat) < 1e-6)
    assertTrue(abs(rlon - lon) < 1e-6)
}
```

---

### `app/src/test/java/org/shppointcap/app/map/AlbersTest.kt` (MODIFY — extend round-trip)

**Analog:** itself. Add forward+inverse round-trip over a grid of BC points using `Albers.fromWgs84`/`toWgs84` with pyproj anchors (existing anchors list at lines 21-26). Assert `abs(rlat-lat) < 1e-6` and `abs(rlon-lon) < 1e-6` for each anchor.

---

### `app/src/test/java/org/shppointcap/app/map/ShpWriterBridgeTest.kt` (NEW, optional)

**Analog:** `app/src/test/java/org/shppointcap/app/map/LayerImportTest.kt`

**Imports pattern** (lines 1-7):
```kotlin
package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
```

**Simplest assertion style** (lines 10-27): direct function calls, no Android context. Use only if app-level smoke of writer outputs is wanted; otherwise skip (optional per research).

---

### `app/src/androidTest/java/org/shppointcap/app/*.kt` (NEW smoke tests)

**Analog:** none in codebase (no `androidTest` source set exists yet). Closest reference is the production orchestration code they exercise, not a test pattern.

**Reference code under test:**
- `MapActivity.commitEdits()` (MapActivity.kt lines 1356-1389) — point Save Edits flow: builds point shp/shx/dbf, writes via `writeMapFile`, conditionally `writeAuxFiles` if `.prj` not already correct.
- `MapActivity.appendPointsFile()` (lines 636-685) — MOB append: reads existing shapefile, appends point, writes shp/shx/dbf, writes CRS sidecars only if new file.
- `MapActivity.writeTrack()` (lines 1755-1799) — track append: existing parts + new part, writes shp/shx/dbf + GPX, sidecars if new.
- `MapActivity.runWrite()` (lines 1726-1749) — worker-thread write wrapper; tests should not call directly but rely on UI flow.
- `MapActivity.mapAuxStorage()` (lines 1416-1423) — `GCapStorage` adapter for sidecar writes.

**ActivityScenario pattern** (from AndroidX Test, not in codebase): launch `MapActivity` via `ActivityScenario.launch`, perform taps/menu actions, then assert files exist via `mapDir`/storage. Keep one happy path per flow to avoid flakiness (RESEARCH Pattern 6). Use `@Config(sdk = [34])`? That's Robolectric (JVM), not instrumented. For instrumented, use `AndroidJUnit4` runner + `ActivityScenarioRule`/`GrantPermissionRule`.

**Rotation smoke:** use `ActivityScenario.recreate()` + verify in-memory edits preserved (DI-05). `configChanges` already declared in manifest.

**Atomic write smoke (DI-04, optional):** exercise `writeMapFile` partial-write recovery; spike SAF rename feasibility on `gcap_test` AVD first.

---

### `gcap-core/build.gradle.kts` (MODIFY)

**Current** (lines 15-24):
```kotlin
dependencies {
    implementation("org.json:json:20231013")
    implementation("org.apache.poi:poi-ooxml:5.2.3")
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test {
    useJUnitPlatform()
}
```

**Add** (per RESEARCH Standard Stack):
```kotlin
dependencies {
    ...
    testImplementation("net.jqwik:jqwik:1.9.3")
}
tasks.test {
    useJUnitPlatform { includeEngines("jqwik", "junit-jupiter") }
}
```

---

### `app/build.gradle.kts` (MODIFY)

**Current test deps** (lines 77-79):
```kotlin
testImplementation(libs.junit)
testImplementation("org.json:json:20240303")
```

**Add** (per RESEARCH Standard Stack) for Robolectric + AndroidX Test:
```kotlin
android {
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation("androidx.test.ext:truth:1.7.0")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
}
```

Also optional: add versions to `gradle/libs.versions.toml` and `gradle.properties` test runner config.

---

## Shared Patterns

### JUnit 5 test (gcap-core)
**Source:** `gcap-core/src/test/kotlin/org/gcap/core/ShpPolylineTest.kt` (lines 1-5, 18-20)
**Apply to:** all new `gcap-core` test files
```kotlin
package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
```

### JUnit 4 test (app)
**Source:** `app/src/test/java/org/shppointcap/app/map/LayerStyleTest.kt` (lines 1-7) / `UtmCrsTest.kt`
**Apply to:** all new `app/src/test` files
```kotlin
package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
```

### In-memory storage fake (MemStorage)
**Source:** `gcap-core/src/test/kotlin/org/gcap/core/ExportEndToEndTest.kt` (lines 12-22) and `AllXgvMappingTest.kt` (lines 15-25)
**Apply to:** `ShpAuxiliaryExporterTest.kt` and any app-level storage tests
```kotlin
class MemStorage : GCapStorage {
    val files = mutableMapOf<String, ByteArray>()
    override fun listDatNames(): List<String> = files.keys.map { it.removeSuffix(".dat") }
    override fun readBytes(name: String): ByteArray? = files[name]
    override fun writeBytes(name: String, bytes: ByteArray): Boolean { files[name] = bytes; return true }
    override fun writeSubFolderBytes(subFolder: String, name: String, bytes: ByteArray): Boolean {
        files["$subFolder/$name"] = bytes; return true
    }
    override fun delete(name: String) { files.remove(name) }
    override fun describe(): String = "mem"
}
```

### Big-endian int reader (be)
**Source:** `ShpPolylineTest.kt` (lines 18-20)
**Apply to:** any SHX/file-length assertions in new point/polyline round-trip tests.

### Sidecar constants (single source of truth)
**Source:** `gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt` (lines 4-9)
**Apply to:** sidecar byte-identity tests and smoke tests
```kotlin
const val PRJ_CONTENT = "PROJCS[\"NAD_1983_UTM_Zone_10N\",...]\n"
const val PRJ_WGS84 = "GEOGCS[\"GCS_WGS_1984\",...]\n"
```

### Error handling / bounds safety
**Source:** `ShpFormat.kt` (readIntBe/readIntLe/readDoubleLe, lines 494-527) — readers return neutral values on OOB rather than throwing.
**Apply to:** fuzz tests assert no `ArrayIndexOutOfBoundsException` escapes; use try/catch accepting `Exception` only.

## No Analog Found

| File | Role | Data Flow | Reason |
|------|------|-----------|--------|
| `app/src/androidTest/java/org/shppointcap/app/SaveEditsSmokeTest.kt` | test | integration | No `androidTest` source set exists yet; no instrumented-test analog. Use AndroidX `ActivityScenario`/`ActivityScenarioRule` + `GrantPermissionRule` per RESEARCH.md Pattern 6; exercise `MapActivity.commitEdits()` (lines 1356-1389). |
| `app/src/androidTest/java/org/shppointcap/app/MobSmokeTest.kt` | test | integration | Same; exercise `MapActivity.appendPointsFile()` (lines 636-685). |
| `app/src/androidTest/java/org/shppointcap/app/TrackSmokeTest.kt` | test | integration/file-I/O | Same; exercise `MapActivity.writeTrack()` (lines 1755-1799) + GPX output. |
| `app/src/androidTest/java/org/shppointcap/app/RotationSmokeTest.kt` | test | integration | Same; use `ActivityScenario.recreate()`; verify in-memory edits preserved (DI-05). |
| `app/src/androidTest/java/org/shppointcap/app/AtomicWriteSmokeTest.kt` | test | file-I/O | Same; spike SAF rename feasibility first (Open Question 2); may defer to Phase 3. |
| (potential) polygon writer | service | CRUD | `ShpFormat` has no `buildPolygonShp`; DI-01 polygon round-trip is reader-fidelity/fuzz only in Phase 1 (Open Question 1). |

## Metadata

**Analog search scope:** `gcap-core/src/{main,test}`, `app/src/{main,test}` (no `androidTest` yet)
**Files scanned:** ShpPolylineTest, ShpDbfFieldsTest, ShpReaderTypesTest, ShpParserFuzzTest, ByteFidelityTest, ExportEndToEndTest, AllXgvMappingTest, UtmCrsTest, AlbersTest, LayerImportTest, LayerStyleTest, ShpFormat, ShpAuxiliaryExporter, Utm, MapActivity, build.gradle.kts (both), libs.versions.toml
**Pattern extraction date:** 2026-11-20
**Git note:** repository tracks only `.planning/*`; source files exist on disk but are untracked, so the tracked-source gate (no gitignored mirrors) is satisfied — all analog paths are real project sources, not capability mirrors.
