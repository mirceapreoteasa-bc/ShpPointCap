# Phase 5: GPS Quality & Data-Quality Gates - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Enforce accuracy/completeness at capture and save: GPS accuracy gating (configurable, default 10 m), GNSS metadata stored per point (HDOP/fix type/sats), required-field enforcement (Name), export integrity checksums (SHA-256 manifest). GQ-01..03, CA-02.

</domain>

<decisions>
## Implementation Decisions

### GPS Threshold
- **D-01:** Configurable threshold in settings; default 10 m (ND DEQ SOP). Refuse to record below threshold. — **Reversibility:** reversible.

### GNSS Metadata
- **D-02:** Store HDOP, fix type, satellite count per point in DBF. — **Reversibility:** costly — DBF schema addition.

### Required Fields
- **D-03:** Block save if Name empty; warn on other issues. — **Reversibility:** reversible.

### Export Checksums
- **D-04:** SHA-256 manifest (integrity.json) on export. — **Reversibility:** reversible.

### the agent's Discretion
- Exact DBF field names, dialog wording, threshold units left to planner.

### Deferred Ideas
- Position averaging, duplicate detection (v2).

</decisions>

<canonical_refs>
## Canonical References

### Project
- `.planning/PROJECT.md`
- `.planning/REQUIREMENTS.md` — GQ-01..03, CA-02
- `.planning/ROADMAP.md` — Phase 5

### Codebase
- `.planning/codebase/CONCERNS.md`
- `.planning/codebase/ARCHITECTURE.md`

### Prior Phases
- `.planning/phases/01-verification-foundation/01-CONTEXT.md`
- `.planning/phases/02-completeness-accuracy-verification-report/02-CONTEXT.md`

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `Utm.wgs84ToUtm` and GPS listener in MapActivity
- `ShpFormat.buildDbfFields` — DBF schema
- SettingsActivity — threshold setting

### Established Patterns
- MOB auto-name DDHHMM
- Settings persisted to project.json

### Integration Points
- MOB button (gate before append)
- Save Edits (required-field check)
- Export path (checksum generation)

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- Position averaging, duplicate detection (v2).

None — discussion stayed within phase scope.

</deferred>

---
*Phase: 05-gps-quality-data-quality-gates*
*Context gathered: 2026-11-20*