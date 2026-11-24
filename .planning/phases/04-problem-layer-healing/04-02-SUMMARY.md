---
phase: 04-problem-layer-healing
plan: 02
subsystem: settings-healing-ui
tags: [healing, settings, rename, edit-guard, multipoint]
requires:
  - 04-01
provides:
  - renameFile on MapFileDir (both backends)
  - CollectorApp.editingActive edit-session flag
  - Settings "Heal layers" command + per-issue dialog
  - MULTIPOINT documented unsupported
affects:
  - app map storage
  - settings ui
tech-stack:
  added: []
  patterns: [per-issue confirm-then-fix, two-step case rename, edit-session guard]
key-files:
  created: []
  modified:
    - app/src/main/java/org/shppointcap/app/map/SafMapDir.kt
    - app/src/main/java/org/shppointcap/app/CollectorApp.kt
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
    - README.md
decisions:
  - "Healing reuses LayerHealing.scan and ShpAuxiliaryExporter; no data invented."
  - "MULTIPOINT remains unsupported; convert to POINT on desktop."
metrics:
  duration: ~15m
  completed: 2026-11-23
  tasks: 3
  commits: 3
  status: complete
---

# Phase 04 Plan 02: Problem-Layer Healing UI Summary

**One-liner:** Wired the healing engine into Settings with a scrollable per-issue list, confirm-then-fix actions, case normalization, edit-session guard, and documented MULTIPOINT as unsupported.

## What Changed

- Added `renameFile(oldName, newName)` to `MapFileDir` and both `SafMapDir` and `FileMapDir` implementations (conflict guard, cache invalidation).
- Added `CollectorApp.editingActive` flag; `MapActivity` sets it true on entering edit mode and false on save completion, stop editing, and lifecycle restore.
- Added "Heal layers" command beside "Verify layers" in Settings, building `FileSet`s and running `LayerHealing.scan`, then showing a scrollable dialog with per-issue Fix buttons and confirmation dialogs.
- Implemented fixes: write missing `.prj`/`.cpg` sidecars via `ShpAuxiliaryExporter`, drop duplicate spec rows (self-heal on Save already in place), and two-step mixed-case stem normalization.
- Refuse healing while an edit session is active (toast).
- Documented MULTIPOINT as unsupported (convert on desktop) in README.

## Deviations from Plan

None - plan executed as written (Task 3 reconstructed from research/must-haves since the plan file was truncated).

## Self-Check: PASSED

All changes compile; unit tests pass.
