# Feature Landscape

**Domain:** Android offline point-collection app (forestry crews, shapefile-based, user-owned data)
**Researched:** 2026-11-20
**Overall confidence:** LOW (web search only; no authoritative docs; competitor claims are marketing material)

## Table Stakes

Features users expect. Missing = product feels incomplete. The app already ships most of these (validated in PROJECT.md); listed here as the baseline a field crew will compare against.

| Feature | Why Expected | Complexity | Notes |
|---------|--------------|------------|-------|
| Offline point/line/polygon capture by GPS | Core job of a field collector; all competitors (Mapit, SField, Fulcrum, GeoODK) lead with it | Low (exists) | App already does POINT/LINE/POLYGON read+write via ShpFormat |
| Offline capture with no connectivity | Fieldwork happens out of cell range; "offline-first" is the default expectation now | Low (exists) | No INTERNET permission by design |
| Save to user-owned shapefiles (.shp/.shx/.dbf/.prj) | Crews hand data to GIS analysts; shapefile is the lingua franca | Low (exists) | ShpFormat + ShpAuxiliaryExporter write sidecars |
| Project/layer management (multi-map .json, Start_MAP chooser) | Crews switch between stands/areas; single map is unusable | Low (exists) | project.json + LayerStyle fuzzy matching |
| Layer styling engine (colors, symbols, order, per-layer toggles) | Need to distinguish stands, roads, water | Low (exists) | LayerStyle, project.json |
| GPS accuracy readout (HDOP/PDOP/satellite count) | Crews must know whether a fix is trustworthy before recording | Medium | App stores fix but does not yet gate recording on accuracy; competitor standard |
| Track recording (track.shp + GPX) | Reconnaissance routes are part of deliverable | Low (exists) | 10 s ticker + outlier rejection (≤500 m jump) |
| Add/import layer (copy sidecars into Layers folder) | Crews bring reference layers (roads, boundaries) into the field | Low (exists) | LayerImport helpers |
| Remove layer (soft delete, visible:false, no file deletion) | Prevent accidental data loss; "remove" must not delete files | Low (exists) | By design |
| Single-UTM policy + CRS classification | Mixed zones silently corrupt coordinates; must be enforced | Medium (exists) | Utm.classify, LayerCrs; Albers support |
| Bbox-skipping reader for large shapefiles | 21 MB delineation layers would OOM naive readers | Medium (exists) | Performance, not feature, but expected at scale |
| Autosave / save-edits guard (never clobber unsaved edits) | Data loss is the #1 complaint in field apps | Medium (exists) | writeBusy guard; "Saving…" banner |
| Crash log + recovery dialog | Field devices crash; losing the session is unacceptable | Low (exists) | crash.log + one-line summary on next launch |
| Settings page (CRS, zoom, go-to, pickers) | Per-project configuration expected | Low (exists) | SettingsActivity |

## Differentiators

Features that set the product apart. Not expected, but valued. Ordered by value to a forestry crew and alignment with the project's "no data loss / complete & accurate" core value.

| Feature | Value Proposition | Complexity | Notes |
|---------|-------------------|------------|-------|
| Data-integrity verification pass (shapefile round-trip check) | Prove no data loss across save/load/edit cycles; core value | Medium | Active requirement; needs unit + on-device tests; ShpFormat header/record counts vs in-memory counts |
| Completeness/accuracy verification report | Field attributes, coords, CRS checked before delivery; catches missing Name/15, NaN coords, wrong zone | Medium-High | Active requirement; validation rules per layer (required fields, value domains, coordinate bounds, single-UTM policy) |
| GPS accuracy gating before recording | Refuse to record a point below a configurable accuracy threshold (e.g. ≤10 m) instead of silently storing bad fixes | Medium | Competitor standard (ND DEQ SOP ≤10 m); prevents "garbage in" |
| Position averaging (N fixes) | Sub-meter-ish stability for a point by averaging multiple fixes; standard in Mapit/Fulcrum | Medium | New capability; needs outlier rejection + convergence indicator |
| Integrity checksums on export (SHA-256 manifest) | Detect missing/changed/damaged export contents; SamplingTrack-style integrity.json | Low | Low cost, high trust; aligns with "no data loss" |
| Heal problem layers (missing sidecars, CRS, duplicate spec rows) | Repair legacy/broken layers instead of failing to load | Medium | Active requirement; ShpAuxiliaryExporter.writeCrsSidecars already writes only-if-missing |
| Raster basemap overlay (MBTiles) | Context for collection (aerial/topo) offline; expected by modern apps | High | Deferred (future phase); MBTiles is the de-facto offline raster standard (SQLite tile store) |
| Raster basemap overlay (GeoTIFF) | Direct use of drone/aerial imagery without MBTiles conversion | High | Deferred; requires GDAL-style decode or a tile pyramid; heavier than MBTiles |
| Export to additional formats (GeoJSON, KML, GPX, CSV) | Interop with non-GIS stakeholders | Medium | Shapefile already there; CSV/GeoJSON are low-friction wins |
| Duplicate-point detection | Prevent re-collecting the same stand/feature; flags potential duplicates by proximity + Name | Medium | Fulcrum-style; valuable for QA |
| Required-field enforcement at save time | Block save if required fields (Name, etc.) empty; data completeness | Low-Medium | Complements MOB Name/15 rule |
| GNSS satellite/accuracy metadata stored per point | Store HDOP/PDOP/fix type with each point for later QA | Low | DBF schema addition; valuable for deliverable credibility |
| Undo/redo edit buffer | Recover from mis-taps in the field | Medium (exists partially) | UndoOp sealed hierarchy exists; verify coverage |

## Anti-Features

Features to explicitly NOT build. Aligned with Out of Scope in PROJECT.md and the offline-first/file-based design.

| Anti-Feature | Why Avoid | What to Do Instead |
|--------------|-----------|-------------------|
| Multi-user/cloud sync | Breaks offline-first, file-based, user-owned-data model; huge scope | Keep file-based; users share via copy/export of shapefiles |
| Forestry sampling code (.dat, ODS/XLSX, species math, QA) | Stripped in fork deliberately; out of scope | Stay a generic point collector; forestry math lives in GCap |
| Desktop module | Not needed for field app; doubles maintenance | Keep two-module (app + gcap-core) split |
| Internet permission / online map services (WMS/WFS/WMTS) | Violates offline-first constraint and security posture | Offline basemaps only (MBTiles/GeoTIFF); no INTERNET permission |
| Proprietary server dependency (ArcGIS FeatureServer, etc.) | Field work must not depend on connectivity or vendor lock-in | File-based storage; user owns data |
| Vector tile rendering engine (Mapbox/MapLibre) | Massive dependency and memory cost; not needed for point collection | Keep existing Canvas-based renderer + bbox-skipping reader |
| Real-time multi-crew position sharing (TAK/Meshtastic) | Out of scope; safety/comms concern; connectivity | Out of scope; use radios |
| Auto-send/submission to cloud on connectivity | Conflicts with "user owns data" and file-based model | Manual export/copy by user |
| Rewriting .prj to a different CRS | Relabeling corrupts coordinates silently (points plot near origin) | Hard rule: follow whatever .prj says; never relabel |
| Deleting files on "remove layer" | Data loss risk | Soft delete (visible:false) only |
| Storing rasters as raw GeoTIFF tiles at runtime | Memory/perf; GeoTIFF decode is heavy on mobile | Convert to MBTiles offline (via GDAL/QGIS) OR decode with bounds + overviews |
| Background location recording / route tracking without consent | Privacy + battery; not a collection need | On-demand track recording only, user-initiated |

## Feature Dependencies

```
Data-integrity verification pass → Completeness/accuracy verification report
  (need a stable round-trip baseline before reporting)

Completeness/accuracy verification → Required-field enforcement at save time
  (rules defined by verification become save-time gates)

GPS accuracy gating → GNSS satellite/accuracy metadata stored per point
  (need stored accuracy to gate and to audit)

Raster basemap overlay (MBTiles) → Raster basemap overlay (GeoTIFF)
  (MBTiles is the simpler, standard path; GeoTIFF is the harder conversion)

Heal problem layers → Data-integrity verification pass
  (healing is the remediation step after verification detects issues)

Export to additional formats → Integrity checksums on export
  (checksums cover whatever is exported)

Position averaging → GPS accuracy gating
  (averaging needs per-fix accuracy to weight/discard outliers)
```

## MVP Recommendation

Prioritize (in order, matching "verification before new features"):
1. Data-integrity verification pass (no data loss across save/load/edit) — core value, first.
2. Completeness/accuracy verification report (field attributes, coords, CRS) — core value, second.
3. Security/permission hardening (SAF grants, crash safety) — protects the data above.
4. Heal problem layers (missing sidecars, CRS, duplicate spec rows) — remediation.
5. GPS accuracy gating + GNSS metadata stored per point — accuracy improvement, low cost.
6. Integrity checksums on export — trust, low cost.

Defer: Raster basemap overlay (MBTiles then GeoTIFF) — high complexity, only after stability verified. Position averaging, duplicate detection, additional export formats — valuable but not blocking core value; schedule after raster or in parallel if capacity.

## Sources

- Competitor capability lists: Mapit GIS (mapit-gis.com), SField (ahmedseko.com), Fulcrum (fulcrumapp.com), GIS Cloud (giscloud.com), GeoODK/ODK (geoodk.com), SurveyCTO (support.surveycto.com), Geocollect (tlgeo.xyz), Gaia GPS (help.gaiagps.com) — marketing material, LOW confidence.
- Field data quality/QA practices: ND DEQ SOP 7.38 GPS Data Collection; Georgia DOT GPS Data Collection Policy 8085-2; ITRC EDM field data QA/QC; GBIF data mobilization validation checks; Fulcrum "Geospatial data collection: definitive guide" (2026); "GIS Data Collection for Social Scientists" (spatialturn.github.io) — MEDIUM confidence for QA concepts.
- Offline raster standards: MBTiles (Mapbox SQLite tile store), GeoTIFF import limits (Gaia GPS: 4 GB MBTiles / 1 GB GeoTIFF), GDAL conversion commands (gdal_translate -of MBTILES) — MEDIUM confidence.
- SamplingTrack integrity.json (SHA-256 checksums) pattern — LOW confidence (single small project).
- Confidence: LOW overall because all sources are web search results without peer-reviewed or official spec documents; competitor claims are marketing. Tag claims accordingly when used in requirements.
EOF
echo written