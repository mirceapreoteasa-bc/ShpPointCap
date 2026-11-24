# Phase 6: Raster Basemap Overlay - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Offline raster basemap overlay as a bottom background layer: MBTiles reader via built-in SQLite, Canvas rendering sharing the 40MB bitmap budget, CRS handling (follow sidecar, skip unclassifiable), memory-safe decode (8-bit, <=50MB, tiled). RB-01..RB-04. Feature-flagged; deferred until verification stable.

</domain>

<decisions>
## Implementation Decisions

### Format
- **D-01:** MBTiles first (SQLite tile store). GeoTIFF as harder second step. — **Reversibility:** costly — format choice affects reader.

### Rendering
- **D-02:** Raster as bottom background layer via existing Canvas; share 40MB bitmap budget. — **Reversibility:** costly — rendering pipeline.

### CRS Handling
- **D-03:** Follow .prj/sidecar; skip unclassifiable with toast (same hard rule as vectors). — **Reversibility:** reversible.

### Memory Limits
- **D-04:** Enforce 8-bit, max 50MB, tiled; avoid OOM. — **Reversibility:** reversible.

### the agent's Discretion
- Tile cache size, overviews, reader choice (osmdroid vs minimal) left to planner.

### Deferred Ideas
- GeoTIFF direct decode (RB-04) — may be deferred to a follow-up.

</decisions>

<canonical_refs>
## Canonical References

### Project
- `.planning/PROJECT.md`
- `.planning/REQUIREMENTS.md` — RB-01..RB-04
- `.planning/ROADMAP.md` — Phase 6

### Codebase
- `.planning/codebase/ARCHITECTURE.md`
- `.planning/codebase/CONCERNS.md`

### Research
- `.planning/research/STACK.md` — mil.nga:tiff 3.0.0, MBTiles

### Prior Phases
- `.planning/phases/01-verification-foundation/01-CONTEXT.md`

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `MapCanvasView` — Canvas renderer, 40MB bitmap budget, dirty-layer cache
- `Utm` / `Albers` — projection math for tile placement
- `SafMapDir` — byte-level file access

### Established Patterns
- Layer on/off via project.json
- Toast on skip (single-UTM policy)

### Integration Points
- Layer list (raster as bottom layer)
- Settings (raster file picker)

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- GeoTIFF direct decode (RB-04) — may be deferred.
- osmdroid vs minimal SQLite reader — decide in planning.

None — discussion stayed within phase scope.

</deferred>

---
*Phase: 06-raster-basemap-overlay*
*Context gathered: 2026-11-20*