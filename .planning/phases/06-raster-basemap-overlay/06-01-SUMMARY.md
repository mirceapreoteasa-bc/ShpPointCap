---
phase: 06-raster-basemap-overlay
plan: 01
subsystem: map/raster
tags: [mbtiles, raster, crs, mercator, decode-guard, tile-cache, feature-flag]
requires: []
provides:
  - MbTilesReader
  - RasterCrs
  - Mercator
  - DecodeGuard
  - TileCache
  - RasterConfig
affects: []
tech-stack:
  added: []
  patterns: [in-house MBTiles on platform SQLite, Web Mercator math, RGB_565 basemap decode, byte-capped LRU]
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/raster/MbTilesReader.kt
    - app/src/main/java/org/shppointcap/app/map/raster/RasterCrs.kt
    - app/src/main/java/org/shppointcap/app/map/raster/Mercator.kt
    - app/src/main/java/org/shppointcap/app/map/raster/DecodeGuard.kt
    - app/src/main/java/org/shppointcap/app/map/raster/TileCache.kt
    - app/src/main/java/org/shppointcap/app/map/raster/RasterConfig.kt
  modified: []
decisions:
  - MBTiles read via platform SQLiteDatabase (no external dependency)
  - RGB_565 chosen as closest 8-bit-friendly basemap config (Android has no 8-bit RGB)
  - Raster feature flag defaults to disabled in project.json
metrics:
  duration: ~1 session
  completed: 2026-11-23
  tasks: 3
  commits: 3
status: complete
---

# Phase 06 Plan 01: Raster primitives Summary

**Six JVM/Robolectric-testable raster primitives for the Phase 6 basemap overlay: MBTiles reader, CRS classification, Web Mercator math, decode guard, byte-capped tile cache, and feature-flagged raster config.**

## What was built

- `MbTilesReader` — opens an MBTiles archive read-only via `SQLiteDatabase`, reads metadata (format, minzoom, maxzoom, bounds), returns tile bytes with the TMS row flip applied; rejects vector archives (pbf/mvt) and returns null on corrupt/unreadable files.
- `RasterCrs` — enum (WEB_MERCATOR / UTM_MISMATCH / UNKNOWN) plus `classify(format, metadata, prjText, workingZone)` and `isSupported`.
- `Mercator` — pure Web Mercator math: `tileToMercatorMetres`, `mercatorMetresToLatLon`, `latLonToMercatorMetres`, `tileBoundsMetres`, `mercatorMetresToTile`.
- `DecodeGuard` — `inJustDecodeBounds` first; rejects >50MB decoded pixel count; decodes with RGB_565 and `inSampleSize`.
- `TileCache` — LRU keyed by z/x/y with byte-size eviction (`sizeOf` = allocationByteCount, fallback to width*height*4).
- `RasterConfig` — data class with `parse`/`toJson` for the `raster` section of project.json, defaulting to disabled.

## Verification

Full app unit suite green (`./gradlew :app:testStandardDebugUnitTest`).

## Commits

- afbd46c feat(06-01): MBTiles reader + archive CRS classification (Task 1)
- 66d7e56 feat(06-01): Web Mercator math, decode guard, byte-capped tile cache (Task 2)
- d2e72ef feat(06-01): feature-flagged RasterConfig in project.json (Task 3)

## Self-Check: PASSED
All six raster primitive files exist with passing tests.