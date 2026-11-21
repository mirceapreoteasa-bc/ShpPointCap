# Phase 4: Problem-Layer Healing - Research

**Researched:** 2026-11-20
**Domain:** Android offline point-collector; detect and repair broken legacy shapefile layers (sidecars, CRS, spec rows, mixed-case stems, unreadable files)
**Confidence:** HIGH

<user_constraints>
## User Constraints (from CONTEXT.md)

### Locked Decisions
- **D-01:** Detect all: missing sidecars, unrecognized CRS, duplicate spec rows, unreadable files. — **Reversibility:** reversible.
- **D-02:** One-tap per issue; user confirms each fix. Safe fixes only (write-if-missing, drop duplicate rows). — **Reversibility:** costly — modifies project.json rows.
- **D-03:** Heal command on Settings page (already planned as Settings command). — **Reversibility:** reversible.

### the agent's Discretion
- Exact dialog wording, ordering, and which fixes are offered left to planner.

### Deferred Ideas (OUT OF SCOPE)
- Polygon writer (buildPolygonShp) — deferred from Phase 1; could land here or later.
</user_constraints>

<phase_requirements>
## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| HL-01 | Detect missing sidecars and offer one-tap write-if-missing (`ShpAuxiliaryExporter`) | Extend `ShpAuxiliaryExporter.writeCrsSidecars` to be write-if-missing for both `.prj` and `.cpg`; Activity offers per-layer "Write sidecars" with confirmation |
| HL-02 | Detect unrecognized CRS and report (never relabel) | Reuse `Utm.classify`/`classifyCrs`; report `Crs.OTHER` layers as guidance-only, no write |
| HL-03 | Detect duplicate spec rows and self-heal on Save | Add `LayerStyle.dedupeSpecs`; apply in `docWithLayers` and `reconcile`; one-tap project rewrite |
| HL-04 | Detect unreadable files and report per layer | Reuse `ShpFormat.shpHeader` null/short checks; report-only, no repair |
</phase_requirements>

## Summary

Phase 4 is a **repair layer on top of the Phase 2 scan**, not a new data path. Almost all detection already exists in two places: `SettingsActivity.buildVerifyReport()` (sidecars, header, CRS, project match) and `LayerVerification.inspectLayer()` (CRS kind, bounds, NaN, required fields). What is missing is (a) **actionable, per-issue repair**, (b) **detection of the two extra problem classes the roadmap adds** (mixed-case stems, duplicate spec rows), and (c) **self-healing of duplicate rows on Save**.

The safe repairs are narrow and must stay narrow: **write missing `.prj`/`.cpg` only** (never overwrite an existing `.prj`), **drop duplicate spec rows** (first occurrence wins), and **rename mixed-case stems to lowercase via a two-step rename** (required because Android's emulated storage is case-insensitive). Unrecognized CRS, missing `.shx`/`.dbf`, unreadable headers, and MULTIPOINT layers are **report-only** — they cannot be repaired without inventing data, and inventing data is exactly what this milestone forbids.

**Primary recommendation:** Keep all detection in a pure, JVM-testable helper (`LayerHealing` in `:app.map`, mirroring `LayerVerification`), extend `ShpAuxiliaryExporter.writeCrsSidecars` to be write-if-missing for both sidecars, add `LayerStyle.dedupeSpecs`, add `renameFile` to `MapFileDir`, and add a "Heal layers" command to `SettingsActivity` that renders a scrollable list of issue rows, each with its own confirm-then-fix action. Document MULTIPOINT as unsupported (convert on desktop).

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| Problem detection (sidecars, header, CRS, stem case, duplicate rows) | Pure JVM helper (`:app.map`) | `:gcap-core` ShpFormat | Must be unit-testable without Android; reuses existing parsers |
| CRS classification | Pure JVM helper (`Utm`) | — | Already pure; `LayerCrs` carries zone |
| Safe repair: write missing sidecars | `ShpAuxiliaryExporter` (`:gcap-core`) | `MapFileDir` | Existing write-if-missing helper; storage-agnostic |
| Safe repair: dedupe spec rows | `LayerStyle` (`:app.map`) | `CollectorApp` storage | Pure transform; persisted via existing project write |
| Safe repair: case-normalize stems | Activity (`SettingsActivity`) | `MapFileDir.renameFile` | Needs storage-specific rename; two-step to defeat case-insensitive FS |
| Scan orchestration (file reads, threading) | Activity (`SettingsActivity`) | `MapFileDir` | Owns storage + worker thread; keeps I/O off UI thread |
| Report / per-issue UI | Activity (`SettingsActivity`) | Android AlertDialog + ScrollView | UI concern; one confirm per fix |
| Edit-session guard | `MapActivity` ↔ `CollectorApp` flag | — | Healing must not race an unsaved editable layer |

## Standard Stack

No new dependencies. Reuse existing:

### Core
| Library | Version | Purpose | Why Standard |
|---------|---------|---------|--------------|
| Kotlin / Android | project | Language + platform | Existing |
| `org.shppointcap.app.map.LayerVerification` | in-repo | CRS/header/NaN/bounds rules | Already tested, pure |
| `org.shppointcap.app.map.Utm` | in-repo | CRS classification + zone | Already tested, pure |
| `org.gcap.core.ShpFormat` | in-repo | Shape/DBF read + header probe | Fuzz-tested, bounds-safe |
| `org.gcap.core.ShpAuxiliaryExporter` | in-repo | Write-if-missing sidecars | Existing; never relabels `.prj` |
| `org.shppointcap.app.map.LayerStyle` | in-repo | Project parse/dedupe/reconcile | Existing fuzzy matcher |

### Supporting
| Library | Version | Purpose | When to Use |
|---------|---------|---------|-------------|
| `androidx.appcompat.app.AlertDialog` | existing | Per-issue confirmation | Confirm each fix (D-02) |
| `android.widget.ScrollView` / `LinearLayout` | platform | Scrollable issue list with per-row Fix buttons | One-tap per issue from Settings |
| JUnit 4 | 4.13.2 | JVM unit tests (`:app`) | Detection rules |

**Installation:** none required.

## Package Legitimacy Audit

No external packages are introduced in this phase. All repairs reuse in-repo helpers (`ShpAuxiliaryExporter`, `LayerStyle`, `MapFileDir`). **Disposition: N/A — no installs.**

## Architecture Patterns

### Recommended Project Structure
```
app/src/main/java/org/shppointcap/app/map/
├── ... existing ...
├── LayerVerification.kt        # existing: content rules
└── LayerHealing.kt            # NEW: pure problem-layer scanner (sidecars, stem case, duplicate rows, MULTIPOINT)

app/src/test/java/org/shppointcap/app/map/
├── ... existing ...
└── LayerHealingTest.kt         # NEW: JVM detection tests

gcap-core/src/main/kotlin/org/gcap/core/
└── ShpAuxiliaryExporter.kt    # MODIFIED: write-if-missing for both .prj and .cpg
```

### Pattern 1: Pure problem-layer scanner (mirrors `LayerVerification`)
**What:** An `object LayerHealing` with data classes `Issue`, `LayerHealth`, `Report` and a pure `scan(folderFiles, projectText)` that takes a description of what is on disk plus the project text. No Android/IO. Inputs are built by the Activity from `MapFileDir` reads.

**When to use:** All detection, so rules are JVM-testable (matches D-05 style from Phase 2).

**Example:**
```kotlin
// Source: in-repo convention (LayerStyle/LayerVerification object pattern)
package org.shppointcap.app.map

object LayerHealing {
    enum class FixKind { WRITE_SIDECARS, DEDUPE_ROWS, NORMALIZE_STEM_CASE }
    data class Issue(
        val code: String,
        val message: String,
        val fixable: Boolean,
        val fix: FixKind? = null,
        val target: String? = null, // stem or row name
    )
    data class LayerHealth(val name: String, val issues: List<Issue>)
    data class Report(val layers: List<LayerHealth>, val projectIssues: List<Issue>)

    data class FileSet(
        val shpName: String,               // as stored, e.g. "Ground_Call.shp"
        val presentSidecars: Set<String>,   // lowercased exts present for this stem
        val headerBytes: ByteArray?,
        val prjText: String?,
    )

    fun scan(files: List<FileSet>, projectText: String?): Report {
        val layers = files.map { fs ->
            val issues = mutableListOf<Issue>()
            val stem = LayerImport.stemOf(fs.shpName)
            // Missing sidecars (write-if-missing only for .prj/.cpg).
            for (ext in listOf("shx", "dbf", "prj", "cpg")) {
                if (ext !in fs.presentSidecars) {
                    val fixable = ext in setOf("prj", "cpg")
                    issues += Issue(
                        code = "sidecar-missing-$ext",
                        message = "Missing .$ext sidecar",
                        fixable = fixable,
                        fix = if (fixable) FixKind.WRITE_SIDECARS else null,
                        target = stem,
                    )
                }
            }
            // Unreadable header.
            val info = fs.headerBytes?.let { ShpFormat.shpHeader(it) }
            if (fs.headerBytes == null || fs.headerBytes.size < 100 || info == null) {
                issues += Issue("unreadable", "Unreadable or invalid .shp header", false, target = stem)
            }
            // Unrecognized CRS (report only).
            val crs = Utm.classify(fs.prjText)
            if (crs.kind == Utm.Crs.OTHER) {
                issues += Issue("crs-unknown", "Unrecognized CRS — will be skipped; fix .prj manually", false, target = stem)
            }
            // MULTIPOINT unsupported (decided: report only).
            if (info?.shapeType == ShpFormat.TYPE_MULTIPOINT ||
                info?.shapeType == ShpFormat.TYPE_MULTIPOINTZ) {
                issues += Issue("multipoint-unsupported", "MULTIPOINT (type ${info.shapeType}) not supported — convert to POINT on desktop", false, target = stem)
            }
            // Mixed-case stem (fixable via two-step rename).
            if (stem != stem.lowercase()) {
                issues += Issue("stem-mixed-case", "Mixed-case stem '$stem' — should be lowercase", true, FixKind.NORMALIZE_STEM_CASE, stem)
            }
            LayerHealth(fs.shpName, issues)
        }
        // Duplicate spec rows (project-level, fixable).
        val projectIssues = mutableListOf<Issue>()
        val names = try { LayerStyle.parseProject(projectText ?: "{}").map { it.name } } catch (e: Exception) emptyList()
        val dupes = names.groupingBy { it.lowercase() }.eachCount().filter { it.value > 1 }
        for ((n, c) in dupes) {
            projectIssues += Issue("duplicate-spec-row", "Duplicate spec row '$n' ($c copies) — keeping first", true, FixKind.DEDUPE_ROWS, n)
        }
        return Report(layers, projectIssues)
    }
}
```

### Pattern 2: Per-issue repair dialog on Settings
**What:** `SettingsActivity` gains a "Heal layers" command (beside "Verify layers"). It runs `LayerHealing.scan` on a worker thread (building `FileSet`s from `mapDir` reads), then shows a scrollable dialog: one row per issue with a "Fix" button for fixable issues. Tapping Fix shows an `AlertDialog` confirmation, then runs that single repair on a worker thread and reports success/failure.

**When to use:** D-02 (one-tap per issue, confirm each) and D-03 (Settings command host).

**Why a custom list instead of one AlertDialog:** `AlertDialog` supports only a few buttons; one-tap-per-issue needs N actions. A vertical `LinearLayout` inside a `ScrollView`, each row = `TextView` + `Button`, is the simplest faithful implementation and matches the existing programmatic UI style.

### Pattern 3: Self-heal duplicate rows on Save
**What:** Add `LayerStyle.dedupeSpecs(specs): List<LayerSpec>` (first occurrence per case-insensitive name) and call it inside `docWithLayers` and `reconcile` before serializing. Any Save or reconcile then drops duplicates automatically, so the project file converges even without running Heal.

**When to use:** HL-03 "self-heal on Save".

**Example:**
```kotlin
// Source: in-repo LayerStyle.kt (docWithLayers/reconcile)
fun dedupeSpecs(specs: List<LayerSpec>): List<LayerSpec> {
    val seen = mutableSetOf<String>()
    return specs.filter { seen.add(it.name.trim().lowercase()) }
}
```
Call site: in `docWithLayers`, `root.put("layers", layersJson(dedupeSpecs(specs)))`; in `reconcile`, dedupe `existing` before filtering.

### Pattern 4: Two-step case normalization (mixed-case stems)
**What:** Android emulated storage is case-insensitive, so `renameTo(lowercase)` is a no-op when only case differs. Force it through a temporary name: `Foo.shp` -> `foo.shp.__tmp__` -> `foo.shp`, repeating for every sidecar sharing the stem.

**When to use:** Mixed-case stem repair (roadmap SC #3).

**Requires:** a `renameFile(old, new): Boolean` on `MapFileDir` (not present today). Implement via `DocumentFile.renameTo` (SAF) / `File.renameTo` (plain dir), plus cache invalidation.

**Guard:** if the lowercase target already exists, report a conflict and do not rename (manual resolution).

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| Sidecar write-if-missing | Custom `.prj`/`.cpg` writer | `ShpAuxiliaryExporter.writeCrsSidecars` | Already tested; never relabels existing `.prj` |
| CRS classification | String sniffing in heal code | `Utm.classify` / `classifyCrs` | Handles EPSG, variants, central meridian, Albers |
| Shapefile header probe | Custom binary reader | `ShpFormat.shpHeader` | Fuzz-tested, bounds-safe |
| Duplicate-row detection | Ad-hoc string matching | `LayerStyle.parseProject` + groupBy name | Reuses hardened parser (optStr/optNum null handling) |
| Case-insensitive rename | Single `renameTo` | Two-step rename through temp name | Defeats case-insensitive filesystem |
| Threaded file I/O | Direct calls on UI thread | Worker `Thread` + `runOnUiThread` | Matches existing convention; avoids ANR |

**Key insight:** Healing must never re-implement parsing or CRS logic, and must never invent data. Every repair is either (a) writing a file that is provably absent, (b) removing a redundant spec row, or (c) renaming a stem. Anything else is a report.

## Common Pitfalls

### Pitfall 1: Overwriting an existing `.prj` while "healing"
**What goes wrong:** A missing-sidecar repair that always writes `.prj` clobbers a user's WGS84/Albers label with the zone-10 default.
**Why it happens:** `writeCrsSidecars` writes `.prj` only if absent today, but `.cpg` is written unconditionally.
**How to avoid:** Make both writes check-then-write; add a regression test (`sidecarChangedDetected` already guards `.prj`).

### Pitfall 2: Case-insensitive rename no-op
**What goes wrong:** `Foo.shp` -> `foo.shp` succeeds but leaves the old casing on emulated storage.
**Why it happens:** Android storage folds case.
**How to avoid:** Two-step rename through a temp name; verify result by listing.

### Pitfall 3: Healing while edits are in flight
**What goes wrong:** Settings rewrites `project.json` while `MapActivity` holds unsaved edits; on next Save the old rows return or settings are lost.
**Why it happens:** No edit-session coordination between activities.
**How to avoid:** Add a `CollectorApp.editingActive` flag (set true on Edit, false on Save/Close) and refuse or defer healing when set; otherwise document "heal with the map closed."

### Pitfall 4: Dropping the wrong duplicate row
**What goes wrong:** Dedupe keeps a later, empty row and discards the styled first row.
**Why it happens:** `distinctBy` keeps first by input order; if project.json order changed, styles move.
**How to avoid:** Keep the first occurrence in file order (matches `LayerStyle.match` "first row wins" semantics); add a test mirroring `duplicateSpecRowsDoNotDuplicateFiles`.

### Pitfall 5: Reporting MULTIPOINT as fixable
**What goes wrong:** Healing promises a repair it cannot perform (no MULTIPOINT reader/writer).
**Why it happens:** Roadmap mentions handling; easy to over-scope.
**How to avoid:** Report as unsupported with desktop-conversion guidance; document the decision (see Open Questions).

### Pitfall 6: Partial rename across sidecars
**What goes wrong:** `.shp` renamed but `.dbf` left mixed-case; layer becomes unreadable.
**Why it happens:** Rename loop skips an extension.
**How to avoid:** Rename every sidecar sharing the stem in one atomic-ish pass; verify all present before reporting success; on failure, leave a clear per-file status.

## Code Examples

### Write-if-missing sidecars (fixed)
```kotlin
// Source: gcap-core/.../ShpAuxiliaryExporter.kt (modified)
fun writeCrsSidecars(storage, baseNameWithoutExt, prjContent): Boolean {
    val prjPath = "GPS_MAP/$baseNameWithoutExt.prj"
    val prjOk = if (storage.readBytes(prjPath) != null) true
        else storage.writeSubFolderBytes("GPS_MAP", "$baseNameWithoutExt.prj", prjContent.toByteArray(Charsets.US_ASCII))
    val cpgPath = "GPS_MAP/$baseNameWithoutExt.cpg"
    val cpgOk = if (storage.readBytes(cpgPath) != null) true
        else storage.writeSubFolderBytes("GPS_MAP", "$baseNameWithoutExt.cpg", CPG_CONTENT.toByteArray(Charsets.US_ASCII))
    return prjOk && cpgOk
}
```

### Heal scan orchestration (Activity)
```kotlin
// Source: in-repo SettingsActivity pattern (verifyLayers)
private fun healLayers() {
    Thread {
        val files = mapDir.listFiles().filter { it.endsWith(".shp", true) }
        val sidecarsByStem = files.map { f ->
            val stem = LayerImport.stemOf(f).lowercase()
            val present = mapDir.listFiles().filter { LayerImport.stemOf(it).lowercase() == stem }
                .map { it.substringAfterLast('.').lowercase() }.toSet()
            LayerHealing.FileSet(f, present, mapDir.readHeader(f, 100), readPrj(f))
        }
        val report = LayerHealing.scan(sidecarsByStem, projectDocText())
        runOnUiThread { showHealDialog(report) }
    }.start()
}
```

### Two-step rename
```kotlin
// Source: new MapFileDir.renameFile contract
fun normalizeStemCase(dir: MapFileDir, stem: String): Boolean {
    val targets = dir.listFiles().filter { LayerImport.stemOf(it).equals(stem, true) }
    val lower = stem.lowercase()
    // conflict guard
    if (targets.any { LayerImport.stemOf(it) == lower && LayerImport.stemOf(it) != stem }) return false
    for (name in targets) {
        val ext = name.substringAfterLast('.')
        val tmp = "$lower.$ext.__tmp__"
        if (!dir.renameFile(name, tmp)) return false
        if (!dir.renameFile(tmp, "$lower.$ext")) return false
    }
    return true
}
```

## State of the Art

| Old Approach | Current Approach | When Changed | Impact |
|--------------|------------------|--------------|--------|
| Read-only "Verify layers" report | Per-issue healing with confirmation | Phase 4 | Field recovery without manual file edits |
| Duplicate rows multiply on every Save | First-row-wins in `match()` + dedupe on Save | Phase 1 fix + Phase 4 | Self-healing project file |
| Mixed-case stems silently collide | Two-step case normalization | Phase 4 | Avoids overwriting desktop copies |

**Deprecated/outdated:**
- Writing `.cpg` unconditionally in `writeCrsSidecars` — replaced by write-if-missing.

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|-------|---------|---------------|
| A1 | Missing `.prj` repair writes zone 10 (`PRJ_CONTENT` default, `Utm.ASSUMED_ZONE = 10`) | Architecture Patterns | Could mis-label a layer in another zone; offered only with confirmation and reported as assumed |
| A2 | `.shx`/`.dbf` missing sidecars are report-only (no rebuild) | Don't Hand-Roll | If crew expects auto-rebuild of `.shx`, scope grows; `.shx` rebuild is a small pure helper if needed |
| A3 | MULTIPOINT stays unsupported; healing reports conversion guidance only | Common Pitfalls | If MULTIPOINT support is required, add reader (and possibly writer) — out of Phase 4 scope |
| A4 | Heal runs with the map closed / no active edit session | Common Pitfalls | If healing must run while map is open, add edit-session guard (`CollectorApp.editingActive`) |
| A5 | First occurrence wins when deduping spec rows | Architecture Patterns | Could discard a preferred later row if file order changed unexpectedly |

## Open Questions

1. **MULTIPOINT handling (roadmap SC #4)** — *Recommended decision:* keep unsupported and report "convert to POINT on desktop" (no reader/writer in v1). Rationale: Phase 1 explicitly deferred polygon writer; adding MULTIPOINT reader+writer here would expand scope and risk. Document in VERIFICATION.md.
2. **Missing `.prj` zone selection** — zone 10 default vs. a small picker. *Recommendation:* default to zone 10 with the assumed-zone wording and let the user relabel manually if wrong (never auto-guess from coordinates).
3. **Edit-session guard** — whether `MapActivity` exposes an editing flag. *Recommendation:* add `CollectorApp.editingActive` (set on Edit, cleared on Save/Close) and gate Heal on it; if unset, require map closed.
4. **Heal entry point placement** — new "Heal layers" button vs. extending "Verify layers". *Recommendation:* separate button so Verify stays read-only and Heal stays action-oriented.

## Environment Availability

| Dependency | Required By | Available | Version | Fallback |
|------------|------------|-----------|---------|----------|
| Gradle / Android SDK | build + tests | ✓ | project | — |
| JUnit 4 (`:app`) | JVM tests | ✓ | 4.13.2 | — |
| On-device (emulator/device) | Heal button smoke | ? | — | manual |

**Missing dependencies with no fallback:** none identified for compile/test. On-device smoke requires a device/emulator (manual).

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | JUnit 4.13.2 (`:app`), JUnit 5 (`:gcap-core`) |
| Config file | none (AGP defaults) |
| Quick run command | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.LayerHealingTest"` |
| Full suite command | `./gradlew :app:testStandardDebugUnitTest` |

### Phase Requirements → Test Map
| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| HL-01 | Missing `.prj`/`.cpg` detected; write-if-missing creates only missing; existing `.prj` unchanged | unit | `./gradlew :app:testStandardDebugUnitTest --tests "...LayerHealingTest"` + `:gcap-core` `ShpAuxiliaryExporterTest` | ❌ Wave 0 |
| HL-02 | `Crs.OTHER` layer reported; no write attempted | unit | same | ❌ Wave 0 |
| HL-03 | Duplicate spec rows detected; `dedupeSpecs` keeps first; self-heals on Save | unit | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.LayerStyleTest"` | ❌ Wave 0 |
| HL-04 | Unreadable header (null/short/invalid) reported per layer | unit | `./gradlew :app:testStandardDebugUnitTest --tests "...LayerHealingTest"` | ❌ Wave 0 |

### Sampling Rate
- **Per task commit:** `./gradlew :app:testStandardDebugUnitTest`
- **Per wave merge:** `./gradlew test`
- **Phase gate:** Full suite green before `/gsd-verify-work`

### Wave 0 Gaps
- [ ] `app/src/test/java/org/shppointcap/app/map/LayerHealingTest.kt` — covers HL-01/HL-02/HL-04 (sidecars, CRS, unreadable, mixed-case, MULTIPOINT)
- [ ] `app/src/main/java/org/shppointcap/app/map/LayerHealing.kt` — pure scanner
- [ ] Update `gcap-core/.../ShpAuxiliaryExporter.kt` — write-if-missing `.cpg`
- [ ] Update `app/.../map/LayerStyle.kt` — `dedupeSpecs`, apply in `docWithLayers`/`reconcile`
- [ ] Update `app/.../map/SafMapDir.kt` and `FileMapDir` — add `renameFile`
- [ ] `SettingsActivity` — add "Heal layers" command + dialog

## Security Domain

Required (security_enforcement: true). ASVS Level 1.

### Applicable ASVS Categories

| ASVS Category | Applies | Standard Control |
|---------------|---------|------------------|
| V2 Authentication | no | — (no auth) |
| V3 Session Management | no | — |
| V4 Access Control | yes (light) | SAF tree grants; healing only writes inside the granted folder; never deletes files |
| V5 Input Validation | yes | Validate stems/extensions before rename; reject path-illegal names via `LayerImport.cleanLayerName` |
| V6 Cryptography | no | — (no crypto) |

### Known Threat Patterns for this stack

| Pattern | STRIDE | Standard Mitigation |
|---------|--------|---------------------|
| Path traversal via crafted layer name | Tampering | `LayerImport.cleanLayerName` rejects `/`, `\`, etc.; stems lowercased |
| Accidental data loss during repair | Tampering | Files never deleted; writes are create-if-missing only; case rename uses two-step with conflict guard |
| Race with unsaved edits | Tampering | Edit-session guard; refuse healing when `editingActive` |
| Relabeling an existing `.prj` | Tampering | `writeCrsSidecars` never overwrites existing `.prj` (verified by `sidecarChangedDetected`) |

## Sources

### Primary (HIGH confidence)
- In-repo `SettingsActivity.kt` — `buildVerifyReport`, `verifyLayers`, `showVerifyReport` (read this session)
- In-repo `ShpAuxiliaryExporter.kt` — `writeCrsSidecars`, `writeAuxFiles` (read this session)
- In-repo `LayerStyle.kt` — `parseProject`, `match`, `reconcile`, `docWithLayers`, `dedupe` need (read this session)
- In-repo `LayerVerification.kt` — content rules reused (read this session)
- In-repo `LayerImport.kt` — `stemOf`, `cleanLayerName`, `decodePrj` (read this session)
- In-repo `Utm.kt` — `classify`, `LayerCrs`, `Crs`, `ASSUMED_ZONE` (read this session)
- In-repo `SafMapDir.kt` / `MapFileDir` interface — storage contract (read this session)
- In-repo `CollectorApp.kt` — `projectText`, `writeProject`, `ensureProject` (read this session)
- In-repo `ShpFormat.kt` — `shpHeader`, `TYPE_MULTIPOINT` (read this session)

### Secondary (MEDIUM confidence)
- `.planning/codebase/CONCERNS.md` — missing heal feature, case-insensitive storage, MULTIPOINT gap
- `.planning/codebase/ARCHITECTURE.md` — storage/threading conventions

### Tertiary (LOW confidence)
- None.

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH — all in-repo, no new deps
- Architecture: HIGH — follows existing pure-helper + Activity pattern from Phase 2
- Pitfalls: MEDIUM — edit-session guard and zone-default are assumed (A1, A4)

**Research date:** 2026-11-20
**Valid until:** 2026-12-20 (stable domain)
