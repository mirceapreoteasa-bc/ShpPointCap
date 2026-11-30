# CRS & Raster Capability — Implementation Plan

Scope: `ShpPointCap` (Forest Point Collector). Covers shapefile CRS, raster formats,
projection algorithms, multi-CRS projects, and interoperability.

Priority order: High → Medium → Low. Each item has a complexity estimate (S/M/L/XL)
and a dependency note.

---

## HIGH PRIORITY (needed for field work)

### H1. EPSG Code Parsing — S ✅ DONE
**What:** Recognize common BC EPSG codes directly instead of only UTM (326xx/327xx).
**Codes to add:**
- 4326 → WGS84 (geographic)
- 3857 → Web Mercator (raster)
- 3005 → BC Albers (EPSG:3005)
- 26907–26911 → UTM zones 7–11 (NAD83)
- 32607–32611 → UTM zones 7–11 (WGS84)
**Where:** `Utm.zoneFromEpsg()`, `RasterCrs.zoneFromEpsgString()`
**Dependency:** None
**Effort:** Small (add lookup table)

### H2. Lambert Conformal Conic Module — M ✅ DONE
**What:** Implement Lambert projection (parallel to Albers) for layers that use it.
BC uses Lambert for some mapping products (e.g., BC TRIM).
**Where:** New `object Lambert` in `Utm.kt` (or separate file), following the Albers pattern.
**Includes:** `Params` data class, `toWgs84()`, `fromWgs84()`, `params()` parser.
**Dependency:** None (pure math)
**Effort:** Medium (copy Albers structure, adjust constants)

### H3. Raster CRS from .prj — S ✅ DONE
**What:** Pass `prjText` to `RasterCrs.classify()` instead of `null` in `MapActivity`.
Currently line ~1182 calls `RasterCrs.classify(reader.format, reader.metadata, null, workingZone())`.
**Where:** `MapActivity.kt` (raster load section), `RasterCrs.kt`
**Dependency:** None
**Effort:** Small (pass the .prj text if available from the archive or sidecar)

### H4. CRS Conflict Warnings — M ✅ DONE
**What:** At project load, warn the user when:
- Layers have different UTM zones
- Layers have different CRS types (UTM vs Albers vs WGS84)
- Raster CRS differs from shapefile working zone
**Where:** `LayerVerification.kt` (add conflict detection), `MapActivity.kt` (show toast/dialog)
**Dependency:** H1 (for EPSG parsing)
**Effort:** Medium

---

## MEDIUM PRIORITY (nice to have)

### M1. Mercator Module for Shapefiles — M ✅ DONE
**What:** Allow Web Mercator (EPSG:3857) shapefiles. Currently classified as OTHER and skipped.
**Where:** New `object Mercator` (or add to `Utm.kt`), following Albers pattern.
**Includes:** Mercator↔WGS84 conversion, .prj parsing for Mercator.
**Dependency:** H1
**Effort:** Medium

### M2. NTv2 Datum Transformation — L ✅ DONE
**What:** Replace the NAD83≈WGS84 assumption (1–2 m error) with NTv2 grid shift.
**Where:** New module `Ntv2.kt`, applied in `Utm.classify()` and `Albers`/`Lambert` conversions.
**Dependency:** Requires embedding or downloading an NTv2 grid file (~5 MB for Canada).
**Effort:** Large (grid file parsing + interpolation)

### M3. Per-Layer CRS Tracking in Project File — M ✅ DONE
**What:** Store detected CRS (kind + zone) in `project.json` alongside layer list.
Avoids re-parsing .prj every session. Enables CRS conflict detection at load.
**Where:** `LayerStyle.kt` (add CRS fields to LayerSpec), `MapActivity.kt` (store on load)
**Dependency:** H4 (conflict warnings)
**Effort:** Medium

### M4. GeoTIFF Reader — XL ✅ DONE
**What:** Read georeferenced TIFF files directly (no offline conversion to MBTiles).
**Includes:** TIFF header parsing, geotransform extraction, tile reading, multi-band support.
**Where:** New package `raster/geotiff/`
**Dependency:** None (but large effort)
**Effort:** Extra Large

### M5. Southern Hemisphere UTM — S ✅ DONE
**What:** Full support for southern hemisphere UTM (zone + 10,000,000 m northing).
Forward projection already handles it; zone detection and working zone logic need updates.
**Where:** `Utm.kt` (zone detection, working zone), `LayerVerification.kt` (bounds checks)
**Dependency:** None
**Effort:** Small

---

## LOW PRIORITY (future)

### L1. UTM Raster Support — L ✅ DONE
**What:** Support UTM-based raster tiles (not just Web Mercator).
**Includes:** UTM tile scheme, zone matching, tile grid in UTM coordinates.
**Where:** `RasterCrs.kt`, `RasterLayer.kt`, `Mercator.kt` (add UTM tile math)
**Dependency:** M1 (Mercator module)
**Effort:** Large

### L2. Raster Reprojection — XL ✅ DONE
**What:** Proper pixel-level reprojection between any source and target CRS.
**Includes:** Affine transformation per pixel, resampling (nearest/bilinear/cubic).
**Where:** New module `raster/Reproject.kt`
**Dependency:** M4 (GeoTIFF reader) or MBTiles reader extension
**Effort:** Extra Large

### L3. COG (Cloud Optimized GeoTIFF) Support — L ✅ DONE
**What:** Read COG files with HTTP range requests for on-demand tile loading.
**Where:** New module `raster/cog/`
**Dependency:** M4 (GeoTIFF reader)
**Effort:** Large

### L4. Feet as Linear Units — S ✅ DONE
**What:** Support shapefiles with coordinates in feet (US survey or international).
**Where:** `Utm.classify()` (detect feet from .prj UNIT keyword), `projectShapes()` (convert)
**Dependency:** None
**Effort:** Small

### L5. Raster-Shapfile Alignment Verification — M ✅ DONE
**What:** Check that raster and vector layers align correctly after reprojection.
**Where:** `LayerVerification.kt` (add raster checks)
**Dependency:** H3 (raster CRS from .prj)
**Effort:** Medium

### L6. CRS Export / Reprojection on Save — M ✅ DONE
**What:** Option to save edited shapefiles in a different CRS than the source.
**Where:** `MapActivity.kt` (save logic), `unprojectPoint()`
**Dependency:** M2 (NTv2) for accurate conversion
**Effort:** Medium

### L7. Multi-Zone Project Support — L ✅ DONE
**What:** Allow a project to span multiple UTM zones without forcing a single working zone.
Layers in different zones would be reprojected on-the-fly, with warnings at zone boundaries.
**Where:** `MapActivity.kt` (working zone logic), `LayerStyle.kt` (per-layer zone)
**Dependency:** M3 (per-layer CRS tracking)
**Effort:** Large

---

## Implementation Order (recommended)

1. H1 (EPSG parsing) — unlocks H2, M1
2. H2 (Lambert) — needed for BC TRIM data
3. H3 (Raster CRS from .prj) — quick win
4. H4 (CRS conflict warnings) — user-facing improvement
5. M5 (Southern hemisphere) — small, complete coverage
6. M1 (Mercator for shapefiles) — enables web data
7. M3 (Per-layer CRS tracking) — foundation for multi-CRS
8. L4 (Feet units) — small, useful for US data
9. M2 (NTv2) — accuracy improvement
10. M4 (GeoTIFF reader) — large, high value
11. L1-L7 (future enhancements)

---

## Testing Strategy

- **Unit tests:** Pure math modules (Utm, Albers, Lambert, Mercator) tested with known coordinate pairs.
- **Integration tests:** Load a multi-CRS project and verify all layers align.
- **Device tests:** Verify on BV5200 and BV9800 with real BC data (UTM zones 9-11, Albers, WGS84).
- **Raster tests:** Verify MBTiles (3857) aligns with UTM shapefiles on the map canvas.
