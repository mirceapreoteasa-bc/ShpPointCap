# Phase 2: Completeness & Accuracy Verification Report - Research

**Researched:** 2026-11-20
**Domain:** Android offline point-collector; shapefile layer validation & reporting
**Confidence:** HIGH

<user_constraints>
## User Constraints (from CONTEXT.md)

### Locked Decisions
- **D-01:** Scan checks all: required fields (Name non-empty/valid length), NaN/invalid coords, out-of-zone, CRS mismatch, single-UTM policy. — **Reversibility:** reversible.
- **D-02:** In-app dialog on demand (button-triggered). Summary of issues per layer; no file export in v1. — **Reversibility:** reversible.
- **D-03:** Warn only. Never blocks save; user decides. — **Reversibility:** reversible.
- **D-04:** BC-specific: validate coords fall within UTM zones 7-11 extents and Albers province bounds; check zone label consistency. — **Reversibility:** reversible.
- **D-05:** Both: JVM unit tests for validation rules + on-device scan button. — **Reversibility:** reversible.

### the agent's Discretion
- Exact dialog layout, severity grouping, tolerance thresholds, and button placement left to planner.

### Deferred Ideas (OUT OF SCOPE)
- Export report to file (future).
- Hard-gate on required fields (future, if crew feedback warrants).
</user_constraints>

<phase_requirements>
## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| CA-01 | Completeness/accuracy report lists missing required fields, NaN/invalid coordinates, wrong zone | Pure `LayerVerification` helper produces per-layer issue list; dialog renders it |
| CA-03 | Coordinate bounds check per layer (within declared CRS extent) | `inspectLayer()` checks each point against CRS-specific BC extents |
| CA-04 | Single-UTM policy enforced per layer; non-UTM layers skipped with toast | CRS classification + mixed-zone detection; OTHER layers flagged/skipped |
</phase_requirements>

## Summary

Phase 2 needs a **pure, JVM-testable validation core** plus a thin **on-device scan button + dialog**. The codebase already has all the building blocks: `ShpFormat` (shape/DBF read), `Utm.classify`/`LayerCrs` (CRS kind + zone), `Albers.params`, and `MapActivity`'s layer-building code that demonstrates the single-UTM skip. The work is to extract those checks into one testable object, wire a scan action to it, and render the result in an `AlertDialog`.

The single most important decision: put **all rule logic in a pure object** (`org.shppointcap.app.map.LayerVerification`) with no Android dependencies, taking raw bytes + prj text as input. That makes the rules JVM-testable (D-05) and keeps the dialog code trivial. The existing test conventions (JUnit 4, no mocking, in-memory bytes via `ShpFormat.build*`) support this directly.

**Primary recommendation:** Add `LayerVerification.kt` to `:app`'s map package; implement `inspectLayer(shpName, visible, prjText, shpBytes, dbfBytes)` returning a `LayerReport`; add a `scan(...)` aggregator; add one function-grid button ("Verify data") calling a worker-thread scan that shows an `AlertDialog` with a `ScrollView`/`TextView`. Add `LayerVerificationTest.kt` covering each rule with byte-built fixtures.

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| Rule logic (required fields, NaN, bounds, zone, single-UTM) | Pure JVM helper (`:app.map`) | `:gcap-core` ShpFormat | Must be unit-testable without Android; reuses shapefile reader |
| CRS classification | Pure JVM helper (`Utm`) | — | Already pure; `LayerCrs` carries zone |
| Scan orchestration (file reads, threading) | Activity (`MapActivity`) | `MapFileDir` | Owns storage + executors; keeps I/O off UI thread |
| Report rendering | Activity (`MapActivity`) | Android AlertDialog | UI concern; warn-only, no blocking |
| Working-zone derivation | Pure helper | Activity | Derived from visible layers only (roadmap SC #4) |

## Standard Stack

No new dependencies. Reuse existing:

### Core
| Library | Version | Purpose | Why Standard |
|---------|---------|---------|--------------|
| Kotlin / Android | (project) | Language + platform | Existing |
| `org.shppointcap.app.map.Utm` | in-repo | CRS classification + zone | Already tested, pure |
| `org.shppointcap.app.map.Albers` | in-repo | Albers param parse | Already tested, pure |
| `org.gcap.core.ShpFormat` | in-repo | Shape/DBF read+write | Existing reader; fuzz-tested |
| JUnit 4 | 4.13.2 | JVM unit tests (`:app`) | Existing test framework |

### Supporting
| Library | Version | Purpose | When to Use |
|---------|---------|---------|-------------|
| `androidx.appcompat.app.AlertDialog` | existing | Report dialog | On-device scan result |
| `android.widget.ScrollView`/`TextView` | platform | Long report text | Dialog body |

**Installation:** none required.

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| Shapefile/DBF parsing | Custom binary reader | `ShpFormat.readShp`/`shpHeader`/`dbfHeader`/`readDbfRows` | Fuzz-tested; bounds-safe |
| CRS kind + zone | String sniffing in the scan | `Utm.classify`/`classifyCrs` | Handles EPSG, variants, central meridian |
| Albers param parse | Regex in scan | `Albers.params` | Already validated |
| Threaded file I/O | Direct calls on UI thread | `layerLoader`/worker `runWrite`-style thread + `runOnUiThread` | Avoids ANR; matches conventions |
| Dialog | Custom activity | `AlertDialog.Builder` + `ScrollView`/`TextView` | Standard, warn-only |

**Key insight:** The scan must never re-implement parsing or CRS logic; it should only orchestrate reads and format results. Keeping rules in a pure helper is what makes D-05's JVM tests possible.

## Architecture Patterns

### Recommended Project Structure
```
app/src/main/java/org/shppointcap/app/map/
├── ... existing ...
└── LayerVerification.kt   # NEW: pure rule engine + report data classes

app/src/test/java/org/shppointcap/app/map/
├── ... existing ...
└── LayerVerificationTest.kt  # NEW: JVM tests for rules
```

### Pattern 1: Pure verifier object
**What:** An `object LayerVerification` with data classes `Issue`, `LayerReport`, `ScanReport` and pure functions `inspectLayer(...)` and `scan(layers)`. Inputs are raw bytes + prj text; no Android/IO.

**When to use:** All rule evaluation, so it is JVM-testable.

**Example:**
```kotlin
// Source: in-repo convention (LayerStyle object pattern)
package org.shppointcap.app.map

object LayerVerification {
    data class Issue(val code: String, val message: String, val count: Int = 1)
    data class LayerReport(
        val name: String,
        val visible: Boolean,
        val crsKind: Utm.Crs,
        val utmZone: Int,
        val recordCount: Int,
        val issues: List<Issue>,
    ) { val ok: Boolean get() = issues.isEmpty() }

    data class ScanReport(val layers: List<LayerReport>, val workingZone: Int?)

    data class LayerInput(
        val name: String,
        val visible: Boolean,
        val prjText: String?,
        val shpBytes: ByteArray?,
        val dbfBytes: ByteArray?,
    )

    fun inspectLayer(name: String, visible: Boolean, prjText: String?, shpBytes: ByteArray?, dbfBytes: ByteArray?): LayerReport {
        val crs = Utm.classify(prjText)
        val issues = mutableListOf<Issue>()
        if (crs.kind == Utm.Crs.OTHER) issues += Issue("crs", "Unrecognized CRS (not UTM/WGS84/Albers)")
        if (prjText.isNullOrBlank()) issues += Issue("prj", "Missing .prj; assumed zone ${crs.utmZone}")
        if (crs.kind == Utm.Crs.UTM_METERS && crs.utmZone !in 7..11)
            issues += Issue("zone", "UTM zone ${crs.utmZone} outside BC (7-11)")
        // ... required fields, NaN, bounds, single-UTM, record-count mismatch ...
        return LayerReport(name, visible, crs.kind, crs.utmZone, recordCount, issues)
    }

    fun scan(layers: List<LayerInput>): ScanReport {
        val reports = layers.map { inspectLayer(it.name, it.visible, it.prjText, it.shpBytes, it.dbfBytes) }
        val visibleUtmZones = reports.filter { it.visible && it.crsKind == Utm.Crs.UTM_METERS }.map { it.utmZone }
        val workingZone = visibleUtmZones.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            ?: reports.firstOrNull { it.visible }?.utmZone
        return ScanReport(reports, workingZone)
    }
}
```

### Pattern 2: On-device scan (worker thread)
**What:** `MapActivity` collects `.shp` files + prj + dbf bytes via `mapDir`, builds `LayerInput`s, runs `LayerVerification.scan` on a worker thread, then shows an `AlertDialog` on the UI thread.

**When to use:** Button action; never block UI.

**Example:**
```kotlin
private fun runVerificationScan() {
    if (!mapStarted) { Toast.makeText(this, "Start_MAP first", Toast.LENGTH_SHORT).show(); return }
    Thread {
        val inputs = try {
            val files = mapDir.listFiles().filter { it.endsWith(".shp", true) }
            val specs = loadSpecs()
            val match = LayerStyle.match(files, specs)
            match.ordered.map { e ->
                val shpBytes = mapDir.readFile(e.file)
                val dbfName = listFileFor(e.file, ".dbf")
                val dbfBytes = dbfName?.let { mapDir.readFile(it) }
                val prj = prjFor(e.file)
                LayerVerification.LayerInput(stem(e.file), e.spec?.visible != false, prj, shpBytes, dbfBytes)
            }
        } catch (ex: Exception) { emptyList() }
        val report = LayerVerification.scan(inputs)
        runOnUiThread { showVerificationDialog(report) }
    }.start()
}
```

### Pattern 3: Dialog formatting
**What:** Build a plain-text report: header with pass/fail counts, then per-layer section with issues (or "OK"). Wrap in `ScrollView`+`TextView`.

**When to use:** D-02 requires summary per layer; no file export.

## Validation Rules (concrete)

Define these as constants/thresholds in `LayerVerification` (agent's discretion, documented here):

| Rule | Applies to | Fail condition | Count |
|------|-----------|----------------|-------|
| Required field Name | DBF | blank OR length > 15 | records |
| NaN/invalid coords | all shapes | any non-finite x/y | points |
| UTM bounds | UTM layers | easting not in [100000,900000] OR northing not in [5000000,7000000] | points |
| WGS84 bounds | WGS84 layers | lon not in [-140,-114] OR lat not in [48,60] OR non-finite | points |
| Albers bounds | Albers layers | x not in [0,2000000] OR y not in [0,2000000] | points |
| CRS unrecognized | all | `Utm.Crs.OTHER` | layer |
| Missing .prj | all | prj text blank | layer |
| Zone outside BC | UTM | `utmZone !in 7..11` | layer |
| CRS/coord mismatch | UTM | any point with `|x|<180` or `|y|<90` (looks like degrees) | points |
| Single-UTM mixed | WGS84 | distinct `meridianZone(lon)` > 1 | layer |
| Record-count mismatch | all | `shpHeader.recordCount != dbf row count` | layer |

**Tolerance thresholds** above are generous defaults; planner may tune. Note: BC UTM northing range [5,000,000,7,000,000] covers lat ~48-60 across zones 7-11; easting [100,000,900,000] is the standard valid UTM band. Albers range [0,2,000,000] covers the BC Albers envelope. These are `[ASSUMED]` pending crew feedback; tests should use clearly in/out values.

## Common Pitfalls

### Pitfall 1: Re-implementing parsing in the scan
**What goes wrong:** Duplicated binary reads drift from `ShpFormat`; tests pass but device fails.
**How to avoid:** Scan calls `ShpFormat` only; rules operate on its output.

### Pitfall 2: Reading files on the UI thread
**What goes wrong:** ANR on slow SAF storage.
**How to avoid:** Run scan on a worker thread; show dialog via `runOnUiThread`.

### Pitfall 3: NaN point shapes not counted
**What goes wrong:** `ShpFormat.readShp` drops NaN vertices in polylines/polygons but keeps NaN point records; missing counts.
**How to avoid:** Inspect raw shape coords in `inspectLayer`; count any non-finite point. For point shapes, check `shape.parts` first coord.

### Pitfall 4: Zone label consistency
**What goes wrong:** `.prj` zone disagrees with file name or coordinates; report misses it.
**How to avoid:** Always use `Utm.classify(prjText).utmZone`, not filename parsing; flag zones outside 7-11.

### Pitfall 5: Warn-only must not block
**What goes wrong:** Accidentally gating save on report.
**How to avoid:** Report dialog has no save/cancel side effects; D-03 enforced in code review.

## Code Examples

### Required-field + NaN counting (illustrative)
```kotlin
// Count Name issues
val nameIdx = dbfHeader?.fields?.indexOfFirst { it.name.equals("Name", ignoreCase = true) } ?: -1
if (nameIdx < 0) issues += Issue("name-field", "Missing required field 'Name'")
else {
    val missing = dbfRows.count { it.values.getOrNull(nameIdx).orEmpty().isBlank() }
    val tooLong = dbfRows.count { (it.values.getOrNull(nameIdx).orEmpty().length) > 15 }
    if (missing > 0) issues += Issue("name-missing", "Missing Name", missing)
    if (tooLong > 0) issues += Issue("name-long", "Name longer than 15 chars", tooLong)
}
// NaN/invalid coords
var nanPts = 0
for (s in shapes) for (part in s.parts) for (pt in part)
    if (!pt[0].isFinite() || !pt[1].isFinite()) nanPts++
if (nanPts > 0) issues += Issue("nan", "NaN/invalid coordinates", nanPts)
```

### JVM test sketch (JUnit 4)
```kotlin
// Source: existing test conventions (ShpPointRoundTripTest style)
class LayerVerificationTest {
    @Test
    fun detectsMissingNameAndNan() {
        val shp = ShpFormat.buildPointShp(listOf(doubleArrayOf(Double.NaN, 1.0), doubleArrayOf(100.0, 200.0)))
        val dbf = ShpFormat.buildDbfFields(listOf("Name" to 15), listOf(listOf(""), listOf("OK")))
        val report = LayerVerification.inspectLayer("t.shp", true, "EPSG:32610", shp, dbf)
        assertTrue(report.issues.any { it.code == "nan" })
        assertTrue(report.issues.any { it.code == "name-missing" })
    }
}
```

## Environment Availability

| Dependency | Required By | Available | Version | Fallback |
|------------|------------|-----------|---------|----------|
| Gradle / Android SDK | build + tests | ✓ | (project) | — |
| JUnit 4 (`:app`) | JVM tests | ✓ | 4.13.2 | — |
| On-device (emulator/device) | scan button smoke | ? | — | manual |

**Missing dependencies with no fallback:** none identified for compile/test. On-device smoke requires a device/emulator (manual).

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | JUnit 4.13.2 (`:app`), JUnit 5 (`:gcap-core`) |
| Config file | none (AGP defaults) |
| Quick run command | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.LayerVerificationTest"` |
| Full suite command | `./gradlew :app:testStandardDebugUnitTest` |

### Phase Requirements → Test Map
| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| CA-01 | Missing Name, NaN coords, wrong zone reported | unit | `./gradlew :app:testStandardDebugUnitTest --tests "...LayerVerificationTest"` | ❌ Wave 0 |
| CA-03 | Out-of-bounds coords flagged per CRS | unit | same | ❌ Wave 0 |
| CA-04 | Non-UTM layer flagged; mixed zones detected | unit | same | ❌ Wave 0 |

### Sampling Rate
- **Per task commit:** `./gradlew :app:testStandardDebugUnitTest`
- **Per wave merge:** `./gradlew test`
- **Phase gate:** Full suite green before `/gsd-verify-work`

### Wave 0 Gaps
- [ ] `app/src/test/java/org/shppointcap/app/map/LayerVerificationTest.kt` — covers CA-01/CA-03/CA-04
- [ ] `LayerVerification.kt` implementation in `app/src/main/java/org/shppointcap/app/map/`

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|-------|---------|---------------|
| A1 | BC UTM northing range [5,000,000,7,000,000] and easting [100,000,900,000] | Validation Rules | May flag valid edge layers; thresholds are agent's discretion |
| A2 | BC WGS84 subset lon [-140,-114], lat [48,60] | Validation Rules | May flag legitimate out-of-province reference layers |
| A3 | Albers valid envelope [0,2,000,000] both axes | Validation Rules | May be too loose/tight for some layers |
| A4 | Name field is the only required field | Validation Rules | If other required fields exist, report incomplete |
| A5 | Non-UTM (OTHER) layers should be flagged in report, not silently skipped | Architecture | Phase 4 also handles healing; overlap possible |

## Open Questions (RESOLVED)

1. **Should the scan button replace an existing grid button or expand the grid?**
   - What we know: grid is fixed 6×4 (24 buttons).
   - What's unclear: available slot / UX preference.
   - Recommendation: planner decides; could add a 7th row or reuse "Settings" submenu. Flag for user.

2. **Exact BC extent constants**
   - What we know: context asks BC-specific bounds; no authoritative bounds in repo.
   - What's unclear: precise province envelope.
   - Recommendation: use generous constants above; tune with crew feedback.

3. **Should record-count mismatch (shp vs dbf) be included?**
   - What we know: useful for detecting corrupt layers (Phase 4).
   - Recommendation: include as informational issue; not a hard gate (D-03).

## Sources

### Primary (HIGH confidence)
- In-repo `Utm.kt` — `classify`, `LayerCrs`, `Crs` (read this session)
- In-repo `ShpFormat.kt` — `Shape`, `ShpInfo`, `Dbf`, `readShp`, `shpHeader`, `dbfHeader`, `readDbfRows`, build helpers (read this session)
- In-repo `LayerStyle.kt` — `match`, `LayerSpec`, `Settings`, `resolveWorkingZone` (read this session)
- In-repo `MapActivity.kt` — layer build, single-UTM skip, function grid (read this session)

### Secondary (MEDIUM confidence)
- `.planning/codebase/TESTING.md`, `CONVENTIONS.md`, `ARCHITECTURE.md`, `CONCERNS.md`
- `.planning/research/FEATURES.md`, `PITFALLS.md`

### Tertiary (LOW confidence)
- None.

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH - all in-repo, no new deps
- Architecture: HIGH - follows existing pure-helper + activity pattern
- Pitfalls: MEDIUM - thresholds are assumed (A1-A3)

**Research date:** 2026-11-20
**Valid until:** 2026-12-20 (stable domain)
