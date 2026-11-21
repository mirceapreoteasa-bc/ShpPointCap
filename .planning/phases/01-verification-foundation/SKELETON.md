# Walking Skeleton — Forest Point Collector (ShpPointCap)

**Phase:** 1
**Generated:** 2026-11-21

## Capability Proven End-to-End

A JVM round-trip test proves a point shapefile written by `ShpFormat` reads back with identical record counts, geometry, and attributes, and the build/test pipeline runs green in both `:gcap-core` and `:app`.

## Architectural Decisions

| Decision | Choice | Rationale |
|---|---|---|
| Framework | Kotlin + Android (AGP 8.5, minSdk 26/28) | Existing shipping app; two flavors standard/bv9800 |
| Data layer | ESRI shapefile via `ShpFormat` (pure JVM, no Android deps) | User-owned files; offline-first |
| Storage | SAF (Storage Access Framework) + internal storage via `GCapStorage` | Permission-aware, works on Android 11+ |
| Projection math | `Utm` (zones 7-11) + `Albers` (BC), pure math in `:app` | pyproj-anchored; CRS fidelity target |
| Sidecars | `.prj`/`.cpg`/`.shx`/`.dbf` written create-if-missing only | Never relabel existing `.prj` |
| Test runners | JUnit 5 + jqwik 1.9.3 in `:gcap-core`; JUnit 4 + Robolectric 4.13 in `:app` | Matches module conventions |
| Directory layout | `gcap-core` (pure JVM) + `app` (Android), tests split by concern | Per D-02 |

## Stack Touched in Phase 1

- [x] Project scaffold (Gradle multi-module, build, test runner)
- [ ] Routing — at least one real route (N/A: Android Activity, not web)
- [x] Database — at least one real read AND one real write (shapefile read/write round-trip)
- [x] UI — at least one interactive element wired to the API (Save Edits flow on-device smoke)
- [x] Deployment — running on dev environment OR documented local full-stack run command (AVD smoke)

## Out of Scope (Deferred to Later Slices)

- Raster basemap overlay (Phase 6)
- GPS accuracy gating and GNSS metadata (Phase 5)
- Completeness/accuracy report (Phase 2)
- Security/permission hardening beyond verification (Phase 3)
- Problem-layer healing (Phase 4)
- Polygon writer (reader-fidelity only in Phase 1; full writer deferred)
- Atomic write temp+rename (spiked; full strategy in Phase 3)

## Subsequent Slice Plan

Each later phase adds one vertical slice on top of this skeleton without altering its architectural decisions:

- Phase 2: Completeness & accuracy verification report per layer
- Phase 3: Security and permission hardening (SAF grants, atomic writes, R8, caches)
- Phase 4: Problem-layer healing (detect/repair broken legacy layers)
- Phase 5: GPS quality and data-quality gates at capture/save time
- Phase 6: Raster basemap overlay (offline MBTiles)
