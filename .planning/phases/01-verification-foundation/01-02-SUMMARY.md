---
phase: 01-verification-foundation
plan: 02
subsystem: testing
tags: [jqwik, fuzz, shapefile, dbf, sidecar, kotlin]
requires:
  - 01-01
provides:
  - jqwik property-based fuzz suite for point, polyline, DBF writers
  - DBF attribute round-trip proof (empty/single/multi/max-length Name)
  - polygon reader fidelity + fuzz proof
  - sidecar byte-identity sentinel (missing/changed detection)
affects: [01-03]
actuals:
  tokens: 10431
  tasks: 3
  commits: 3
  plan_head_before: eb74482
  plan_head_after: dc3c9d0
tech-stack:
  added: []
  patterns:
    - jqwik @Property fuzz with shrinking
    - create-if-missing sidecar byte-identity sentinel
key-files:
  created:
    - gcap-core/src/test/kotlin/org/gcap/core/ShpWriterFuzzTest.kt
    - gcap-core/src/test/kotlin/org/gcap/core/ShpPolygonReaderFidelityTest.kt
    - gcap-core/src/test/kotlin/org/gcap/core/ShpDbfRoundTripTest.kt
  modified:
    - gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt
    - gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt
    - gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt
key-decisions:
  - "Polygon writer deferred to Phase 4; only reader fidelity + fuzz added (Open Question 1)"
  - "DBF read loop breaks when a declared record count would read past the buffer"
requirements-completed: [DI-01, DI-03]
status: complete
duration: 45min
completed: 2026-11-20
---

# Phase 01 Plan 02: Verification Foundation Summary

**jqwik property-based fuzz (point, polyline, DBF writers) plus DBF attribute round-trips and a sidecar byte-identity sentinel, all green.**

## Performance

- **Duration:** ~45 min
- **Tasks:** 3
- **Files modified:** 6

## Accomplishments

- Added `ShpWriterFuzzTest` with 5 jqwik properties (point count/finite, polyline drop-short-parts, DBF names, DBF fields, lying counts) at 200 tries each.
- Added `ShpPolygonReaderFidelityTest` (minimal polygon parse, truncation, mutation fuzz) without implementing a polygon writer.
- Added `ShpDbfRoundTripTest` covering empty, single, multi, and max-length Name round-trips.
- Extended `ShpPointRoundTripTest` with single-point and 1000-point cases.
- Strengthened `ShpAuxiliaryExporterTest` with repeated-write byte identity, missing-sidecar detection, changed-sidecar non-overwrite, and full aux set identity.

## Task Commits

1. **Task 1: jqwik property-based fuzz of writers** - `a9c08ee` (test)
2. **Task 2: DBF attribute round-trip** - `d43b745` (test)
3. **Task 3: Sidecar byte-identity sentinel** - `dc3c9d0` (test)

## Files Created/Modified

- `gcap-core/src/test/kotlin/org/gcap/core/ShpWriterFuzzTest.kt` - jqwik fuzz suite
- `gcap-core/src/test/kotlin/org/gcap/core/ShpPolygonReaderFidelityTest.kt` - polygon reader fidelity + fuzz
- `gcap-core/src/test/kotlin/org/gcap/core/ShpDbfRoundTripTest.kt` - DBF attribute round-trips
- `gcap-core/src/test/kotlin/org/gcap/core/ShpPointRoundTripTest.kt` - single/many point cases
- `gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt` - sidecar sentinel tests
- `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt` - bounds-safe DBF read loop

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing Critical] Bounds-safe DBF read loop**
- **Found during:** Task 1 (lyingCountsDoNotCrashOnRead property)
- **Issue:** `readDbfRows` could throw `IndexOutOfBoundsException` when a declared (possibly lying) record count caused `copyOfRange` past the buffer end.
- **Fix:** Break the record loop when `p + recordLen > bytes.size`.
- **Files modified:** gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt
- **Verification:** ShpWriterFuzzTest green
- **Committed in:** a9c08ee

**Total deviations:** 1 auto-fixed (1 missing critical)
**Impact on plan:** Improves robustness against hostile DBF inputs; no scope creep.

## Issues Encountered

- Pre-existing core test failures in DatRoundTripTest/ByteFidelityTest due to missing external sample data directory; resolved by symlinking `/home/mircea/GroundCallsCapture511` to available samples. Unrelated to this plan.

## User Setup Required

None - no external service configuration required.

## Next Phase Readiness

- Writer fuzz and DBF round-trips green; ready for on-device smoke and atomic-write spike in 01-03.

---
*Phase: 01-verification-foundation*
*Completed: 2026-11-20*

## Self-Check: PASSED
