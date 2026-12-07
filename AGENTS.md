# ShpPointCap (Forest Point Collector)

## Project Purpose
Standalone Android point-collector app forked from BAF_cap (GCapAndroid). Keeps only GPS_MAP stack for collecting points into shapefiles. All forestry sampling code stripped.

## Tech Stack & Entry Points
- Kotlin/Android, Gradle (app + gcap-core modules)
- Build: `./gradlew :app:assembleStandardRelease` or `assembleBv9800Release`
- Tests: `./gradlew :app:testStandardDebugUnitTest`

## External Data Paths
- Shapefiles: Documents/SHP_CAP folder on device
- GPS_MAP directory on device storage

## Current Status & Solved Features
- POINT, LINE, POLYGON shapefile reading/writing
- SAF (Storage Access Framework) + internal storage backends
- UTM projection (all zones 7-11 via ForestNavigator's classify())
- Albers projection support
- Layer styling (color, label field, label color)
- 173 tests green, both release-signed
- BV9800 (Android 9) and Standard (Android 8+) flavors

## Recently Solved
- 2026-12-06 GeoTIFF basemaps are drawn. Before, a picked .tif was refused in Settings, and a .tif in project.json was read whole into memory and then never drawn (`rasterLayerToSet = null`). The app now uses Forest Navigator's tiled, overview-aware reader (`gcap-core` `org.gcap.core.raster`, same files), reading in place through SAF. See docs/RASTER_BASEMAP.md and docs/CHANGES-2026-12-06.md. gcap-core has JUnit 5 tests for it; the real basemap test skips itself when `/home/mircea/ForestNavigator/basemap_build` is absent.
- 2026-12-03 Layer lookup is now an EXACT name match (LayerImport.findShp: same name, any case, extension ignored). The old fallback accepted any .shp whose name merely contained the text, so recording to layer "track" with a tracks.shp present silently copied tracks.shp's 46 records into a new track.shp. Verified on the Ulefone: new track.shp now has 1 record and gets a proper WGS84 .prj. Side effect to know: a configured layer name with no exact file (e.g. Ground_Call vs only Ground_Call_2025.shp) now reports "not found" instead of quietly using a look-alike.
- 2026-12-03 Empty track GPX fixed: Stop recording copied the points, cleared the recorder list, then built the GPX from the cleared list (empty <trkseg>, 198 bytes; reproduced on the Ulefone with mock GPS). GPX is now built by map/GpxExport.build(name, points, zone) from the saved copy only; the same trip now writes all points.
- 2026-12-03 Verify layers / Check data / Heal layers / Write integrity manifest: each runs behind a blocking ProgressRun box with counters ("Checking layer 5 of 21", "Hashing file 5 of 151"). Check data now inspects ONE layer at a time (LayerVerification.inspectOneAtATime) and releases its bytes before the next, so memory use is the biggest single layer, not all layers; a layer too big for memory is flagged "too-large" instead of crashing the check. The manifest hashes files in 64 KB chunks (IntegrityManifest.buildStreaming; matches sha256sum on a 500 MB file). Heal layers no longer says "No issues found" when the folder could not be read. Results identical to the old Check data on the real 23 layers.
- 2026-12-03 Opening Settings (~1.9 s) and tapping Start_MAP (~2.7 s) no longer freeze the screen: the project file, folder name, every layer header (one pass instead of two) and the project-file listing are read on a worker behind a short blocking ProgressRun box. If the settings cannot be read the page closes instead of showing defaults (saving defaults would overwrite real settings).
- 2026-12-03 Return-to-map / GPS stall (~1.3 s): the first layer's UTM zone was looked up (cold SAF listing + .prj read) on the main thread on every GPS fix, even when a fix or explicit zone made it unnecessary. Now looked up lazily (LayerStyle.resolveWorkingZone lambda overload) and remembered in memory (map/ZoneCache.kt); refreshed in the background only on Start_MAP, folder/project change, layer added/created/healed/re-ordered (CollectorApp.layersStamp). Code that writes coordinates uses workingZone() (waits for a fresh answer); GPS/readouts use workingZoneQuick() (never waits).
- 2026-12-03 Add layer: no longer freezes the screen. Checking, comparing and copying run on a background thread, files are streamed in 64 KB chunks (a 650 MB test copied intact with no memory growth), and a blocking progress box names each file ("Copying file 2 of 6: roads.dbf, 12 of 21 MB"). New: ProgressRun.kt, map/StreamCopy.kt, MapFileDir.fileSize/openRead/copyIn.
- Ported ForestNavigator's classify() method for all UTM zones 7-11
- Added LayerCrs data class with kind + utmZone
- Added utmZoneIn(), zoneFromEpsg(), centralMeridian(), utmZoneForMeridian()
- Fixed Kotlin escape sequences (\d -> \\d)
- Updated UtmCrsTest for zone-aware behavior
- All tests pass (25 tests)

## Build Reminder
Whenever source code is modified to solve a bug or add a feature, remind the user if the installer/APK needs to be rebuilt and update the 'Latest Build' timestamp in AGENTS.md.

## Latest Build
- release/app-standard-debug.apk: 2026-12-06 18:45 (15 MB)
- release/app-bv9800-debug.apk: 2026-12-06 18:45 (36 MB)
- After `adb install`, run `adb -s <serial> shell cmd package compile -m speed-profile -f org.shppointcap.app`: a fresh install runs uncompiled until Android's overnight idle optimisation (BV5200 cold start 2.4 s uncompiled, 1.3 s compiled).
- Signed release APKs (app-standard-release.apk / app-bv9800-release.apk) were last built 2026-11-18 16:39 and do NOT include the 2026-12-03 Add layer, UTM-zone-cache, Settings, Start_MAP, verify-tools, GPX-fix or exact-layer-name changes.

## Build & Installer Freshness Rules
- **Post-Edit Check:** After modifying any source code file (`.py`, `.kt`, `.java`, `.js`, `.html`, `.css`, Gradle, or config), check the modification timestamp of the newest installer/package in the project (`.apk`, `.deb`, `.AppImage`, `.whl`, or `install*.sh`).
- **Flag Stale Builds:** If any edited source file is newer than the latest installer, warn the user immediately at the end of your response and offer to rebuild the package.
- **Keep Only One Active Build:** When rebuilding an installer, move older builds into an `archive/` subfolder so only the newest installer stays in `dist/`, `release/`, or `build/outputs/`.
- **Log Latest Build:** Update the status line below whenever a new installer is built or a major issue is solved:
  - **Latest Solved Issue:** layers combined into two images, zoom stutter, cold start, Layer settings freeze and panning redraw (2026-12-06, docs/PERFORMANCE-2026-12-06.md); before that GeoTIFF basemaps drawn, read in place with overviews, and the Settings / Layer settings pages kept clear of the Android 15 title and status bars (2026-12-06); see docs/CHANGES-2026-12-06.md
  - **Latest Installer File & Timestamp:** debug APKs `release/app-bv9800-debug.apk` and `release/app-standard-debug.apk`, built 2026-12-06 18:45, with the GeoTIFF basemap, the basemap-by-name fallback, the Settings title-bar fix, 18 % taller buttons on the BV5200 and Armor 30, shifted (not re-rendered) layers while panning or following the GPS, Layer settings read behind a progress box (no 2–3.6 s freeze), and a faster cold start (project file read without listing the folder, one-query folder listings, plain buttons; BV5200 3.45 s → 1.3 s compiled), and big layers rendered on a background thread so zoom no longer stutters (p90 frame 105 → 40 ms on the BV5200), and the layers drawn as two combined images (under and over the edited layer) instead of one per layer (BV5200 idle frames 34–42 → 14 ms, zoom worst frame 150 → 34 ms). The 18:45 build is on all three phones (compiled with `cmd package compile`), each with `lower_mainland_mtb_5m.tif` + `.prj` in `Documents/SHP_CAP` and the basemap drawing (Active 8 opened it by name after the folder copy, no re-pick). Active 8 old data kept in `Documents/SHP_CAP_before_copy_20261206`. No signing key yet, so no signed release build.
