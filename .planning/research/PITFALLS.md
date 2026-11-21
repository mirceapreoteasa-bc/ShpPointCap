# Domain Pitfalls

**Domain:** Android offline point-collection app (shapefile-based, forestry field use)
**Project:** Forest Point Collector (ShpPointCap)
**Researched:** 2026-11-20
**Confidence:** HIGH (derived from the project's own CONCERNS/ARCHITECTURE/DESIGN_REQUIREMENTS and field lessons; raster section MEDIUM — no raster code exists yet)

## Scope

This document catalogues mistakes that are **specific to this domain**: offline Android apps that read/write ESRI shapefiles through the Storage Access Framework (SAF), with mixed coordinate systems, large layers, and a future raster capability. Generic Android advice is excluded. Each pitfall states what goes wrong, why, the warning signs, how to prevent it, and which phase should own it.

Phases referenced below:
- **V — Verification** (data-integrity verification, no data loss across save/load/edit)
- **H — Hardening** (security/permission, crash safety, storage)
- **L — Heal layers** (scan/repair missing sidecars, CRS, duplicate spec rows)
- **R — Raster** (future capability, after V and H)

---

## Critical Pitfalls

Mistakes that cause silent data corruption, lost field data, or a full rewrite. These are the ones the verification phase exists to catch.

### Pitfall 1: Rewriting a layer's `.prj` to a different CRS than its coordinates

**What goes wrong:** Save/MOB/track paths rewrite the `.prj` to a "preferred" CRS, relabeling coordinates in place. Points then plot near (0,0) or hundreds of km off, yet the file still opens cleanly in QGIS/ArcPad. This already happened once (WGS 84 datum label replaced with NAD_1983) and is the q2 defect.

**Why it happens:** Convenience — assuming the app "knows" the right CRS. Android emulated storage is case-insensitive, so a lowercase `points.prj` written by the app silently overwrites a desktop-authored `POINTS.prj`.

**Warning signs:** A layer that opens in QGIS but plots far from the rest; `.prj` content differing from the desktop original after a MOB; diff of sidecar bytes across a save.

**Prevention:**
- Hard rule: follow whatever `.prj` says; never relabel an existing file's CRS.
- Write sidecars only when missing (current `writeCrsSidecars` behaviour); never overwrite an existing correct `.prj`.
- Sentinel test: byte-identical `.apl`/`.shp.xml`/`.qmd`/`.prj` before and after Save Edits + MOB.
- **Phase:** V (verify sidecar preservation) and L (detect CRS/coordinate disagreement).

### Pitfall 2: Partial writes that corrupt a shapefile on interruption

**What goes wrong:** `commitEdits` (and track recording) rewrite `.shp`/`.shx`/`.dbf` in place via `overwriteFile`. A process death, low-memory kill, or exception mid-write leaves a truncated `.shp` with a stale `.shx`/`.dbf`, and the layer is unreadable or silently short.

**Why it happens:** SAF has no atomic rename; writes go straight to the target. The app has no temp-file + rename + fsync sequence, and `runWrite`'s callback does not guard `isDestroyed`.

**Warning signs:** A layer that loads with fewer records than expected after a crash; `dbfHeader`/`readDbfRows` throwing on a truncated tail (already observed); `shpHeader` overflow on a huge `fileLength`.

**Prevention:**
- Write to a temp sibling (`name.shp.tmp`), fsync, then rename over the target; keep the previous file as `name.shp.bak` until the new one is verified.
- Re-read and validate (header record count, file size consistency) immediately after every write; compare before/after record counts in tests.
- Guard `runWrite`'s final callback with `isDestroyed`/`isFinishing`.
- **Phase:** H (crash safety) and V (verify round-trip).

### Pitfall 3: Shapefile writer bugs that corrupt saved layers silently

**What goes wrong:** `buildPointShp/Shx/Dbf`, `buildPolylineShp/Shx`, `buildDbfFields` have **no** round-trip tests. A writer bug (wrong record count, off-by-one part offset, wrong endianness) produces a file that still opens but loses or scrambles points. This is the highest-risk untested surface in the app.

**Why it happens:** Testing stops at parsing; writers were added for MOB/track/edit and never verified against a re-read.

**Warning signs:** Point count differs after Save Edits; MOB point not visible on reopen; track file has wrong part count; QGIS shows "invalid geometry".

**Prevention:**
- Add round-trip tests: write N points/parts, read back, assert coordinates (1e-9), record counts, part indices, DBF field values and the `Name/15` schema.
- Fuzz the writers with empty/single/multi-part and max-length `Name` values.
- **Phase:** V (this is the core of "verify no data loss").

### Pitfall 4: DBF/SHX/SHX desync and missing bounds checks on corrupt input

**What goes wrong:** `dbfHeader`/`readDbfRows` index `copyOfRange` with no bounds check; a short/truncated DBF throws `ArrayIndexOutOfBoundsException` before the caller's try/catch in some paths. `shpHeader` overflows on `fileLengthWords * 2`, yielding a negative bound that skips everything. A corrupt header makes a layer silently empty.

**Why it happens:** Counts and lengths in the file are trusted; integer arithmetic overflows; short records are not rejected.

**Warning signs:** Layer loads with zero shapes and no error; a crash log with `ArrayIndexOutOfBoundsException` in `ShpFormat`; `contentLen`/`recordLen` disagreement.

**Prevention:**
- Validate `headerLen`/`recordLen` against actual file size before allocating; clamp `fileLengthWords * 2` with `toLong()`.
- Keep `ShpParserFuzzTest` (7 tests) green and extend it for every new shape type.
- Treat a layer that parses to zero records as a warning, not success, when the file is non-empty.
- **Phase:** V and H.

### Pitfall 5: NaN / non-finite coordinates poisoning the map centre

**What goes wrong:** A `NaN`/`Inf` coordinate defeats every bbox comparison (all comparisons with `NaN` are false), so the point is never culled, and `minOf()` over the layer bbox yields a `NaN` centre — the map renders nothing at all. Nothing throws.

**Why it happens:** Unvalidated primitive reads; a corrupt or reprojected file can introduce non-finite values.

**Warning signs:** A layer that loads but the map shows nothing / wrong centre; `minOf` returning `NaN`.

**Prevention:**
- Drop non-finite values at the reader **and** at every writer boundary (MOB projection, track append, edit save).
- Assert finite coordinates in round-trip tests.
- **Phase:** V.

### Pitfall 6: UI-thread file I/O causing ANR or low-memory kill

**What goes wrong:** `commitEdits()` calls `writeMapFile()` synchronously on the main thread, even though every other write goes through `runWrite()`. The autosave tick invokes it on the main handler. On slow SAF storage a save takes ~20 s; Android ANRs or low-memory-kills the process, which looks like "the map disappeared."

**Why it happens:** An edit path that bypassed the worker-thread discipline; the autosave interval is also unvalidated (0/negative busy-loops).

**Warning signs:** ANR in logcat during Save Edits; autosave interval of 0 in `project.json`; `StrictMode` violations if enabled.

**Prevention:**
- Route `commitEdits` through `runWrite(label, work)` like MOB/track; disable re-entrancy via `writeBusy`.
- Coerce `autosaveSeconds <= 0` to `null` ("off") in both parse and `autosaveStart`; add a UI hint.
- **Phase:** H (this is explicitly listed as tech debt to fix).

### Pitfall 7: Rotation destroying the activity and discarding the session

**What goes wrong:** Without `android:configChanges`, rotating the phone recreates the activity and discards in-memory state: map, loaded layers, track buffer, undo stack, in-progress edits. This was misdiagnosed as OOM once.

**Why it happens:** Default activity lifecycle; the view tree must be re-flowed by hand once the activity survives.

**Warning signs:** "Map jumped out like it was never started" on rotation; lost edits after turning the phone.

**Prevention:**
- Declare `configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|density"` on all activities; manual `relayout()` in `onConfigurationChanged`.
- Add an on-device rotation test to the verification suite (both flavors).
- **Phase:** V (verify session survives rotation) — already implemented, but must be regression-tested.

### Pitfall 8: `LocationListener` implemented as a Kotlin SAM lambda (Android 9 crash)

**What goes wrong:** `LocationListener { loc -> ... }` implements only `onLocationChanged`. When the platform calls `onProviderDisabled`/`onStatusChanged` (GPS toggle, power saving, screen-off), the process dies with `AbstractMethodError`. This is a hard field crash mid-task.

**Why it happens:** SAM conversion looks convenient for an interface that grew methods.

**Warning signs:** Crash log `AbstractMethodError: onProviderDisabled`; crash on GPS toggle on API 28.

**Prevention:**
- Implement every method explicitly with an anonymous `object : LocationListener { ... }`; clear the stale marker in `onProviderDisabled`.
- **Phase:** H / compatibility (already fixed; keep as a regression guard).

### Pitfall 9: Wrong working UTM zone from fragile string parsing

**What goes wrong:** `firstLayerZone()` extracts the zone with `prj.split("UTM_Zone")...`, missing lowercase variants, "UTM zone 11N", and EPSG-only `.prj` (e.g. `EPSG:32611`). A wrong zone shifts every converted layer and every MOB point.

**Why it happens:** Parsing WKT by substring instead of using `Utm.classify()`/`LayerCrs`.

**Warning signs:** Layers shifted relative to each other; MOB points in the wrong place; mixed-case or EPSG-only folders.

**Prevention:**
- Resolve via `Utm.classify(prj).utmZone`, falling back to 10; add a regression test.
- Decide the working zone by majority among *visible* layers, not the first layer that declares one (a stray layer would otherwise choose the whole project). Skip layers that are switched off.
- **Phase:** V (CRS accuracy) and L.

### Pitfall 10: Recomputing (or not) the bbox when reprojecting a shape

**What goes wrong:** When reprojecting a shape for display, copying the parts while leaving the bbox in the old coordinate system leaves a shape whose parts are metres but whose extent is -125 degrees. The viewport filter then discards every reprojected feature and the layer silently renders empty. The inverse also bites: a degrees-layer bbox left in degrees while parts are metres.

**Why it happens:** Forgetting to recompute the bbox after transform.

**Warning signs:** A layer that loads (record count > 0) but renders nothing; "read 7 records, kept 0" pattern.

**Prevention:**
- Always recompute the bbox from the transformed parts; assert parts and bbox are in the same CRS in tests.
- **Phase:** V.

### Pitfall 11: Case-insensitive storage silently overwriting a desktop sidecar

**What goes wrong:** Android emulated storage is case-insensitive: `POINTS.prj` and `points.prj` are the same file. Writing a lowercase sidecar overwrites a differently-cased desktop copy. The user's WGS 84 datum label was once replaced with NAD_1983. `mv Foo.shp foo.shp` is a no-op that keeps original case.

**Why it happens:** Assuming a case-sensitive filesystem; relying on `equals(name, true)` lookups.

**Warning signs:** A `.prj` whose content changed after a save despite "never overwrite"; mixed-case stems in the layers folder.

**Prevention:**
- Lowercase all stems on creation; never introduce mixed-case stems.
- Preserve the lowercase-stem convention in every new code path (raster included).
- Heal scan should flag mixed-case stems.
- **Phase:** L and V.

### Pitfall 12: Unbounded byte/bitmap caches causing OOM on large folders

**What goes wrong:** `SafMapDir.bytesCache`/`FileMapDir.bytesCache` hold full file bytes for every read (including the 21 MB `Delineation.shp`) with no eviction. The 40 MB bitmap cache is global. Together they can exhaust heap on a 3 GB phone, especially once raster tiles are added.

**Why it happens:** `mutableMapOf` with no eviction; raster will multiply memory pressure.

**Warning signs:** OOM in logcat on large folders; "Loading" banner stuck; recycled bitmaps.

**Prevention:**
- Bound `bytesCache` with an LRU or clear entries for unloaded/hidden layers; keep `clearCaches()` on close.
- For raster, tile + downsample + LRU tile cache with a memory budget; never hold a full decoded raster in memory.
- **Phase:** H (cache bounds) and R (raster memory design).

---

## Moderate Pitfalls

### Pitfall 13: SAF grants revoked after reinstall / `pm clear`

**What goes wrong:** Reinstalling or clearing app data revokes the persisted SAF tree URI. The app starts with no folder and an empty map; a crew in the field with no desktop access cannot recover.

**Why it happens:** SAF grants are tied to the app install; `SharedPreferences` is wiped.

**Warning signs:** "No layers folder picked" toast after an update; empty map on first launch.

**Prevention:**
- Detect a missing/invalid grant early and prompt to re-pick; document the re-pick step.
- Keep a fallback to app-private internal storage for emergency capture, clearly labelled.
- **Phase:** H.

### Pitfall 14: Concurrency on the shared `mapView.layers` list

**What goes wrong:** Background `shapeLoader` threads read `layer.file`/`crs` while the UI thread mutates the list (`addLayer`, `removeLayer`, `shutdownMap`). Correctness depends on `loadSeq` guards and happens-before luck.

**Warning signs:** `ConcurrentModificationException`; intermittent missing layers; shapes from the wrong layer.

**Prevention:**
- Snapshot the list on the UI thread before dispatching; mutate shapes only via `runOnUiThread`; never mutate the list from a worker.
- **Phase:** V (concurrency tests) and H.

### Pitfall 15: Fuzzy layer matching duplicating or hiding layers

**What goes wrong:** Duplicate spec rows once multiplied the Layer settings list to 40+ rows (fixed by claiming each file once). A regression would silently duplicate or hide layers; `persistLayerOff` matches by row name.

**Warning signs:** Layer settings showing the same file many times; a layer that is ON in the folder but OFF in the UI.

**Prevention:**
- Keep the `duplicateSpecRowsDoNotDuplicateFiles` regression test and run it on any edit to `match()`.
- **Phase:** V.

### Pitfall 16: Worker callbacks touching a destroyed activity

**What goes wrong:** If the activity is destroyed mid-write, the worker's `runOnUiThread` callback runs against a finishing activity and can throw. Some paths guard with `isDestroyed`; `runWrite`'s final callback does not.

**Warning signs:** Crash on close/rotation during a save; `IllegalStateException` in logcat.

**Prevention:**
- Add `isDestroyed`/`isFinishing` guards to every `runOnUiThread` callback; cancel workers in `onDestroy()`.
- **Phase:** H.

### Pitfall 17: `org.json` version skew between build and runtime

**What goes wrong:** `implementation("org.json:json:20240303")` ships a second `org.json` alongside Android's bundled copy. `optString` returns the literal `"null"` for explicit JSON nulls — a quirk the parser already had to harden against.

**Warning signs:** `Label=null` appearing in the UI; parser tests passing but on-device differing.

**Prevention:**
- Rely on the platform `org.json` for the app module; keep the explicit dependency only for JVM tests, or migrate parsing.
- **Phase:** H (low priority, but do before adding raster config that parses JSON).

### Pitfall 18: Unvalidated numeric settings causing a busy-loop

**What goes wrong:** `autosaveSeconds = autosave.toIntOrNull()` accepts 0 or negatives; `autosaveStart()` posts with `s * 1000L`, so 0 schedules an immediate repeat.

**Warning signs:** App freezing with a 0 in `project.json`; CPU pinned.

**Prevention:**
- Coerce to `null` when `<= 0` in both parse and start; add a UI hint.
- **Phase:** V/H.

### Pitfall 19: Track recording OOM / multi-second saves on long tracks

**What goes wrong:** The whole track is held in memory and rewritten as one shapefile part on stop. Cost grows with track length; very long recordings risk OOM and multi-second saves.

**Warning signs:** Stop-recording taking > a few seconds; OOM on long field days.

**Prevention:**
- Cap part count or split long tracks into multiple files; run on a worker (already does).
- **Phase:** V (verify) / performance.

### Pitfall 20: Missing sidecars causing silent feature loss

**What goes wrong:** A layer copied without `.shx`/`.dbf`/`.prj` is skipped or rendered with no labels/CRS. No scan/repair exists, so a partially copied folder is unusable without manual inspection.

**Warning signs:** "Skipped (not UTM Zone 10N)" toasts; layers with no labels; missing CRS toast.

**Prevention:**
- Implement the heal scan (L) to report per-layer missing sidecars and offer one-tap fixes; never delete files.
- **Phase:** L.

---

## Raster-Support Pitfalls (future phase R)

Raster is deferred until after V and H. These are the mistakes most likely when it is added; research at that time should be deeper.

### Pitfall R1: Holding a full decoded raster in memory

**What goes wrong:** Decoding a whole GeoTIFF into a `Bitmap`/array on a 3 GB phone OOMs immediately; combined with the existing unbounded `bytesCache` it is a near-certain crash.

**Prevention:** Tile the raster, downsample for the viewport, LRU tile cache with a memory budget; decode on a worker; never load at full resolution for display.

### Pitfall R2: UI-thread decode / tile generation

**What goes wrong:** Raster decode is even slower than shapefile parse; running it on the main thread ANRs.

**Prevention:** Reuse the `runWrite`/worker-thread discipline; show a loading banner; cap concurrency.

### Pitfall R3: CRS mismatch between raster and vector

**What goes wrong:** A raster in a different CRS than the working UTM zone, reprojected on the fly incorrectly (or not at all), produces a misaligned overlay. Same class of bug as Pitfall 10, but raster reprojection is expensive and error-prone.

**Prevention:** Decide up front: support only rasters whose CRS matches the working zone (reject others with a clear message), or implement reprojection with a tested transform and a bbox check. Follow the `.prj`/sidecar; never relabel.

### Pitfall R4: Choosing a heavy native dependency under an offline/no-network constraint

**What goes wrong:** Reaching for GDAL/JNI to read GeoTIFF breaks the "no INTERNET, side-loadable" posture, adds ABI/architecture build matrix problems (arm64 vs x86 emulator), and complicates the bv9800 flavor.

**Prevention:** Prefer a pure-Java/Kotlin GeoTIFF reader (or a small vendored decoder) for the subset actually needed (uncompressed + common compression, tiled + stripped, with `.tfw`/`.prj` sidecars); document supported formats; reject unsupported ones clearly.

### Pitfall R5: Ignoring raster sidecars and case sensitivity

**What goes wrong:** Rasters carry `.tfw`, `.prj`, `.aux.xml`, `.ovr` sidecars. The same case-insensitivity trap as shapefiles (Pitfall 11) applies; overwriting an `.aux.xml` loses statistics/pyramids.

**Prevention:** Reuse the lowercase-stem convention and "never overwrite existing sidecar" rule; preserve pyramids/overviews.

### Pitfall R6: Raster I/O through SAF being too slow for tiling

**What goes wrong:** Random-access tile reads through `DocumentFile`/SAF are far slower than `java.io.File`; a tiled renderer issuing many small reads will stutter.

**Prevention:** Benchmark early; consider copying the raster into app-private cache (with a size cap and invalidation) for the session, or support the internal-storage backend for rasters.

### Pitfall R7: Breaking the existing shapefile workflows

**What goes wrong:** Adding raster rendering touches the canvas, layer list, and memory budget; regressions in point/line/polygon rendering or save paths.

**Prevention:** Keep raster as a separate layer type with its own render path; run the full existing test suite + on-device smoke test on both flavors before shipping.

### Pitfall R8: No verification of raster data integrity

**What goes wrong:** A raster that decodes but is shifted/corrupt is never caught; there is no "round-trip" equivalent.

**Prevention:** Add a raster verification step in phase V's style: re-read metadata (dimensions, CRS, bbox, checksum) after load and report mismatches; fuzz the decoder with truncated files.

---

## Minor Pitfalls

### Pitfall 21: Clearing the main canvas instead of the cache bitmap

**What goes wrong:** Calling `canvas.drawColor(CLEAR)` on the real canvas during re-render erases the whole map. Only the per-layer cache bitmap should be cleared.

**Prevention:** Code review + emulator screenshot check; never "fix" a trailing artifact by clearing the main canvas.

### Pitfall 22: Canvas aspect ratio not 1:1 (pixels not square metres)

**What goes wrong:** `worldToScreen` uses separate `mppxE`/`mppxN`; polygon fills look slightly tall; areas read visually distorted. Pre-existing for all layers.

**Prevention:** Document as a known limitation; if fixed, update area calculations and tests. **Phase:** V (decide whether to fix or accept).

### Pitfall 23: Crash handler swallowing secondary failures

**What goes wrong:** `catch (ignored: Throwable)` around crash-log writing means a failing write leaves no trace.

**Prevention:** Log the secondary failure to logcat before delegating. **Phase:** H.

### Pitfall 24: Startup logging exposing paths

**What goes wrong:** `Log.i` prints the SAF folder URI and layer filenames; low severity (ADB required).

**Prevention:** Drop the SAF URI from the log line. **Phase:** H (optional).

### Pitfall 25: Stale version metadata

**What goes wrong:** `versionCode = 1`, `versionName = "0.1.0"` while at q11-era feature level; upgrades/install identity and crash-log correlation unreliable.

**Prevention:** Bump to match the released build ladder. **Phase:** H.

### Pitfall 26: `MULTIPOINT` (types 8/18) parsing to empty

**What goes wrong:** No `TYPE_MULTIPOINT` branch in `readShp`; layer loads with zero shapes, no error.

**Prevention:** Either implement MULTIPOINT or document as unsupported; if implemented, add reader + round-trip tests. **Phase:** V/L.

### Pitfall 27: Outlier rejection threshold too loose/tight

**What goes wrong:** GPS fixes beyond 500 m are discarded; a wrong threshold either draws a track to Antarctica or drops valid fixes in a fast vehicle.

**Prevention:** Make the threshold a setting (already is: track max distance); verify on device. **Phase:** V.

### Pitfall 28: Stale GPS marker after provider disabled

**What goes wrong:** If `onProviderDisabled` does not clear the fix, a frozen marker stays on the map and misleads the crew.

**Prevention:** Clear the marker and say so. **Phase:** H.

---

## Phase-Specific Warnings

| Phase Topic | Likely Pitfall | Mitigation |
|-------------|---------------|------------|
| Data-integrity verification (V) | Verifying only the happy path; not re-reading after write; not testing corrupt/truncated files; not testing both flavors/SAF vs internal | Round-trip + fuzz + on-device smoke on both flavors; compare counts/coords/CRS/attributes before and after |
| Data-integrity verification (V) | False confidence from JVM tests that don't touch SAF | Add on-device/emulator smoke tests for save/MOB/track/rotation |
| Security/permission hardening (H) | Assuming SAF grants persist across reinstall | Detect missing grant; prompt re-pick; document |
| Security/permission hardening (H) | `commitEdits` still on UI thread after "fix" | Route through `runWrite`; add a test that asserts no main-thread I/O |
| Heal problem layers (L) | Accidentally deleting user files | "Remove layer" only sets `visible:false`; heal only offers fixes, never deletes; backup first |
| Heal problem layers (L) | Misclassifying a degrees layer as metres (or vice versa) | Test for absence of `PROJECTION[` not presence of "Degree"; majority vote among visible layers |
| Heal problem layers (L) | Case collisions on heal rename | Preserve lowercase-stem convention; two-step rename via temp name |
| Raster (R) | OOM from full decode; UI-thread decode; SAF random-access slowness | Tile + LRU + worker threads; benchmark SAF early; possibly cache locally |
| Raster (R) | CRS misalignment; relabeling raster CRS | Follow sidecar; reject or tested-reproject; never relabel |
| Raster (R) | Breaking existing shapefile flows | Separate render path; full regression suite + on-device smoke on both flavors |
| Raster (R) | Native dependency (GDAL) breaking offline/side-load posture | Prefer pure-Java/Kotlin decoder for a documented subset |

## Open Questions / Gaps

- No automated tests for Activities (`MapActivity` is 2142 lines); verification phase must decide how much to cover with instrumentation vs. extracting pure helpers.
- Raster format scope (supported compressions, tiling, overviews) is undefined; needs a dedicated research pass before phase R.
- Atomic-write strategy on SAF (temp + rename) feasibility needs a spike; SAF rename semantics vary by provider.
- Whether to fix the 1:1 pixel aspect ratio is undecided; it affects area calculations.
- `MULTIPOINT` support is undecided; if added, it needs reader + writer + tests.

## Sources

- Project: `CONCERNS.md`, `ARCHITECTURE.md`, `STACK.md`, `TESTING.md` (`.planning/codebase/`)
- `DESIGN_REQUIREMENTS.md`, `README.md`, `docs/BAF_CAP_LESSONS.md`, `docs/PROJECT_SCAN_TODO.md`
- `AGENTS.md`, `.planning/PROJECT.md`
- Confidence: HIGH for shapefile/SAF/Android pitfalls (directly observed in this codebase); MEDIUM for raster pitfalls (inferred from domain knowledge, no raster code present).
