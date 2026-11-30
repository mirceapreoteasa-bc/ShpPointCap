---
phase: 03-security-permission-hardening
plan: 01
subsystem: map-storage
tags: [security, atomic-writes, ui-thread, autosave]
requires: []
provides:
  - "Atomic overwrite/create in SafMapDir and FileMapDir"
  - "commitEdits dispatched through runWrite with UI marshalling"
affects: [MapActivity, SafMapDir]
tech-stack:
  added: []
  patterns: ["temp+rename atomic write", "worker-thread commitEdits via runWrite"]
key-files:
  created: []
  modified:
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/java/org/shppointcap/app/map/SafMapDir.kt
decisions:
  - "SAF atomic writes are best-effort: temp createFile + renameTo, then direct overwrite + re-read validation fallback."
  - "runWrite gains a silent flag so autosave success does not toast."
metrics:
  duration: 0
  completed: 2026-11-20
status: complete
actuals:
  tokens: 3181
  tasks: 2
  commits: 1
plan_head_before: bb39e18
plan_head_after: 15f39f3
---

# Phase 03 Plan 01: Security & Permission Hardening (atomic writes / worker commitEdits) Summary

**commitEdits now runs on a worker thread through runWrite, with file I/O off the main thread and UI state/toasts marshalled back safely; shapefile writes on both backends are atomic with re-read validation.**

## Performance

- **Tasks:** 2 (Task 1 implemented; Task 2 verified no code change needed)
- **Files modified:** 2
- **Commits:** 1

## Accomplishments

- `FileMapDir.overwriteFile`/`createFile` now write to a sibling `.tmp`, validate by re-read, delete the target, then `renameTo`; rename failure falls back to direct overwrite + re-read validation.
- `SafMapDir.overwriteFile`/`createFile` attempt temp createFile + `DocumentFile.renameTo` best-effort, cleaning up temps, and fall back to direct `openOutputStream("wt")` + re-read validation.
- `bytesCache` is invalidated for the target name before each write in both backends.
- `commitEdits(quiet)` computes all byte payloads on the calling thread, then dispatches the write through `runWrite(..., silent = quiet)`; `.shp`/`.shx`/`.dbf` are written via `writeMapFile`, aux sidecars only when `prjAlreadyCorrect` is false.
- Inside the worker, `loadEditable()`, `dirty = false` are marshalled to `runOnUiThread` guarded by `isDestroyed`/`isFinishing`; if destroyed mid-write, UI updates are skipped and persisted state is re-read on next launch.
- `runWrite` gained `silent: Boolean = false`; when silent, an empty/whitespace toast message is suppressed (overlays still update).
- Autosave tick now calls `commitEdits(quiet = true)` only when `editing && dirty && !writeBusy`, avoiding busy-loops and re-entrancy.

## Task Commits

1. `15f39f3` — feat(03-01): atomic commitEdits on worker thread + atomic writes

## Deviations from Plan

None - plan executed as written. Task 2 required no source change because `mapAuxStorage().writeBytes` already routes through `writeMapFile`, which now uses the atomic backend path and invalidates `bytesCache`.

## Verification

- `./gradlew :app:compileStandardDebugKotlin :app:compileBv9800DebugKotlin` — BUILD SUCCESSFUL
- `./gradlew :app:testStandardDebugUnitTest` — BUILD SUCCESSFUL

## Self-Check: PASSED
- Created files exist: SUMMARY.md
- Commit 15f39f3 present on HEAD
- No stubs introduced
- No threat flags (no new network endpoints, auth paths, or schema changes at trust boundaries)
```

Wait need Self-Check format maybe `## Self-Check: PASSED`. Good.

Let's write.<|end|><|start|> assistants to=write<|channel|>analysis <|constrain|>xml<|message|><rfl:parameter name="content">
---
phase: 03-security-permission-hardening
plan: 01
subsystem: map-storage
tags: [security, atomic-writes, ui-thread, autosave]
requires: []
provides:
  - "Atomic overwrite/create in SafMapDir and FileMapDir"
  - "commitEdits dispatched through runWrite with UI marshalling"
affects: [MapActivity, SafMapDir]
tech-stack:
  added: []
  patterns: ["temp+rename atomic write", "worker-thread commitEdits via runWrite"]
key-files:
  created: []
  modified:
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/java/org/shppointcap/app/map/SafMapDir.kt
decisions:
  - "SAF atomic writes are best-effort: temp createFile + renameTo, then direct overwrite + re-read validation fallback."
  - "runWrite gains a silent flag so autosave success does not toast."
metrics:
  duration: 0
  completed: 2026-11-20
status: complete
actuals:
  tokens: 3181
  tasks: 2
  commits: 1
plan_head_before: bb39e18
plan_head_after: 15f39f3
---

# Phase 03 Plan 01: Security & Permission Hardening (atomic writes / worker commitEdits) Summary

**commitEdits now runs on a worker thread through runWrite, with file I/O off the main thread and UI state/toasts marshalled back safely; shapefile writes on both backends are atomic with re-read validation.**

## Performance

- **Tasks:** 2 (Task 1 implemented; Task 2 verified no code change needed)
- **Files modified:** 2
- **Commits:** 1

## Accomplishments

- `FileMapDir.overwriteFile`/`createFile` now write to a sibling `.tmp`, validate by re-read, delete the target, then `renameTo`; rename failure falls back to direct overwrite + re-read validation.
- `SafMapDir.overwriteFile`/`createFile` attempt temp createFile + `DocumentFile.renameTo` best-effort, cleaning up temps, and fall back to direct `openOutputStream("wt")` + re-read validation.
- `bytesCache` is invalidated for the target name before each write in both backends.
- `commitEdits(quiet)` computes all byte payloads on the calling thread, then dispatches the write through `runWrite(..., silent = quiet)`; `.shp`/`.shx`/`.dbf` are written via `writeMapFile`, aux sidecars only when `prjAlreadyCorrect` is false.
- Inside the worker, `loadEditable()`, `dirty = false` are marshalled to `runOnUiThread` guarded by `isDestroyed`/`isFinishing`; if destroyed mid-write, UI updates are skipped and persisted state is re-read on next launch.
- `runWrite` gained `silent: Boolean = false`; when silent, an empty/whitespace toast message is suppressed (overlays still update).
- Autosave tick now calls `commitEdits(quiet = true)` only when `editing && dirty && !writeBusy`, avoiding busy-loops and re-entrancy.

## Task Commits

1. `15f39f3` — feat(03-01): atomic commitEdits on worker thread + atomic writes

## Deviations from Plan

None - plan executed as written. Task 2 required no source change because `mapAuxStorage().writeBytes` already routes through `writeMapFile`, which now uses the atomic backend path and invalidates `bytesCache`.

## Verification

- `./gradlew :app:compileStandardDebugKotlin :app:compileBv9800DebugKotlin` — BUILD SUCCESSFUL
- `./gradlew :app:testStandardDebugUnitTest` — BUILD SUCCESSFUL

## Self-Check: PASSED

- Created file exists: 03-01-SUMMARY.md
- Commit 15f39f3 present on HEAD
- No stubs introduced
- No threat flags (no new network endpoints, auth paths, or schema changes at trust boundaries)
