# Forest Point Collector (ShpPointCap)

## What This Is

Standalone Android point-collector app (forked from BAF_cap/GCapAndroid) for collecting GPS points into shapefiles. Keeps only the GPS_MAP stack; offline-first, file-based, user-owned shapefiles. Used by forestry crews for ground data collection.

## Core Value

No data loss and complete, accurate collected data. Verification of existing behavior and data integrity comes first; new capabilities (like raster support) come later.

## Requirements

### Validated

- ✓ POINT/LINE/POLYGON shapefile read+write (ShpFormat) — existing
- ✓ SAF + internal storage backends (GCapStorage) — existing
- ✓ UTM projection all zones 7-11 (Utm.classify) — existing
- ✓ Albers projection support — existing
- ✓ Layer styling engine (LayerStyle, project.json) — existing
- ✓ Layer settings page (per-layer toggles, symbols, order) — existing
- ✓ General settings page (CRS, autosave, zoom, go-to, pickers) — existing
- ✓ MOB button + Name/15 rule — existing
- ✓ Project files (multi-map .json, Start_MAP chooser) — existing
- ✓ Main page 6×4 function grid + 17 overlays — existing
- ✓ Bbox-skipping reader for large shapefiles — existing
- ✓ Single-UTM policy + WGS84 round-trip — existing
- ✓ Track recording (track.shp + GPX) — existing
- ✓ Add layer import (copy sidecars into Layers folder) — existing
- ✓ Remove layer (visible:false, no file deletion) — existing

### Active

- [ ] Verify no data loss across save/load/edit cycles (unit + on-device)
- [ ] Verify collected data completeness and accuracy (field attributes, coords, CRS)
- [ ] Security/permission hardening (SAF grants, storage, crash safety)
- [ ] Add raster capability (later phase)
- [ ] Heal problem layers (missing sidecars, CRS, duplicate spec rows)

### Out of Scope

- Forestry sampling code (.dat, ODS/XLSX, species math, QA) — stripped in fork, not re-added
- Desktop module — not needed for field app
- Multi-user/cloud sync — offline-first, file-based by design

## Context

Brownfield Android app (Kotlin, Gradle, app + gcap-core modules). 73+ JVM tests, both release flavors signed. Existing codebase map in .planning/codebase/. User reports app tested and working; focus shifts to verification and eventual improvement. Raster support is a future capability, not current scope.

## Constraints

- **Tech stack**: Kotlin/Android, Gradle (app + gcap-core); keep two-module split
- **Compatibility**: BV9800 (Android 9) and Standard (Android 8+) flavors must both build
- **Offline**: No INTERNET permission; all data in user-owned shapefiles
- **Storage**: Android 11+ blocks plain File fallback; SAF pick required for data folder
- **Data safety**: Save Edits must never clobber unsaved edits; POINTS.shp Name field text/15

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Verification before new features | User priority: no data loss, completeness, accuracy | — Pending |
| Raster capability deferred | Verification first; raster after stability | — Pending |
| Offline-first file-based storage | Field use, no connectivity; user owns data | ✓ Good |

---
*Last updated: 2026-11-20 after initialization*