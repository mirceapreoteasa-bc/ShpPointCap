# Codebase Concerns

**Analysis Date:** 2026-11-20

## Tech Debt

**gcap-core retains the entire forestry sampling stack (unused):**
- Issue: The `gcap-core` module ships ~20 forestry files (`DatParser.kt`, `GcapCalc.kt`, `OdsExporter.kt`, `XlsxExporter.kt`, `FieldChecks.kt`, `SpeciesSiteIdx.kt`, `SiteIdxRanges.kt`, `Y2bhTable.kt`, `NtsSheets.kt`, `SampleNaming.kt`, `CaptureIo.kt`, `AllXgvShpExporter.kt`, `AllXgvSummaryExporter.kt`, `QaSummaryExporter.kt`, `Model.kt`) that the point collector never calls; only `ShpFormat`, `ShpAuxiliaryExporter`, and `GCapStorage` are used.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/*.kt`
- Impact: Larger build/test surface, slower Gradle, confusing module boundaries, and accidental coupling risk when editing shared code.
- Fix approach: Prune the module to the shapefile/CRS utilities actually consumed, or split a `shp-core` module; update `gcap-core/build.gradle.kts` and tests accordingly.

**Synchronous file I/O on the UI thread in `commitEdits`:**
- Issue: `commitEdits()` (`MapActivity.kt:1356`) calls `writeMapFile()` directly, which hits SAF storage synchronously, even though every other write path goes through `runWrite()` on a worker thread. The autosave tick (`MapActivity.kt:393`) invokes it on the main handler, and the "Save Edits" button (`saveEdits`, `:1351`) calls it directly.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1351-1389`, `:383-400`
- Impact: Main-thread blocking on slow storage; ANR/low-memory kill risk, contradicting the documented performance design.
- Fix approach: Route `commitEdits` through `runWrite(label, work)` like MOB/track, or move the writes to a worker with a `runOnUiThread` result callback and disable re-entrancy via `writeBusy`.

**`firstLayerZone()` parses the working zone by string splitting:**
- Issue: The zone is extracted with `prj.split("UTM_Zone").getOrNull(1)?.filter { it.isDigit() }` (`MapActivity.kt:92-94`) instead of `Utm.classify()`/`LayerCrs`. It only matches the exact "UTM_Zone" token, so lowercase variants, "UTM zone 11N", and EPSG-only `.prj` files (e.g. `EPSG:32611`) are missed.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:85-97`
- Impact: Wrong working UTM zone for mixed-case or EPSG-only folders, shifting converted layers.
- Fix approach: Resolve via `Utm.classify(prj).utmZone`, falling back to 10, and add a regression test.

**Unvalidated autosave interval can busy-loop:**
- Issue: `autosaveSeconds = autosave.toIntOrNull()` (`SettingsActivity.kt:399`) accepts 0 or negatives; `autosaveStart()` (`MapActivity.kt:388-400`) posts with `s * 1000L`, so 0 schedules an immediate repeat and negative posts immediately.
- Files: `app/src/main/java/org/shppointcap/app/SettingsActivity.kt:399`, `app/src/main/java/org/shppointcap/app/MapActivity.kt:388-400`
- Impact: A misconfigured project file (`autosaveSeconds: 0`) drives continuous saves and can freeze the app.
- Fix approach: Coerce to `null` when `<= 0` (treat as "off") in both parse and `autosaveStart`, plus a UI hint.

**Worker executors are never shut down:**
- Issue: `layerLoader` and `shapeLoader` (`MapActivity.kt:149,154`) are created as fields and never `shutdown()`; `onDestroy()` (`:371`) does not stop them.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:149-154,371-381`
- Impact: Background threads and their captured `Activity` references survive destruction; leak and stray work.
- Fix approach: Call `shutdownNow()` on both in `onDestroy()` and guard `mapStarted`/`isDestroyed` checks (already present in callbacks).

**Unbounded byte caches:**
- Issue: `SafMapDir.bytesCache` (`SafMapDir.kt:53`) and `FileMapDir.bytesCache` (`:149`) hold full file bytes for every read, including the 21 MB `Delineation.shp`, with no size cap or eviction.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt:48-53,98-102`, `:148-161`
- Impact: Multi-hundred-MB retention on large folders; OOM risk despite the 40 MB bitmap budget.
- Fix approach: Bound with an LRU keyed by name, or clear entries for layers that are unloaded/hidden; keep `clearCaches()` on close.

**`org.json` declared as a dependency conflicts with the platform copy:**
- Issue: `implementation("org.json:json:20240303")` (`app/build.gradle.kts:76`) ships a second `org.json` alongside the one bundled in Android.
- Files: `app/build.gradle.kts:76-78`
- Impact: Version skew between compile and runtime `JSONObject`/`JSONArray` behaviour; the `optString` "null" quirk is partly why the parser is hardened.
- Fix approach: Rely on the platform `org.json` for the app module and keep the explicit dependency only for JVM tests, or migrate parsing to a bundled library.

**Stale version metadata:**
- Issue: `versionCode = 1`, `versionName = "0.1.0"` (`app/build.gradle.kts:10-15`) while the app is at q11-era feature level.
- Files: `app/build.gradle.kts:10-15`
- Impact: Upgrades/install identity and crash-log correlation are unreliable.
- Fix approach: Bump versionCode/versionName to match the released build ladder.

## Known Bugs

**`MULTIPOINT` (types 8/18) shapes parse to empty:**
- Symptoms: A layer whose header reports shape type 8 or 18 loads with zero shapes; nothing is drawn and no error is shown.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:53-156` (no `TYPE_MULTIPOINT`/`TYPE_MULTIPOINTZ` branch in `readShp`)
- Trigger: Opening any MULTIPOINT shapefile.
- Workaround: Convert to POINT on the desktop; documented in `README.md`.

**Canvas aspect ratio is not 1:1 (pixels are not square metres):**
- Symptoms: Polygon fills look slightly tall; areas read visually distorted.
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt:284-297` (`worldToScreen` uses separate `mppxE`/`mppxN` from a 500x400 m window)
- Trigger: Any polygon layer at any zoom.
- Workaround: None; pre-existing for all layers.

**Case-insensitive storage can overwrite a desktop `.prj`:**
- Symptoms: Writing a lowercase sidecar (`points.prj`) on Android overwrites a differently-cased desktop copy (`POINTS.prj`) because `/storage/emulated/0` is case-insensitive; the user's WGS 84 datum label was once replaced with NAD 1983.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1375-1382` (aux files skipped only when `.prj` already correct), `app/src/main/java/org/shppointcap/app/map/LayerImport.kt:23-32`
- Trigger: Mixed-case stems in the layers folder.
- Workaround: Lowercase all stems on the desktop before copying; the app enforces lowercase for its own new files.

**`runWrite` worker can touch a destroyed activity:**
- Symptoms: If the activity is destroyed mid-write, the worker's `runOnUiThread` callback runs against a finishing activity and can throw.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1726-1749`
- Trigger: Closing the app or rotating during a save (rotation is handled by `configChanges`, but process death is not).
- Workaround: `isDestroyed` guards exist in some paths but not in `runWrite`'s final callback.

**`dbfHeader`/`readDbfRows` lack bounds checks on truncated tails:**
- Symptoms: A short DBF whose `headerLen`/`recordLen` disagree with the file size can throw `ArrayIndexOutOfBoundsException` inside `copyOfRange` (`:211`, `:215`) before the caller's try/catch.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:183-224`
- Trigger: Corrupt or truncated DBF sidecar.
- Workaround: Callers wrap reads in try/catch, so the layer is skipped rather than crashing the app.

**`shpHeader` integer overflow on `fileLengthWords * 2`:**
- Symptoms: A corrupt header with a huge `fileLength` field overflows to a negative bound; `minOf` then selects the negative value and the record walk skips everything.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:171`
- Trigger: Malformed `.shp` header.
- Workaround: Layer is skipped/empty; no crash.

**Autosave of 0/negative interval busy-loops (see Tech Debt).**

## Security Considerations

**Release keystore committed to the repository:**
- Risk: `shp-cap-release.keystore` sits in the project root with no `.gitignore`; if the tree is ever shared or published, the signing key is exposed and any build can be impersonated.
- Files: `shp-cap-release.keystore`, (no `.gitignore` present)
- Current mitigation: None.
- Recommendations: Move the keystore out of the repo, add a `.gitignore` for `*.keystore`, `local.properties`, `release/`, `archive/`, and rotate the key if it has ever left the machine.

**Signed APKs and debug builds committed:**
- Risk: `release/` and `archive/` contain installable artifacts; tampering or stale binaries can be distributed accidentally.
- Files: `release/*.apk`, `archive/*.apk`
- Current mitigation: None.
- Recommendations: Keep only source in version control; publish APKs via a release channel.

**`allowBackup="true"` exposes app-private data:**
- Risk: `adb backup` can extract the persisted SAF tree URI and the crash log; shapefiles in `SHP_CAP` are unaffected.
- Files: `app/src/main/AndroidManifest.xml:9`
- Current mitigation: Documented as accepted low severity.
- Recommendations: Set `android:allowBackup="false"` (one-line fix) if field data confidentiality matters.

**Startup logging prints the data folder URI and layer filenames:**
- Risk: `Log.i("CollectorApp", "filesDir=... saf=... project=...")` (`CollectorApp.kt:153`) and similar logs expose paths; logcat requires ADB, so impact is low.
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:153`
- Current mitigation: ADB access is already required.
- Recommendations: Drop the SAF URI from the log line (optional hardening).

**No network attack surface (positive):**
- Risk: None — the manifest declares no `INTERNET` permission and there is no networking code, so field data cannot be exfiltrated by the app.
- Files: `app/src/main/AndroidManifest.xml`
- Current mitigation: Architectural.

**bv9800 flavor pins targetSdk 28:**
- Risk: targetSdk 28 (Android 9) is below current store requirements; acceptable only for side-loaded field devices.
- Files: `app/build.gradle.kts:30-34`
- Current mitigation: Documented intent (pinned artifact).
- Recommendations: Keep as a side-load-only flavor or raise targetSdk while retaining the API 28 permission model.

## Performance Bottlenecks

**`commitEdits` runs on the UI thread (see Tech Debt):**
- Problem: Full shapefile rewrite (`.shp`/`.shx`/`.dbf` + aux) on the main thread.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1356-1389`
- Cause: Not routed through `runWrite()`.
- Improvement path: Move to a worker thread and report back via `runOnUiThread`.

**Unbounded `bytesCache` (see Tech Debt):**
- Problem: Every read file is retained in memory indefinitely.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt:53`, `:149`
- Cause: `mutableMapOf` with no eviction.
- Improvement path: Bound it or clear on layer unload.

**Track recording rewrites the whole file on stop:**
- Problem: `writeTrack` (`MapActivity.kt:1755`) reads all existing parts, appends one, and rewrites `.shp`/`.shx`/`.dbf` plus GPX; cost grows with track length.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1755-1798`
- Cause: Shapefile format has no append; full rewrite is required.
- Improvement path: Cap part count or split long tracks into multiple files; run on worker (already does via `runWrite`).

**Large layers are parsed fully into memory during viewport loads:**
- Problem: Geographic layers (`WGS84_DEGREES`/`ALBERS`) read the entire file (`readShp(... -1e18 .. 1e18)`), then filter; the 21 MB `Delineation.shp` is the worst case.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1169-1177`
- Cause: Reprojection requires all vertices before culling.
- Improvement path: Keep the 2-thread cap and OOM handling; consider chunked/streaming parse for very large files.

## Fragile Areas

**`mapView.layers` is a mutable list shared across threads:**
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt:222`, `app/src/main/java/org/shppointcap/app/MapActivity.kt:1160-1205`
- Why fragile: Background `shapeLoader` threads read `layer.file`/`crs` while the UI thread mutates the list (`addLayer`, `removeLayer`, `shutdownMap`); correctness depends on `loadSeq` guards and happens-before luck.
- Safe modification: Snapshot the list on the UI thread before dispatching, and only mutate shapes via `runOnUiThread`; never mutate the list from a worker.

**Load-progress counters cross threads without synchronization:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:159-162,1186-1195`
- Why fragile: `initialLoadDone`/`initialLoadTotal`/`initialLoadSeq` are touched from both worker and UI threads.
- Safe modification: Update them only inside `runOnUiThread` blocks (already mostly the case); document the invariant.

**Working-zone cache invalidation is manual and scattered:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:82-100,419,447,1015,2115`
- Why fragile: `invalidateFirstZone()` must be called on every path that changes the folder/specs; missing one leaves a stale zone.
- Safe modification: Centralise behind `initMapDir()` and map start; add a test for invalidation.

**Fuzzy layer matching is subtle and was already buggy once:**
- Files: `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt:343-400`
- Why fragile: Duplicate spec rows once multiplied the Layer settings list to 40+ rows (fixed by claiming each file once); `persistLayerOff` matches by row name. A regression would silently duplicate or hide layers.
- Safe modification: Keep the `duplicateSpecRowsDoNotDuplicateFiles` regression test and run it on any edit to `match()`.

**Case-insensitive filesystem assumptions permeate I/O:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1409-1413`, `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`
- Why fragile: Every lookup uses `equals(name, true)`; a future case-sensitive backend (USB, desktop) would break silently.
- Safe modification: Preserve the lowercase-stem convention and never introduce mixed-case stems.

**Crash handler swallows secondary failures:**
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:161-176`
- Why fragile: `catch (ignored: Throwable)` around crash-log writing means a failing write leaves no trace; the prior handler is then invoked.
- Safe modification: Log the secondary failure to logcat before delegating.

## Scaling Limits

**Bitmap cache cap (40 MB):**
- Current capacity: 40 MB global (`MapCanvasView.kt:234`), ~5 MB per full-screen layer.
- Limit: Beyond ~8 full-screen layers, caches are recycled and re-rendered each frame.
- Scaling path: Raise the budget on high-memory devices or add density-aware sizing.

**`bytesCache` (unbounded):**
- Current capacity: Unbounded (see Tech Debt).
- Limit: Folders with several multi-MB layers can exhaust heap.
- Scaling path: Bound it.

**Track length:**
- Current capacity: Entire track held in memory and rewritten as one shapefile part.
- Limit: Very long recordings risk OOM and multi-second saves.
- Scaling path: Split into multiple parts/files or stream.

**Autosave frequency:**
- Current capacity: Every N seconds, default 40.
- Limit: 0/negative causes a busy loop (see Tech Debt).
- Scaling path: Validate and clamp the interval.

## Dependencies at Risk

**`androidx.documentfile:1.0.1`:**
- Risk: Old but stable; SAF behaviour quirks (e.g. `findFile` re-listing) are worked around in `SafMapDir`.
- Impact: If removed upstream, the SAF backend must be reimplemented.
- Migration plan: Vendor the small subset used (fromTreeUri, listFiles, createFile) or migrate to `DocumentsContract` directly.

**`org.json:json:20240303`:**
- Risk: Conflicts with the platform copy (see Tech Debt).
- Impact: Parser behaviour may differ between build and runtime.
- Migration plan: Drop the explicit dependency and use the platform `org.json`.

**Android Gradle Plugin 8.5.2 / Kotlin 2.0.20:**
- Risk: Requires JDK 17; older toolchains cannot build.
- Impact: Build environment constraint.
- Migration plan: Document the JDK requirement in README (already implied by `compileOptions`).

## Missing Critical Features

**Heal problem layers (not started):**
- Problem: No scan/repair for missing sidecars, unrecognized CRS, duplicate spec rows, or unreadable files.
- Blocks: Field recovery from a partially copied folder without manual inspection.

**`MULTIPOINT` support (see Known Bugs).**

**No automated tests for the Activities:**
- Problem: `MapActivity` (2142 lines), `SettingsActivity`, and `LayerSettingsActivity` have no JVM/Espresso tests; only pure helpers and `gcap-core` are tested.
- Blocks: Refactoring the UI or save paths with confidence.

**No remote crash reporting:**
- Problem: Crashes are written to a local `crash.log` only; field failures must be retrieved manually.
- Blocks: Diagnosing issues on devices the developer cannot access.

## Test Coverage Gaps

**`MapActivity` (2142 lines):**
- What's not tested: Save/MOB/track flows, autosave, working-zone resolution, `commitEdits`, layer loading concurrency.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt`
- Risk: Regressions in the core user flows go unnoticed.
- Priority: High

**`SettingsActivity` / `LayerSettingsActivity`:**
- What's not tested: Form parsing, project save/restore, folder picker, validation of numeric fields (including the autosave 0 case).
- Files: `app/src/main/java/org/shppointcap/app/SettingsActivity.kt`, `app/src/main/java/org/shppointcap/app/LayerSettingsActivity.kt`
- Risk: Invalid settings (e.g. autosave 0) reach runtime.
- Priority: Medium

**`SafMapDir` / `FileMapDir`:**
- What's not tested: Caching, invalidation, `readHeader` fallback, createFile-first-save path.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`
- Risk: Storage regressions surface only on-device.
- Priority: Medium

**`MapCanvasView` rendering:**
- What's not tested: Cache eviction, dirty flags, viewport culling, OOM recovery.
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt`
- Risk: Visual/perf regressions unnoticed.
- Priority: Low

**`ShpFormat` writers:**
- What's not tested: `buildPointShp/Shx/Dbf`, `buildPolylineShp/Shx`, `buildDbfFields` have no round-trip tests.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:226-492`
- Risk: A writer bug corrupts saved layers silently.
- Priority: High

**Crash handler and storage backends:**
- What's not tested: `CollectorApp.installCrashHandler`, `InternalStorage`, `SafStorage`.
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:161-183`, `app/src/main/java/org/shppointcap/app/GCapStorage.kt`
- Risk: Field-crash diagnostics and storage fallbacks unverified.
- Priority: Low

---

*Concerns audit: 2026-11-20*
```

Now write file. Need ensure directory exists. .planning/codebase exists. Write.<|end|><|start|><|start|>assistant to=write<|channel|>analysis <|constrain|>xml<|message|><rfl:parameter name="content">
# Codebase Concerns

**Analysis Date:** 2026-11-20

## Tech Debt

**gcap-core retains the entire forestry sampling stack (unused):**
- Issue: The `gcap-core` module ships ~20 forestry files (`DatParser.kt`, `GcapCalc.kt`, `OdsExporter.kt`, `XlsxExporter.kt`, `FieldChecks.kt`, `SpeciesSiteIdx.kt`, `SiteIdxRanges.kt`, `Y2bhTable.kt`, `NtsSheets.kt`, `SampleNaming.kt`, `CaptureIo.kt`, `AllXgvShpExporter.kt`, `AllXgvSummaryExporter.kt`, `QaSummaryExporter.kt`, `Model.kt`) that the point collector never calls; only `ShpFormat`, `ShpAuxiliaryExporter`, and `GCapStorage` are used.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/*.kt`
- Impact: Larger build/test surface, slower Gradle, confusing module boundaries, and accidental coupling risk when editing shared code.
- Fix approach: Prune the module to the shapefile/CRS utilities actually consumed, or split a `shp-core` module; update `gcap-core/build.gradle.kts` and tests accordingly.

**Synchronous file I/O on the UI thread in `commitEdits`:**
- Issue: `commitEdits()` (`MapActivity.kt:1356`) calls `writeMapFile()` directly, which hits SAF storage synchronously, even though every other write path goes through `runWrite()` on a worker thread. The autosave tick (`MapActivity.kt:393`) invokes it on the main handler, and the "Save Edits" button (`saveEdits`, `:1351`) calls it directly.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1351-1389`, `:383-400`
- Impact: Main-thread blocking on slow storage; ANR/low-memory kill risk, contradicting the documented performance design.
- Fix approach: Route `commitEdits` through `runWrite(label, work)` like MOB/track, or move the writes to a worker with a `runOnUiThread` result callback and disable re-entrancy via `writeBusy`.

**`firstLayerZone()` parses the working zone by string splitting:**
- Issue: The zone is extracted with `prj.split("UTM_Zone").getOrNull(1)?.filter { it.isDigit() }` (`MapActivity.kt:92-94`) instead of `Utm.classify()`/`LayerCrs`. It only matches the exact "UTM_Zone" token, so lowercase variants, "UTM zone 11N", and EPSG-only `.prj` files (e.g. `EPSG:32611`) are missed.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:85-97`
- Impact: Wrong working UTM zone for mixed-case or EPSG-only folders, shifting converted layers.
- Fix approach: Resolve via `Utm.classify(prj).utmZone`, falling back to 10, and add a regression test.

**Unvalidated autosave interval can busy-loop:**
- Issue: `autosaveSeconds = autosave.toIntOrNull()` (`SettingsActivity.kt:399`) accepts 0 or negatives; `autosaveStart()` (`MapActivity.kt:388-400`) posts with `s * 1000L`, so 0 schedules an immediate repeat and negative posts immediately.
- Files: `app/src/main/java/org/shppointcap/app/SettingsActivity.kt:399`, `app/src/main/java/org/shppointcap/app/MapActivity.kt:388-400`
- Impact: A misconfigured project file (`autosaveSeconds: 0`) drives continuous saves and can freeze the app.
- Fix approach: Coerce to `null` when `<= 0` (treat as "off") in both parse and `autosaveStart`, plus a UI hint.

**Worker executors are never shut down:**
- Issue: `layerLoader` and `shapeLoader` (`MapActivity.kt:149,154`) are created as fields and never `shutdown()`; `onDestroy()` (`:371`) does not stop them.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:149-154,371-381`
- Impact: Background threads and their captured `Activity` references survive destruction; leak and stray work.
- Fix approach: Call `shutdownNow()` on both in `onDestroy()` and guard `mapStarted`/`isDestroyed` checks (already present in callbacks).

**Unbounded byte caches:**
- Issue: `SafMapDir.bytesCache` (`SafMapDir.kt:53`) and `FileMapDir.bytesCache` (`:149`) hold full file bytes for every read, including the 21 MB `Delineation.shp`, with no size cap or eviction.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt:48-53,98-102`, `:148-161`
- Impact: Multi-hundred-MB retention on large folders; OOM risk despite the 40 MB bitmap budget.
- Fix approach: Bound with an LRU keyed by name, or clear entries for layers that are unloaded/hidden; keep `clearCaches()` on close.

**`org.json` declared as a dependency conflicts with the platform copy:**
- Issue: `implementation("org.json:json:20240303")` (`app/build.gradle.kts:76`) ships a second `org.json` alongside the one bundled in Android.
- Files: `app/build.gradle.kts:76-78`
- Impact: Version skew between compile and runtime `JSONObject`/`JSONArray` behaviour; the `optString` "null" quirk is partly why the parser is hardened.
- Fix approach: Rely on the platform `org.json` for the app module and keep the explicit dependency only for JVM tests, or migrate parsing to a bundled library.

**Stale version metadata:**
- Issue: `versionCode = 1`, `versionName = "0.1.0"` (`app/build.gradle.kts:10-15`) while the app is at q11-era feature level.
- Files: `app/build.gradle.kts:10-15`
- Impact: Upgrades/install identity and crash-log correlation are unreliable.
- Fix approach: Bump versionCode/versionName to match the released build ladder.

## Known Bugs

**`MULTIPOINT` (types 8/18) shapes parse to empty:**
- Symptoms: A layer whose header reports shape type 8 or 18 loads with zero shapes; nothing is drawn and no error is shown.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:53-156` (no `TYPE_MULTIPOINT`/`TYPE_MULTIPOINTZ` branch in `readShp`)
- Trigger: Opening any MULTIPOINT shapefile.
- Workaround: Convert to POINT on the desktop; documented in `README.md`.

**Canvas aspect ratio is not 1:1 (pixels are not square metres):**
- Symptoms: Polygon fills look slightly tall; areas read visually distorted.
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt:284-297` (`worldToScreen` uses separate `mppxE`/`mppxN` from a 500x400 m window)
- Trigger: Any polygon layer at any zoom.
- Workaround: None; pre-existing for all layers.

**Case-insensitive storage can overwrite a desktop `.prj`:**
- Symptoms: Writing a lowercase sidecar (`points.prj`) on Android overwrites a differently-cased desktop copy (`POINTS.prj`) because `/storage/emulated/0` is case-insensitive; the user's WGS 84 datum label was once replaced with NAD 1983.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1375-1382` (aux files skipped only when `.prj` already correct), `app/src/main/java/org/shppointcap/app/map/LayerImport.kt:23-32`
- Trigger: Mixed-case stems in the layers folder.
- Workaround: Lowercase all stems on the desktop before copying; the app enforces lowercase for its own new files.

**`runWrite` worker can touch a destroyed activity:**
- Symptoms: If the activity is destroyed mid-write, the worker's `runOnUiThread` callback runs against a finishing activity and can throw.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1726-1749`
- Trigger: Closing the app or rotating during a save (rotation is handled by `configChanges`, but process death is not).
- Workaround: `isDestroyed` guards exist in some paths but not in `runWrite`'s final callback.

**`dbfHeader`/`readDbfRows` lack bounds checks on truncated tails:**
- Symptoms: A short DBF whose `headerLen`/`recordLen` disagree with the file size can throw `ArrayIndexOutOfBoundsException` inside `copyOfRange` (`:211`, `:215`) before the caller's try/catch.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:183-224`
- Trigger: Corrupt or truncated DBF sidecar.
- Workaround: Callers wrap reads in try/catch, so the layer is skipped rather than crashing the app.

**`shpHeader` integer overflow on `fileLengthWords * 2`:**
- Symptoms: A corrupt header with a huge `fileLength` field overflows to a negative bound; `minOf` then selects the negative value and the record walk skips everything.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:171`
- Trigger: Malformed `.shp` header.
- Workaround: Layer is skipped/empty; no crash.

**Autosave of 0/negative interval busy-loops (see Tech Debt).**

## Security Considerations

**Release keystore committed to the repository:**
- Risk: `shp-cap-release.keystore` sits in the project root with no `.gitignore`; if the tree is ever shared or published, the signing key is exposed and any build can be impersonated.
- Files: `shp-cap-release.keystore`, (no `.gitignore` present)
- Current mitigation: None.
- Recommendations: Move the keystore out of the repo, add a `.gitignore` for `*.keystore`, `local.properties`, `release/`, `archive/`, and rotate the key if it has ever left the machine.

**Signed APKs and debug builds committed:**
- Risk: `release/` and `archive/` contain installable artifacts; tampering or stale binaries can be distributed accidentally.
- Files: `release/*.apk`, `archive/*.apk`
- Current mitigation: None.
- Recommendations: Keep only source in version control; publish APKs via a release channel.

**`allowBackup="true"` exposes app-private data:**
- Risk: `adb backup` can extract the persisted SAF tree URI and the crash log; shapefiles in `SHP_CAP` are unaffected.
- Files: `app/src/main/AndroidManifest.xml:9`
- Current mitigation: Documented as accepted low severity.
- Recommendations: Set `android:allowBackup="false"` (one-line fix) if field data confidentiality matters.

**Startup logging prints the data folder URI and layer filenames:**
- Risk: `Log.i("CollectorApp", "filesDir=... saf=... project=...")` (`CollectorApp.kt:153`) and similar logs expose paths; logcat requires ADB, so impact is low.
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:153`
- Current mitigation: ADB access is already required.
- Recommendations: Drop the SAF URI from the log line (optional hardening).

**No network attack surface (positive):**
- Risk: None — the manifest declares no `INTERNET` permission and there is no networking code, so field data cannot be exfiltrated by the app.
- Files: `app/src/main/AndroidManifest.xml`
- Current mitigation: Architectural.

**bv9800 flavor pins targetSdk 28:**
- Risk: targetSdk 28 (Android 9) is below current store requirements; acceptable only for side-loaded field devices.
- Files: `app/build.gradle.kts:30-34`
- Current mitigation: Documented intent (pinned artifact).
- Recommendations: Keep as a side-load-only flavor or raise targetSdk while retaining the API 28 permission model.

## Performance Bottlenecks

**`commitEdits` runs on the UI thread (see Tech Debt):**
- Problem: Full shapefile rewrite (`.shp`/`.shx`/`.dbf` + aux) on the main thread.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1356-1389`
- Cause: Not routed through `runWrite()`.
- Improvement path: Move to a worker thread and report back via `runOnUiThread`.

**Unbounded `bytesCache` (see Tech Debt):**
- Problem: Every read file is retained in memory indefinitely.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt:53`, `:149`
- Cause: `mutableMapOf` with no eviction.
- Improvement path: Bound it or clear on layer unload.

**Track recording rewrites the whole file on stop:**
- Problem: `writeTrack` (`MapActivity.kt:1755`) reads all existing parts, appends one, and rewrites `.shp`/`.shx`/`.dbf` plus GPX; cost grows with track length.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1755-1798`
- Cause: Shapefile format has no append; full rewrite is required.
- Improvement path: Cap part count or split long tracks into multiple files; run on worker (already does via `runWrite`).

**Large layers are parsed fully into memory during viewport loads:**
- Problem: Geographic layers (`WGS84_DEGREES`/`ALBERS`) read the entire file (`readShp(... -1e18 .. 1e18)`), then filter; the 21 MB `Delineation.shp` is the worst case.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1169-1177`
- Cause: Reprojection requires all vertices before culling.
- Improvement path: Keep the 2-thread cap and OOM handling; consider chunked/streaming parse for very large files.

## Fragile Areas

**`mapView.layers` is a mutable list shared across threads:**
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt:222`, `app/src/main/java/org/shppointcap/app/MapActivity.kt:1160-1205`
- Why fragile: Background `shapeLoader` threads read `layer.file`/`crs` while the UI thread mutates the list (`addLayer`, `removeLayer`, `shutdownMap`); correctness depends on `loadSeq` guards and happens-before luck.
- Safe modification: Snapshot the list on the UI thread before dispatching, and only mutate shapes via `runOnUiThread`; never mutate the list from a worker.

**Load-progress counters cross threads without synchronization:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:159-162,1186-1195`
- Why fragile: `initialLoadDone`/`initialLoadTotal`/`initialLoadSeq` are touched from both worker and UI threads.
- Safe modification: Update them only inside `runOnUiThread` blocks (already mostly the case); document the invariant.

**Working-zone cache invalidation is manual and scattered:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:82-100,419,447,1015,2115`
- Why fragile: `invalidateFirstZone()` must be called on every path that changes the folder/specs; missing one leaves a stale zone.
- Safe modification: Centralise behind `initMapDir()` and map start; add a test for invalidation.

**Fuzzy layer matching is subtle and was already buggy once:**
- Files: `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt:343-400`
- Why fragile: Duplicate spec rows once multiplied the Layer settings list to 40+ rows (fixed by claiming each file once); `persistLayerOff` matches by row name. A regression would silently duplicate or hide layers.
- Safe modification: Keep the `duplicateSpecRowsDoNotDuplicateFiles` regression test and run it on any edit to `match()`.

**Case-insensitive filesystem assumptions permeate I/O:**
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt:1409-1413`, `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`
- Why fragile: Every lookup uses `equals(name, true)`; a future case-sensitive backend (USB, desktop) would break silently.
- Safe modification: Preserve the lowercase-stem convention and never introduce mixed-case stems.

**Crash handler swallows secondary failures:**
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:161-176`
- Why fragile: `catch (ignored: Throwable)` around crash-log writing means a failing write leaves no trace; the prior handler is then invoked.
- Safe modification: Log the secondary failure to logcat before delegating.

## Scaling Limits

**Bitmap cache cap (40 MB):**
- Current capacity: 40 MB global (`MapCanvasView.kt:234`), ~5 MB per full-screen layer.
- Limit: Beyond ~8 full-screen layers, caches are recycled and re-rendered each frame.
- Scaling path: Raise the budget on high-memory devices or add density-aware sizing.

**`bytesCache` (unbounded):**
- Current capacity: Unbounded (see Tech Debt).
- Limit: Folders with several multi-MB layers can exhaust heap.
- Scaling path: Bound it.

**Track length:**
- Current capacity: Entire track held in memory and rewritten as one shapefile part.
- Limit: Very long recordings risk OOM and multi-second saves.
- Scaling path: Split into multiple parts/files or stream.

**Autosave frequency:**
- Current capacity: Every N seconds, default 40.
- Limit: 0/negative causes a busy loop (see Tech Debt).
- Scaling path: Validate and clamp the interval.

## Dependencies at Risk

**`androidx.documentfile:1.0.1`:**
- Risk: Old but stable; SAF behaviour quirks (e.g. `findFile` re-listing) are worked around in `SafMapDir`.
- Impact: If removed upstream, the SAF backend must be reimplemented.
- Migration plan: Vendor the small subset used (fromTreeUri, listFiles, createFile) or migrate to `DocumentsContract` directly.

**`org.json:json:20240303`:**
- Risk: Conflicts with the platform copy (see Tech Debt).
- Impact: Parser behaviour may differ between build and runtime.
- Migration plan: Drop the explicit dependency and use the platform `org.json`.

**Android Gradle Plugin 8.5.2 / Kotlin 2.0.20:**
- Risk: Requires JDK 17; older toolchains cannot build.
- Impact: Build environment constraint.
- Migration plan: Document the JDK requirement in README (already implied by `compileOptions`).

## Missing Critical Features

**Heal problem layers (not started):**
- Problem: No scan/repair for missing sidecars, unrecognized CRS, duplicate spec rows, or unreadable files.
- Blocks: Field recovery from a partially copied folder without manual inspection.

**`MULTIPOINT` support (see Known Bugs).**

**No automated tests for the Activities:**
- Problem: `MapActivity` (2142 lines), `SettingsActivity`, and `LayerSettingsActivity` have no JVM/Espresso tests; only pure helpers and `gcap-core` are tested.
- Blocks: Refactoring the UI or save paths with confidence.

**No remote crash reporting:**
- Problem: Crashes are written to a local `crash.log` only; field failures must be retrieved manually.
- Blocks: Diagnosing issues on devices the developer cannot access.

## Test Coverage Gaps

**`MapActivity` (2142 lines):**
- What's not tested: Save/MOB/track flows, autosave, working-zone resolution, `commitEdits`, layer loading concurrency.
- Files: `app/src/main/java/org/shppointcap/app/MapActivity.kt`
- Risk: Regressions in the core user flows go unnoticed.
- Priority: High

**`SettingsActivity` / `LayerSettingsActivity`:**
- What's not tested: Form parsing, project save/restore, folder picker, validation of numeric fields (including the autosave 0 case).
- Files: `app/src/main/java/org/shppointcap/app/SettingsActivity.kt`, `app/src/main/java/org/shppointcap/app/LayerSettingsActivity.kt`
- Risk: Invalid settings (e.g. autosave 0) reach runtime.
- Priority: Medium

**`SafMapDir` / `FileMapDir`:**
- What's not tested: Caching, invalidation, `readHeader` fallback, createFile-first-save path.
- Files: `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`
- Risk: Storage regressions surface only on-device.
- Priority: Medium

**`MapCanvasView` rendering:**
- What's not tested: Cache eviction, dirty flags, viewport culling, OOM recovery.
- Files: `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt`
- Risk: Visual/perf regressions unnoticed.
- Priority: Low

**`ShpFormat` writers:**
- What's not tested: `buildPointShp/Shx/Dbf`, `buildPolylineShp/Shx`, `buildDbfFields` have no round-trip tests.
- Files: `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt:226-492`
- Risk: A writer bug corrupts saved layers silently.
- Priority: High

**Crash handler and storage backends:**
- What's not tested: `CollectorApp.installCrashHandler`, `InternalStorage`, `SafStorage`.
- Files: `app/src/main/java/org/shppointcap/app/CollectorApp.kt:161-183`, `app/src/main/java/org/shppointcap/app/GCapStorage.kt`
- Risk: Field-crash diagnostics and storage fallbacks unverified.
- Priority: Low

---

*Concerns audit: 2026-11-20*
