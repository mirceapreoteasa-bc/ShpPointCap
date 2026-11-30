---
phase: 06-raster-basemap-overlay
plan: 02
subsystem: raster-basemap
tags: [raster, mbtiles, canvas, settings, feature-flag]
requires:
  - 06-01
provides:
  - RasterLayer bottom-layer renderer
  - MapCanvasView.rasterLayer/rasterEnabled integration
  - Start_MAP raster load path with CRS classification
  - Settings raster toggle and SAF picker
affects:
  - MapActivity
  - SettingsActivity
  - MapCanvasView
tech-stack:
  added: []
  patterns:
    - feature-flagged bottom layer
    - byte-capped tile cache shared with vector budget
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/raster/RasterLayer.kt
  modified:
    - app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
decisions:
  - Tile cache capped at 20 MB leaving ~20 MB for vector layer caches
  - Raster draw is a no-op when rasterLayer is null, keeping default map path unchanged
  - Unclassifiable archives toast once via loadedRasterPath guard
metrics:
  duration: n/a
  completed: 2026-11-23
status: complete
---

# Phase 06 Plan 02: Raster Basemap Overlay Wiring Summary

**One-liner:** Wired MBTiles raster primitives into the map as a bottom layer behind the feature flag, with CRS classification and a single skip toast, plus Settings SAF picker and off-thread cache copy.

## What Changed

- Created `RasterLayer` that computes viewport tile keys, decodes tiles through `DecodeGuard` into a 20 MB `TileCache`, and draws cached tiles with `Canvas.drawBitmapMesh` (8x8 grid) beneath vector layers.
- Added `rasterLayer`/`rasterEnabled` properties and a bottom-layer draw hook to `MapCanvasView`, plus `worldToScreenPublic`.
- Extended `startMap()` to open the configured archive, classify its CRS, construct `RasterLayer` on Web Mercator, or toast once and stay off on unclassifiable/unopenable archives.
- Added a Raster basemap section to Settings with an enable toggle and SAF MBTiles picker that copies the archive into the app cache dir off-thread and persists the config via `RasterConfig`.

## Deviations from Plan

None - plan executed exactly as written.

## Self-Check: PASSED
All referenced files exist and commits are recorded.
