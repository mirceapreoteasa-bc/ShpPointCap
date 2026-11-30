---
phase: 06-raster-basemap-overlay
verified: 2026-11-23T19:30:00Z
status: human_needed
score: 11/15 must-haves verified
covered_files:
  - .planning/phases/06-raster-basemap-overlay/06-01-PLAN.md
  - .planning/phases/06-raster-basemap-overlay/06-01-SUMMARY.md
  - .planning/phases/06-raster-basemap-overlay/06-02-PLAN.md
  - .planning/phases/06-raster-basemap-overlay/06-02-SUMMARY.md
  - .planning/phases/06-raster-basemap-overlay/06-03-PLAN.md
  - .planning/phases/06-raster-basemap-overlay/06-03-SUMMARY.md
  - app/src/main/java/org/shppointcap/app/MapActivity.kt
  - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
  - app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt
  - app/src/main/java/org/shppointcap/app/map/raster/DecodeGuard.kt
  - app/src/main/java/org/shppointcap/app/map/raster/MbTilesReader.kt
  - app/src/main/java/org/shppointcap/app/map/raster/Mercator.kt
  - app/src/main/java/org/shppointcap/app/map/raster/RasterConfig.kt
  - app/src/main/java/org/shppointcap/app/map/raster/RasterCrs.kt
  - app/src/main/java/org/shppointcap/app/map/raster/RasterFormat.kt
  - app/src/main/java/org/shppointcap/app/map/raster/RasterLayer.kt
  - app/src/main/java/org/shppointcap/app/map/raster/TileCache.kt
  - docs/RASTER_BASEMAP.md
covered_digest: "v4:sha256:3fe0fe762c6179b95d7c112566de4c33af6b25e8acc9281648a15251ef9655ae"
behavior_unverified: 4
overrides_applied: 0
re_verification:
  previous_status: none
  previous_score: none
  gaps_closed: []
  gaps_remaining: []
  regressions: []
behavior_unverified_items:
  - truth: "With raster.enabled true and a valid MBTiles archive, the basemap is visible beneath vector layers on the map canvas."
    test: "Enable raster in Settings, pick a valid MBTiles archive, run Start_MAP, pan/zoom the map."
    expected: "Basemap tiles render as the bottom layer beneath vector layers; no OOM; vectors paint on top."
    why_human: "Rendering and layering are visual; cannot be asserted by unit tests."
  - truth: "An unclassifiable archive shows a single toast and leaves the basemap off."
    test: "Configure an archive whose CRS is not Web Mercator (or a UTM sidecar mismatching the working zone), run Start_MAP twice."
    expected: "A single 'Raster basemap skipped: unclassifiable CRS' toast on first open; no toast on the second; basemap remains off."
    why_human: "Toast display and once-only behaviour require on-device verification."
  - truth: "Settings lets the user toggle raster.enabled and pick an MBTiles file via SAF; the picked file is copied to the app cache dir off-thread and the config is persisted."
    test: "Open Settings, toggle raster on, pick an .mbtiles via SAF, observe the copy banner, restart the app."
    expected: "File copied to cacheDir/raster/basemap.mbtiles; project.json raster section persisted; basemap loads on next Start_MAP."
    why_human: "SAF picker, off-thread copy banner, and persistence need device verification."
  - truth: "Selecting a GeoTIFF in Settings shows a conversion toast and does not set the raster file."
    test: "Open Settings, pick a .tif/.tiff file via SAF."
    expected: "Toast 'GeoTIFF is not supported directly. Convert to MBTiles offline and re-pick.'; raster file label unchanged."
    why_human: "Toast and Settings state need on-device verification."
human_verification:
  - test: "MBTiles basemap renders as bottom layer"
    expected: "With raster.enabled true and a valid Web Mercator MBTiles archive, tiles render beneath vector layers with no memory blowup."
    why_human: "Visual rendering and memory behaviour need on-device verification."
  - test: "Unclassifiable CRS skipped with single toast"
    expected: "Archive with non-Web-Mercator CRS shows one toast and basemap stays off; no crash."
    why_human: "Toast and skip behaviour need on-device verification."
  - test: "Settings raster configuration"
    expected: "Toggle, SAF pick, off-thread cache copy, and persistence work; GeoTIFF shows conversion toast."
    why_human: "UI flow and file I/O need on-device verification."
audit_acknowledged:
  milestone: v1.0
  at: 2026-11-23
  status: human_needed
---

# Phase 6: Raster Basemap Overlay Verification Report

**Phase Goal:** An offline raster basemap displays as the bottom layer without memory blowup or regressions (MBTiles reader via built-in SQLite, Canvas rendering, CRS handling, memory-safe decode (8-bit, <=50MB, tiled), feature-flagged).

**Verified:** 2026-11-23T19:30:00Z
**Status:** human_needed
**Re-verification:** No — initial verification

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | MBTiles reader opens a readonly SQLite archive, reads metadata (format, minzoom, maxzoom, bounds), returns tile bytes with TMS row flip; rejects vector (pbf/mvt) and corrupt/unreadable archives. | ✓ VERIFIED | `MbTilesReader.kt`; `MbTilesReaderTest` (open+metadata+tile, corrupt, missing, vector) pass |
| 2 | `RasterCrs` classifies archive as WEB_MERCATOR for Spherical Mercator/EPSG:3857 and UTM_MISMATCH/UNKNOWN otherwise. | ✓ VERIFIED | `RasterCrs.kt`; `RasterCrsTest` pass |
| 3 | `Mercator` converts between tile z/x/y and Web Mercator metres and lat/lon with no external deps. | ✓ VERIFIED | `Mercator.kt`; `MercatorTest` pass (full-extent z0 + round-trip) |
| 4 | `DecodeGuard` rejects payloads whose decoded pixel count exceeds the 50 MB guard (at 4 bytes/px) and decodes with RGB_565 + inSampleSize. | ✓ VERIFIED | `DecodeGuard.kt`; `DecodeGuardTest` pass (tiny PNG decodes, oversized returns null) |
| 5 | `TileCache` is an LRU keyed by z/x/y whose total byte size never exceeds its cap. | ✓ VERIFIED | `TileCache.kt`; `TileCacheTest` pass (eviction over cap) |
| 6 | `RasterConfig` parses/serialises the raster section (enabled, file, crs) in project.json with enabled defaulting to false. | ✓ VERIFIED | `RasterConfig.kt`; `RasterConfigTest` pass (default-disabled, round-trip, malformed) |
| 7 | With raster.enabled true and a valid MBTiles archive, the basemap renders as the bottom layer beneath vector layers. | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `RasterLayer.kt` + `MapCanvasView.onDraw` bottom-layer hook + `MapActivity.startMap()` load path present and wired; no behavioural test exercises rendering |
| 8 | With raster.enabled false (default), the map renders as before with no basemap and no regression. | ✓ VERIFIED | Default `rasterEnabled = false`, `rasterLayer = null`; draw path guarded by `if (rasterEnabled && rasterLayer != null)`; full unit suite green |
| 9 | An unclassifiable archive shows a single toast and leaves the basemap off. | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `MapActivity` classifies once, toasts on UTM_MISMATCH/UNKNOWN, guards repeat toasts via `loadedRasterPath`; toast display needs device verification |
| 10 | Settings lets the user toggle raster.enabled and pick an MBTiles file via SAF; the picked file is copied to the app cache dir off-thread and the config is persisted. | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `SettingsActivity` raster section, `pickRaster` SAF launcher, off-thread cache copy, `RasterConfig.toJson` persistence present; SAF/copy flow needs device verification |
| 11 | The basemap shares the 40 MB bitmap budget and decodes only current-viewport tiles. | ✓ VERIFIED | `MapCanvasView.trimCaches()` called before raster draw; `RasterLayer.tileKeysForViewport()` computes viewport tile set; `TileCache` capped at 20 MB |
| 12 | `RasterFormat.classify` returns MBTILES/GEOTIFF/UNKNOWN by extension (case-insensitive). | ✓ VERIFIED | `RasterFormat.kt`; `RasterFormatTest` pass (.mbtiles, .tif, .tiff, .MBTILES, .png) |
| 13 | Selecting a GeoTIFF in Settings shows a conversion toast and does not set the raster file. | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `SettingsActivity` calls `RasterFormat.classify` before cache copy; GEOTIFF/UNKNOWN toast and return; toast/state need device verification |
| 14 | Offline conversion policy documented in `docs/RASTER_BASEMAP.md` (MBTiles supported; GeoTIFF via offline conversion; mil.nga:tiff 3.0.0 future option). | ✓ VERIFIED | `docs/RASTER_BASEMAP.md` exists and references MBTiles and mil.nga:tiff |
| 15 | No GeoTIFF decoder dependency added in this phase. | ✓ VERIFIED | `app/build.gradle.kts` / `build.gradle.kts` contain no mil.nga / tiff / mbtiles / geotiff entries |

**Score:** 11/15 truths verified (4 present-but-behavior-unverified)

### Deferred Items

None.

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `app/src/main/java/org/shppointcap/app/map/raster/MbTilesReader.kt` | Minimal in-house MBTiles reader on SQLiteDatabase | ✓ VERIFIED | open/tile/close; metadata; TMS flip; vector/corrupt rejection |
| `app/src/main/java/org/shppointcap/app/map/raster/RasterCrs.kt` | Archive CRS classification | ✓ VERIFIED | WEB_MERCATOR/UTM_MISMATCH/UNKNOWN + isSupported |
| `app/src/main/java/org/shppointcap/app/map/raster/Mercator.kt` | Web Mercator math | ✓ VERIFIED | tile<->metres, metres<->lat/lon, tileBoundsMetres |
| `app/src/main/java/org/shppointcap/app/map/raster/DecodeGuard.kt` | Size- and bit-depth-guarded decode | ✓ VERIFIED | 50 MB guard, RGB_565, inSampleSize |
| `app/src/main/java/org/shppointcap/app/map/raster/TileCache.kt` | Byte-capped LRU tile cache | ✓ VERIFIED | LruCache, sizeOf=allocationByteCount |
| `app/src/main/java/org/shppointcap/app/map/raster/RasterConfig.kt` | Feature-flagged raster section | ✓ VERIFIED | parse/toJson, default disabled |
| `app/src/main/java/org/shppointcap/app/map/raster/RasterLayer.kt` | Bottom-layer renderer | ✓ VERIFIED | viewport tile keys, decode+cache, drawBitmapMesh |
| `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt` | rasterLayer property + bottom-layer draw | ✓ VERIFIED | rasterLayer/rasterEnabled, guarded draw, trimCaches |
| `app/src/main/java/org/shppointcap/app/MapActivity.kt` | Start_MAP load path + CRS + toast | ✓ VERIFIED | open, classify, construct or toast once |
| `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` | Toggle + SAF picker + cache copy | ✓ VERIFIED | raster section, pickRaster, persist |
| `app/src/main/java/org/shppointcap/app/map/raster/RasterFormat.kt` | Extension classifier | ✓ VERIFIED | MBTILES/GEOTIFF/UNKNOWN |
| `docs/RASTER_BASEMAP.md` | Offline conversion policy | ✓ VERIFIED | MBTiles + mil.nga:tiff reference |

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|-----|--------|---------|
| `MbTilesReader.kt` | `android.database.sqlite.SQLiteDatabase` | openDatabase readonly + rawQuery | ✓ WIRED | `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` |
| `TileCache.kt` | `android.util.LruCache` | size-based eviction by byte count | ✓ WIRED | `LruCache<String, Bitmap>` with `sizeOf` |
| `RasterConfig.kt` | `org.json.JSONObject` | parse/write raster section | ✓ WIRED | optJSONObject/optBoolean, root.put |
| `RasterLayer.kt` | `MbTilesReader.kt` | tile bytes -> DecodeGuard -> TileCache | ✓ WIRED | `reader.tile(z,x,y)` in loadTiles (same package) |
| `RasterLayer.kt` | `Mercator.kt` | tile bounds -> screen positions | ✓ WIRED | `Mercator.tileBoundsMetres`, `mercatorMetresToLatLon` |
| `MapActivity.kt` | `RasterConfig.kt` | parse raster section from project.json | ✓ WIRED | `RasterConfig.parse(projectDocText())` |
| `SettingsActivity.kt` | `RasterConfig.kt` | persist raster section | ✓ WIRED | `RasterConfig.toJson(...)` in 3 persist paths |
| `SettingsActivity.kt` | `RasterFormat.kt` | classify picked extension | ✓ WIRED | `RasterFormat.classify(displayName)` before copy |

Note: the automated `verify.key-links` heuristic reported false negatives for the same-package references (RasterLayer -> MbTilesReader/Mercator) and the two RasterConfig/Settings links because it keys on import lines; manual grep confirms the references (RasterLayer uses MbTilesReader 11 times and Mercator; MapActivity uses RasterConfig 2 times; SettingsActivity uses RasterConfig 6 times and RasterFormat 4 times). These are WIRED.

### Data-Flow Trace (Level 4)

| Artifact | Data Variable | Source | Produces Real Data | Status |
|----------|---------------|--------|--------------------|--------|
| `RasterLayer` | tile bitmap | `MbTilesReader.tile()` -> `DecodeGuard.decode()` -> `TileCache` | Yes (archive bytes) | ✓ FLOWING |
| `MapCanvasView` | rasterLayer | `MapActivity.startMap()` (config-gated) | Yes when enabled | ✓ FLOWING |
| `RasterConfig` | enabled/file/crs | project.json | Yes | ✓ FLOWING |

### Behavioral Spot-Checks

| Behavior | Command | Result | Status |
|----------|---------|--------|--------|
| Raster unit tests (7 files) | `./gradlew :app:testStandardDebugUnitTest --tests "org.shppointcap.app.map.raster.*"` | BUILD SUCCESSFUL | ✓ PASS |
| Full app unit suite | `./gradlew :app:testStandardDebugUnitTest` | BUILD SUCCESSFUL | ✓ PASS |
| Kotlin compile (standard debug) | `./gradlew :app:compileStandardDebugKotlin` | BUILD SUCCESSFUL (via tests) | ✓ PASS |
| No new dependencies | grep mil.nga/tiff/mbtiles/geotiff in build.gradle.kts | no matches | ✓ PASS |

### Anti-Patterns Found

None. No TODO/FIXME/XXX/TBD/HACK/PLACEHOLDER markers or empty implementations in the raster files; all `return null` sites are legitimate failure paths.

### Human Verification Required

1. **MBTiles basemap renders as bottom layer** — Enable raster in Settings, pick a valid Web Mercator MBTiles archive, run Start_MAP, pan/zoom. Expected: tiles render beneath vector layers, no OOM, vectors on top. Why human: visual rendering and memory behaviour.

2. **Unclassifiable CRS skipped with single toast** — Configure an archive with a non-Web-Mercator CRS (or UTM sidecar mismatch), run Start_MAP twice. Expected: one 'Raster basemap skipped: unclassifiable CRS' toast on first open, none on second, basemap stays off, no crash. Why human: toast display and once-only behaviour.

3. **Settings raster configuration flow** — Open Settings, toggle raster on, pick an .mbtiles via SAF, observe copy banner, restart app. Expected: file copied to cacheDir/raster/basemap.mbtiles, project.json raster section persisted, basemap loads on next Start_MAP. Why human: SAF picker, off-thread copy, persistence.

4. **GeoTIFF selection rejected** — Open Settings, pick a .tif/.tiff via SAF. Expected: conversion toast shown, raster file label unchanged. Why human: toast and Settings state.

### Gaps Summary

No gaps blocking goal achievement. All 12 required artifacts exist and pass the substantive checks; all key links are wired; the full unit suite is green and no new dependencies were added. Four truths are present-and-wired but assert on-device rendering/toast/SAF behaviour that unit tests cannot exercise; they are routed to human verification, so the phase status is `human_needed` rather than `passed`. Automated verification cannot certify the visual bottom-layer rendering or the toast/SAAF flows; on-device confirmation is required before declaring the phase fully complete.

---

_Verified: 2026-11-23T19:30:00Z_
_Verifier: the agent (gsd-verifier)_
filePath: /home/mircea/projects/ShpPointCap/.planning/phases/06-raster-basemap-overlay/06-VERIFICATION.md
