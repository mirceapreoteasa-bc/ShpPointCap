# Phase 2: Completeness & Accuracy Verification Report - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Scan loaded layers and report missing/invalid data per layer: required fields (Name), NaN/invalid coordinates, out-of-zone for the declared CRS, CRS mismatch, single-UTM policy. Delivered as an in-app dialog on demand; rules also covered by JVM tests. Warn only — never blocks save.

</domain>

<decisions>
## Implementation Decisions

### Validation Rules
- **D-01:** Scan checks all: required fields (Name non-empty/valid length), NaN/invalid coords, out-of-zone, CRS mismatch, single-UTM policy. — **Reversibility:** reversible.

### Report Format
- **D-02:** In-app dialog on demand (button-triggered). Summary of issues per layer; no file export in v1. — **Reversibility:** reversible.

### Save-Time Gating
- **D-03:** Warn only. Never blocks save; user decides. — **Reversibility:** reversible.

### BC Zones & Albers
- **D-04:** BC-specific: validate coords fall within UTM zones 7-11 extents and Albers province bounds; check zone label consistency. — **Reversibility:** reversible.

### Execution Surface
- **D-05:** Both: JVM unit tests for validation rules + on-device scan button. — **Reversibility:** reversible.

### the agent's Discretion
- Exact dialog layout, severity grouping, tolerance thresholds, and button placement left to planner.

### Deferred Ideas
- Export report to file (future).
- Hard-gate on required fields (future, if crew feedback warrants).

</decisions>

<canonical_refs>
## Canonical References

**Downstream agents MUST read these before planning or implementing.**

### Project
- `.planning/PROJECT.md`
- `.planning/REQUIREMENTS.md` — CA-01, CA-03, CA-04
- `.planning/ROADMAP.md` — Phase 2

### Codebase
- `.planning/codebase/TESTING.md`
- `.planning/codebase/CONVENTIONS.md`
- `.planning/codebase/ARCHITECTURE.md`
- `.planning/codebase/CONCERNS.md`

### Prior Phase
- `.planning/phases/01-verification-foundation/01-CONTEXT.md`
- `.planning/phases/01-verification-foundation/01-VERIFICATION.md`

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `Utm.classify`, `Utm.classifyCrs`, `LayerCrs` — CRS classification
- `Albers` — BC Albers conversion
- `ShpFormat.readShp` — shape reader for scan
- `LayerStyle` — layer specs

### Established Patterns
- Pure helpers in `:app.map` tested via JUnit 4
- In-app dialogs/toasts from MapActivity

### Integration Points
- MapActivity function grid (add scan button)
- Loaded layers list

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- File export of report (future).
- Hard-gate saves (future).

None — discussion stayed within phase scope.

</deferred>

---
*Phase: 02-completeness-accuracy-verification-report*
*Context gathered: 2026-11-20*