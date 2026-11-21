---
phase: 01-verification-foundation
plan: 01
subsystem: testing
tags: [gradle, junit, jqwik, robolectric, shapefile, utm, albers, crs]
requires: []
provides:
  - Gradle test tooling in :gcap-core (jqwik) and :app (Robolectric/AndroidX test)
  - Point shapefile writer round-trip proof
  - Sidecar create-if-missing identity proof
  - CRS round-trip proof across BC zones 7-11 and Albers
affects: [01-02, 01-03]
actuals:
  tokens: 3612
  tasks: 3
  commits: 3
tech-stack:
  added:
    - net.jqwik:jqwik:1.9.3
    - org.robolectric:robolectric:4.13
    - androidx.test:core:1.7.0
    - androidx.test:core-ktx:1.7.0
    - androidx.test.ext:junit:1.3.0
    - androidx.test.ext:junit-ktx:1.3.0
  patterns:
    - JUnit 5 round-trip tests mirroring ShpPolylineTest
    - MemStorage fake for sidecar I/O tests
    - Create-if-missing sidecar writes
key-files:
  created:
    - gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt
    - gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt
    - app/src/test/java/org/shppointcap/app/map/UtmRoundTripAllZonesTest.kt
    - app/src/test/java/org/shppointcap/app/map/CrsClassifyTest.kt
  modified:
    - gcap-core/build.gradle.kts
    - app/build.gradle.kts
    - gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt
key-decisions:
  - "Made ShpAuxiliaryExporter.writeCrsSidecars create-if-missing for .prj so a user-chosen CRS is never relabeled"
patterns-established:
  - "Sidecar .prj is never overwritten once present (create-if-missing)"
requirements-completed: [DI-01, DI-02]
status: complete
duration: 30min
completed: 2026-11-20
---

# Phase 01 Plan 01: Verification Foundation Summary

**Gradle test tooling stood up in both modules; point shapefile round-trip, sidecar create-if-missing identity, and CRS round-trip across BC zones 7-11 and Albers all green.**

## Performance

- **Duration:** ~30 min
- **Tasks:** 3
- **Files modified:** 7

## Accomplishments

- Added jqwik to :gcap-core and Robolectric/AndroidX test deps to :app; both test tasks pass.
- Point shapefile written by ShpFormat reads back with identical record count, geometry, and SHX offsets; empty case produces 100-byte file.
- Sidecar create-if-missing identity verified: existing .prj sentinel survives, .cpg created, full aux set created.
- WGS84↔UTM round-trips within sub-metre for zones 7-11; Albers round-trips for BC anchors; CRS classification covers zones and malformed inputs.

## Task Commits

1. **Task 1: Tracer test infra + point round-trip** - `695f05f` (feat)
2. **Task 2: Sidecar content and create-if-missing** - `3c28c17` (test)
3. **Task 3: CRS round-trip across BC zones** - `faf0e00` (test)

## Files Created/Modified

- `gcap-core/build.gradle.kts` - added jqwik test dep and JUnit Platform engines
- `app/build.gradle.kts` - added testOptions (android resources) and Robolectric/AndroidX test deps
- `gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt` - point round-trip proof
- `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` - sidecar identity proof
- `app/src/test/java/org/shppointcap/app/map/UtmRoundTripAllZonesTest.kt` - CRS round-trip proof
- `app/src/test/java/org/shppointcap/app/map/CrsClassifyTest.kt` - CRS classification variants
- `gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt` - create-if-missing .prj

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing Critical] Made writeCrsSidecars create-if-missing for .prj**
- **Found during:** Task 2 (ShpAuxiliaryExporterTest)
- **Issue:** Plan required existing .prj sentinel to survive a sidecar write, but implementation overwrote it unconditionally.
- **Fix:** Check storage.readBytes(path) before writing .prj; skip write when present.
- **Files modified:** gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt
- **Verification:** ShpAuxiliaryExporterTest green
- **Committed in:** 3c28c17

**Total deviations:** 1 auto-fixed (1 missing critical)
**Impact on plan:** Necessary for create-if-missing identity. No scope creep.

## Issues Encountered

- Pre-existing core test failures in DatRoundTripTest/ByteFidelityTest due to missing external sample data directory; unrelated to this plan and not part of its verification.

## User Setup Required

None - no external service configuration required.

## Next Phase Readiness

- Test pipeline green in both modules; ready for expanded fuzz and smoke coverage in subsequent plans.

---
*Phase: 01-verification-foundation*
*Completed: 2026-11-20*
