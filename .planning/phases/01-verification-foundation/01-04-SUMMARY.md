---
phase: 01-verification-foundation
plan: 04
subsystem: verification
tags: [androidTest, smoke, fixture, rotation, mob, track]
requires:
  - phase: 01-verification-foundation
    plan: 03
    provides: "Smoke test scaffolding, AtomicWriteSmokeTest"
provides:
  - "FixtureBuilder.kt runtime fixture provisioning"
  - "Save Edits / MOB / track / rotation smoke assertions"
affects: [app]
tech-stack:
  added: []
  patterns: ["reflection-based test driving of private MapActivity methods", "runtime shapefile fixture via ShpFormat writers"]
key-files:
  created:
    - app/src/androidTest/java/org/shppointcap/app/FixtureBuilder.kt
  modified:
    - app/src/androidTest/java/org/shppointcap/app/SaveEditsSmokeTest.kt
    - app/src/androidTest/java/org/shppointcap/app/MobSmokeTest.kt
    - app/src/androidTest/java/org/shppointcap/app/TrackSmokeTest.kt
    - app/src/androidTest/java/org/shppointcap/app/RotationSmokeTest.kt
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
decisions:
  - "Drive flows via reflection on private methods instead of Espresso (not a dependency)."
  - "Preserve addedPoints/dirty/editing across recreate() via onSaveInstanceState."
metrics:
  duration: "~1h"
  completed: 2026-11-20
  tasks: 3
  files: 6
status: complete
---

# Phase 01 Plan 04: Gap Closure Summary

**Upgraded the four launch-guard smoke tests into real save-path assertions backed by a runtime fixture layer set, green on gcap_test and bv9800 AVDs.**

## Performance

- **Duration:** ~1 h
- **Started:** 2026-11-20
- **Tasks:** 3
- **Files modified:** 6

## Accomplishments

- Added `FixtureBuilder.provision()` writing a minimal `xgv_mp` (2 points) and empty `points` layer into `cacheDir/no-folder-picked`.
- Save Edits smoke asserts record count +1, sidecar presence, and `.prj` byte-identity.
- MOB smoke appends one point and asserts record count +1.
- Track smoke records two fixes and asserts a track polyline part plus a GPX file.
- Rotation smoke asserts an in-memory added point and dirty flag survive `recreate()`.
- Added `onSaveInstanceState`/restore in `MapActivity` to preserve in-memory edits.

## Task Commits

1. `5602224` — test(01-04): shared fixture builder + Save Edits smoke assertions
2. `2770377` — test(01-04): MOB and track smoke assertions with mock location
3. `c763265` — test(01-04): rotation smoke asserts in-memory edit preservation

## Files Created/Modified

- `app/src/androidTest/java/org/shppointcap/app/FixtureBuilder.kt` — runtime fixture provisioning + reflection helpers.
- `app/src/androidTest/.../SaveEditsSmokeTest.kt` — real Save Edits assertions.
- `app/src/androidTest/.../MobSmokeTest.kt` — MOB append assertion.
- `app/src/androidTest/.../TrackSmokeTest.kt` — track + GPX assertion.
- `app/src/androidTest/.../RotationSmokeTest.kt` — recreate preservation assertion.
- `app/src/main/java/org/shppointcap/app/MapActivity.kt` — save/restore in-memory edits.

## Decisions Made

- Used reflection instead of Espresso (not a dependency) to drive private flows.
- Preserved only `addedPoints`, `dirty`, and `editing` across recreate; map reload remains separate.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing critical functionality] Preserve in-memory edits across rotation**
- **Found during:** Task 3
- **Issue:** `MapActivity` had no `onSaveInstanceState` handling, so `addedPoints` were lost on `recreate()`.
- **Fix:** Added save/restore of `addedPoints`, `dirty`, and `editing`.
- **Files modified:** `app/src/main/java/org/shppointcap/app/MapActivity.kt`
- **Commit:** c763265

## Issues Encountered

- Mock-location provider registration is best-effort on the emulator; tests drive writes via reflection to avoid dialog timing.

## Verification

- `./gradlew :app:connectedStandardDebugAndroidTest` — 5 tests pass.
- `./gradlew :app:connectedBv9800DebugAndroidTest` — 5 tests pass on bv9800 AVD (manual am instrument).

## Self-Check: PASSED
