# Phase 4: Problem-Layer Healing - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Detect and repair problem layers in the Layers folder + project file: missing sidecars, unrecognized CRS, duplicate spec rows, unreadable files. One-tap per issue from Settings page. Files never deleted; editable layer refused mid-edit. HL-01..HL-04.

</domain>

<decisions>
## Implementation Decisions

### Detection
- **D-01:** Detect all: missing sidecars, unrecognized CRS, duplicate spec rows, unreadable files. — **Reversibility:** reversible.

### Remediation
- **D-02:** One-tap per issue; user confirms each fix. Safe fixes only (write-if-missing, drop duplicate rows). — **Reversibility:** costly — modifies project.json rows.

### UI
- **D-03:** Heal command on Settings page (already planned as Settings command). — **Reversibility:** reversible.

### the agent's Discretion
- Exact dialog wording, ordering, and which fixes are offered left to planner.

### Deferred Ideas
- Polygon writer (buildPolygonShp) — deferred from Phase 1; could land here or later.

</decisions>

<canonical_refs>
## Canonical References

### Project
- `.planning/PROJECT.md`
- `.planning/REQUIREMENTS.md` — HL-01..HL-04
- `.planning/ROADMAP.md` — Phase 4

### Codebase
- `.planning/codebase/CONCERNS.md`
- `.planning/codebase/ARCHITECTURE.md`

### Prior Phases
- `.planning/phases/01-verification-foundation/01-CONTEXT.md`
- `.planning/phases/03-security-permission-hardening/03-CONTEXT.md`

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `ShpAuxiliaryExporter.writeCrsSidecars` — write-if-missing sidecars
- `LayerStyle.match` / `docWithLayers` / `docWithSettings` — spec row handling
- `LayerStyle.persistLayerOff` — update by row name

### Established Patterns
- Settings page as command host
- project.json read/write with merge

### Integration Points
- SettingsActivity command list
- Layers folder listing (SafMapDir)

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- Polygon writer (buildPolygonShp) — deferred from Phase 1.

None — discussion stayed within phase scope.

</deferred>

---
*Phase: 04-problem-layer-healing*
*Context gathered: 2026-11-20*