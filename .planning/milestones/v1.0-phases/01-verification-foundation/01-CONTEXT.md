# Phase 1: Verification Foundation - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Prove no data loss across save/load/edit cycles for the shapefile writers (MOB append, Save Edits for point/line/polygon, track.shp, GPX, sidecars) and CRS fidelity (UTM zones 7-11, Albers) via round-trip + property-based fuzz tests, plus a small on-device smoke check on both flavors.

</domain>

<decisions>
## Implementation Decisions

### Test Scope & Writers
- **D-01:** Round-trip verification must cover all save paths: MOB append, Save Edits (point/line/polygon), track.shp, GPX, and sidecars (.prj/.cpg/.shx/.dbf). — **Reversibility:** costly — expanding later means more test scaffolding but no migration.
- **D-02:** Tests live in both modules equally: pure JVM round-trip/fuzz in `:gcap-core` and `:app` unit tests, split by concern. — **Reversibility:** reversible.

### the agent's Discretion
- Tolerances, fuzz input ranges, on-device smoke checklist details, and exact test method naming are left to the planner/researcher.

### Deferred Ideas
- BC UTM zones 7-11 and BC Albers verification depth for shapefile layers and eventual rasters — fold into Phase 1 CRS tests and Phase 6 raster CRS handling. (User note 2026-11-20.)

</decisions>

<canonical_refs>
## Canonical References

**Downstream agents MUST read these before planning or implementing.**

### Project
- `.planning/PROJECT.md` — Core value, constraints, out of scope
- `.planning/REQUIREMENTS.md` — DI-01..05 (Phase 1 requirements)
- `.planning/ROADMAP.md` — Phase 1 goal and success criteria

### Codebase
- `.planning/codebase/TESTING.md` — Test framework, locations, patterns
- `.planning/codebase/CONCERNS.md` — Known writer/CRS/sidecar pitfalls
- `.planning/codebase/ARCHITECTURE.md` — Module split, storage layer
- `.planning/codebase/CONVENTIONS.md` — Code style, naming

### Research
- `.planning/research/STACK.md` — Robolectric 4.13, jqwik 1.9.3, AndroidX Test 1.7.0
- `.planning/research/PITFALLS.md` — Silent corruption risks

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `ShpFormat` (gcap-core) — read/write shapefiles; primary verification target
- `ShpAuxiliaryExporter` — sidecar writer; sentinel target
- `Utm` / `Albers` — projection math; CRS fidelity target
- `LayerStyle`, `LayerImport` — pure helpers already unit-tested

### Established Patterns
- JUnit 4 in `:app`, JUnit 5 in `:gcap-core`; in-memory fakes (`MemStorage : GCapStorage`)
- No mocking frameworks; pure-function tests
- `ShpParserFuzzTest` exists as fuzz pattern reference

### Integration Points
- Save Edits flow in `MapActivity.commitEdits`
- MOB append path in `MapActivity`
- Track recording writer in `MapActivity`

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- Position averaging, duplicate detection, additional export formats, MULTIPOINT support (v2).
- Raster basemap overlay (Phase 6).

### Reviewed Todos (not folded)
None.

None — discussion stayed within phase scope (plus noted BC UTM/Albers verification).

</deferred>

---
*Phase: 01-verification-foundation*
*Context gathered: 2026-11-20*