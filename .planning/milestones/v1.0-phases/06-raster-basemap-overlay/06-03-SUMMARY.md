---
phase: 06-raster-basemap-overlay
plan: 03
subsystem: raster
tags: [raster, mbtiles, geotiff, settings]
requires:
  - phase: 06-raster-basemap-overlay
    provides: MBTiles cache copy in Settings and RasterLayer
provides:
  - RasterFormat extension classifier
  - Settings guard with conversion toast for GeoTIFF
  - Offline conversion policy documentation
affects: [raster, settings]
tech-stack:
  added: []
  patterns: [extension-based format classification]
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/raster/RasterFormat.kt
    - app/src/test/java/org/shppointcap/app/map/raster/RasterFormatTest.kt
  modified:
    - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
key-decisions:
  - "GeoTIFF is not decoded directly; offline conversion to MBTiles is the supported path."
  - "Unknown extensions are rejected with a toast before any cache copy."
requirements-completed: [RB-04]
actuals:
  tokens: 4000
  tasks: 2
  commits: 1
coverage:
  - id: D1
    description: "RasterFormat.classify returns MBTILES/GEOTIFF/UNKNOWN by extension"
    requirement: RB-04
    verification:
      - kind: unit
        ref: "app/src/test/java/org/shppointcap/app/map/raster/RasterFormatTest.kt"
        status: pass
    human_judgment: false
  - id: D2
    description: "GeoTIFF selection shows conversion toast and does not set raster file"
    requirement: RB-04
    verification: []
    human_judgment: true
    rationale: "Requires manual device verification of toast and Settings state"
duration: 10min
completed: 2026-11-23
status: complete
---

# Phase 06 Plan 03: GeoTIFF policy and classifier Summary

**Extension-based raster format classification plus Settings guard that toasts and rejects GeoTIFFs without setting the raster file.**

## Performance

- **Duration:** 10 min
- **Tasks:** 2
- **Files modified:** 3

## Accomplishments
- Added RasterFormat enum with case-insensitive classify().
- Guarded SAF picker to toast for GeoTIFF/unknown and only proceed for MBTiles.
- Documented offline conversion policy in docs/RASTER_BASEMAP.md.

## Task Commits

1. **Task 1: Extension classifier + Settings guard** - `307d5a7` (feat)

## Files Created/Modified
- `app/src/main/java/org/shppointcap/app/map/raster/RasterFormat.kt` - classifier
- `app/src/test/java/org/shppointcap/app/map/raster/RasterFormatTest.kt` - tests
- `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` - guard

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered
None

## Next Phase Readiness
Raster basemap policy closed; no new dependencies added.

---
*Phase: 06-raster-basemap-overlay*
*Completed: 2026-11-23*
