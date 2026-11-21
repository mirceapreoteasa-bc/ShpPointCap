# Requirements

## v1 Requirements

### Data Integrity

- [ ] **DI-01**: Shapefile round-trip test proves no data loss across save/load/edit (record counts, geometry, attributes)
- [ ] **DI-02**: CRS fidelity verified — WGS84↔UTM round-trip within sub-metre; no relabeling of .prj
- [ ] **DI-03**: Sidecar byte-identity sentinel detects missing/changed sidecars (.prj/.cpg/.shx/.dbf)
- [ ] **DI-04**: Atomic write strategy (temp + rename) for SAF where feasible; partial-write recovery
- [ ] **DI-05**: Rotation/destroy lifecycle does not lose in-memory edits (session preserved)

### Completeness & Accuracy

- [ ] **CA-01**: Completeness/accuracy report lists missing required fields, NaN/invalid coords, wrong zone
- [ ] **CA-02**: Required-field enforcement at save time (Name non-empty, valid length)
- [ ] **CA-03**: Coordinate bounds check per layer (within declared CRS extent)
- [ ] **CA-04**: Single-UTM policy enforced per layer; non-UTM layers skipped with toast

### Security & Permissions

- [ ] **SEC-01**: SAF grants persist/re-picked correctly; no silent fallback failures
- [ ] **SEC-02**: R8 enabled with keep rules; allowBackup false or dataExtractionRules set
- [ ] **SEC-03**: Keystore and signed APKs removed from repo; .gitignore added
- [ ] **SEC-04**: Cache bounds (bytesCache, 40 MB bitmap budget) enforced; no unbounded growth
- [ ] **SEC-05**: UI-thread I/O in commitEdits moved off main thread

### Problem-Layer Healing

- [ ] **HL-01**: Detect missing sidecars and offer one-tap write-if-missing (ShpAuxiliaryExporter)
- [ ] **HL-02**: Detect unrecognized CRS and report (never relabel)
- [ ] **HL-03**: Detect duplicate spec rows and self-heal on Save
- [ ] **HL-04**: Detect unreadable files and report per layer

### GPS Quality & Metadata

- [ ] **GQ-01**: GPS accuracy gating — refuse to record below configurable threshold (default ≤10 m)
- [ ] **GQ-02**: Store GNSS metadata per point (HDOP/PDOP, fix type, satellite count) in DBF
- [ ] **GQ-03**: Export integrity checksums (SHA-256 manifest) for deliverables

### Raster Basemap

- [ ] **RB-01**: MBTiles reader via built-in SQLite; raster as bottom background layer
- [ ] **RB-02**: CRS handling for raster archives; skip unclassifiable with toast
- [ ] **RB-03**: Memory-safe decode (size limits, no full decode, tiled)
- [ ] **RB-04**: GeoTIFF support (decode or offline conversion policy decided)

## v2 Requirements

(Deferred: position averaging, duplicate detection, additional export formats, MULTIPOINT support, pixel aspect ratio fix.)

## Out of Scope

- Forestry sampling code (.dat, ODS/XLSX, species math, QA) — stripped in fork
- Desktop module
- Multi-user/cloud sync
- Internet permission / online map services
- Vector tile engine
- File deletion on remove layer

## Traceability

| Requirement | Phase | Status |
|-------------|-------|--------|
| DI-01 | Phase 1 | Pending |
| DI-02 | Phase 1 | Pending |
| DI-03 | Phase 1 | Pending |
| DI-04 | Phase 1 | Pending |
| DI-05 | Phase 1 | Pending |
| CA-01 | Phase 2 | Pending |
| CA-03 | Phase 2 | Pending |
| CA-04 | Phase 2 | Pending |
| SEC-01 | Phase 3 | Pending |
| SEC-02 | Phase 3 | Pending |
| SEC-03 | Phase 3 | Pending |
| SEC-04 | Phase 3 | Pending |
| SEC-05 | Phase 3 | Pending |
| HL-01 | Phase 4 | Pending |
| HL-02 | Phase 4 | Pending |
| HL-03 | Phase 4 | Pending |
| HL-04 | Phase 4 | Pending |
| GQ-01 | Phase 5 | Pending |
| GQ-02 | Phase 5 | Pending |
| GQ-03 | Phase 5 | Pending |
| CA-02 | Phase 5 | Pending |
| RB-01 | Phase 6 | Pending |
| RB-02 | Phase 6 | Pending |
| RB-03 | Phase 6 | Pending |
| RB-04 | Phase 6 | Pending |