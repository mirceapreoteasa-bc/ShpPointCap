---
phase: 04-problem-layer-healing
verified: 2026-11-23T17:40:00Z
status: passed
score: 8/8 must-haves verified
covered_files:
  - ".planning/ROADMAP.md"
  - ".planning/phases/04-problem-layer-healing/04-01-PLAN.md"
  - ".planning/phases/04-problem-layer-healing/04-01-SUMMARY.md"
  - ".planning/phases/04-problem-layer-healing/04-02-PLAN.md"
  - ".planning/phases/04-problem-layer-healing/04-02-SUMMARY.md"
  - "README.md"
  - "app/src/main/java/org/shppointcap/app/CollectorApp.kt"
  - "app/src/main/java/org/shppointcap/app/MapActivity.kt"
  - "app/src/main/java/org/shppointcap/app/SettingsActivity.kt"
  - "app/src/main/java/org/shppointcap/app/map/LayerHealing.kt"
  - "app/src/main/java/org/shppointcap/app/map/LayerStyle.kt"
  - "app/src/main/java/org/shppointcap/app/map/SafMapDir.kt"
  - "app/src/test/java/org/shppointcap/app/map/LayerHealingTest.kt"
  - "app/src/test/java/org/shppointcap/app/map/LayerStyleTest.kt"
  - "gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt"
  - "gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt"
covered_digest: "v4:sha256:24311ee281f2052f1f7014912972b61a58e1fc4530ca054b260452f0badea72d"
behavior_unverified: 0
overrides_applied: 0
re_verification: false
---

# Phase 4: Problem-Layer Healing Verification Report

**Phase Goal:** Detect and repair problem layers in the Layers folder + project file: missing sidecars, unrecognized CRS, duplicate spec rows, unreadable files. One-tap per issue from Settings page. Files never deleted.

**Verified:** 2026-11-23T17:40:00Z
**Status:** passed
**Re-verification:** No — initial verification

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | Per-layer scan report of missing sidecars, unrecognized CRS, mixed-case stems, duplicate spec rows, and unreadable files. | ✓ VERIFIED | `LayerHealing.scan` emits `sidecar-missing-*`, `crs-unknown`, `stem-mixed-case`, `duplicate-spec-row` (project-level), `unreadable`, plus `multipoint-unsupported`. `SettingsActivity.buildHealFileSets` + `showHealDialog` render them. `LayerHealingTest` (10 tests) covers each rule + clean-layer zero-issues case. |
| 2 | One-tap "write sidecars if missing" creates only missing sidecars and never relabels an existing `.prj`. | ✓ VERIFIED | `ShpAuxiliaryExporter.writeCrsSidecars` reads both `.prj` and `.cpg` first; writes only when `readBytes(...) == null`. `ShpAuxiliaryExporterTest` proves existing `.prj`/`.cpg` sentinel bytes are preserved (create-if-missing regression). Settings Fix button calls `writeCrsSidecars(mapAuxStorage(), stem)`. |
| 3 | Duplicate spec rows self-heal on Save and mixed-case stems resolve via a two-step rename. | ✓ VERIFIED | `LayerStyle.dedupeSpecs` keeps first occurrence per case-insensitive trimmed name; applied in `docWithLayers` and `reconcile`. `LayerStyleTest.dedupeSpecsKeepsFirstOccurrence` passes. `SettingsActivity.normalizeStemCase` does temp-rename then final-rename per sidecar with conflict guard; `renameFile` on both `SafMapDir` and `FileMapDir` (conflict guard + cache invalidation). |
| 4 | CRS repair is guidance only (never relabels); MULTIPOINT handling decided and documented. | ✓ VERIFIED | `crs-unknown` issue has `fixable = false` (no fix offered). `multipoint-unsupported` issue `fixable = false`. README states "MULTIPOINT(8/18) shapes are unsupported — convert to POINT on desktop". |
| 5 | Missing `.prj`/`.cpg` detected as fixable sidecar-missing issues; `.shx`/`.dbf` report-only. | ✓ VERIFIED | `fixable = ext == "prj" || ext == "cpg"`; `fix = WRITE_SIDECARS` only for those. Test `prjCpgMissingFixableShxDbfNot` asserts fixability. |
| 6 | Settings page has a "Heal layers" command beside "Verify layers". | ✓ VERIFIED | `SettingsActivity` around line 137-140 adds `"Heal layers"` with `actionButton("Heal…")` calling `healLayers()`, adjacent to the existing verify command. |
| 7 | Heal dialog shows a scrollable per-issue list with confirm-then-fix actions. | ✓ VERIFIED | `showHealDialog` builds a `ScrollView`/`LinearLayout` with per-issue rows, a `Fix` button on fixable issues, and `confirmFix` shows an `AlertDialog` before `applyFix`. Re-scans after each fix. "No issues found." shown when clean. |
| 8 | Healing is refused while an edit session is active. | ✓ VERIFIED | `healLayers()` checks `app.editingActive` and toasts "Stop editing first". `CollectorApp.editingActive` is `@Volatile`; `MapActivity` sets it true on entering edit mode and false on save completion, stop editing, stop-editing-now, and lifecycle restore. |

**Score:** 8/8 truths verified (0 present-but-behavior-unverified)

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `app/src/main/java/org/shppointcap/app/map/LayerHealing.kt` | Pure problem-layer scanner | ✓ VERIFIED | `object LayerHealing` with `scan`, `FixKind`, `Issue`, `LayerHealth`, `FileSet`, `Report`. No Android/IO deps. |
| `gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt` | write-if-missing for both `.prj` and `.cpg` | ✓ VERIFIED | `writeCrsSidecars` reads both before writing; returns `prjOk && cpgOk`. |
| `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt` | `dedupeSpecs` + self-heal on Save | ✓ VERIFIED | `dedupeSpecs` applied in `docWithLayers` and `reconcile`. |
| `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt` | `renameFile` on both backends | ✓ VERIFIED | Interface + `SafMapDir`/`FileMapDir` impls with conflict guard and cache invalidation. |
| `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` | Heal command + dialog + per-issue fixes | ✓ VERIFIED | `healLayers`, `buildHealFileSets`, `showHealDialog`, `confirmFix`, `applyFix`, `normalizeStemCase`. |
| `app/src/main/java/org/shppointcap/app/CollectorApp.kt` | `editingActive` flag | ✓ VERIFIED | `@Volatile var editingActive`. |
| `app/src/main/java/org/shppointcap/app/MapActivity.kt` | Sets flag on edit/save/stop/restore | ✓ VERIFIED | Lines 1186, 1445, 1489, 1545. |
| `app/src/test/java/org/shppointcap/app/map/LayerHealingTest.kt` | JVM detection tests | ✓ VERIFIED | 10 tests, all pass. |
| `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` | cpg non-overwrite regression | ✓ VERIFIED | `writeCrsSidecarsDoesNotOverwriteExistingCpg` passes. |

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|-----|--------|---------|
| `LayerHealing.kt` | `ShpFormat.kt` (gcap-core) | `ShpFormat.shpHeader` | WIRED | Unreadable detection calls `ShpFormat.shpHeader(headerBytes)`. |
| `LayerHealing.kt` | `Utm.kt` | `Utm.classify` | WIRED | CRS kind check `crs.kind == Utm.Crs.OTHER`. |
| `LayerHealing.kt` | `LayerStyle.kt` | `LayerStyle.parseProject` | WIRED | Duplicate-row detection. |
| `SettingsActivity.kt` | `LayerHealing.kt` | `LayerHealing.scan` + `FileSet` | WIRED | `healLayers()` builds file sets and scans. |
| `SettingsActivity.kt` | `ShpAuxiliaryExporter.kt` | `writeCrsSidecars` | WIRED | `applyFix(WRITE_SIDECARS)`. |

### Data-Flow Trace (Level 4)

N/A — Android app; healing reads live folder bytes via `SafMapDir`/`FileMapDir`. Detection inputs (`headerBytes`, `prjText`, `presentSidecars`) are read from disk in `buildHealFileSets`, not hardcoded.

### Behavioral Spot-Checks

| Behavior | Command | Result | Status |
|----------|---------|--------|--------|
| LayerHealing JVM tests | `./gradlew :app:testStandardDebugUnitTest --tests "...LayerHealingTest"` | BUILD SUCCESSFUL | ✓ PASS |
| ShpAuxiliaryExporter tests | `./gradlew :gcap-core:test` | BUILD SUCCESSFUL | ✓ PASS |
| LayerStyle dedupe test | included in above app test run | BUILD SUCCESSFUL | ✓ PASS |
| App compile (standard debug) | `./gradlew :app:compileStandardDebugSources` | BUILD SUCCESSFUL | ✓ PASS |

### Probe Execution

None — no probes declared for this phase.

### Requirements Coverage

| Requirement | Source Plan | Description | Status | Evidence |
|-------------|------------|-------------|--------|----------|
| HL-01 | 04-01, 04-02 | Detect missing sidecars + one-tap write-if-missing | ✓ SATISFIED | `sidecar-missing-prj/cpg` fixable → `writeCrsSidecars`. |
| HL-02 | 04-01, 04-02 | Detect unrecognized CRS, report only (never relabel) | ✓ SATISFIED | `crs-unknown` issue, `fixable=false`. |
| HL-03 | 04-01, 04-02 | Detect duplicate spec rows + self-heal on Save | ✓ SATISFIED | `duplicate-spec-row` + `dedupeSpecs` in `docWithLayers`/`reconcile`. |
| HL-04 | 04-01, 04-02 | Detect unreadable files, report per layer | ✓ SATISFIED | `unreadable` issue per `LayerHealth`. |

### Anti-Patterns Found

None — no TODO/FIXME/XXX/TBD or stub markers in the modified source files.

### Human Verification Required

UI-only: tap "Heal layers" on Settings with a mixed-case / missing-sidecar / duplicate-row layer set and confirm per-issue Fix buttons behave end-to-end on device. Automated JVM checks cover detection; the on-device dialog flow is manual (per 04-VALIDATION.md).

### Gaps Summary

No gaps. All 4 roadmap success criteria and all plan must-haves verified in code and tests. ROADMAP updated to mark Phase 4 complete (2/2 plans).

---

_Verified: 2026-11-23T17:40:00Z_
_Verifier: the agent (gsd-verifier)_