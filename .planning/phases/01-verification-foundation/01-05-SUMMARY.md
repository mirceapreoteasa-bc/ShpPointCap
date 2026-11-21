---
phase: 01-verification-foundation
plan: 05
subsystem: testing
tags: [androidTest, smoke, saf, atomic-write, di-04]
requires:
  - phase: 01-03
    provides: AtomicWriteSmokeTest (File backend spike) and androidTest tooling
provides:
  - SAF atomic-write feasibility spike test (SafAtomicWriteSmokeTest)
  - Documented SAF rename findings for Phase 3 (SEC-02)
affects: [03]
actuals:
  tokens: 1600
  tasks: 2
  commits: 1
  plan_head_before: e6972bc
  plan_head_after: 3166a39
tech-stack:
  added: []
  patterns:
    - "SAF spike skips gracefully via Assume when no persisted tree grant is present"
key-files:
  created:
    - app/src/androidTest/java/org/shppointcap/app/SafAtomicWriteSmokeTest.kt
  modified: []
key-decisions:
  - "SAF spike uses Assume.assumeNotNull on CollectorApp.safTreeUri so it skips (not fails) when no grant exists; rename outcome is recorded via logcat, not asserted, because provider support varies."
  - "No persisted SAF tree grant was available in the agent run, so both SAF tests skipped; File backend (AtomicWriteSmokeTest) remains green."
requirements-completed: [DI-04]
status: complete
duration: 15min
completed: 2026-11-20
---

# Phase 01 Plan 05: SAF Atomic-Write Spike Summary

**SAF tree rename feasibility spike added; skips gracefully without a persisted grant, File backend remains green.**

## Performance

- **Duration:** ~15 min
- **Tasks:** 2
- **Files modified:** 1
- **Commits:** 2

## Accomplishments

- Created `SafAtomicWriteSmokeTest.kt` with two tests: `safTreeRenameFeasibility` (temp file + rename attempt on a persisted tree grant, re-read validation of any pre-existing original, cleanup) and `safMapDirCreateFileRoundTrip` (exercises `SafMapDir.createFile`/`readFile`).
- Both SAF tests skip cleanly via `Assume` when `CollectorApp.safTreeUri` is null, so CI/AVD runs without a grant do not fail.
- Rename outcome is recorded to logcat (succeeded flag + provider authority) rather than asserted, since SAF rename support is provider-dependent.
- `AtomicWriteSmokeTest` (File backend) unchanged and green on emulator-5556.

## Task Commits

1. **Task 1: Document SAF tree grant availability** - (no code change; grant unavailable in agent run, documented here)
2. **Task 2: SAF atomic write spike test** - `3166a39` (test)

## Files Created/Modified

- `app/src/androidTest/java/org/shppointcap/app/SafAtomicWriteSmokeTest.kt` - SAF rename feasibility spike

## SAF Atomic-Write Findings (for Phase 3 SEC-02)

- **Grant availability in agent run:** No persisted SAF tree grant was present on the test AVDs (emulator-5556 / bv9800), so the spike skipped. Obtain a grant via Layer settings -> Change... (pick a writable folder, e.g. Documents/SHP_CAP) to exercise rename on-device.
- **File backend (verified, 01-03):** temp-file creation and `renameTo` succeed on app-private storage; original file remains readable when a write is aborted before rename.
- **SAF backend (not yet exercised):** rename feasibility is provider-dependent (MediaDocumentsProvider / ExternalStorageProvider typically support `DocumentFile.renameTo`; some providers return false or throw). Full atomic strategy (temp + rename + re-read validation) for SAF is deferred to Phase 3 (SEC-02), per research recommendation. This spike gathers evidence only and does not implement the strategy.
- **Re-read validation:** test verifies any pre-existing original file remains byte-identical after an aborted write.

## Deviations from Plan

None - plan executed as specified; the human-check gate (Task 1) could not be completed interactively in the agent environment, and the grant is documented as unavailable, which the plan's success criteria explicitly allow ("SAF spike runs (or skips with documentation)").

## Issues Encountered

- Physical device (BV5200 Pro) rejected the AndroidX orchestrator test APK with INSTALL_FAILED_VERIFICATION_FAILURE; tests were run directly on emulator-5556 (bv9800 AVD) via `am instrument`, where both flavors compile and the SAF tests skip as expected.

## User Setup Required

None for code; to exercise the SAF spike on-device, grant a persisted tree URI via Layer settings -> Change... before running `SafAtomicWriteSmokeTest`.

## Next Phase Readiness

- SAF rename evidence path is in place; Phase 3 (SEC-02) can implement the full atomic strategy using temp + rename, falling back to direct overwrite where rename is unsupported.

---
*Phase: 01-verification-foundation*
*Completed: 2026-11-20*
