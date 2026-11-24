# Milestones

## v1.0 MVP (Shipped: 2026-11-23)

**Phases completed:** 6 phases, 17 plans, 35 tasks

**Key accomplishments:**
- Gradle test tooling stood up in both modules; point shapefile round-trip, sidecar create-if-missing identity, and CRS round-trip across BC zones 7-11 and Albers all green.
- jqwik property-based fuzz (point, polyline, DBF writers) plus DBF attribute round-trips and a sidecar byte-identity sentinel, all green.
- On-device smoke tooling and lifecycle guards, plus an atomic-write feasibility spike, all green on standard and bv9800 flavors.
- Upgraded the four launch-guard smoke tests into real save-path assertions backed by a runtime fixture layer set, green on gcap_test and bv9800 AVDs.
- SAF tree rename feasibility spike added; skips gracefully without a persisted grant, File backend remains green.
- Phase 1 SC #1 narrowed to point + polyline; polygon covered by a strengthened read-only reader-fidelity test, writer deferred to Phase 4.
- Pure JVM-testable LayerVerification rule engine plus an on-demand "Verify data" scan dialog in MapActivity, covering required Name field, NaN/invalid coordinates, out-of-extent per CRS, unrecognized CRS, out-of-BC UTM zones, mixed zones, missing .prj, and shape/DBF record-count mismatches (warn only).
- commitEdits now runs on a worker thread through runWrite, with file I/O off the main thread and UI state/toasts marshalled back safely; shapefile writes on both backends are atomic with re-read validation.
- SAF grant validity detection with re-pick prompt, R8-enabled release builds, and signing artifacts removed from the working tree.
- Bounded LRU BytesCache (64 MB budget) wired into both storage backends, plus autosave coercion so 0/negative disables autosave.
- Pure JVM problem-layer scanner plus write-if-missing sidecar repair and duplicate-row self-healing on Save.
- Wired the healing engine into Settings with a scrollable per-issue list, confirm-then-fix actions, case normalization, edit-session guard, and documented MULTIPOINT as unsupported.
- Pure JVM-testable primitives for GPS accuracy gating, GNSS metadata capture, SHA-256 integrity manifests, typed DBF numeric columns, and configurable GPS threshold
- Six JVM/Robolectric-testable raster primitives for the Phase 6 basemap overlay: MBTiles reader, CRS classification, Web Mercator math, decode guard, byte-capped tile cache, and feature-flagged raster config.
- Wired MBTiles raster primitives into the map as a bottom layer behind the feature flag, with CRS classification and a single skip toast, plus Settings SAF picker and off-thread cache copy.
- Extension-based raster format classification plus Settings guard that toasts and rejects GeoTIFFs without setting the raster file.

---
