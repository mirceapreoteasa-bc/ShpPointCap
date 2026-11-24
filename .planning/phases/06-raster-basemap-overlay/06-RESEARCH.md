# Phase 6: Raster Basemap Overlay - Research

**Researched:** 2026-11-23
**Domain:** Offline raster basemap overlay on Android Canvas (MBTiles via SQLite, GeoTIFF second)
**Confidence:** MEDIUM (MBTiles reader HIGH; GeoTIFF/CRS reprojection MEDIUM; memory/perf MEDIUM)

## Summary

Phase 6 adds an offline raster basemap as the bottom background layer of the existing UTM Canvas. The locked decisions (D-01..D-04) fix the format order (MBTiles first, GeoTIFF second), rendering (bottom layer via existing Canvas, sharing the 40 MB bitmap budget), CRS handling (follow sidecar/archive metadata; skip unclassifiable with toast), and memory limits (8-bit, <=50 MB, tiled, no full decode). No raster code exists yet; the phase is feature-flagged until stable.

The cheapest, dependency-free path is a minimal in-house MBTiles reader built on Android's built-in `android.database.sqlite.SQLiteDatabase` (no osmdroid/MapLibre, which violate the no-INTERNET/offline-first constraint and pull heavy native deps). Tiles are PNG/JPEG/WebP blobs keyed by `(zoom_level, tile_column, tile_row)` in TMS order; metadata gives bounds/minzoom/maxzoom/format. Decoded tiles are cached in an LRU inside the existing 40 MB budget and drawn as the first layer in `MapCanvasView.onDraw`, before vector layers. CRS is the one genuinely hard part: MBTiles is specified as Spherical Mercator (EPSG:3857), while the map canvas is UTM metres, so each tile must be warped into the UTM screen transform (Mercator->UTM->screen). GeoTIFF (RB-04) is the second, harder step and may be deferred; `mil.nga:tiff` 3.0.0 (pure Java, MIT, verified on Maven Central) is the only Android-friendly decoder, with 8-bit/<=50 MB/tiled limits enforced by us.

**Primary recommendation:** Ship MBTiles (Web Mercator) as the bottom layer with per-tile mesh warp into the UTM screen transform, reuse the existing 40 MB bitmap LRU and `shapeLoader`-style background executor, classify the archive's CRS (Web Mercator = supported for raster; UTM-zone-mismatched and unknown = skip with toast), and gate the whole thing behind a `raster.enabled` flag in project.json plus a SAF file picker. Defer GeoTIFF direct decode to a follow-up unless the user confirms need.

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| MBTiles SQLite read | API/Backend (app data access) | — | `SQLiteDatabase.openDatabase` on a file path; must run off the UI thread |
| Tile decode (PNG/JPEG/WebP) | API/Backend | — | `BitmapFactory.decodeByteArray` is heavy; run on `shapeLoader`-style executor |
| Tile coordinate math (TMS<->XYZ, zoom selection) | API/Backend | — | Pure math, testable in JVM |
| CRS classification of archive | API/Backend | — | Reuse `Utm.classify` pattern; extend with EPSG:3857 |
| Web Mercator -> UTM reprojection/warp | API/Backend | Browser/Client (Canvas draw) | Corner conversion in Kotlin; per-tile `Canvas.drawBitmapMesh` on draw |
| Basemap draw (bottom layer) | Browser/Client (Canvas) | — | `MapCanvasView.onDraw`, first layer, shares 40 MB budget |
| Tile LRU cache | API/Backend | — | In-memory `LruCache<String,Bitmap>` capped by byte budget |
| Raster file selection / flag | Activity/UI | — | Settings/SAF picker, persisted in project.json |
| SAF -> local file copy | API/Backend | — | SQLite needs a path; copy content URI to cache dir off-thread |

## User Constraints (from CONTEXT.md)

### Locked Decisions
- D-01: MBTiles first (SQLite tile store). GeoTIFF as harder second step.
- D-02: Raster as bottom background layer via existing Canvas; share 40 MB bitmap budget.
- D-03: Follow .prj/sidecar; skip unclassifiable with toast (same hard rule as vectors).
- D-04: Enforce 8-bit, max 50 MB, tiled; avoid OOM.

### the agent's Discretion
- Tile cache size, overviews, reader choice (osmdroid vs minimal) left to planner.

### Deferred Ideas
- GeoTIFF direct decode (RB-04) — may be deferred to a follow-up.
- osmdroid vs minimal SQLite reader — decide in planning.

## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| RB-01 | MBTiles reader via built-in SQLite; raster as bottom background layer | Minimal in-house reader on `SQLiteDatabase`; bottom-layer draw in `MapCanvasView` |
| RB-02 | CRS handling for raster archives; skip unclassifiable with toast | Classify archive CRS (Web Mercator supported for raster); toast on unknown/mismatch |
| RB-03 | Memory-safe decode (size limits, no full decode, tiled) | Per-tile decode only; LRU within 40 MB; 8-bit/<=50 MB guards; background thread |
| RB-04 | GeoTIFF support (decode or offline conversion policy decided) | Defer direct decode; recommend offline conversion to MBTiles OR `mil.nga:tiff` 3.0.0 with limits |

## Standard Stack

### Core (no new dependencies for MBTiles)
| Library | Version | Purpose | Why Standard |
|---------|---------|---------|--------------|
| `android.database.sqlite.SQLiteDatabase` | platform (API 26+) | MBTiles container read | Built-in, no dependency, readonly open, matches spec (SQLite 3.x) |
| `android.graphics.BitmapFactory` | platform | Tile decode (PNG/JPEG/WebP) | Built-in; `decodeByteArray` with `inJustDecodeBounds` for size guard |
| `android.util.LruCache` | platform | Tile cache keyed by `z/x/y` | Built-in, size-based eviction, thread-safe |
| `MapCanvasView` (existing) | in-repo | Bottom-layer draw + 40 MB budget | Reuse dirty-layer cache pattern and `trimCaches` |

### Supporting (GeoTIFF, deferred)
| Library | Version | Purpose | When to Use |
|---------|---------|---------|-------------|
| `mil.nga:tiff` | 3.0.0 (Maven Central, 2022-01-10) | Pure-Java GeoTIFF read | Only if RB-04 direct decode is in scope; MIT, Android-targeted, no JNI |

### Alternatives Considered
| Instead of | Could Use | Tradeoff |
|------------|-----------|----------|
| In-house SQLite reader | osmdroid `MBTilesFileArchive` | osmdroid pulls a heavy map SDK and network-oriented deps; violates offline-first; minimal reader is ~150 LOC and testable |
| In-house reader | MapLibre GL Native | Requires INTERNET-ish localhost server or native; huge APK; out of scope |
| `mil.nga:tiff` | GDAL JNI / GeoTools | Native libs, ABI packaging, AWT deps; not Android-friendly |
| Per-tile decode | Full MBTiles decode to one bitmap | OOM on large archives; forbidden by D-04 |

**Installation:** No Gradle changes for MBTiles. If GeoTIFF is in scope, add to `app/build.gradle.kts`:
```kotlin
implementation("mil.nga:tiff:3.0.0")
```
Version verified against Maven Central (`mil/nga/tiff/3.0.0` exists with signed jars, published 2022-01-10) [VERIFIED: Maven Central].

## Package Legitimacy Audit

MBTiles uses no external package (built-in SQLite/BitmapFactory). The only candidate external package is `mil.nga:tiff` for the deferred GeoTIFF step.

| Package | Registry | Age | Downloads | Source Repo | Verdict | Disposition |
|---------|----------|-----|-----------|-------------|---------|-------------|
| `mil.nga:tiff` 3.0.0 | Maven Central | ~4.8 yrs (2022-01) | n/a (Maven) | github.com/ngageoint/tiff-java | OK | Approved for RB-04 only |
| osmdroid (any) | not recommended | — | — | — | n/a | Not used (heavy, network-oriented) |

No packages flagged [SUS]/[SLOP]. Packages discovered via training data (osmdroid) are not on the npm registry and are excluded by design [ASSUMED: not needed].

## Architecture Patterns

### System Architecture Diagram

```
User picks MBTiles (SAF) ──► copy to app cache (off-thread) ──► RasterSource.open(path)
                                                                  │
                                                                  ▼
                                              SQLiteDatabase (readonly) + metadata
                                                                  │
pan/zoom ──► RasterLayer.tileKeysForViewport(z,x range) ──► tile cache (LruCache)
                                                                  │
                                                                  ▼
                                              BitmapFactory.decodeByteArray (size-guarded)
                                                                  │
                                                                  ▼
MapCanvasView.onDraw: draw basemap bitmap (bottom) ──► mesh-warp tile ──► vector layers on top
```

### Recommended Project Structure
```
app/src/main/java/org/shppointcap/app/map/
├── raster/
│   ├── RasterSource.kt        # MBTiles open + metadata + tile query
│   ├── RasterLayer.kt         # viewport->tile keys, cache, draw
│   ├── RasterCrs.kt           # classify archive CRS (incl. EPSG:3857)
│   └── Mercator.kt            # Web Mercator <-> lat/lon <-> metres
└── (existing MapCanvasView, Utm, Albers)
```

### Pattern 1: MBTiles reader (minimal)
**What:** Open readonly, read metadata, query tiles by `(zoom_level, tile_column, tile_row)` with TMS row flip.
**When to use:** Always for MBTiles.
**Example:**
```kotlin
// Source: WayFindr MbTiles.kt (minimal reference pattern) + MBTiles 1.3 spec
class MbTilesReader(private val db: SQLiteDatabase) {
    val minZoom: Int; val maxZoom: Int; val bounds: DoubleArray?; val format: String
    fun tile(z: Int, x: Int, y: Int): ByteArray? = db.rawQuery(
        "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
        arrayOf(z.toString(), x.toString(), ((1 shl z) - 1 - y).toString())
    ).use { c -> if (c.moveToFirst()) c.getBlob(0) else null }
}
fun open(file: File): MbTilesReader? = try {
    SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
} catch (e: Exception) { null }
```

### Pattern 2: Bottom-layer draw
**What:** In `MapCanvasView.onDraw`, before the vector-layer loop, draw the basemap bitmap (or per-tile mesh) so vectors paint on top.
**When to use:** When `raster.enabled` and a source is loaded.
**Example:**
```kotlin
// inside onDraw, before vector loop:
rasterLayer?.draw(canvas, centerE, centerN, scaleDenominator, width, height)
```

### Pattern 3: Per-tile mesh warp (Web Mercator -> UTM screen)
**What:** For each visible tile, compute its 4 corner screen positions by converting Mercator tile bounds -> lat/lon -> UTM metres -> screen, then `Canvas.drawBitmapMesh` with an 8x8 (or 1x1 for small tiles) grid. Over a small viewport the affine approximation is sub-pixel; use mesh for correctness.
**When to use:** MBTiles (Web Mercator) on a UTM canvas.

### Anti-Patterns to Avoid
- **Full-decode the archive into one bitmap** — OOM; violates D-04. Always tile.
- **Decode on the UI thread** — ANR; use `shapeLoader`-style executor and publish via `runOnUiThread`.
- **`BitmapFactory.decodeByteArray` without `inJustDecodeBounds` first** — cannot enforce the 50 MB/8-bit guard.
- **Opening SQLite from a `content://` URI directly** — `SQLiteDatabase` needs a path; copy to cache dir first.
- **Treating MBTiles as a generic CRS** — spec fixes Spherical Mercator; classify as EPSG:3857, not "follow .prj".

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| SQLite container read | Custom binary SQLite parser | `android.database.sqlite.SQLiteDatabase` | Built-in, handles locking/WAL/Journal |
| Image decode | Custom PNG/JPEG/WebP decoder | `BitmapFactory` | Handles compression, sampling, OOM via `inSampleSize` |
| Tile cache eviction | Hand-rolled map | `android.util.LruCache` | Thread-safe, size-based |
| CRS math for Mercator | Re-implement TM | Standard Mercator formulas (add to `Utm`-adjacent `Mercator` object) | Well-known, testable |
| GeoTIFF decode | Custom TIFF parser | `mil.nga:tiff` 3.0.0 | IFD/tile/strip handling, compression |

**Key insight:** The only genuinely custom code is the tile->viewport transform and the CRS classification; everything else is platform APIs.

## Common Pitfalls

### Pitfall 1: TMS row flip
**What goes wrong:** Tiles render flipped vertically / wrong area.
**Why:** MBTiles uses TMS (Y up); web maps use XYZ (Y down). Row = `(1<<z) - 1 - y`.
**How to avoid:** Always flip in `tile()`; cover with a unit test on known z/x/y.

### Pitfall 2: SQLite on SAF content URI
**What goes wrong:** `SQLiteDatabase.openDatabase(contentUri.path)` throws / returns null.
**Why:** `SQLiteDatabase` needs a filesystem path, not a `content://` URI.
**How to avoid:** Copy the selected file to `context.cacheDir` (or filesDir) off-thread; reopen from path; re-copy if source mtime changed.

### Pitfall 3: Web Mercator vs UTM mismatch
**What goes wrong:** Basemap visibly misaligned or stretched.
**Why:** MBTiles is always EPSG:3857; canvas is UTM metres. Naive rect draw skews.
**How to avoid:** Mesh-warp per tile using corner conversion; document expected sub-metre accuracy over small viewports; if exact alignment required, require UTM/Albers GeoTIFF instead and skip MBTiles.

### Pitfall 4: OOM on large tiles / high zoom
**What goes wrong:** `BitmapFactory.decodeByteArray` allocates huge bitmaps.
**Why:** No size guard; a single 4096x4096 tile ~64 MB.
**How to avoid:** `inJustDecodeBounds` first; reject if decoded size exceeds 50 MB or non-8-bit; use `inSampleSize` to downsample if needed; enforce 8-bit config (`inPreferredConfig = RGB_565` for opaque basemaps).

### Pitfall 5: Unbounded tile cache
**What goes wrong:** OOM over a long pan session.
**Why:** LRU not capped by bytes.
**How to avoid:** Cap at a fraction of the 40 MB budget (e.g. 20 MB for basemap, leaving 20 MB for vectors); evict on pressure.

### Pitfall 6: Feature flag / regression risk
**What goes wrong:** Basemap destabilises the verified map.
**Why:** New draw path in `onDraw`.
**How to avoid:** Gate behind `raster.enabled` in project.json (default false); only draw when a source is loaded; add a smoke test that map still renders with flag off.

### Pitfall 7: CRS skip toast spam
**What goes wrong:** Toast on every Start_MAP for an unclassifiable archive.
**Why:** Re-evaluating each load.
**How to avoid:** Classify once at open time; store result; toast once.

## Code Examples

### Open + metadata (Kotlin)
```kotlin
// Source: MBTiles 1.3 spec (mapbox/mbtiles-spec) + WayFindr pattern
fun open(path: String): MbTiles? = try {
    val db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY)
    val meta = HashMap<String, String>()
    db.rawQuery("SELECT name, value FROM metadata", null).use { c ->
        while (c.moveToNext()) meta[c.getString(0)] = c.getString(1) ?: ""
    }
    val format = meta["format"]?.lowercase().orEmpty()
    if (format == "pbf" || format == "mvt") { db.close(); return null } // vector, not raster
    val minZ = meta["minzoom"]?.toIntOrNull() ?: db.rawQuery(
        "SELECT MIN(zoom_level) FROM tiles", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    val maxZ = meta["maxzoom"]?.toIntOrNull() ?: db.rawQuery(
        "SELECT MAX(zoom_level) FROM tiles", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    MbTiles(db, format, minZ, maxZ, meta["bounds"])
} catch (e: Exception) { null }
```

### Size-guarded decode
```kotlin
fun decodeGuarded(bytes: ByteArray): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    val px = opts.outWidth * opts.outHeight
    if (px > 50 * 1024 * 1024 / 4) return null // >50MB at 4 bytes/px guard
    val dec = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.RGB_565 // 8-bit-ish / 2 bytes/px
        inSampleSize = 1
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, dec)
}
```

## State of the Art

| Old Approach | Current Approach | When Changed | Impact |
|--------------|------------------|--------------|--------|
| osmdroid MBTiles wrapper | Minimal in-house SQLite reader | 2020s | Smaller APK, no network deps, testable |
| Full-image basemap | Tiled LRU within bitmap budget | QField-style | OOM-safe on 3 GB phones |
| GeoTIFF via GDAL JNI | `mil.nga:tiff` pure Java | 2022 | Android-friendly, no native libs |

**Deprecated/outdated:**
- osmdroid/MapLibre for this use case: network-oriented, heavy, violate offline-first.

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|-------|---------|---------------|
| A1 | MBTiles archive CRS is always Spherical Mercator (EPSG:3857) per spec | Architecture/Crs | If a tool emits UTM MBTiles, classification would wrongly skip; mitigate by also reading an optional sidecar .prj next to the .mbtiles |
| A2 | Per-tile mesh warp achieves acceptable (sub-metre) alignment on a UTM canvas | Architecture | If not, basemap misaligns; fallback is to require UTM/Albers GeoTIFF and skip Web Mercator MBTiles |
| A3 | Copying a SAF-picked MBTiles (up to 50 MB) to cache dir is acceptable latency | Architecture | If too slow, require internal-storage mode or a file-path picker only |
| A4 | `mil.nga:tiff` 3.0.0 can decode the target GeoTIFFs (compression, tiling) | Standard Stack | If not, defer RB-04 and require offline conversion to MBTiles |
| A5 | 8-bit/RGB_565 is acceptable visual quality for a basemap | Memory Limits | If field users need full colour, use ARGB_8888 and reduce cache count |

## Open Questions (RESOLVED)

1. **Mercator->UTM alignment tolerance.** RESOLVED: Use per-tile mesh warp via `Mercator.mercatorMetresToLatLon -> Utm.wgs84ToUtmZone(lat, lon, zone)` for each tile corner, then `worldToScreen` (or compute screen positions inside `MapCanvasView`); accept sub-metre error over small viewports, require UTM/Albers source for exact alignment.
2. **SAF vs internal storage for the raster file.** RESOLVED: SAF picks are copied to the app cache dir off-thread (worker thread + copying banner); internal-storage paths are used directly without copy.
3. **GeoTIFF in scope now or deferred?** RESOLVED: GeoTIFF direct decode deferred to a follow-up (RB-04 policy); v1 adopts offline conversion to MBTiles and toasts on GeoTIFF selection.
4. **Feature flag location.** RESOLVED: `raster.enabled` (plus `file`, `crs`) in the `raster` section of `project.json`, defaulting to false.
5. **Tile cache split.** RESOLVED: 20 MB for basemap tiles of the 40 MB bitmap budget, leaving 20 MB for vectors; configurable via TileCache cap.

## Environment Availability

| Dependency | Required By | Available | Version | Fallback |
|------------|------------|-----------|---------|----------|
| Android SDK (compileSdk 34) | Build | ✓ | 34 | — |
| SQLiteDatabase (platform) | MBTiles read | ✓ | API 26+ | — |
| BitmapFactory (platform) | Tile decode | ✓ | API 26+ | — |
| LruCache (platform) | Tile cache | ✓ | API 26+ | — |
| mil.nga:tiff 3.0.0 (Maven Central) | GeoTIFF (deferred) | ✓ (remote) | 3.0.0 | Offline conversion to MBTiles |
| SAF file picker | Raster file selection | ✓ | platform | Internal storage path |

**Missing dependencies with no fallback:** none for MBTiles path.
**Missing dependencies with fallback:** GeoTIFF decode only if RB-04 in scope.

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | JUnit 4 (app) / JUnit 5 (gcap-core); Robolectric 4.13 |
| Config file | none (Gradle) |
| Quick run command | `./gradlew :app:testStandardDebugUnitTest` |
| Full suite command | `./gradlew test` |

### Phase Requirements -> Test Map
| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| RB-01 | MBTiles opens + tile query returns bytes | unit (JVM) | `./gradlew :app:testStandardDebugUnitTest --tests "*MbTiles*"` | ❌ Wave 0 |
| RB-01 | Basemap draws as bottom layer | smoke (device) | `./gradlew :app:connectedStandardDebugAndroidTest` | ❌ Wave 0 |
| RB-02 | Archive CRS classified; unknown -> skip+toast | unit (JVM) | `./gradlew :app:testStandardDebugUnitTest --tests "*RasterCrs*"` | ❌ Wave 0 |
| RB-03 | Decode guard rejects >50MB / non-8-bit | unit (JVM) | `./gradlew :app:testStandardDebugUnitTest --tests "*DecodeGuard*"` | ❌ Wave 0 |
| RB-03 | Tile cache capped by bytes | unit (JVM) | `./gradlew :app:testStandardDebugUnitTest --tests "*TileCache*"` | ❌ Wave 0 |
| RB-04 | GeoTIFF decode (if in scope) | unit (JVM) | `./gradlew :app:testStandardDebugUnitTest --tests "*GeoTiff*"` | ❌ Wave 0 (deferred) |

### Sampling Rate
- Per task commit: `./gradlew :app:testStandardDebugUnitTest`
- Per wave merge: `./gradlew test`
- Phase gate: Full suite green + manual on-device smoke (flag on/off) before `/gsd-verify-work`

### Wave 0 Gaps
- [ ] `app/src/test/.../map/raster/MbTilesReaderTest.kt` — covers RB-01
- [ ] `app/src/test/.../map/raster/RasterCrsTest.kt` — covers RB-02
- [ ] `app/src/test/.../map/raster/DecodeGuardTest.kt` — covers RB-03
- [ ] `app/src/test/.../map/raster/TileCacheTest.kt` — covers RB-03
- [ ] Feature-flag smoke test (device) — covers RB-01 regression guard

## Security Domain

### Applicable ASVS Categories
| ASVS Category | Applies | Standard Control |
|---------------|---------|------------------|
| V2 Authentication | no | n/a (no auth) |
| V3 Session Management | no | n/a |
| V4 Access Control | no | SAF grants already handled (Phase 3) |
| V5 Input Validation | yes | Validate archive (SQLite integrity, format, size <=50MB, 8-bit) before decode; reject corrupt |
| V6 Cryptography | no | no crypto |

### Known Threat Patterns for this stack
| Pattern | STRIDE | Standard Mitigation |
|---------|--------|---------------------|
| Malicious/corrupt MBTiles causing OOM or crash | Denial of Service | Size guards, `inJustDecodeBounds`, try/catch around SQLite + decode, background thread |
| Path traversal via archive filename | Tampering | Use SAF-picked URI; copy to fixed cache dir with a sanitized name; never trust archive paths |
| Untrusted tile data (huge decompression) | DoS | Cap decoded pixel count; sample down; abort on overflow |
| CRS mismatch causing silent misalignment | Integrity | Classify once; toast on unknown; never relabel |

## Sources

### Primary (HIGH confidence)
- MBTiles 1.3 spec (mapbox/mbtiles-spec) — schema, TMS, Spherical Mercator requirement
- Android `SQLiteDatabase` / `BitmapFactory` / `LruCache` platform docs — built-in APIs
- Existing codebase: `MapCanvasView.kt` (40 MB budget, dirty-layer cache), `Utm.kt` (CRS classification pattern), `SafMapDir.kt` (byte access)

### Secondary (MEDIUM confidence)
- WayFindr `MbTiles.kt` — minimal reader reference pattern (TMS flip, metadata, overzoom)
- NGA tiff-java (github.com/ngageoint/tiff-java, Maven Central mil.nga:tiff 3.0.0) — Android-targeted GeoTIFF

### Tertiary (LOW confidence)
- Raster pitfalls R1–R8 — inferred from domain knowledge; no raster code present yet
- Mercator->UTM alignment tolerance — unmeasured; needs prototype

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH — MBTiles path uses only platform APIs; `mil.nga:tiff` verified on Maven Central
- Architecture: MEDIUM — Mercator->UTM warp alignment unmeasured; SAF->path copy unbenchmarked
- Pitfalls: MEDIUM — inferred; no raster code yet

**Research date:** 2026-11-23
**Valid until:** 2026-12-23 (30 days; stable platform APIs)