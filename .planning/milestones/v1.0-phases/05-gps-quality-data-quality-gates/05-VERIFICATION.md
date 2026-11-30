---
phase: 05-gps-quality-data-quality-gates
verified: 2026-11-23T18:25:00Z
status: human_needed
score: 8/8 must-haves verified
covered_files:
  - .planning/phases/05-gps-quality-data-quality-gates/05-01-PLAN.md
  - .planning/phases/05-gps-quality-data-quality-gates/05-01-SUMMARY.md
  - .planning/phases/05-gps-quality-data-quality-gates/05-02-PLAN.md
  - .planning/phases/05-gps-quality-data-quality-gates/05-02-SUMMARY.md
  - app/src/main/java/org/shppointcap/app/MapActivity.kt
  - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
  - app/src/main/java/org/shppointcap/app/map/GpsQuality.kt
  - app/src/main/java/org/shppointcap/app/map/IntegrityManifest.kt
  - app/src/main/java/org/shppointcap/app/map/LayerStyle.kt
  - gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt
covered_digest: "v4:sha256:366d499d2d502dde52c5b13a057cc8fcb4a30bcaa1e6b87961fa09934dc25856"
behavior_unverified: 0
overrides_applied: 0
human_verification:
  - test: "MOB GPS accuracy gate on device"
    expected: "When GPS accuracy exceeds the configured threshold (default 10 m), pressing MOB shows a toast 'GPS accuracy X m exceeds threshold Y m - not recorded' and no point is recorded; track recording silently skips such fixes."
    why_human: "Requires a live GPS fix with controllable accuracy; cannot be exercised in unit tests."
  - test: "GNSS metadata stored per point"
    expected: "After a MOB capture, POINTS.shp DBF contains Name, HDOP, FIX_TYPE and SATS columns with the captured values; appending preserves prior rows' metadata."
    why_human: "Requires on-device capture and inspection of the written shapefile."
  - test: "Save Edits required-field enforcement"
    expected: "With a blank point Name, Save Edits is blocked (toast in normal mode) in both normal and autosave modes; a Name longer than 15 characters warns but still saves."
    why_human: "UI edit flow and toast behaviour need device verification."
  - test: "Settings threshold and integrity manifest"
    expected: "Changing the GPS accuracy threshold in Settings persists to project.json; 'Write integrity manifest' produces integrity.json with SHA-256 and size for each layer file."
    why_human: "Settings UI and file I/O on device storage need verification."
audit_acknowledged:
  milestone: v1.0
  at: 2026-11-23
  status: human_needed
---

# Phase 5: GPS Quality & Data-Quality Gates Verification Report

**Phase Goal:** Enforce accuracy/completeness at capture and save: GPS accuracy gating (configurable, default 10 m), GNSS metadata stored per point, required-field enforcement (Name), export integrity checksums (SHA-256 manifest).

**Verified:** 2026-11-23T18:25:00Z
**Status:** human_needed
**Re-verification:** No — initial verification

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | GPS accuracy gating refuses recording above the configurable threshold (default 10 m) with a toast for MOB and skips track fixes | ✓ VERIFIED | `MapActivity.mob()` calls `GpsQuality.accuracyOk(loc.accuracy, settings.gpsAccuracyThresholdM)` and toasts + returns on failure; `addTrackFix()` returns early on failure |
| 2 | `GpsQuality.accuracyOk` returns true only when accuracy <= threshold | ✓ VERIFIED | `GpsQuality.kt`; tests `GpsQualityTest` (3 cases) pass |
| 3 | GNSS metadata (HDOP, fix type, satellite count) captured per recorded point and stored in POINTS.shp DBF columns | ✓ VERIFIED | `appendPointsFile()` uses `GpsQuality.capture` + `rowValues`; typed fields Name/HDOP/FIX_TYPE/SATS; prior rows preserved via `pointsDbfRows()` |
| 4 | `GpsQuality.capture` reads HDOP from Location extras only (default 0.0), derives fix type from provider, stores sat count | ✓ VERIFIED | `GpsQuality.kt`; tests pass (5 cases) |
| 5 | Save Edits blocked when any point Name is blank in all modes; warns when Name exceeds 15 chars | ✓ VERIFIED | `MapActivity.commitEdits()` checks `pts.any { it.name.isBlank() }` and returns; length check warns via `LayerVerification.NAME_MAX_LEN` |
| 6 | `LayerStyle.Settings` persists `gpsAccuracyThresholdM` with default 10.0 m | ✓ VERIFIED | `LayerStyle.kt` data class + parse/serialize; default 10.0 |
| 7 | `IntegrityManifest.sha256` produces correct lowercase hex; `build` emits valid JSON with sorted files map (sha256 + size) | ✓ VERIFIED | `IntegrityManifest.kt`; tests `IntegrityManifestTest` (3 cases) pass incl. known vector |
| 8 | Settings exposes GPS accuracy threshold field and on-demand SHA-256 integrity manifest command | ✓ VERIFIED | `SettingsActivity.kt`: state field, form row, `formSettings()`, `writeIntegrityManifest()` via worker thread |

**Score:** 8/8 truths verified (0 present-but-behavior-unverified)

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `app/src/main/java/org/shppointcap/app/map/GpsQuality.kt` | Pure GPS quality helper | ✓ VERIFIED | accuracyOk, GnssMeta, capture, rowValues |
| `app/src/main/java/org/shppointcap/app/map/IntegrityManifest.kt` | Pure SHA-256 manifest builder | ✓ VERIFIED | sha256, build with sorted files map |
| `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt` | Typed DBF overload supporting N/F columns | ✓ VERIFIED | `buildDbfFields(List<DbfField>, ...)` + Pair overload delegates |
| `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt` | gpsAccuracyThresholdM setting | ✓ VERIFIED | default 10.0, parsed & serialized |
| `app/src/main/java/org/shppointcap/app/MapActivity.kt` | GPS gating, GNSS metadata, required-field enforcement | ✓ VERIFIED | mob/addTrackFix/appendPointsFile/commitEdits wired |
| `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` | Threshold field + integrity manifest command | ✓ VERIFIED | state, formSettings, writeIntegrityManifest |

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|-----|--------|---------|
| `MapActivity.kt` | `GpsQuality.kt` | accuracyOk + capture | ✓ WIRED | calls in mob(), addTrackFix(), appendPointsFile() |
| `MapActivity.kt` | `ShpFormat.kt` | typed buildDbfFields | ✓ WIRED | POINTS.dbf written with DbfField list |
| `SettingsActivity.kt` | `IntegrityManifest.kt` | build + write | ✓ WIRED | worker thread, mapDir createFile/overwriteFile |
| `IntegrityManifest.kt` | `java.security.MessageDigest` | SHA-256 | ✓ WIRED | algorithm "SHA-256", lowercase hex |
| `GpsQuality.kt` | `android.location.Location` | extras + provider | ✓ WIRED | capture reads extras "hdop", provider |

### Data-Flow Trace (Level 4)

| Artifact | Data Variable | Source | Produces Real Data | Status |
|----------|---------------|--------|--------------------|--------|
| `appendPointsFile` | gnssRows | Location extras + satCount field | Yes (HDOP from extras, fix type from provider, sat count from GnssStatus callback) | ✓ FLOWING |
| `commitEdits` | pts / Name | currentEditPoints + addedPoints | Yes | ✓ FLOWING |

### Behavioral Spot-Checks

| Behavior | Command | Result | Status |
|----------|---------|--------|--------|
| GpsQuality + IntegrityManifest unit tests | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.GpsQualityTest" --tests "org.shppointcap.app.map.IntegrityManifestTest"` | BUILD SUCCESSFUL | ✓ PASS |
| Typed DBF round-trip | `./gradlew :gcap-core:test --tests "org.gcap.core.ShpDbfFieldsTest"` | BUILD SUCCESSFUL | ✓ PASS |
| Full unit suite | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` | BUILD SUCCESSFUL | ✓ PASS |
| Standard debug compile | `./gradlew :app:compileStandardDebugKotlin` | BUILD SUCCESSFUL | ✓ PASS |

### Probe Execution

SKIPPED — no probe scripts declared for this phase.

### Requirements Coverage

| Requirement | Source Plan | Description | Status | Evidence |
|-------------|------------|-------------|--------|----------|
| GQ-01 | 05-01, 05-02 | GPS accuracy gating (configurable, default 10 m) | ✓ SATISFIED | accuracyOk + mob/addTrackFix gating + settings field |
| GQ-02 | 05-01, 05-02 | GNSS metadata stored per point in DBF | ✓ SATISFIED | typed N/C fields + capture + appendPointsFile |
| GQ-03 | 05-01, 05-02 | SHA-256 integrity manifest | ✓ SATISFIED | IntegrityManifest + Settings command |
| CA-02 | 05-02 | Required Name enforcement at save | ✓ SATISFIED | commitEdits blank check + over-long warning |

### Anti-Patterns Found

None — no TBD/FIXME/XXX/TODO markers or stub patterns in modified files.

### Human Verification Required

1. **MOB GPS accuracy gate on device**
   - **Test:** Trigger MOB with poor GPS accuracy.
   - **Expected:** Toast "GPS accuracy X m exceeds threshold Y m - not recorded"; no point recorded; track recording skips such fixes.
   - **Why human:** Requires live GPS fix with controllable accuracy.

2. **GNSS metadata stored per point**
   - **Test:** Capture a MOB point, then inspect POINTS.shp DBF.
   - **Expected:** Name, HDOP, FIX_TYPE, SATS columns present with captured values; appending preserves prior rows.
   - **Why human:** On-device capture and shapefile inspection.

3. **Save Edits required-field enforcement**
   - **Test:** Attempt save with a blank point Name; then with a Name > 15 chars.
   - **Expected:** Blank blocks save (toast in normal mode, silent block in autosave); over-long warns but saves.
   - **Why human:** UI edit flow and toast behaviour.

4. **Settings threshold and integrity manifest**
   - **Test:** Change GPS accuracy threshold in Settings; run "Write integrity manifest".
   - **Expected:** Threshold persists to project.json; integrity.json contains SHA-256 and size for each layer file.
   - **Why human:** Settings UI and device storage I/O.

### Gaps Summary

No automated gaps found. All primitives are unit-tested and integration code compiles and is wired. On-device behaviour (GPS gating toast, GNSS metadata persistence, required-field enforcement, Settings manifest) requires human verification before the phase can be marked passed.
---

_Verified: 2026-11-23T18:25:00Z_
_Verifier: the agent (gsd-verifier)_
