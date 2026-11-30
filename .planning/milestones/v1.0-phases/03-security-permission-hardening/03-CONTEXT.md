# Phase 3: Security & Permission Hardening - Context

**Gathered:** 2026-11-20
**Status:** Ready for planning

<domain>
## Phase Boundary

Protect collected data: SAF grant handling, atomic writes where feasible, R8 + backup rules, cache bounds, and UI-thread I/O removal. SEC-01..SEC-05.

</domain>

<decisions>
## Implementation Decisions

### SAF Grants
- **D-01:** Re-pick prompt on revoked grant; detect on launch and prompt user to re-pick. — **Reversibility:** reversible.

### Atomic Writes
- **D-02:** Temp+rename where supported (File backend); SAF rename best-effort with documented fallback. — **Reversibility:** costly — changes write path.

### R8/Backup
- **D-03:** allowBackup false; field data stays in user-owned storage. R8 enabled with keep rules. — **Reversibility:** reversible.

### Caches/Threads
- **D-04:** Both: bound bytesCache + 40MB bitmap budget; move commitEdits off UI thread. — **Reversibility:** costly — touches MapActivity.

### the agent's Discretion
- Exact keep rules, cache sizes, worker pool sizing left to planner.

### Deferred Ideas
- Full SAF atomic-write implementation (if spike infeasible) — Phase 4.

</decisions>

<canonical_refs>
## Canonical References

### Project
- `.planning/PROJECT.md`
- `.planning/REQUIREMENTS.md` — SEC-01..05
- `.planning/ROADMAP.md` — Phase 3

### Codebase
- `.planning/codebase/CONCERNS.md`
- `.planning/codebase/ARCHITECTURE.md`
- `.planning/codebase/TESTING.md`

### Prior Phases
- `.planning/phases/01-verification-foundation/01-CONTEXT.md`
- `.planning/phases/01-verification-foundation/01-VERIFICATION.md`

</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `GCapStorage` (SafStorage/InternalStorage) — storage backends
- `SafMapDir` — byte-level access
- `CollectorApp` — crash handler, SAF tree URI prefs

### Established Patterns
- Worker threads for shape loading (4-thread cap)
- In-memory fakes for tests

### Integration Points
- `MapActivity.commitEdits` (UI-thread I/O)
- `AndroidManifest.xml` (allowBackup)
- `build.gradle.kts` (R8)

</code_context>

<specifics>
## Specific Ideas

No specific requirements — open to standard approaches.

</specifics>

<deferred>
## Deferred Ideas

- Full SAF atomic-write implementation (if spike infeasible) — Phase 4.

None — discussion stayed within phase scope.

</deferred>

---
*Phase: 03-security-permission-hardening*
*Context gathered: 2026-11-20*