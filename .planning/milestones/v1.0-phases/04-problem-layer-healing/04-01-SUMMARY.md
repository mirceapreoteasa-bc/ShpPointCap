---
phase: 04-problem-layer-healing
plan: 01
subsystem: map-layer-healing
tags: [healing, sidecar, dedupe, detection]
requires: []
provides:
  - LayerHealing object (pure problem-layer scanner)
  - ShpAuxiliaryExporter.writeCrsSidecars write-if-missing for .prj and .cpg
  - LayerStyle.dedupeSpecs
affects:
  - app map layer management
tech-stack:
  added: []
  patterns: [pure JVM scanner, write-if-missing sidecar repair, self-heal on save]
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/LayerHealing.kt
    - app/src/test/java/org/shppointcap/app/map/LayerHealingTest.kt
  modified:
    - gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt
    - app/src/main/java/org/shppointcap/app/map/LayerStyle.kt
    - app/src/test/java/org/shppointcap/app/map/LayerStyleTest.kt
    - gcap-core/src/test/kotlin/org/gcap/core/ShpAuxiliaryExporterTest.kt
decisions:
  - "Detection is report-only for .shx/.dbf rebuild, CRS relabeling, and MULTIPOINT; only .prj/.cpg sidecars and duplicate rows are auto-fixable."
metrics:
  duration: ~10m
  completed: 2026-11-23
  tasks: 2
  commits: 2
  status: complete
---

# Phase 04 Plan 01: Problem-Layer Healing Summary

**One-liner:** Pure JVM problem-layer scanner plus write-if-missing sidecar repair and duplicate-row self-healing on Save.

## What Changed

- Added `LayerHealing.kt` (`object LayerHealing`) with `scan(...)` detecting missing sidecars, unreadable headers, unrecognized CRS, MULTIPOINT, mixed-case stems, and duplicate project spec rows.
- Fixed `ShpAuxiliaryExporter.writeCrsSidecars` so `.cpg` is also write-if-missing (no overwrite of existing sentinel).
- Added `LayerStyle.dedupeSpecs` and applied it in `docWithLayers` and `reconcile`.
- Added JVM tests covering all detection rules and the cpg non-overwrite regression.

## Deviations from Plan

None - plan executed exactly as written.

## Self-Check: PASSED
All created files exist and tests pass.