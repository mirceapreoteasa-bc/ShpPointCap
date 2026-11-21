# Phase 1: Verification Foundation - Research

**Researched:** 2026-11-20
**Domain:** Android shapefile data-integrity verification (round-trip, fuzz, CRS/sidecar fidelity, on-device smoke)
**Confidence:** HIGH

## Summary

Phase 1 must prove that the shapefile writers in `:gcap-core` (`ShpFormat`) and the app's save paths (MOB append, Save Edits, track.shp + GPX, sidecars) round-trip without data loss, that CRS math and `.prj` handling are faithful, and that in-memory edits survive rotation. The codebase already has the building blocks: `ShpFormat` read/write functions, `ShpParserFuzzTest` as a fuzz pattern, `Utm`/`Albers` pure math with pyproj anchors, and an in-memory `MemStorage` fake pattern. What is missing is round-trip coverage of the writers, property-based fuzzing (jqwik), CRS round-trip tests for zones 7-11 and Albers, a sidecar byte-identity sentinel, and on-device smoke tests on both flavors.

The recommended approach is two-tier: pure JVM round-trip + property-based fuzz tests in `:gcap-core` (JUnit 5 + jqwik 1.9.3) for the writers and projection math, and `:app` JVM unit tests (JUnit 4 + Robolectric 4.13 where Android context is needed) plus instrumented smoke tests on the `gcap_test` and `bv9800` AVDs. No production code changes are required to satisfy the verification goal except a possible polygon writer (see Open Questions); the phase is primarily test authoring plus small atomic-write plumbing (DI-04) that may be deferred to Phase 3.

**Primary recommendation:** Add jqwik 1.9.3 to `:gcap-core` and Robolectric 4.13 + AndroidX Test 1.7.0 to `:app`; write round-trip + fuzz tests for `buildPointShp/Shx/Dbf`, `buildPolylineShp/Shx`, `buildDbfFields`, and `ShpAuxiliaryExporter`; add CRS round-trip tests for UTM zones 7-11 and BC Albers; add a sidecar byte-identity sentinel harness; add instrumented smoke tests for Save Edits / MOB / track / rotation on both AVDs.

<user_constraints>
## User Constraints (from CONTEXT.md)

### Locked Decisions
- **D-01:** Round-trip verification must cover all save paths: MOB append, Save Edits (point/line/polygon), track.shp, GPX, and sidecars (.prj/.cpg/.shx/.dbf). — **Reversibility:** costly — expanding later means more test scaffolding but no migration.
- **D-02:** Tests live in both modules equally: pure JVM round-trip/fuzz in `:gcap-core` and `:app` unit tests, split by concern. — **Reversibility:** reversible.

### the agent's Discretion
- Tolerances, fuzz input ranges, on-device smoke checklist details, and exact test method naming are left to the planner/researcher.

### Deferred Ideas (OUT OF SCOPE)
- BC UTM zones 7-11 and BC Albers verification depth for shapefile layers and eventual rasters — fold into Phase 1 CRS tests and Phase 6 raster CRS handling. (User note 2026-11-20.)
- Position averaging, duplicate detection, additional export formats, MULTIPOINT support (v2).
- Raster basemap overlay (Phase 6).
</user_constraints>

<phase_requirements>
## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| DI-01 | Shapefile round-trip test proves no data loss across save/load/edit (record counts, geometry, attributes) | `ShpFormat` writers + `readShp`/`readDbfRows`/`shpHeader`/`dbfHeader`; existing `ShpPolylineTest`/`ShpDbfFieldsTest`/`ShpReaderTypesTest` patterns; new tests for point/line writers and attributes |
| DI-02 | CRS fidelity verified — WGS84↔UTM round-trip within sub-metre; no relabeling of .prj | `Utm.wgs84ToUtm`/`utmToLatLon` (pyproj anchors in `UtmCrsTest`), `Utm.classify`/`LayerCrs`, `Albers.fromWgs84`/`toWgs84`; sidecar preservation via `writeCrsSidecars` (write-only-if-missing) |
| DI-03 | Sidecar byte-identity sentinel detects missing/changed sidecars (.prj/.cpg/.shx/.dbf) | `ShpAuxiliaryExporter.writeCrsSidecars`/`writeAuxFiles`; sentinel harness comparing byte arrays before/after Save Edits + MOB + track |
| DI-04 | Atomic write strategy (temp + rename) for SAF where feasible; partial-write recovery | `MapActivity.writeMapFile`/`runWrite`; SAF rename feasibility is an open spike (see Open Questions); may be deferred to Phase 3 |
| DI-05 | Rotation/destroy lifecycle does not lose in-memory edits (session preserved) | `android:configChanges` already declared; on-device rotation smoke test on both flavors |
</phase_requirements>

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| Shapefile record/geometry/attribute round-trip | gcap-core (pure JVM) | — | `ShpFormat` is pure Kotlin with no Android deps; fastest feedback, no emulator |
| Property-based fuzz of writers/readers | gcap-core (pure JVM) | — | jqwik runs on JUnit Platform in `:gcap-core` |
| CRS math (UTM/Albers) fidelity | app map layer (pure math) | gcap-core tests | `Utm`/`Albers` live in `:app` but are pure math; tested via `:app` JVM unit tests |
| Sidecar byte-identity sentinel | app (instrumented) + gcap-core (unit) | — | Sidecars are written through `GCapStorage`/SAF; on-device verification needed for real storage |
| Save Edits / MOB / track flow | app Activity (integration) | gcap-core (unit) | `MapActivity` orchestrates; pure helpers tested in core; flow verified on-device |
| Rotation/session preservation | app Activity (instrumented) | — | `configChanges` + manual `relayout()`; only verifiable on device/emulator |
| Atomic write / partial recovery | app storage layer | gcap-core | SAF rename semantics provider-dependent; spike required |

## Standard Stack

### Core (test additions)

| Library | Version | Purpose | Why Standard |
|---------|---------|---------|--------------|
| JUnit Jupiter | 5.10.2 (already in `:gcap-core`) | Unit tests in core | Existing; jqwik needs JUnit Platform 1.x |
| jqwik | 1.9.3 | Property-based fuzz of round-trips | Pure JVM; Java-17 friendly; clause-free (1.9.3 chosen over 1.10.x) |
| JUnit 4 | 4.13.2 (already in `:app`) | Unit tests in app | Existing `:app` convention |
| Robolectric | 4.13 | Android-dependent JVM unit tests (no emulator) | AGP 8.5-compatible (AGP 8.5.0); supports SDK 21-34 |
| AndroidX Test core | 1.7.0 | `ApplicationProvider`, context | Stable; minSdk 21 |
| AndroidX Test runner | 1.7.0 | `AndroidJUnitRunner` | Same release train |
| AndroidX Test rules | 1.7.0 | `ActivityScenarioRule`, `GrantPermissionRule` | Replaces hand-rolled setup |
| AndroidX Test ext junit | 1.3.0 | `AndroidJUnit4` | Works on Robolectric and device |
| AndroidX Test ext truth | 1.7.0 | Fluent byte/collection assertions | Cleaner round-trip checks |

### Supporting

| Library | Version | Purpose | When to Use |
|---------|---------|---------|-------------|
| Android Test Orchestrator | 1.6.1 | Isolate instrumented tests | SAF-grant tests; prevents state bleed |
| JaCoCo (AGP built-in) | — | Coverage for `:gcap-core` | Optional; enable via jacoco plugin |

### Alternatives Considered

| Instead of | Could Use | Tradeoff |
|------------|-----------|----------|
| jqwik 1.9.3 | jqwik 1.10.x / Kotest | 1.10.x needs Java 21 + JUnit Platform 1.14.4 (not available here); Kotest heavier. Stay on 1.9.3 |
| Robolectric 4.13 | Robolectric 4.16+ | Needs AGP 8.12+ / JDK 21; not justified for this phase |
| In-memory fakes | MockK/Mockito | Project convention forbids mocking; fakes implement real interfaces |

**Installation (Gradle additions):**

`gcap-core/build.gradle.kts`:
```kotlin
dependencies {
    testImplementation("net.jqwik:jqwik:1.9.3")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
}
tasks.test {
    useJUnitPlatform { includeEngines("jqwik", "junit-jupiter") }
}
```

`app/build.gradle.kts`:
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

**Version verification:** Versions taken from `.planning/research/STACK.md`, which cites AndroidX Test release notes (1.7.0, Jul 2025), Robolectric compatibility table (4.13 ↔ AGP 8.5.0), and jqwik release notes (1.9.3, Jun 2025) [CITED: .planning/research/STACK.md]. Maven Central existence not re-checked this session; treat as cited, not verified against the registry.

## Package Legitimacy Audit

Phase 1 adds **test-only** dependencies (no production deps). Ecosystem is Maven/Gradle; the legitimacy seam supports npm/PyPI/crates only, so registry checks were not run via `gsd-tools`. Packages are cited from `.planning/research/STACK.md`, which cites Maven Central / AndroidX release notes.

| Package | Registry | Verdict | Disposition |
|---------|----------|---------|-------------|
| `net.jqwik:jqwik` 1.9.3 | Maven Central | CITED | Approved (test dep) |
| `org.robolectric:robolectric` 4.13 | Maven Central | CITED | Approved (test dep) |
| `androidx.test:*` 1.7.0 | Maven Central/AndroidX | CITED | Approved (test dep) |
| `androidx.test.ext:truth` 1.7.0 | Maven Central/AndroidX | CITED | Approved (test dep) |

**Packages removed due to [SLOP] verdict:** none.
**Packages flagged as suspicious [SUS]:** none.

*Note: packages discovered via research docs and not verified against the registry this session are tagged `[ASSUMED]`-equivalent (cited). Planner should gate first-time installs behind a `checkpoint:human-verify` if strict registry verification is required.*

## Architecture Patterns

### System Architecture Diagram

```text
┌──────────────────────────────────────────────────────────────┐
│  Verification Layer (new in Phase 1)                          │
│  :gcap-core JVM tests (JUnit5 + jqwik)  ·  :app JVM tests    │
│  :app instrumented smoke tests (gcap_test / bv9800 AVDs)       │
└────────────┬─────────────────────┬────────────────────────────┘
             │                     │
             ▼                     ▼
┌──────────────────────┐  ┌────────────────────────────────────┐
│  Shapefile Format    │  │  App save paths                     │
│  ShpFormat (read/    │  │  MapActivity.mobDirect /            │
│  write) · ShpAux…    │  │  commitEdits / writeTrack / gpxBytes │
└──────────┬───────────┘  └──────────────┬─────────────────────┘
           │                              │
           ▼                              ▼
┌──────────────────────────────────────────────────────────────┐
│  Projection math: Utm (zones 7-11) · Albers (BC)            │
│  CRS classification: Utm.classify / LayerCrs / zoneFromEpsg  │
└────────────────────────────┬─────────────────────────────────┘
                             │
                             ▼
┌──────────────────────────────────────────────────────────────┐
│  Storage: MapFileDir (SafMapDir/FileMapDir) · GCapStorage    │
│  (internal / SAF) · sidecars .prj/.cpg/.shx/.dbf             │
└──────────────────────────────────────────────────────────────┘
```

### Recommended Project Structure (tests)

```text
gcap-core/src/test/kotlin/org/gcap/core/
├── ShpPointRoundTripTest.kt       # buildPointShp/Shx/Dbf round-trip (NEW)
├── ShpPolylineTest.kt             # exists
├── ShpDbfFieldsTest.kt            # exists
├── ShpReaderTypesTest.kt          # exists
├── ShpWriterFuzzTest.kt           # jqwik property tests (NEW)
├── ShpAuxiliaryExporterTest.kt     # sidecar content/byte-identity (NEW)
├── UtmRoundTripTest.kt?           # lives in :app (pure math) — see below
app/src/test/java/org/shppointcap/app/map/
├── UtmCrsTest.kt                  # exists (extend zones 7-11)
├── AlbersTest.kt                  # exists (extend round-trip)
├── CrsClassifyTest.kt             # zone extraction variants (NEW)
├── ShpWriterBridgeTest.kt         # app-level smoke of writer outputs (NEW, optional)
app/src/androidTest/java/org/shppointcap/app/
├── SaveEditsSmokeTest.kt          # instrumented (NEW)
├── MobSmokeTest.kt                # (NEW)
├── TrackSmokeTest.kt              # (NEW)
├── RotationSmokeTest.kt           # (NEW)
```

### Pattern 1: Round-trip writer test (gcap-core, JUnit 5)

**What:** Build bytes with the writer, read back with the reader, assert equality of count/geometry/attributes.
**When to use:** Every writer (`buildPointShp`, `buildPointShx`, `buildPolylineShp`, `buildPolylineShx`, `buildDbf`, `buildDbfFields`).
**Example:**
```kotlin
// Source: existing ShpPolylineTest.kt pattern
@Test
fun pointShpRoundTrips() {
    val coords = listOf(doubleArrayOf(100.0, 200.0), doubleArrayOf(110.0, 210.0))
    val shp = ShpFormat.buildPointShp(coords)
    val shx = ShpFormat.buildPointShx(coords)
    val info = ShpFormat.shpHeader(shp)
    assertEquals(ShpFormat.TYPE_POINT, info!!.shapeType)
    assertEquals(coords.size, info.recordCount)
    val shapes = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
    assertEquals(coords.size, shapes.size)
    for (i in coords.indices) {
        assertEquals(coords[i][0], shapes[i].parts[0][0][0], 1e-9)
        assertEquals(coords[i][1], shapes[i].parts[0][0][1], 1e-9)
    }
    // SHX offsets sanity
    assertEquals(50 + coords.size * 4, be(shx, 24))
}
```

### Pattern 2: DBF attribute round-trip

**What:** Build DBF with `buildDbf`/`buildDbfFields`, read with `dbfHeader`/`readDbfRows`, assert field names/lengths/values.
**Example:**
```kotlin
// Source: existing ShpDbfFieldsTest.kt
@Test
fun dbfNamesSurvive() {
    val names = listOf("PT001", "a name with spaces", "x".repeat(15))
    val dbf = ShpFormat.buildDbf(ByteArray(0), names, "Name", 15)
    val rows = ShpFormat.readDbfRows(dbf)
    assertEquals(names.size, rows.size)
    assertEquals(names, rows.map { it.values[0].trim() })
}
```

### Pattern 3: jqwik property-based fuzz (gcap-core)

**What:** Generate arbitrary point sets / part lists / names; assert no crash, finite coords, count consistency.
**Example:**
```kotlin
// Source: jqwik 1.9.3 docs (Arbitraries)
@Property
fun pointWriterNeverCrashesAndRoundTrips(
    @ForAll("finiteCoords") coords: List<DoubleArray>,
    @ForAll @StringLength(min = 0, max = 15) name: String,
) {
    val shp = ShpFormat.buildPointShp(coords)
    val read = ShpFormat.readShp(shp, -1e18, -1e18, 1e18, 1e18)
    Assertions.assertEquals(coords.size, read.size)
    // all coords finite
    for (s in read) for (p in s.parts) for (pt in p) {
        Assertions.assertTrue(pt[0].isFinite() && pt[1].isFinite())
    }
}
```
Register arbitraries via `@Provide`. Keep input ranges bounded (e.g. coords in [-1e6, 1e6]) to avoid overflow/NaN.

### Pattern 4: CRS round-trip (app, JUnit 4)

**What:** For each UTM zone 7-11 and a grid of BC points, assert `utmToLatLon(wgs84ToUtmZone(lat, lon, zone))` within 1e-6 deg; for Albers, use pyproj anchors.
**Example:**
```kotlin
// Source: existing UtmCrsTest.kt / AlbersTest.kt
@Test
fun utmRoundTripAllBcZones() {
    val zones = 7..11
    for (zone in zones) {
        val (lat, lon) = zoneCenter(zone) // e.g. 51.0, zone*6-183.0
        val (e, n) = Utm.wgs84ToUtmZone(lat, lon, zone)
        val (rlat, rlon) = Utm.utmToLatLon(e, n, zone)
        assertTrue(abs(rlat - lat) < 1e-6)
        assertTrue(abs(rlon - lon) < 1e-6)
    }
}
```

### Pattern 5: Sidecar byte-identity sentinel

**What:** Capture byte arrays of all sidecars before a save path, run the path, re-read, assert equality (or "missing before → created with expected canonical bytes" for new files).
**Example:**
```kotlin
// in-memory / instrumented
val before = mapDir.readFile("points.prj")
runWrite("...") { appendPointsFile(...) }
val after = mapDir.readFile("points.prj")
assertEquals(before, after) // existing file never relabeled
```

### Pattern 6: On-device smoke (instrumented)

**What:** Launch `MapActivity` via `ActivityScenario`, perform Save Edits / MOB / track / rotation, assert files exist and counts match.
**When to use:** Both AVDs (`gcap_test`, `bv9800`). Keep smoke minimal (one happy path per flow) to avoid flakiness; heavy fuzz stays in JVM tests.

### Anti-Patterns to Avoid
- **Mocking Android/SAF:** Project convention forbids MockK/Mockito; use in-memory fakes (`MemStorage : GCapStorage`) or instrumented tests.
- **Trusting file-controlled counts:** All reader counts must be validated (already done in `readShp`); new tests should include lying-count fuzz cases (see `ShpParserFuzzTest`).
- **Relabeling `.prj`:** Never rewrite an existing `.prj`; sidecar writes are create-if-missing only.
- **Clearing the main canvas:** Clear per-layer cache bitmap only (Pitfall 21).
- **UI-thread I/O in tests:** Don't assert timing; use `runWrite` worker paths.

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| Property-based testing | Custom random loops | jqwik 1.9.3 | Shrinking, reproducible seeds, JUnit Platform integration |
| Android context in JVM tests | Manual Robolectric setup | `@Config(sdk = [34])` + AndroidX Test core | Standard, maintained |
| Byte assertions | Manual byte loops | AndroidX Truth `assertThat(bytes).isEqualTo(...)` | Readable failures |
| CRS math | Re-derive projections | Existing `Utm`/`Albers` | Already pyproj-anchored; reuse |
| Sidecar content | Hand-written WKT in tests | `ShpAuxiliaryExporter.PRJ_CONTENT`/`PRJ_WGS84` constants | Single source of truth |
| Storage in tests | Real SAF in JVM tests | `MemStorage : GCapStorage` fake or instrumented tests | SAF needs a device |

**Key insight:** The highest-risk untested surface is the *writers* (Pitfall 3 in PITFALLS.md). Verification must target write-then-read, not just parse.

## Runtime State Inventory

Not applicable — Phase 1 is greenfield test authoring + verification; no rename/refactor/migration. (Omit category details.)

## Common Pitfalls

### Pitfall 1: Writer bugs corrupt silently (Pitfall 3)
**What goes wrong:** `buildPointShp/Shx/Dbf`, `buildPolylineShp/Shx`, `buildDbfFields` untested; off-by-one part offset or wrong endianness produces readable-but-wrong files.
**How to avoid:** Round-trip tests for every writer; fuzz with empty/single/multi-part/max-length Name.

### Pitfall 2: DBF/SHX desync and truncated tails (Pitfall 4)
**What goes wrong:** `copyOfRange` OOB on short DBF; `fileLengthWords * 2` overflow.
**How to avoid:** Validate headerLen/recordLen against file size; use `toLong()` for file length; fuzz truncated inputs.

### Pitfall 3: NaN poisoning map centre (Pitfall 5)
**What goes wrong:** Non-finite coords defeat bbox cull and NaN the centre.
**How to avoid:** Drop non-finite at reader and writer boundaries; assert finite in tests.

### Pitfall 4: Relabeling `.prj` (Pitfall 1)
**What goes wrong:** Sidecar rewrite changes CRS; points plot far away.
**How to avoid:** Write sidecars only if missing; byte-identity sentinel in tests.

### Pitfall 5: Partial writes (Pitfall 2)
**What goes wrong:** In-place SAF writes leave truncated files on interruption.
**How to avoid:** DI-04 atomic temp+rename where feasible; at minimum re-read + validate after write; guard `runWrite` callback with `isDestroyed`.

### Pitfall 6: Rotation loses session (Pitfall 7)
**What goes wrong:** Activity recreation discards in-memory state.
**How to avoid:** `configChanges` already declared; add rotation smoke test on both flavors.

### Pitfall 7: Wrong working UTM zone (Pitfall 9)
**What goes wrong:** `firstLayerZone()` string split misses variants/EPSG.
**How to avoid:** Resolve via `Utm.classify(prj).utmZone`; regression test.

### Pitfall 8: Bbox not recomputed after reprojection (Pitfall 10)
**What goes wrong:** Parts and bbox in different CRS → layer renders empty.
**How to avoid:** Recompute bbox from transformed parts; assert in tests.

### Pitfall 9: Case-insensitive storage overwrites (Pitfall 11)
**What goes wrong:** Lowercase sidecar overwrites desktop copy.
**How to avoid:** Preserve lowercase-stem convention; byte-identity sentinel.

### Pitfall 10: Unbounded caches (Pitfall 12)
**What goes wrong:** OOM on large folders.
**How to avoid:** Bound `bytesCache`; clear on close; keep bitmap budget.

## Code Examples

### SHX offset verification (existing pattern)
```kotlin
// Source: ShpPolylineTest.kt
var expectedOffset = 50
for (i in parts.indices) {
    val o = 100 + i * 8
    val offset = be(shx, o)
    val len = be(shx, o + 4)
    assertEquals(expectedOffset, offset, "record $i offset")
    expectedOffset += 4 + len
}
assertEquals(be(shp, 24), expectedOffset)
```

### Fuzz: lying counts must not crash
```kotlin
// Source: ShpParserFuzzTest.kt (existing)
@Test
fun hugePartCountDoesNotOom() {
    val bytes = header + recordWith(numParts = 1_000_000)
    val result = ShpFormat.readShp(bytes, -1e18, -1e18, 1e18, 1e18)
    assertTrue(result.isEmpty() || result.size < 1000)
}
```

### CRS classification variant coverage
```kotlin
// Source: UtmCrsTest.kt pattern
assertEquals(Utm.Crs.UTM_METERS, Utm.classifyCrs("EPSG:32611"))
assertEquals(11, Utm.classify("EPSG:32611").utmZone)
```

## State of the Art

| Old Approach | Current Approach | When Changed | Impact |
|--------------|------------------|--------------|--------|
| Verifying only parsers | Round-trip writers + fuzz | Phase 1 | Catches silent corruption |
| Manual random tests | jqwik property-based | Phase 1 | Shrinking, reproducible seeds |
| JVM-only verification | + on-device smoke on both flavors | Phase 1 | Catches SAF/storage regressions |

**Deprecated/outdated:**
- `androidx.security:security-crypto`: deprecated 1.1.0 (Jul 2025) — not used here.

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|-------|---------|---------------|
| A1 | jqwik 1.9.3 is Java-17 compatible and clause-free | Standard Stack | LOW — cited from research/STACK.md; verify on first build |
| A2 | Robolectric 4.13 runs with AGP 8.5.2 without toolchain bump | Standard Stack | LOW — cited from compat table |
| A3 | Polygon Save Edits is not implemented (no `buildPolygonShp`); polygon writer deferred to Phase 4 (Problem-Layer Healing); Phase 1 ships reader-fidelity test only | Open Questions (RESOLVED) | LOW — scope resolved; no writer added this phase |
| A4 | SAF atomic rename (temp+rename) is feasible across providers | DI-04 | MEDIUM — needs spike; may defer to Phase 3 |
| A5 | On-device smoke can be automated with `ActivityScenario` + test data folder | Validation Architecture | MEDIUM — SAF grant setup in tests may require manual step |
| A6 | Test dependency versions from research/STACK.md are current | Standard Stack | LOW — cited, not registry-verified this session |

## Open Questions (RESOLVED)

1. **Polygon writer missing.** — RESOLVED: Defer `buildPolygonShp` (polygon writer) to Phase 4 (Problem-Layer Healing); it is not currently implemented and polygon Save Edits is not in scope for Phase 1. Phase 1 ships a read-only polygon reader-fidelity test (parse arbitrary polygon files, assert counts/geometry/finite) only. No polygon writer added this phase.
   - What we know: `ShpFormat` has `buildPointShp` and `buildPolylineShp` but no `buildPolygonShp`. SettingsActivity only creates point/line layers. Editing is point-only.
   - What's unclear: (resolved) Phase 1 treats polygon as reader-fidelity only; writer deferred to Phase 4.
   - Recommendation: Treat polygon as reader-fidelity + fuzz in Phase 1; scope `buildPolygonShp` in Phase 4 if polygon Save Edits becomes required.

2. **SAF atomic write feasibility.** — RESOLVED: Spike on `gcap_test` AVD with SAF tree; if unreliable, implement for `FileMapDir` only and document SAF limitation; full atomic strategy in Phase 3 (SEC-02). Findings recorded by AtomicWriteSmokeTest.
   - What we know: `DocumentFile` rename semantics vary by provider; `File` backend supports rename.
   - What's unclear: (resolved) Feasibility recorded by the spike; SAF limitation documented.
   - Recommendation: Spike on `gcap_test` AVD; implement for `FileMapDir` only if SAF unreliable; full strategy in Phase 3.

3. **On-device smoke data setup.** — RESOLVED: Add a small fixture folder under `app/src/androidTest/assets/` and copy to app-private storage in test setup; avoid SAF grant complexity for smoke tests.
   - What we know: Tests need a GPS_MAP folder with sample layers; `samples.dir` property points to `~/GroundCallsCapture511/Groundcalls`.
   - What's unclear: (resolved) Instrumented tests self-provision via assets fixture.
   - Recommendation: Add fixture folder under assets; copy to app-private storage in setup.

4. **Rotation test automation.** — RESOLVED: Use `ActivityScenario.recreate()` plus verification; also manual checklist for field smoke.
   - What we know: `configChanges` declared; `relayout()` manual.
   - What's unclear: (resolved) Rotation trigger via `ActivityScenario.recreate()`; manual checklist retained.
   - Recommendation: Use `ActivityScenario.recreate()` plus `onConfigurationChanged` verification; manual checklist for field smoke.

## Environment Availability

| Dependency | Required By | Available | Version | Fallback |
|------------|------------|-----------|---------|----------|
| JDK | Gradle build | ✓ | 21.0.13 | — |
| Gradle wrapper | Build | ✓ | 8.9 | — |
| Android SDK | Build/tests | ✓ | platforms 28, 34 | — |
| adb | Instrumented tests | ✓ | — | — |
| Emulator (gcap_test) | On-device smoke | ✓ | AVD | — |
| Emulator (bv9800) | On-device smoke | ✓ | AVD | — |
| jqwik | Fuzz tests | ✗ (not yet added) | 1.9.3 | Add to gcap-core deps |
| Robolectric | JVM Android tests | ✗ (not yet added) | 4.13 | Add to app deps |

**Missing dependencies with no fallback:** none (all available or addable via Gradle).
**Missing dependencies with fallback:** none.

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | JUnit 4 (app) / JUnit 5 + jqwik (gcap-core) |
| Config file | `gcap-core/build.gradle.kts` (useJUnitPlatform) ; `app/build.gradle.kts` |
| Quick run command | `./gradlew :gcap-core:test --tests "org.gcap.core.Shp*Test"` |
| Full suite command | `./gradlew test` |

### Phase Requirements → Test Map
| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| DI-01 | Point/line/polygon round-trip counts/geometry/attrs | unit (gcap-core) | `./gradlew :gcap-core:test --tests "org.gcap.core.ShpPointRoundTripTest"` | ❌ Wave 0 |
| DI-01 | Polyline round-trip (exists) | unit | `./gradlew :gcap-core:test --tests "org.gcap.core.ShpPolylineTest"` | ✅ |
| DI-01 | DBF fields round-trip (exists) | unit | `./gradlew :gcap-core:test --tests "org.gcap.core.ShpDbfFieldsTest"` | ✅ |
| DI-02 | WGS84↔UTM sub-metre, zones 7-11 | unit (app) | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.UtmCrsTest"` | ✅ (extend) |
| DI-02 | Albers round-trip | unit (app) | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.AlbersTest"` | ✅ (extend) |
| DI-02 | No `.prj` relabel on MOB | instrumented | `./gradlew :app:connectedStandardDebugAndroidTest --tests "*.MobSmokeTest"` | ❌ Wave 0 |
| DI-03 | Sidecar byte-identity sentinel | unit + instrumented | `./gradlew :gcap-core:test --tests "org.gcap.core.ShpAuxiliaryExporterTest"` + smoke | ❌ Wave 0 |
| DI-04 | Atomic write / partial recovery | unit + instrumented | `./gradlew :app:connectedStandardDebugAndroidTest --tests "*.AtomicWriteSmokeTest"` | ❌ Wave 0 |
| DI-05 | Rotation preserves in-memory edits | instrumented | `./gradlew :app:connectedStandardDebugAndroidTest --tests "*.RotationSmokeTest"` | ❌ Wave 0 |

### Sampling Rate
- **Per task commit:** `./gradlew :gcap-core:test` (fast JVM)
- **Per wave merge:** `./gradlew test` + connected tests on `gcap_test`
- **Phase gate:** Full suite green on both flavors (`standard`, `bv9800`) before `/gsd-verify-work`

### Wave 0 Gaps
- [ ] `gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt` — point writer round-trip
- [ ] `gcap-core/src/test/kotlin/org/gcap/core/ShpWriterFuzzTest.kt` — jqwik property tests
- [ ] `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` — sidecar content/identity
- [ ] `app/src/test/java/org/shppointcap/app/map/CrsClassifyTest.kt` — zone extraction variants
- [ ] `app/src/androidTest/.../SaveEditsSmokeTest.kt`, `MobSmokeTest.kt`, `TrackSmokeTest.kt`, `RotationSmokeTest.kt`
- [ ] Framework install: add jqwik/Robolectric/AndroidX Test deps to Gradle (see Standard Stack)
- [ ] AndroidX Test runner + orchestrator configured in `app/build.gradle.kts`

## Security Domain

### Applicable ASVS Categories

| ASVS Category | Applies | Standard Control |
|---------------|---------|------------------|
| V2 Authentication | no | None (offline, no accounts) |
| V3 Session Management | no | None |
| V4 Access Control | no | SAF grants; no app-level auth |
| V5 Input Validation | yes | Bounds checks in `readShp`/`dbfHeader`; `LayerImport.cleanLayerName`/`cleanDbfField`; fuzz tests |
| V6 Cryptography | no | No secrets; no crypto added in Phase 1 |

### Known Threat Patterns for {stack}

| Pattern | STRIDE | Standard Mitigation |
|---------|--------|---------------------|
| Corrupt/truncated shapefile input | Tampering | Bounds-safe readers + fuzz suite (`ShpParserFuzzTest`) |
| Lying counts (OOM) | Denial of service | Count validation against record length |
| NaN coordinate poisoning | Tampering | Drop non-finite; assert finite in tests |
| Partial write corruption | Tampering | Atomic temp+rename where feasible; re-read validation |
| `.prj` relabeling | Tampering | Write sidecars only if missing; byte-identity sentinel |

## Sources

### Primary (HIGH confidence)
- `.planning/codebase/TESTING.md` — test framework, locations, patterns
- `.planning/codebase/CONCERNS.md` — writer/CRS/sidecar pitfalls
- `.planning/codebase/ARCHITECTURE.md` — module split, storage layer
- `.planning/codebase/CONVENTIONS.md` — code style, naming
- `.planning/research/STACK.md` — Robolectric 4.13, jqwik 1.9.3, AndroidX Test 1.7.0
- `.planning/research/PITFALLS.md` — silent corruption risks
- `gcap-core/src/.../ShpFormat.kt` — writer/reader implementation (read this session)
- `app/src/.../map/Utm.kt` — projection math (read this session)
- `gcap-core/src/.../ShpAuxiliaryExporter.kt` — sidecar writer (read this session)

### Secondary (MEDIUM confidence)
- `.planning/research/SUMMARY.md` — milestone overview

### Tertiary (LOW confidence)
- None.

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH — cited from research/STACK.md (AndroidX/Robolectric/jqwik release notes)
- Architecture: HIGH — derived from codebase map + source read this session
- Pitfalls: HIGH — directly observed in CONCERNS.md/PITFALLS.md and code

**Research date:** 2026-11-20
**Valid until:** 2026-12-20 (30 days for stable stack)
