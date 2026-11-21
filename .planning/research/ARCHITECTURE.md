# Architecture Research

**Domain:** Android offline point-collection (shapefile-based, forestry field use)
**Researched:** 2026-11-20
**Confidence:** HIGH (grounded in the existing ShpPointCap codebase map + QField/osmdroid/Android offline-first references)

## Standard Architecture

### System Overview (existing baseline)

ShpPointCap is already a working two-module Android app. The architecture below is the *current* shape, which verification and raster work must plug into without breaking.

```
┌─────────────────────────────────────────────────────────────────────┐
│                       Application Layer                              │
│  CollectorApp (process singleton) · MapActivity (launcher, session)   │
│  SettingsActivity · LayerSettingsActivity                            │
├──────────────────┬──────────────────┬────────────────────────────────┤
│   MapCanvasView  │   LayerStyle     │   Utm / Albers                 │
│  (render/cache)  │  (project.json)  │  (projection math, pure)       │
│  app/.../map/    │  app/.../map/    │  app/.../map/                  │
├──────────────────┴──────────────────┴────────────────────────────────┤
│                   Storage / Shapefile Layer                          │
│  MapFileDir (SafMapDir / FileMapDir) · GCapStorage (backends)        │
│  ShpFormat (gcap-core) · ShpAuxiliaryExporter                       │
├─────────────────────────────────────────────────────────────────────┤
│                       Device Storage (SAF tree / app-private dir)     │
│  GPS_MAP/*.shp,.shx,.dbf,.prj,.cpg,.shp.xml,.apl  · <project>.json  │
└─────────────────────────────────────────────────────────────────────┘
```

### Target Architecture (with verification + raster integrated)

```
┌─────────────────────────────────────────────────────────────────────┐
│  App / UI Layer: Activities (Map, Settings, LayerSettings)            │
│  + NEW: VerifyActivity? (optional) — read-only integrity report      │
├─────────────────────────────────────────────────────────────────────┤
│  Map Engine Layer: MapCanvasView (+ NEW RasterLayer slot)            │
│  LayerStyle · Utm/Albers · NEW: RasterTileProvider (optional)        │
├─────────────────────────────────────────────────────────────────────┤
│  Verification Layer (NEW, mostly in :gcap-core + app tests):          │
│  ShapefileRoundTripVerifier · CrsFidelityChecker · SidecarSentinel   │
│  StoragePermissionChecker · CrashLogReporter                        │
├─────────────────────────────────────────────────────────────────────┤
│  Storage / Shapefile Layer: MapFileDir · GCapStorage · ShpFormat      │
│  · ShpAuxiliaryExporter · NEW: RasterFileReader (MBTiles/GeoTIFF)    │
├─────────────────────────────────────────────────────────────────────┤
│  Device Storage (SAF tree / app-private): shapefiles + raster files   │
└─────────────────────────────────────────────────────────────────────┘
```

### Component Responsibilities

| Component | Responsibility | Typical Implementation | Module |
|-----------|----------------|------------------------|--------|
| `CollectorApp` | Process singleton: SAF tree URI, active project, crash handler, storage backend selection, global bitmap budget | Android `Application` + SharedPreferences | `:app` |
| `MapActivity` | Main screen orchestration: 6×4 grid, map lifecycle, editing, track recording, GPS, overlays, threading discipline | Single Activity, programmatic UI | `:app` |
| `MapCanvasView` | North-up UTM canvas, dirty-layer render cache (40 MB LRU), symbol drawing, **raster background slot** | Custom `View`, bitmap cache | `:app` |
| `LayerStyle` | Project model parse/serialize, fuzzy layer matching, CRS resolution, settings merge | Pure Kotlin object + `org.json` | `:app` |
| `Utm` / `Albers` | WGS84↔UTM, BC Albers, CRS classification (`classify`, `LayerCrs`) | Pure math, no Android deps | `:app` |
| `MapFileDir` (`SafMapDir`/`FileMapDir`) | Byte-level folder access with cached listings/bytes | SAF / `java.io.File` | `:app` |
| `GCapStorage` (app/core) | Root/subfolder file read/write/delete (SAF tree or app-private) | Interface + `InternalStorage`/`SafStorage` | both |
| `ShpFormat` | Shapefile/DBF read+write, headers, CRS sidecar helpers, bounds-safe parsing | Pure JVM, fuzz-tested | `:gcap-core` |
| `ShpAuxiliaryExporter` | Writes `.prj`/`.cpg`/`.shp.xml`/`.apl` sidecars **only if missing** (never overwrites) | Pure JVM | `:gcap-core` |
| `VerificationEngine` (NEW) | Round-trip shapefile read→write→read equality; CRS fidelity; sidecar byte-identity; storage permission probes | JUnit + on-device harness | `:gcap-core` + `:app` tests |
| `RasterTileProvider` (NEW, deferred) | Read MBTiles/GeoPackage tile archives and serve `Bitmap` tiles in working UTM zone | Android `SQLiteDatabase` (MBTiles) or osmdroid | `:app` (new package `map/raster/`) |
| `RasterLayer` (NEW, deferred) | Background raster drawn first in `MapCanvasView`, clipped to viewport, respecting 40 MB budget | Custom `MapLayer`-like holder | `:app` |

## Recommended Project Structure (additions only)

```
app/src/main/java/org/shppointcap/app/
├── map/
│   ├── MapCanvasView.kt          # add RasterLayer slot + draw order
│   ├── ... (existing)
│   └── raster/                   # NEW, deferred phase
│       ├── RasterTileProvider.kt # MBTiles/GeoPackage tile reader
│       ├── RasterLayer.kt        # viewport-clipped background layer
│       └── RasterCrs.kt          # raster CRS → working zone transform
├── verify/                       # NEW, verification phase
│   ├── DataIntegrityReport.kt    # aggregate pass/fail summary
│   └── StoragePermissionProbe.kt # SAF grant checks
gcap-core/src/main/kotlin/org/gcap/core/
├── ShpFormat.kt                  # existing; add round-trip helpers
├── ShpAuxiliaryExporter.kt       # existing
└── verify/                       # NEW
    ├── ShapefileRoundTrip.kt     # read→write→read equality
    └── CrsFidelity.kt            # .prj round-trip check
```

### Structure Rationale

- **Verification lives in `:gcap-core` first.** Shapefile round-trip logic is pure JVM and already has 73+ tests; putting verification there keeps it fast (JVM, no emulator) and reusable. Only storage-permission and SAF-grant probes need `:app`.
- **Raster is a separate `map/raster/` package** so it can be feature-flagged and excluded from the base build until the raster phase. It must not leak into `ShpFormat` or `LayerStyle`.
- **No new module.** Keep the two-module split (`:app` + `:gcap-core`); raster and verification are packages, not modules. Adding a module would break the Gradle flavor matrix (standard/bv9800).

## Architectural Patterns

### Pattern 1: Dirty-Layer Render Cache (existing, keep)

**What:** Only layers whose shapes, style, or viewport changed re-render; the rest blit a cached bitmap. Layers with < 30 shapes skip the cache to bound memory.
**When to use:** Every map redraw. Raster background participates as the *first* dirty layer (it is re-tiled only on pan/zoom, not on vector edits).
**Trade-offs:** Big memory savings on a 3 GB phone; complexity in cache invalidation. Raster tiles must respect the same 40 MB global budget — a full-screen raster bitmap is ~5 MB on a 1080-wide canvas, so the LRU must evict vector caches when a raster is active.

### Pattern 2: Write-Behind with `writeBusy` Guard (existing, keep)

**What:** All SAF writes run on a worker thread via `runWrite()`; a `writeBusy` flag prevents re-entrancy; "Saving…" banner shown.
**When to use:** Save Edits, MOB (first creation), track stop, and any raster cache write.
**Trade-offs:** ANR avoidance on slow phones; serializes writes (no concurrent save). Raster must never write on the UI thread either.

### Pattern 3: Verification-as-Tests, Not Runtime (recommended)

**What:** Data-integrity checks run as JUnit tests (round-trip, CRS fidelity, sidecar byte-identity, fuzz) plus a small on-device smoke harness, rather than as a runtime "verify" button that re-reads everything.
**When to use:** Every change to `ShpFormat`, `ShpAuxiliaryExporter`, `LayerStyle`, or storage backends. Gate merges on green tests.
**Trade-offs:** Fast feedback (JVM tests ~seconds), no field-device dependency; but cannot catch SAF-specific quirks (case-insensitive storage, SAF latency) — those need the on-device smoke harness.

### Pattern 4: Raster as Pre-Tiled MBTiles (recommended, deferred)

**What:** Raster is delivered as MBTiles (SQLite tile archive) or GeoPackage, read with Android's built-in `SQLiteDatabase`/`SQLiteOpenHelper`. Tiles are decoded with `BitmapFactory` and drawn into the canvas at the working UTM zone after an affine transform. No GDAL/PROJ native dependency.
**When to use:** Raster phase only. MBTiles is the lowest-risk format for an offline, no-network app.
**Trade-offs:** Pros: no native libs, no INTERNET permission, small APK, works on Android 8+. Cons: requires pre-tiled input (user tiles on desktop with QGIS/GDAL); no on-the-fly reprojection of arbitrary GeoTIFF; zoom levels fixed at tile time. Rejects full GeoTIFF-via-GDAL (too heavy for 3 GB phone, native build pain, matches QField's COG advice but without their GDAL stack).

### Pattern 5: CRS Follows `.prj` (hard rule, applies to raster too)

**What:** The app never relabels a file's CRS. Raster layers must declare their CRS via the MBTiles/GeoPackage metadata or a sidecar `.prj`; if it cannot be classified into the supported set (UTM 7–11, WGS84, BC Albers), the raster is skipped with a toast, exactly like vector layers.
**When to use:** Always.
**Trade-offs:** Prevents the (0,0)-plotting bug; pushes CRS correctness to the desktop where the user has QGIS.

## Data Flow

### Existing: Start_MAP Flow (unchanged)

1. `MapActivity.startMapFlow()` → `initMapDir()` resolves `MapFileDir` (SAF or internal), cached.
2. `loadSettings()` reads project.json (data folder first, assets fallback).
3. `ensureProject()` reconciles project.json with folder's `.shp` stems (off UI thread).
4. `layerLoader` builds `MapLayer` list: fuzzy-match specs to `.shp`, read header + `.prj`, classify CRS.
5. Layers added to `MapCanvasView.layers` in draw order.
6. `loadViewport()` (on `shapeLoader`) reads shape bytes per visible layer, filtered by viewport bbox.
7. `MapCanvasView.invalidate()` renders; "Loading… N/M" banner until complete.

### Existing: Save Edits Flow (unchanged)

1. `saveEdits()` → `commitEdits()`.
2. On worker thread (`runWrite()`), rebuild editable layer `.shp`/`.shx`/`.dbf` from in-memory shapes + labels.
3. Write via `MapFileDir.overwriteFile` (or `createFile` on first save).
4. `ShpAuxiliaryExporter.writeCrsSidecars` writes `.prj`/`.cpg` only if missing (never overwrites).
5. `writeBusy` guard prevents concurrent writes; "Saving…" banner.

### NEW: Verification Flow (verification phase)

1. Triggered by test harness (JVM) or an on-device smoke button (debug build only).
2. `ShapefileRoundTripVerifier` reads a golden `.shp`/`.shx`/`.dbf` → `ShpFormat` → in-memory shapes → writes to a temp folder → re-reads → asserts coordinate/attribute/CRS equality (tolerance 1e-6 m).
3. `CrsFidelityChecker` asserts `.prj` text is byte-identical after a round trip and after a MOB append.
4. `SidecarSentinel` asserts `.apl`/`.shp.xml`/`.qmd` are byte-identical before/after Save Edits and MOB (the ArcPad sentinel test).
5. `StoragePermissionProbe` (on-device) checks SAF grant persistence across process restart and storage permission absence.
6. Report aggregated as `DataIntegrityReport` (pass/fail per check, counts).

### NEW: Raster Flow (deferred raster phase)

1. User selects a raster file (MBTiles/GeoPackage) via SAF picker or it is listed in the data folder.
2. `RasterTileProvider` opens the archive (read-only `SQLiteDatabase`), reads tile metadata (bounds, min/max zoom, tile size, CRS).
3. `RasterCrs` classifies the raster CRS; if not in the supported set → skip with toast.
4. `MapCanvasView` adds a `RasterLayer` as the **first** (bottom) layer; its dirty flag is set on pan/zoom only.
5. On draw, `RasterLayer` computes the tile range covering the viewport, decodes each tile bitmap (LRU tile cache, capped), draws with the affine transform into working UTM.
6. Raster bitmaps count against the 40 MB global budget; when exceeded, vector layer caches evict first (raster is the basemap, must stay).

### State Management

- In-memory: `MapActivity` holds layers, edit buffers, undo stack, track points, GPS state, **raster layer handle**.
- Persisted: project JSON, shapefiles, raster archives on device storage.
- No database for vectors; raster uses SQLite internally (MBTiles format is SQLite) — that is the *file's* format, not an app database. The app must never create its own DB for field data (offline-first, file-based by design).

## Scaling Considerations

| Concern | At ~23 layers / 37 MB (current field) | At 100+ layers | At very large rasters |
|---------|----------------------------------------|----------------|----------------------|
| Memory | 40 MB bitmap LRU; bbox-skipping reader; dirty cache | Raise LRU carefully; consider layer virtualization (load on demand) | Cap raster tile cache separately; use COG-style tiled MBTiles; never decode full raster |
| I/O | Cached `folderChildren`; sidecar skip when `.prj` correct | Batch directory listings; avoid per-file SAF queries | MBTiles random access via SQLite (fast); avoid streaming huge GeoTIFFs |
| Threading | `layerLoader` (1) + `shapeLoader` (2) + worker writes | Keep; add a dedicated raster tile decoder thread | Decode tiles off UI thread; cache decoded bitmaps |
| Storage | SAF tree URI persisted | Same | Raster files are large (hundreds of MB); user manages via desktop; app never auto-downloads |

### Scaling Priorities

1. **First bottleneck (already hit):** SAF `listFiles()` per file → cached listing (fixed). Raster will re-introduce this if not careful — cache raster file metadata too.
2. **Second bottleneck:** Bitmap memory on 3 GB phones — the 40 MB budget is the guard; raster must share it, not bypass it.
3. **Third (raster only):** Tile decode latency on pan/zoom — pre-fetch adjacent tiles; keep tile cache.

## Anti-Patterns

### Anti-Pattern 1: GDAL/PROJ native stack on Android

**What people do:** Pull in GDAL/PROJ via NDK to read arbitrary GeoTIFFs and reproject on device.
**Why it's wrong:** Huge APK, native build pain, memory pressure on 3 GB phones, violates the "no native deps" simplicity; QField does this but is a full QGIS port.
**Do this instead:** Pre-tile on desktop into MBTiles/GeoPackage; read tiles with built-in SQLite. Reject arbitrary raster formats at the picker.

### Anti-Pattern 2: Raster as a new Activity / separate map

**What people do:** Build a second "raster viewer" screen.
**Why it's wrong:** Splits the field workflow; user must switch contexts; duplicates projection/canvas code.
**Do this instead:** Raster is a background layer inside the existing `MapCanvasView`, drawn first, behind all vectors.

### Anti-Pattern 3: Runtime "verify everything" button

**What people do:** Add a button that re-reads all shapefiles on the device to "verify".
**Why it's wrong:** O(n) I/O on a slow phone; user-facing, blocks field work; duplicates what tests should catch.
**Do this instead:** Verification is a test-harness concern (JVM + small on-device smoke). Ship a debug-only smoke button, not a release feature.

### Anti-Pattern 4: Letting raster bypass the bitmap budget

**What people do:** Allocate raster bitmaps outside the 40 MB LRU.
**Why it's wrong:** OOM-kill on 3 GB phones; the whole reason the budget exists.
**Do this instead:** Raster tiles count against the same budget; evict vector caches before raster.

### Anti-Pattern 5: Relabeling raster CRS

**What people do:** "Fix" a raster's CRS by overwriting its metadata to match the working zone.
**Why it's wrong:** Same as vector: tiles plot in the wrong place, file still opens.
**Do this instead:** Follow whatever the archive declares; skip if unclassifiable.

## Integration Points

### External Services

| Service | Integration Pattern | Notes |
|---------|---------------------|-------|
| None (no network) | N/A | No INTERNET permission; architecturally incapable of exfiltrating data |
| Desktop QGIS/GDAL | Pre-tile rasters into MBTiles on desktop; copy via USB/SD | User-managed; app only reads |

### Internal Boundaries

| Boundary | Communication | Notes |
|----------|---------------|-------|
| `:app` ↔ `:gcap-core` | Direct Kotlin calls (core is a library) | One-way: app depends on core, never reverse |
| Verification ↔ Storage | Verification reads through `MapFileDir`/`GCapStorage` | Read-only; must not write during verification |
| Raster ↔ MapCanvasView | `RasterLayer` registered in `layers` list, drawn first | Must respect dirty-flag + bitmap budget contracts |
| Raster ↔ Projection | `RasterCrs` → `Utm.classify` style classification | Reuse existing CRS classification, do not duplicate |
| Activities ↔ Storage | Via `CollectorApp.storage()` / `MapFileDir` | Threading discipline: no I/O on UI thread |

## Suggested Build Order (roadmap implications)

1. **Verification foundation (first).** Add round-trip + CRS fidelity + sidecar sentinel tests in `:gcap-core` and `:app` tests. Gate all later work on green. No new dependencies. Covers active requirements: "Verify no data loss", "Verify completeness/accuracy", "Heal problem layers".
2. **Storage/permission hardening.** SAF grant persistence probe, crash-log reporter improvements, `allowBackup` decision. Depends on (1) for test harness.
3. **Problem-layer healing.** Missing sidecars, CRS repair guidance, duplicate spec rows — uses verification tooling from (1). Depends on (1).
4. **Raster capability (last).** MBTiles reader, `RasterLayer`, canvas integration, tile cache, CRS classification reuse. Depends on (1)–(3) being green; introduces the only new runtime dependency class (SQLite tile reader, built-in). Feature-flagged until stable.

## Sources

- Existing codebase map: `.planning/codebase/ARCHITECTURE.md`, `STRUCTURE.md`, `INTEGRATIONS.md`, `CONCERNS.md`
- Project context: `.planning/PROJECT.md`, `DESIGN_REQUIREMENTS.md`
- QField ecosystem docs (offline raster formats, COG/MBTiles advice): docs.qfield.org
- QField build notes (GDAL/vcpkg, raster via QGIS providers): qfield.org
- osmdroid offline tile providers (MBTiles, GeoPackage, Mapsforge): osmdroid wiki
- Android offline-first app architecture guidance: developer.android.com
- "Do Punktu" geodetic field app architecture (local SQLite, osmdroid, Proj4J, module split): PMC article
- Honua Collect (offline-first, SQLCipher, GeoServices sync) — for comparison of sync-capable architectures (out of scope here)

---
*Architecture research for: Android offline point-collection (shapefile-based)*
*Researched: 2026-11-20*
