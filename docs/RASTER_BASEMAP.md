# Raster Basemap Policy (Phase 6)

## Supported format

MBTiles (SQLite tile store) via Android's built-in `android.database.sqlite.SQLiteDatabase`.
No external map SDK is used (osmdroid/MapLibre are out of scope: network-oriented and heavy).

## Supported CRS

Web Mercator (EPSG:3857) is the only supported raster CRS in v1. MBTiles is specified
as Spherical Mercator, so an archive is classified as `WEB_MERCATOR` and rendered with a
per-tile mesh warp into the UTM canvas transform.

Raster sources in UTM or Albers must be converted to MBTiles (Web Mercator) first; an
archive whose sidecar declares a UTM zone differing from the working zone is skipped with
a toast (`UTM_MISMATCH`).

## GeoTIFF policy (RB-04)

GeoTIFF is **not decoded directly in v1**. Convert offline and re-pick:

- `gdal_translate -of MBTILES input.tif output.mbtiles`
- QGIS "Generate XYZ tiles (MBTiles)"

Selecting a `.tif`/`.tiff` in Settings shows a toast:
"GeoTIFF is not supported directly. Convert to MBTiles offline and re-pick."
and does not change the configured raster file.

### Optional future path

Direct GeoTIFF decode may be added later using `mil.nga:tiff` 3.0.0 (Maven Central, MIT,
Android-targeted, no JNI). Package legitimacy: approved for RB-04 only. It is not added
in this phase.

## Memory limits (D-04)

- 8-bit-friendly decode (`RGB_565`, ~2 bytes/px).
- Per-tile decode guard: reject if decoded pixel count exceeds 50 MB (4 bytes/px guard).
- Tiled LRU cache capped at ~20 MB for the basemap, sharing the existing 40 MB bitmap
  budget with vector layer caches (`trimCaches`).
- No full-archive decode; per-tile decode only, on a background executor.

## Feature flag

`raster.enabled` defaults to `false` in project.json. The map renders byte-identically
to before Phase 6 when the flag is off.

## References

- REQUIREMENTS.md RB-01..RB-04
- CONTEXT.md D-01..D-04
- RESEARCH.md (Phase 6)
