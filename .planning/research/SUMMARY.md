# Project Research Summary

**Project:** Forest Point Collector (ShpPointCap)
**Domain:** Android offline point-collection app (forestry field use, ESRI shapefile-based, user-owned data)
**Researched:** 2026-11-20
**Confidence:** MEDIUM-HIGH (stack/architecture/pitfalls HIGH; features LOW — marketing-derived)

## Executive Summary

ShpPointCap is an already-shipping, two-module Android app (`:app` + `:gcap-core`) that lets forestry crews capture points, lines, and polygons into user-owned ESRI shapefiles entirely offline, with no INTERNET permission. The existing architecture (Kotlin 2.0.20, AGP 8.5.2, Gradle 8.9, AndroidX, SAF, a 40 MB global bitmap LRU, Canvas-based renderer, bbox-skipping reader) is sound and must not be rewritten. The next milestones are not about new capture features — they are about **proving the data never gets lost**, hardening storage/permissions, repairing broken legacy layers, and only then adding an offline raster basemap. Research converges on one rule: verification before new features.

The recommended approach is verification-as-tests, not runtime: round-trip shapefile read→write→read equality, CRS fidelity, and sidecar byte-identity checks live in `:gcap-core` (pure JVM, seconds to run) plus a small on-device smoke harness for SAF-specific quirks. Stack additions are deliberately conservative and version-pinned to the existing toolchain — Robolectric 4.13 (AGP 8.5-compatible), jqwik 1.9.3 (Java 17-friendly), AndroidX Test 1.7.0, R8/ProGuard (built into AGP), platform Android Keystore (no `security-crypto`, which is deprecated), and `mil.nga:tiff` 3.0.0 for the later raster phase. No new module, no native/GDAL dependency, no network.

The dominant risk is silent data corruption: writers (`buildPointShp/Shx/Dbf`, polyline, track) have no round-trip tests, `.prj` relabeling once shifted points to (0,0), partial writes can truncate a shapefile on interruption, and unvalidated NaN coordinates poison the map centre. Mitigation is the verification phase itself (Pitfalls 1–5) plus crash-safe atomic writes and bounded caches in hardening. Raster is the last, highest-risk capability and should be feature-flagged and preceded by a dedicated research pass on format scope and SAF random-access performance.

## Key Findings

### Recommended Stack

Additions only — the existing system stays as-is. Versions verified against Maven Central / AndroidX release notes.

**Core technologies:**
- Robolectric 4.13 + AndroidX Test 1.7.0 — JVM + on-device verification without an AGP bump (AGP 8.5-compatible).
- jqwik 1.9.3 — property-based round-trip fuzzing in `:gcap-core` (Java 17-friendly; 1.10.x needs Java 21 + JUnit Platform 1.14.4 — do not mix).
- Android Keystore (platform API, no dependency) — `androidx.security:security-crypto` is deprecated at 1.1.0; this app has no tokens to encrypt anyway.
- R8/ProGuard (AGP built-in) + backup rules XML — enable `isMinifyEnabled`/`isShrinkResources`, decide `allowBackup` (recommend `false` or exclude app-private data).
- `mil.nga:tiff` 3.0.0 (pure Java, MIT, Android-targeted) for the later raster phase; NGA GeoPackage 6.7.5 as the tile-pyramid alternative.
- Android Test Orchestrator 1.6.1 for SAF-grant test isolation; JaCoCo (built-in) for `:gcap-core` coverage.

### Expected Features

The app already ships most table stakes (offline capture, shapefile read/write, project/layer management, styling, track recording, autosave, crash log, settings). Gaps versus competitor baseline: GPS accuracy readout/gating, GNSS metadata stored per point.

**Must have (table stakes, partially missing):**
- GPS accuracy gating before recording (refuse fixes below a configurable threshold, e.g. ≤10 m) — competitor standard.
- GNSS satellite/accuracy metadata stored per point (DBF schema addition) — deliverable credibility.
- Required-field enforcement at save time (Name/15 rule) — completeness.

**Should have (differentiators, active requirements):**
- Data-integrity verification pass (round-trip, no data loss) — core value.
- Completeness/accuracy verification report (attributes, coords, CRS, single-UTM).
- Heal problem layers (missing sidecars, CRS, duplicate spec rows).
- Integrity checksums (SHA-256 manifest) on export — low cost, high trust.

**Defer (v2+):** raster basemap overlay (MBTiles then GeoTIFF), position averaging, duplicate-point detection, additional export formats (GeoJSON/KML/CSV), undo/redo coverage audit.

### Architecture Approach

Keep the two-module split and the existing render/cache/write-behind discipline; verification and raster are packages, not modules. Verification lives in `:gcap-core` first (pure JVM, fast) with only SAF-grant probes in `:app`. Raster is a separate `map/raster/` package, feature-flagged until stable, drawn as the bottom layer in `MapCanvasView`, reusing `Utm`/`Albers` classification and the 40 MB global budget.

**Major components:**
1. `ShpFormat` (`:gcap-core`) — shapefile/DBF read+write, headers, CRS sidecar helpers; add round-trip + CRS fidelity helpers.
2. `VerificationEngine` (new, `:gcap-core` + `:app` tests) — round-trip equality, CRS fidelity, sidecar sentinel, storage permission probes.
3. `MapCanvasView` — dirty-layer LRU render cache; gains a `RasterLayer` slot (deferred).
4. `RasterTileProvider`/`RasterLayer` (new, deferred) — MBTiles/GeoPackage tile reader + viewport-clipped background layer.
5. `MapFileDir`/`GCapStorage` — byte-level folder access; atomic-write strategy to be spiked.

### Critical Pitfalls

1. **`.prj` relabeling (Pitfall 1)** — never rewrite an existing file's CRS; write sidecars only when missing; sentinel test byte-identity before/after Save Edits + MOB.
2. **Partial writes on interruption (Pitfall 2)** — temp-file + rename + fsync + post-write re-read; guard `runWrite` callback with `isDestroyed`.
3. **Untested shapefile writers (Pitfall 3)** — highest-risk untested surface; round-trip + fuzz (empty/single/multi-part, max-length Name).
4. **DBF/SHX desync + missing bounds checks (Pitfall 4)** — validate header lengths against file size; clamp `fileLengthWords * 2` with `toLong()`.
5. **NaN poisoning the map centre (Pitfall 5)** — drop non-finite values at reader and every writer boundary.
6. (Also: UI-thread I/O in `commitEdits` (Pitfall 6), rotation destroying the session (Pitfall 7), case-insensitive storage overwriting desktop sidecars (Pitfall 11), unbounded byte/bitmap caches (Pitfall 12).)

## Implications for Roadmap

Based on combined research, suggested phase structure:

### Phase 1: Verification Foundation
**Rationale:** Everything else depends on a trustworthy round-trip baseline; writers are currently untested and this is the highest-risk surface.
**Delivers:** Round-trip + CRS fidelity + sidecar-sentinel tests in `:gcap-core`; fuzz coverage for writers; on-device smoke harness for save/MOB/track/rotation on both flavors; `DataIntegrityReport`.
**Addresses:** Data-integrity verification pass; Verify completeness/accuracy (baseline).
**Avoids:** Pitfalls 1, 3, 4, 5, 10, 15 (CRS, writers, bounds, NaN, bbox recompute, fuzzy matching).

### Phase 2: Completeness & Accuracy Verification Report
**Rationale:** Once round-trip is trustworthy, define and report field-level validation rules (required fields, value domains, coordinate bounds, single-UTM policy, non-finite coords).
**Delivers:** Validation rule set per layer; report aggregating pass/fail with counts; majority-vote working UTM zone (visible layers only).
**Addresses:** Completeness/accuracy verification report; Heal problem layers (detection half).
**Avoids:** Pitfalls 9, 11, 20, 26 (zone parsing, case sensitivity, missing sidecars, MULTIPOINT decision).

### Phase 3: Security & Permission Hardening
**Rationale:** Protects the verified data; SAF grants and crash safety are field-critical; needs the test harness from Phase 1.
**Delivers:** SAF grant persistence probe + re-pick prompt + internal-storage fallback; atomic write strategy (spike then implement); `commitEdits` routed through `runWrite`; autosave coercion (≤0 → off); `allowBackup` decision + backup rules; R8/ProGuard release config; `.gitignore` + keystore removal; version bump; crash-log secondary-failure logging; cache bounds (LRU for `bytesCache`).
**Uses:** Android Keystore (platform), R8 built-in, Android Test Orchestrator.
**Avoids:** Pitfalls 2, 6, 7, 8, 12, 13, 16, 17, 18, 23, 24, 25, 28.

### Phase 4: Problem-Layer Healing
**Rationale:** Remediation step after verification detects issues; must never delete files.
**Delivers:** Scan reporting per-layer missing sidecars/CRS/mixed-case stems/duplicate spec rows; one-tap fixes (write sidecars only if missing, lowercase stems via two-step rename); CRS repair *guidance* (never relabel); MULTIPOINT decision.
**Addresses:** Heal problem layers.
**Avoids:** Pitfalls 1, 11, 20, 26.

### Phase 5: GPS Accuracy Gating & Data-Quality Gates
**Rationale:** Accuracy improvements, low-to-medium cost, depend on stored metadata; schedule after core stability.
**Delivers:** GPS accuracy gating (configurable threshold), GNSS metadata stored per point (DBF schema), required-field enforcement at save time, integrity checksums (SHA-256 manifest) on export, export to CSV/GeoJSON.
**Addresses:** GPS accuracy gating, GNSS metadata, required-field enforcement, integrity checksums, additional export formats.
**Avoids:** Pitfall 27 (outlier threshold as setting).

### Phase 6: Raster Basemap Overlay (deferred)
**Rationale:** Highest complexity, memory risk, and undefined format scope; only after Phases 1–5 green and a dedicated research pass.
**Delivers:** MBTiles reader (`RasterTileProvider`), `RasterLayer` as bottom layer, tile LRU within the 40 MB budget, CRS classification reuse, feature-flagged until stable.
**Uses:** `mil.nga:tiff` 3.0.0 (if GeoTIFF chosen) or NGA GeoPackage 6.7.5; built-in `SQLiteDatabase` for MBTiles.
**Avoids:** Raster pitfalls R1–R8 (OOM, UI-thread decode, CRS mismatch, native deps, sidecar case, SAF slowness, regression, no integrity check).

### Phase Ordering Rationale

- Verification (Phase 1) first because writers are the highest-risk untested surface and every later phase assumes trustworthy data.
- Completeness report (Phase 2) second because its rules become Phase 5's save-time gates.
- Hardening (Phase 3) third because atomic writes, grant persistence, and crash safety protect the verified data; needs Phase 1's harness.
- Healing (Phase 4) fourth because it is the remediation step after detection (Phases 1–2).
- Data-quality gates (Phase 5) fifth — valuable but not blocking core value; depend on stored GNSS metadata.
- Raster (Phase 6) last — high complexity, memory risk, and undefined format scope; deferred until stability is verified.

### Research Flags

Phases likely needing deeper research during planning:
- **Phase 2:** Validation rule set and value domains per layer type (forestry-specific attributes) — sparse authoritative sources (LOW confidence).
- **Phase 3:** SAF atomic-write (temp + rename) feasibility spike — SAF rename semantics vary by provider; org.json version skew decision.
- **Phase 5:** GPS accuracy thresholds and DBF schema migration for GNSS metadata; threshold configurability.
- **Phase 6:** Raster format scope (compressions, tiling, overviews), tile decode performance over SAF, whether to support GeoTIFF directly or require MBTiles conversion — needs a dedicated research pass; no raster code exists yet.

Phases with standard, well-documented patterns (skip research-phase):
- **Phase 1:** JUnit/Robolectric round-trip + property-based testing — established patterns; versions pinned.
- **Phase 4:** Sidecar write-if-missing + lowercase-stem convention — already implemented; mostly regression coverage.

## Confidence Assessment

| Area | Confidence | Notes |
|------|------------|-------|
| Stack | HIGH | Versions verified against Maven Central / AndroidX release notes; compat matrix checked (AGP 8.5.2 ↔ Robolectric 4.13, Kotlin 2.0.20 ↔ jqwik 1.9.3). |
| Features | LOW | Competitor claims are marketing material; QA concepts MEDIUM (field SOPs); raster standards MEDIUM. Tag claims in requirements. |
| Architecture | HIGH | Grounded in the existing codebase map and design requirements; component boundaries and data flows verified against current code. |
| Pitfalls | HIGH (shapefile/SAF/Android) · MEDIUM (raster) | Directly observed in this codebase for V/H/L; raster pitfalls inferred (no raster code yet). |

**Overall confidence:** MEDIUM-HIGH.

### Gaps to Address

- Raster format scope (supported compressions, tiling, overviews, max size) is undefined → dedicated research pass before Phase 6.
- Atomic-write strategy on SAF (temp + rename + fsync) feasibility unproven → spike in Phase 3 before committing to it.
- `MULTIPOINT` (types 8/18) support undecided → decide in Phase 4; if added, needs reader + writer + tests.
- 1:1 pixel aspect ratio limitation affects area calculations → decide in Phase 1/2 whether to fix or accept.
- `MapActivity` is 2142 lines with no automated tests → verification phase must decide instrumentation vs. extracting pure helpers.
- `org.json` version skew (`:app` ships a second copy) → resolve in Phase 3 before raster JSON config parsing.
- SAF grant persistence across reinstall is assumed lost → confirm and document re-pick flow in Phase 3.

## Sources

### Primary (HIGH confidence)
- AndroidX Test release notes — versions 1.7.0 stable (Jul 2025), ext.truth 1.7.0, orchestrator 1.6.1.
- Robolectric releases + compatibility table — 4.13 (AGP 8.5.0), 4.16 (AGP 8.12.0).
- AndroidX Security release notes — security-crypto 1.1.0 deprecated Jul 30, 2025.
- Android backup rules docs (autobackup, dataExtractionRules, fullBackupContent).
- R8 keep-rules docs (Nov 18, 2025) — proguard-android-optimize.txt, isMinifyEnabled/isShrinkResources.
- Existing codebase map: `.planning/codebase/ARCHITECTURE.md`, `STRUCTURE.md`, `INTEGRATIONS.md`, `CONCERNS.md`, `TESTING.md`.
- Project context: `.planning/PROJECT.md`, `DESIGN_REQUIREMENTS.md`, `AGENTS.md`.

### Secondary (MEDIUM confidence)
- jqwik (jqwik.net, mvnrepository) — 1.9.3 (Jun 2025), 1.10.2 latest; maintenance mode; anti-AI clause from 1.10.
- NGA tiff-java (github.com/ngageoint/tiff-java, Maven Central mil.nga:tiff 3.0.0) — MIT, Android-targeted, MEDIUM (OOM on large files reported).
- NGA geopackage-android (6.7.5, Oct 2025) — maintenance mode, MEDIUM.
- QField/osmdroid offline raster docs; "Do Punktu" geodetic field app architecture.
- Field QA concepts: ND DEQ SOP 7.38, Georgia DOT GPS Policy 8085-2, ITRC EDM QA/QC, GBIF validation checks, Fulcrum guide (2026).
- MBTiles standard (Mapbox SQLite tile store); Gaia GPS import limits; GDAL conversion commands.

### Tertiary (LOW confidence)
- Competitor capability lists (Mapit, SField, Fulcrum, GIS Cloud, GeoODK/ODK, SurveyCTO, Geocollect, Gaia GPS) — marketing material.
- SamplingTrack integrity.json (SHA-256) pattern — single small project.
- Raster pitfalls R1–R8 — inferred from domain knowledge; no raster code present.

---
*Research completed: 2026-11-20*
*Ready for roadmap: yes*
