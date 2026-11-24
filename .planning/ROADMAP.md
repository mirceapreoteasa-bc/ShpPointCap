# Roadmap: Forest Point Collector (ShpPointCap)

## Overview

ShpPointCap is an already-shipping, offline-first Android point/line/polygon collector that writes user-owned ESRI shapefiles. The next milestone's core value is **no data loss and complete, accurate collected data**: verification of existing behavior and data integrity come first, and new capabilities (like raster basemap support) come only after stability is proven. This roadmap runs verification → completeness reporting → security/permission hardening → problem-layer healing → GPS/data-quality gates → raster basemap, in that order.

## Phases

- [x] **Phase 1: Verification Foundation** - Prove shapefile writers and CRS/sidecar fidelity via round-trip + fuzz tests (completed 2026-11-20)
- [x] **Phase 2: Completeness & Accuracy Verification Report** - Scan and report missing/invalid data per layer (completed 2026-11-20)
- [x] **Phase 3: Security & Permission Hardening** - Protect verified data (SAF grants, atomic writes, R8, caches, threads) (completed 2026-11-20)
- [x] **Phase 4: Problem-Layer Healing** - Detect and repair broken legacy layers without deleting files (completed 2026-11-23)
- [ ] **Phase 5: GPS Quality & Data-Quality Gates** - Enforce accuracy and completeness at capture/save time
- [ ] **Phase 6: Raster Basemap Overlay** - Offline raster basemap as bottom layer (deferred, feature-flagged)

## Phase Details

### Phase 1: Verification Foundation
**Goal**: Collected data survives save/load/edit cycles without loss; shapefile writers and CRS/sidecar handling are proven by tests.
**Mode:** mvp
**Depends on**: Nothing (first phase)
**Requirements**: DI-01, DI-02, DI-03, DI-04, DI-05
**Success Criteria** (what must be TRUE):
  1. A round-trip test (write then read) confirms record counts, geometry, and attributes are identical for point and polyline shapefiles. Polygon shapefiles are covered by a read-only reader-fidelity test in Phase 1; the polygon writer ships in Phase 4 (Problem-Layer Healing), since editing is point-only in v1.
  2. WGS84↔UTM conversion round-trips within sub-metre accuracy and no existing `.prj` is silently rewritten.
  3. A byte-identity sentinel detects any missing or changed sidecar (`.prj`, `.cpg`, `.shx`, `.dbf`) after Save Edits.
  4. Shapefile writers pass property-based fuzz tests (empty, single, multi-part, max-length Name) without corruption or crash.
  5. An on-device smoke test on both release flavors confirms Save Edits, MOB, track recording, and rotation preserve in-memory edits.
**Plans**: 6/6 plans complete
Plans:
- [x] 01-01-PLAN.md — Test infrastructure + first point round-trip + CRS proof (tracer)
- [x] 01-02-PLAN.md — jqwik fuzz + DBF round-trip + sidecar byte-identity sentinel
- [x] 01-03-PLAN.md — On-device smoke (Save Edits/MOB/track/rotation) + atomic write spike
- [x] 01-04-PLAN.md — Gap closure: real on-device smoke assertions (Save Edits/MOB/track/rotation)
- [x] 01-05-PLAN.md — Gap closure: SAF atomic write spike (DI-04)
- [x] 01-06-PLAN.md — Gap closure: polygon scope decision (SC #1 -> point+line)

### Phase 2: Completeness & Accuracy Verification Report
**Goal**: Every layer can be scanned for missing or invalid data and reported to the user with pass/fail counts.
**Mode:** mvp
**Depends on**: Phase 1
**Requirements**: CA-01, CA-03, CA-04
**Success Criteria** (what must be TRUE):
  1. User runs a verification scan and receives a report listing missing required fields, NaN/invalid coordinates, and wrong zone per layer.
  2. The report flags layers whose coordinates fall outside the declared CRS extent.
  3. The report enforces single-UTM policy per layer and lists non-UTM layers to be skipped.
  4. The report aggregates pass/fail counts per layer and a working UTM zone derived from visible layers only.
**Plans**: 1/1 plans complete

Plans:
- [x] 02-01-PLAN.md — Pure LayerVerification rule engine + on-device scan dialog

### Phase 3: Security & Permission Hardening
**Goal**: Verified data is protected against permission loss, partial writes, and release-build breakage.
**Mode:** mvp
**Depends on**: Phase 1
**Requirements**: SEC-01, SEC-02, SEC-03, SEC-04, SEC-05
**Success Criteria** (what must be TRUE):
  1. SAF grants persist or prompt re-pick; no silent fallback failures; internal-storage fallback works on Android 11+.
  2. Save Edits uses an atomic write strategy (temp + rename where feasible) with partial-write recovery, leaving no truncated shapefile.
  3. `commitEdits` runs off the UI thread and rotation no longer destroys an unsaved editing session.
  4. Release builds enable R8 with keep rules; the `allowBackup` decision and backup rules are applied; keystore and signed APKs are removed from the repo with `.gitignore` added.
  5. Byte/bitmap caches (including `bytesCache` and the 40 MB bitmap budget) are bounded; autosave of `<= 0` disables autosave.
**Plans**: 3/3 plans complete
Plans:
- [x] 03-01-PLAN.md — Atomic commitEdits on worker thread + atomic writes (tracer)
- [x] 03-02-PLAN.md — SAF grant validity + R8/backup + keystore removal
- [x] 03-03-PLAN.md — Bounded bytesCache + autosave coercion

### Phase 4: Problem-Layer Healing
**Goal**: Broken legacy layers can be detected and repaired without deleting any files.
**Mode:** mvp
**Depends on**: Phase 2
**Requirements**: HL-01, HL-02, HL-03, HL-04
**Success Criteria** (what must be TRUE):
  1. User sees a per-layer scan report of missing sidecars, unrecognized CRS, mixed-case stems, duplicate spec rows, and unreadable files.
  2. One-tap "write sidecars if missing" creates only missing sidecars and never relabels an existing `.prj`.
  3. Duplicate spec rows are self-healed on Save and mixed-case stems are resolved via a two-step rename.
  4. CRS repair provides guidance only (never relabels); MULTIPOINT handling is decided and documented.
**Plans**: 2/2 plans complete
Plans:
- [x] 04-01-PLAN.md — Problem-layer healing engine (detect + repair + dedupe)
- [x] 04-02-PLAN.md — Heal layers command + per-issue dialog; document MULTIPOINT unsupported

### Phase 5: GPS Quality & Data-Quality Gates
**Goal**: Recorded points meet accuracy and completeness standards before they are saved.
**Mode:** mvp
**Depends on**: Phase 2, Phase 3
**Requirements**: GQ-01, GQ-02, GQ-03, CA-02
**Success Criteria** (what must be TRUE):
  1. Recording is refused (with a toast) when GPS accuracy exceeds the configurable threshold (default `<= 10 m`).
  2. Each recorded point stores GNSS metadata (HDOP/PDOP, fix type, satellite count) in the DBF.
  3. Save is blocked when the required `Name` field is empty; an over-long Name (exceeding 15 characters) produces a warning but does not block the save (per D-03).
  4. Export produces a SHA-256 manifest alongside deliverables.
**Plans**: 2/2 plans executed
Plans:
- [x] 05-01-PLAN.md — Pure GPS quality primitives (GpsQuality, IntegrityManifest, typed DBF, threshold setting)
- [x] 05-02-PLAN.md — Wire GPS gating, GNSS metadata, required-field enforcement and integrity manifest

### Phase 6: Raster Basemap Overlay
**Goal**: An offline raster basemap displays as the bottom layer without memory blowup or regressions.
**Mode:** mvp
**Depends on**: Phase 1, Phase 2, Phase 3, Phase 4, Phase 5
**Requirements**: RB-01, RB-02, RB-03, RB-04
**Success Criteria** (what must be TRUE):
  1. User can load an MBTiles archive and the raster renders as the bottom background layer.
  2. A raster with an unclassifiable CRS is skipped with a toast (no crash).
  3. Decoding is memory-safe (tiled, size-limited, no full decode) within the 40 MB budget.
  4. GeoTIFF support decision is documented and implemented, or an offline conversion policy is adopted.
**Plans**: 3/3 plans executed

Plans:
- [x] 06-01-PLAN.md — Pure raster primitives (MBTiles reader, CRS, Mercator, decode guard, tile cache, feature flag)
- [x] 06-02-PLAN.md — Canvas integration (bottom layer), Start_MAP load path, Settings picker
- [x] 06-03-PLAN.md — GeoTIFF policy (extension classifier + offline conversion docs)

## Progress

| Phase | Plans Complete | Status | Completed |
|-------|----------------|--------|-----------|
| 1. Verification Foundation | 6/6 | Complete    | 2026-11-20 |
| 2. Completeness & Accuracy Verification Report | 1/1 | Complete    | 2026-11-20 |
| 3. Security & Permission Hardening | 3/3 | Complete    | 2026-11-20 |
| 4. Problem-Layer Healing | 2/2 | Complete    | 2026-11-23 |
| 5. GPS Quality & Data-Quality Gates | 2/2 | In Progress | - |
| 6. Raster Basemap Overlay | 3/3 | In Progress | - |
