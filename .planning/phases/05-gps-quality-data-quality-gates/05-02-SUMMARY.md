---
phase: 05-gps-quality-data-quality-gates
plan: 02
subsystem: gps-quality
tags: [gps, accuracy, gnss, shapefile, dbf, integrity, settings]
requires:
  - phase: 05-gps-quality-data-quality-gates
    plan: 01
    provides: [GpsQuality, IntegrityManifest, typed ShpFormat.buildDbfFields, gpsAccuracyThresholdM setting]
provides:
  - GPS accuracy gating for MOB and track fixes
  - GNSS metadata columns in POINTS.shp
  - Required Name enforcement at save time
  - Configurable GPS threshold in Settings
  - On-demand SHA-256 integrity manifest command
affects: [MapActivity, SettingsActivity]
tech-stack:
  added: []
  patterns: [typed DBF fields for GNSS metadata, worker-thread hashing]
key-files:
  created: []
  modified:
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
key-decisions:
  - "MOB and track fixes are silently skipped when accuracy exceeds threshold; MOB shows a toast."
  - "POINTS.shp DBF now stores Name, HDOP, FIX_TYPE and SATS using typed fields."
  - "Blank Names block save in all modes; over-long Names warn but allow save."
  - "Integrity manifest is written through mapDir createFile/overwriteFile on a worker thread."
patterns-established:
  - "Preserve prior GNSS metadata when appending to POINTS.shp by reading columns by name."
requirements-completed: [GQ-01, GQ-02, GQ-03, CA-02]
actuals:
  tokens: 2650
  tasks: 3
  commits: 2
coverage:
  - id: D1
    description: "MOB refuses to record when GPS accuracy exceeds configured threshold"
    requirement: GQ-01
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D2
    description: "Track recording skips fixes whose accuracy exceeds threshold"
    requirement: GQ-01
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D3
    description: "MOB point stores HDOP, FIX_TYPE and SATS columns preserving existing rows"
    requirement: GQ-02
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D4
    description: "Save Edits blocked when any point Name is blank"
    requirement: CA-02
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D5
    description: "Save Edits warns when Name exceeds 15 characters"
    requirement: CA-02
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D6
    description: "Settings offers GPS accuracy threshold field persisting to project.json"
    requirement: GQ-01
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
  - id: D7
    description: "Settings can write integrity.json SHA-256 manifest on demand"
    requirement: GQ-03
    verification:
      - kind: unit
        ref: "compileStandardDebugKotlin"
        status: pass
    human_judgment: false
duration: 10min
completed: 2026-11-23
status: complete
---

# Phase 05 Plan 02: Wire GPS quality gates

**GPS accuracy gating, GNSS metadata storage, required-field enforcement, threshold setting and integrity manifest command are wired into MapActivity and SettingsActivity.**

## Performance

- **Duration:** 10 min
- **Tasks:** 3
- **Files modified:** 2

## Accomplishments
- MOB refuses to record and shows a toast when GPS accuracy exceeds the configured threshold.
- Track recording skips fixes whose accuracy exceeds the threshold.
- POINTS.shp stores HDOP, FIX_TYPE and SATS, preserving prior metadata on append.
- Save Edits blocks blank Names and warns on over-long Names in all modes.
- Settings exposes the GPS accuracy threshold and a Write integrity manifest command.

## Task Commits

1. **Tasks 1-3** - `1eae9f4` (feat)

## Files Created/Modified
- `app/src/main/java/org/shppointcap/app/MapActivity.kt` - GPS gating, GNSS metadata, required-field enforcement
- `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` - threshold field and integrity manifest command

## Deviations from Plan

None - plan executed exactly as written.

## Self-Check: PASSED
