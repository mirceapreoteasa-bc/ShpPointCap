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

## GeoTIFF basemaps (2026-12-06)

A GeoTIFF in the working UTM zone is drawn directly, read in place:

- **Picking it:** Settings → Raster basemap file → pick the `.tif`. The app keeps the file's content://
  address with a persistable read grant, and does not copy it. Older projects may hold a plain file path,
  which still works.
- **Reading it:**
  - The reader is `gcap-core` `org.gcap.core.raster` (`GeoTiff`, `GeoTiffPyramid`), the same files as
    Forest Navigator's.
  - It handles stripped and tiled files, with none, LZW, Deflate, PackBits or JPEG (incl. YCbCr)
    compression.
  - It reads only the tiles under the screen, through one open file descriptor (`PfdByteSource`).
  - It uses the internal overviews: zoomed out, the coarsest level still as sharp as the screen is read
    (`BasemapWindow.plan`).
- **CRS:** taken from the Settings CRS if set, else from `<name>.prj` in the data folder, else from the
  GeoTIFF's own EPSG code. Anything but the working UTM zone is refused with a toast. Web Mercator
  GeoTIFFs are not drawn; use MBTiles for those.
- **Drawing it:** `GeoTiffLayer` decodes on one worker thread, newest view first, and the canvas keeps
  drawing the last decoded screen, moved and scaled, until the new one is ready.
- **Files with no overviews** still work, but zoomed out they read the whole image. Add overviews with
  `gdaladdo`.

The Lower Mainland basemap built by Forest Navigator's `tools/basemap/build_basemap.sh`
(`lower_mainland_mtb_5m.tif` + `.prj`, 164 MB, 5 m, JPEG, overviews to 320 m) is the intended one: copy
both files into `Documents/SHP_CAP`. On this machine the test `BasemapRealDataTest` reads it the way the
phone does: open in 9 ms (179 KB read); a whole-area screen in 61 ms (173 KB); 1:17 500 in 9 ms (23 KB).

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
