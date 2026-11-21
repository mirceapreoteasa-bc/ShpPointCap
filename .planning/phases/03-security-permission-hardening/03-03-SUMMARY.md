---
phase: 03-security-permission-hardening
plan: 03
subsystem: security
tags: [bytes-cache, lru, autosave, sec-04]
requires:
  - phase: 03-security-permission-hardening/03-01
    provides: "atomic commitEdits and atomic writes"
  - phase: 03-security-permission-hardening/03-02
    provides: "SAF grant validity detection"
provides:
  - "Bounded LRU BytesCache shared by both storage backends"
  - "Autosave interval coercion (<=0 disables autosave)"
affects: [map, storage]
actuals:
  tokens: 2208
  tasks: 3
  commits: 3
tech-stack:
  added: []
  patterns: [lru-byte-cache, autosave-coercion]
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/BytesCache.kt
    - app/src/main/java/org/shppointcap/app/map/AutosaveCoerce.kt
    - app/src/test/java/org/shppointcap/app/map/BytesCacheBoundTest.kt
    - app/src/test/java/org/shppointcap/app/map/AutosaveCoerceTest.kt
  modified:
    - app/src/main/java/org/shppointcap/app/map/SafMapDir.kt
    - app/src/main/java/org/shppointcap/app/SettingsActivity.kt
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
key-decisions:
  - "Byte cache budget set to 64 MB per backend with LRU eviction"
  - "Autosave of 0 or negative persists as null (disabled)"
patterns-established:
  - "BytesCache: access-ordered LinkedHashMap with @Synchronized methods"
requirements-completed: [SEC-04]
coverage:
  - id: D1
    description: "Bounded LRU byte cache in both storage backends"
    requirement: SEC-04
    verification:
      - kind: unit
        ref: "app/src/test/java/org/shppointcap/app/map/BytesCacheBoundTest.kt"
        status: pass
    human_judgment: false
  - id: D2
    description: "Autosave <= 0 disables autosave without busy-loop"
    requirement: SEC-04
    verification:
      - kind: unit
        ref: "app/src/test/java/org/shppointcap/app/map/AutosaveCoerceTest.kt"
        status: pass
    human_judgment: false
duration: 10min
completed: 2026-11-20
status: complete
---

# Phase 03 Plan 03: Security/Permission Hardening Summary

**Bounded LRU BytesCache (64 MB budget) wired into both storage backends, plus autosave coercion so 0/negative disables autosave.**

## Performance

- **Duration:** 10 min
- **Started:** 2026-11-20
- **Completed:** 2026-11-20
- **Tasks:** 3
- **Files modified:** 7

## Accomplishments

- Added `BytesCache` backed by an access-ordered `LinkedHashMap` with a total-byte budget and LRU eviction that never drops the sole remaining entry.
- Replaced unbounded `mutableMapOf` caches in `SafMapDir` and `FileMapDir` with `BytesCache(64 MB)`.
- Coerced autosave input via `AutosaveCoerce` so blank/zero/negative becomes null (disabled); `MapActivity.autosaveStart()` also guards `s <= 0`.

## Task Commits

1. **Task 1: Bounded LRU BytesCache in both backends** - `7c85037` (feat)
2. **Task 2: Coerce autosave <= 0 to disabled** - `d98cfd7` (feat)
3. **Task 3: Unit tests for bounded cache and autosave coercion** - `781fd9d` (test)

## Files Created/Modified

- `app/src/main/java/org/shppointcap/app/map/BytesCache.kt` - Bounded LRU byte cache
- `app/src/main/java/org/shppointcap/app/map/AutosaveCoerce.kt` - Autosave coercion helper
- `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt` - Both backends use BytesCache
- `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` - formSettings uses AutosaveCoerce
- `app/src/main/java/org/shppointcap/app/MapActivity.kt` - autosaveStart guards <= 0
- `app/src/test/java/org/shppointcap/app/map/BytesCacheBoundTest.kt` - Cache bound tests
- `app/src/test/java/org/shppointcap/app/map/AutosaveCoerceTest.kt` - Coercion tests

## Decisions Made

- 64 MB per-backend byte budget chosen per plan D-04.
- Single oversized entry retained even when it alone exceeds budget.

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered

None.

## User Setup Required

None - no external service configuration required.

## Next Phase Readiness

- SEC-04 satisfied; cache growth bounded and autosave busy-loop prevented.

---
*Phase: 03-security-permission-hardening*
*Completed: 2026-11-20*

## Self-Check: PASSED
