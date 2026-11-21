<!-- refreshed: 2026-11-20 -->
# Architecture

**Analysis Date:** 2026-11-20

## System Overview

```text
┌─────────────────────────────────────────────────────────────┐
│                    Android Application Layer                 │
│  CollectorApp (Application)  ·  MapActivity (launcher)       │
│  SettingsActivity  ·  LayerSettingsActivity                  │
├──────────────────┬──────────────────┬───────────────────────┤
│   MapCanvasView  │   LayerStyle     │   Utm / Albers        │
│  (render/cache)  │  (project.json)  │  (projection math)    │
│  `app/.../map/`  │  `app/.../map/`  │  `app/.../map/`       │
└────────┬─────────┴────────┬─────────┴──────────┬────────────┘
         │                  │                     │
         ▼                  ▼                     ▼
┌─────────────────────────────────────────────────────────────┐
│                  Storage / Shapefile Layer                   │
│  MapFileDir (SafMapDir / FileMapDir)  ·  GCapStorage        │
│  ShpFormat (gcap-core)  ·  ShpAuxiliaryExporter             │
└────────────────────────────┬────────────────────────────────┘
                             │
                             ▼
┌─────────────────────────────────────────────────────────────┐
│            Device Storage (SAF tree or app-private dir)       │
│  GPS_MAP/*.shp,.shx,.dbf,.prj,.cpg,.shp.xml,.apl            │
│  <project>.json (layer settings + map settings)             │
└─────────────────────────────────────────────────────────────┘
```

## Component Responsibilities

| Component | Responsibility | File |
|-----------|----------------|------|
| `CollectorApp` | Application state: SAF tree URI, active project, crash handler, storage backend selection | `app/src/main/java/org/shppointcap/app/CollectorApp.kt` |
| `MapActivity` | Main screen: 6×4 function grid, map lifecycle, editing, track recording, GPS listener, overlays | `app/src/main/java/org/shppointcap/app/MapActivity.kt` |
| `SettingsActivity` | General settings UI (CRS, autosave, zoom, go-to, layer pickers) persisted to project.json | `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` |
| `LayerSettingsActivity` | Per-layer styling/order/editable toggles persisted to project.json | `app/src/main/java/org/shppointcap/app/LayerSettingsActivity.kt` |
| `MapCanvasView` | North-oriented UTM canvas, dirty-layer render cache (40 MB LRU), symbols, overlays | `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt` |
| `LayerStyle` | Parse/match project.json specs to .shp files (fuzzy), settings parse/serialize, CRS resolution | `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt` |
| `Utm` | WGS84↔UTM projection, CRS classification (`classify`, `LayerCrs`), zone helpers | `app/src/main/java/org/shppointcap/app/map/Utm.kt` |
| `Albers` | BC Albers↔WGS84 conversion for province-wide layers | `app/src/main/java/org/shppointcap/app/map/Utm.kt` (bottom of file) |
| `SafMapDir` / `FileMapDir` | Byte-level access to the shapefile folder (SAF or plain dir), cached listings/bytes | `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt` |
| `LayerImport` | Pure helpers for "Add layer": grouping, naming, .prj decoding, sibling URIs | `app/src/main/java/org/shppointcap/app/map/LayerImport.kt` |
| `ShpFormat` | Shapefile/DBF read+write, headers, CRS sidecar helpers | `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt` |
| `ShpAuxiliaryExporter` | Writes .prj/.cpg/.shp.xml/.apl sidecars | `gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt` |
| `GCapStorage` (core) / `GCapStorage` (app) | Storage backend interface; app version adds `listRootJson` | `gcap-core/src/main/kotlin/org/gcap/core/GCapStorage.kt`, `app/src/main/java/org/shppointcap/app/GCapStorage.kt` |
| `InternalStorage` / `SafStorage` | Concrete storage backends (app-private dir / SAF tree) | `app/src/main/java/org/shppointcap/app/GCapStorage.kt` |
| `UiKit` | Programmatic button styling (Palette, action/command/display buttons) | `app/src/main/java/org/shppointcap/app/UiKit.kt` |

## Pattern Overview

**Overall:** Two-module Android app — a thin Android shell (`:app`) over a pure-JVM shapefile library (`:gcap-core`). Single-activity-per-screen, programmatic UI, offline, file-based state.

**Key Characteristics:**
- No XML layouts for the main screen; the 6×4 button grid and canvas are built in code (`MapActivity.onCreate`)
- Offline-first: no `INTERNET` permission; all data in user-owned shapefiles
- File-based state: project/layer settings in JSON; points in `.shp`/`.dbf`
- Background I/O: `layerLoader` (single thread) for map start, `shapeLoader` (2 threads) for viewport loads, worker thread for writes
- Rotation-safe: `android:configChanges` on all activities + manual `relayout()`

## Layers

**Application Layer:**
- Purpose: App lifecycle, global state, crash handling, storage backend selection
- Location: `app/src/main/java/org/shppointcap/app/CollectorApp.kt`
- Contains: `CollectorApp`, SharedPreferences access, project file read/write, backup logic
- Depends on: `GCapStorage` backends
- Used by: All activities

**Activity/UI Layer:**
- Purpose: Screens, user input, orchestration of map operations
- Location: `app/src/main/java/org/shppointcap/app/*Activity.kt`
- Contains: `MapActivity`, `SettingsActivity`, `LayerSettingsActivity`
- Depends on: Map canvas, LayerStyle, storage, projection
- Used by: Android framework (launcher intent)

**Map Engine Layer:**
- Purpose: Rendering, viewport culling, dirty-layer cache, symbol drawing
- Location: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt`
- Contains: `MapCanvasView`, `MapLayer`, symbol enums
- Depends on: `ShpFormat.Shape`, projection math
- Used by: `MapActivity`

**Projection Layer:**
- Purpose: Coordinate transforms and CRS classification
- Location: `app/src/main/java/org/shppointcap/app/map/Utm.kt`
- Contains: `Utm`, `Albers`, `LayerCrs`, `Crs`
- Depends on: none (pure math)
- Used by: `MapActivity`, `LayerStyle`

**Styling/Settings Layer:**
- Purpose: Project model parse, fuzzy layer matching, settings resolve
- Location: `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt`
- Contains: `LayerStyle` object, `LayerSpec`, `MatchResult`, `Settings`
- Depends on: `org.json`, `ShpFormat` (shape types)
- Used by: `MapActivity`, `SettingsActivity`, `LayerSettingsActivity`

**Data Access Layer:**
- Purpose: Byte-level folder access with caching
- Location: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`
- Contains: `MapFileDir`, `SafMapDir`, `FileMapDir`
- Depends on: Android SAF / `java.io.File`
- Used by: `MapActivity`

**Storage Backend Layer:**
- Purpose: Read/write files in the data folder (root + subfolders)
- Location: `app/src/main/java/org/shppointcap/app/GCapStorage.kt`
- Contains: `GCapStorage`, `InternalStorage`, `SafStorage`
- Depends on: Android SAF / `java.io`
- Used by: `CollectorApp`, `ShpAuxiliaryExporter`

**Shapefile Format Layer (`:gcap-core`):**
- Purpose: Parse/write `.shp`/`.shx`/`.dbf`, headers, sidecars
- Location: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt`, `ShpAuxiliaryExporter.kt`
- Contains: `ShpFormat`, `ShpAuxiliaryExporter`
- Depends on: `org.json` (core), Apache POI (core)
- Used by: `:app` via `project(":gcap-core")`

## Data Flow

### Start_MAP Flow

1. User taps Start_MAP → `MapActivity.startMapFlow()`
2. `initMapDir()` resolves `MapFileDir` (SAF or internal) and caches it
3. `loadSettings()` reads project.json (data folder first, assets fallback)
4. `ensureProject()` reconciles project.json with folder's `.shp` stems (off UI thread)
5. `layerLoader` builds `MapLayer` list: fuzzy-match specs to `.shp` files, read each header + `.prj`, classify CRS
6. Layers added to `MapCanvasView.layers` in draw order
7. `loadViewport()` (on `shapeLoader`) reads shape bytes per visible layer, filtered by viewport bbox
8. `MapCanvasView.invalidate()` renders; "Loading… N/M" banner until complete

### Save Edits Flow

1. User taps Save Edits → `saveEdits()` → `commitEdits()`
2. On worker thread (`runWrite()`), rebuild editable layer `.shp`/`.shx`/`.dbf` from in-memory shapes + labels
3. Write via `MapFileDir.overwriteFile` (or `createFile` on first save)
4. `ShpAuxiliaryExporter.writeCrsSidecars` writes `.prj`/`.cpg` only if missing (never overwrites)
5. `writeBusy` guard prevents concurrent writes; "Saving…" banner shown

### MOB Flow

1. User taps MOB → `mob()`
2. Current GPS fix (WGS84) projected to working UTM zone
3. Appended to `POINTS.shp` (WGS84 layer: stored as degrees) via `createFile`/`overwriteFile`
4. Sidecars written via `writeCrsSidecars` (WGS84 `.prj`)

### Track Recording Flow

1. User taps Record track → `startTrack()` arms 10 s ticker
2. Each GPS fix passing outlier rejection (≤500 m jump) appended to `trackPts`
3. On Stop recording track → `stopTrack(save=true)` writes `track.shp`/`.shx`/`.dbf` + sidecars on worker thread

### Settings/Project Flow

1. `SettingsActivity`/`LayerSettingsActivity` edit in-memory model
2. On save, `docWithSettings`/`docWithLayers` merge into project.json via `storage().writeBytes`
3. `MapActivity.onResume` reloads settings and invalidates first-zone cache

**State Management:**
- In-memory: `MapActivity` holds layers, edit buffers, undo stack, track points, GPS state
- Persisted: project JSON (settings + layer styles), shapefiles on device storage
- No database; all state is file-based
- Rotation preserves in-memory state via `configChanges` (no activity recreation)

## Key Abstractions

**MapLayer:**
- Purpose: One drawable layer (name, color, kind, CRS, shapes, style, cache)
- Examples: `MapCanvasView.MapLayer`
- Pattern: Mutable data holder with dirty flag

**LayerSpec / MatchResult:**
- Purpose: Project-file layer entry and its fuzzy match to on-disk `.shp` files
- Examples: `LayerStyle.LayerSpec`, `LayerStyle.MatchResult`
- Pattern: Data class + pure matching function

**MapFileDir:**
- Purpose: Abstract byte-level folder access (SAF or plain file)
- Examples: `SafMapDir`, `FileMapDir`
- Pattern: Interface with cached implementations

**GCapStorage:**
- Purpose: Abstract root/subfolder file read/write/delete
- Examples: `InternalStorage`, `SafStorage`
- Pattern: Interface

**LayerCrs / Crs:**
- Purpose: CRS kind + UTM zone carried together
- Examples: `Utm.LayerCrs`, `Utm.Crs`
- Pattern: Data class + enum

**EditPoint / UndoOp:**
- Purpose: In-progress edit buffer entries and undo operations
- Examples: `MapActivity.EditPoint`, `MapActivity.UndoOp`
- Pattern: Sealed class hierarchy

**Settings:**
- Purpose: Map/general settings (CRS, autosave, zoom, pickers)
- Examples: `LayerStyle.Settings`
- Pattern: Data class with defaults + JSON (de)serialization

## Entry Points

**Application Entry:**
- Location: `app/src/main/java/org/shppointcap/app/CollectorApp.kt` (`onCreate`)
- Triggers: Process start
- Responsibilities: Init internal dir, restore SAF URI + active project, install crash handler

**Activity Entry (Launcher):**
- Location: `app/src/main/java/org/shppointcap/app/MapActivity.kt` (`onCreate`)
- Triggers: User launches app / launcher intent
- Responsibilities: Build 6×4 grid, init map dir, start location listener, show crash dialog

**Settings Entries:**
- Location: `SettingsActivity`, `LayerSettingsActivity`
- Triggers: Button taps from `MapActivity`
- Responsibilities: Edit and persist project.json

**Library Entry (`:gcap-core`):**
- Location: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt`
- Triggers: Called by `:app`
- Responsibilities: Shapefile/DBF parse and build

## Architectural Constraints

- **Threading:** UI thread must not do file I/O. `layerLoader` (1 thread) for map start, `shapeLoader` (2 threads) for viewport loads, worker thread for writes. `writeBusy` guards re-entrancy
- **Global state:** `CollectorApp` is a process-wide singleton (Application). `MapActivity` holds session state. `MapCanvasView.layers` mutable list. SharedPreferences for persisted URIs
- **Circular imports:** None observed; `:app` depends on `:gcap-core`, not vice versa
- **Case-insensitive storage:** Android emulated storage is case-insensitive; all stems lowercased to avoid collisions
- **No network:** Architecturally incapable of exfiltrating data (no `INTERNET` permission)
- **Memory:** 40 MB global bitmap cache budget; large layers (21 MB Delineation) require bbox-skipping reader
- **Rotation:** Activities declare `configChanges`; manual `relayout()` re-flows views

## Anti-Patterns

### SAM Lambda for Platform Callback Interfaces

**What happens:** Using Kotlin SAM conversion for `LocationListener` implements only `onLocationChanged`, leaving `onProviderDisabled`/`onStatusChanged` abstract.
**Why it's wrong:** Platform calls the missing method → `AbstractMethodError` crash on Android 9+ when GPS toggles or power-saving disables the provider.
**Do this instead:** Implement all methods explicitly with an anonymous object (`object : LocationListener { ... }`). Fixed in `MapActivity` (bv9800 build).

### Clearing the Main Canvas Instead of the Cache Bitmap

**What happens:** Calling `canvas.drawColor(CLEAR)` on the real canvas during re-render erases the entire map.
**Why it's wrong:** The map goes black; only the per-layer cache bitmap should be cleared.
**Do this instead:** Clear `layer.cache` bitmap only, then redraw into it (`MapCanvasView.onDraw`).

### File I/O on the UI Thread

**What happens:** SAF writes (5–6 ops, ~20 s on slow phones) run inline.
**Why it's wrong:** ANR or low-memory kill; "Record track" appeared to kill the map.
**Do this instead:** Use `runWrite()` worker thread with "Saving…" banner and `writeBusy` guard.

### Untrusted Counts in Shapefile Parsing

**What happens:** `IntArray(numParts + 1)` sized from a file-controlled count; unchecked primitive reads.
**Why it's wrong:** OOM on lying counts; `ArrayIndexOutOfBoundsException` from short records; NaN coordinates poison the map centre.
**Do this instead:** Validate counts against the record's declared length; bounds-safe readers; drop non-finite coords. Covered by `ShpParserFuzzTest` in `:gcap-core`.

### Relabeling an Existing File's CRS

**What happens:** Rewriting `.prj` to a different CRS than the coordinates.
**Why it's wrong:** Points plot near (0,0) or hundreds of km off; file still opens cleanly.
**Do this instead:** Follow whatever `.prj` says; never relabel. Hard rule in design requirements.

## Error Handling

**Strategy:** Defensive parsing with try/catch around all I/O and provider calls; degrade a bad layer to a warning rather than crashing.

**Patterns:**
- `try { ... } catch (e: Exception) { ... }` around SAF/IO operations, returning null/false
- `catch (OutOfMemoryError)` separately where large allocations occur (parser)
- Crash handler records stack trace to `crash.log` + one-line summary for next launch
- Fuzz suite (7 tests) guards shapefile parser against malformed input
- Toasts inform the user of skipped layers ("Skipped (not UTM Zone 10N)")

## Cross-Cutting Concerns

**Logging:** `android.util.Log` with tags; startup logs SAF URI and layer filenames
**Validation:** `LayerImport.cleanLayerName`, `cleanDbfField` enforce naming rules; lowercasing of stems
**Authentication:** None
**Storage access:** SAF tree URI persisted in SharedPreferences; no storage permissions requested
**Threading discipline:** All heavy work off the main thread; `runOnUiThread` for UI updates from workers

---

*Architecture analysis: 2026-11-20*
*Update when major patterns change*
