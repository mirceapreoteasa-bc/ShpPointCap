---
phase: 01-verification-foundation
plan: 06
subsystem: testing
tags: [shapefile, polygon, reader-fidelity, roadmap, gap-closure]
requires:
  - phase: 01-01
    provides: ShpPolygonReaderFidelityTest + ShpFormat polygon parser
provides:
  - ROADMAP Phase 1 SC #1 scoped to point + polyline
  - Strengthened read-only polygon reader-fidelity test (bbox matches + mutated counts)
affects: [04]
actuals:
  tokens: 3480
  tasks: 2
  commits: 2
  plan_head_before: 4cc68914f083834813c31d56f7b55cc0d99517d3
  plan_head_after: cd9c8bff88db253c8114f7fcf49c596696ce10ad
tech-stack:
  added: []
  patterns:
    - "Polygon writer deferred to Phase 4; Phase 1 covers read-only fidelity only"
key-files:
  created: []
  modified:
    - .planning/ROADMAP.md
    - gcap-core/src/test/kotlin/org/gcap/core/ShpPolygonReaderFidelityTest.kt
key-decisions:
  - "Adopted the verification report's 'remove polygon from SC #1' option: polygon writer ships in Phase 4 (Problem-Layer Healing), since editing is point-only in v1."
  - "buildPolygonShp remains unimplemented in Phase 1; ShpPolygonReaderFidelityTest stays read-only."
requirements-completed: [DI-01]
status: complete
duration: 10min
completed: 2026-11-20
---

# Phase 01 Plan 06: Gap Closure — Polygon Scope Decision Summary

**Phase 1 SC #1 narrowed to point + polyline; polygon covered by a strengthened read-only reader-fidelity test, writer deferred to Phase 4.**

## Performance

- **Duration:** ~10 min
- **Tasks:** 2
- **Files modified:** 2
- **Commits:** 2

## Accomplishments

- Updated ROADMAP Phase 1 success criterion #1 to "point and polyline shapefiles", with a note that polygon shapefiles are covered by a read-only reader-fidelity test in Phase 1 and the polygon writer ships in Phase 4 (Problem-Layer Healing), since editing is point-only in v1.
- Strengthened `ShpPolygonReaderFidelityTest`: added a file-level doc explaining the deferral, asserted the parsed shape type is `TYPE_POLYGON` and that the bbox matches the synthetic input (0,0)-(10,10), and added a `mutatedCountFieldsNeverCrashOrOOM` case that flips numParts/numPoints (including huge values) and asserts no crash/OOM.
- No production code changes; polygon writer remains deferred to Phase 4.

## Task Commits

1. **Task 1: Update ROADMAP Phase 1 success criterion #1 to point + line** - `4caf69d` (docs)
2. **Task 2: Strengthen polygon reader-fidelity test (read-only)** - `cd9c8bf` (test)

## Files Created/Modified

- `.planning/ROADMAP.md` - Phase 1 SC #1 updated to point + line with polygon deferral note
- `gcap-core/src/test/kotlin/org/gcap/core/ShpPolygonReaderFidelityTest.kt` - read-only fidelity strengthened

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered

None.

## User Setup Required

None - no external service configuration required.

## Next Phase Readiness

- ROADMAP now honestly reflects Phase 1 scope (point + polyline round-trip; polygon read-only).
- Polygon writer production work remains scheduled for Phase 4.

---
*Phase: 01-verification-foundation*
*Completed: 2026-11-20*
