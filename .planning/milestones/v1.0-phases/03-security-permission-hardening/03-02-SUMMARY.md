---
phase: 03-security-permission-hardening
plan: 02
subsystem: security
tags: [saf, r8, proguard, android, keystore]
requires:
  - phase: 03-security-permission-hardening
    plan: 01
    provides: atomic commitEdits and atomic writes
provides:
  - Grant validity detection and re-pick prompt
  - R8-enabled release build with keep rules and allowBackup false
  - Signing artifacts removed from working tree
affects: [release-build, data-folder-permission]
tech-stack:
  added: []
  patterns: [grant-validity-probe, r8-minification]
key-files:
  created:
    - app/src/main/java/org/shppointcap/app/map/GrantValidity.kt
    - app/proguard-rules.pro
    - app/src/test/java/org/shppointcap/app/map/GrantValidityTest.kt
  modified:
    - app/src/main/java/org/shppointcap/app/CollectorApp.kt
    - app/src/main/java/org/shppointcap/app/MapActivity.kt
    - app/src/main/AndroidManifest.xml
    - app/build.gradle.kts
actuals:
  tokens: 2217
  tasks: 3
  commits: 3
key-decisions:
  - "Revoked SAF grants are detected on launch and prompt re-pick; no silent fallback to internal storage"
  - "Release builds enable R8 minify + shrink resources with minimal keep rules"
  - "Signing keystore moved outside repo; gradle.properties updated to backup path"
requirements-completed: [SEC-01, SEC-02, SEC-03]
status: complete
duration: 30min
completed: 2026-11-20
---

# Phase 03 Plan 02: Security & Permission Hardening Summary

**SAF grant validity detection with re-pick prompt, R8-enabled release builds, and signing artifacts removed from the working tree.**

## Performance

- **Duration:** ~30 min
- **Tasks:** 3
- **Files modified:** 7

## Accomplishments

- Added pure `GrantValidity` helper with `PersistedGrant` data class and `isGrantValid` probe.
- `CollectorApp.isGrantValid()` uses persisted URI permissions plus a `DocumentFile.exists()` probe; `clearStorageCache()` added.
- `MapActivity` shows an AlertDialog when a previously picked grant is invalid, offering re-pick via Settings or internal storage.
- Enabled R8 (`isMinifyEnabled`, `isShrinkResources`) with `proguard-rules.pro`; set `allowBackup="false"`.
- Moved keystore to `$HOME/.local/share/shpcap/keystore-backup/`, removed release APKs; updated gradle.properties path.
- Unit tests for grant validity pass; both release flavors build successfully.

## Task Commits

1. **Task 1: SAF grant validity detection and re-pick prompt** - `a2b78b1` (feat)
2. **Task 2: Enable R8, keep rules, allowBackup false; remove signing artifacts** - `9a457c9` (feat)
3. **Task 3: Unit tests for grant validity helper** - `1409355` (test)

## Files Created/Modified

- `app/src/main/java/org/shppointcap/app/map/GrantValidity.kt` - Pure grant validity helper
- `app/src/main/java/org/shppointcap/app/CollectorApp.kt` - isGrantValid, clearStorageCache
- `app/src/main/java/org/shppointcap/app/MapActivity.kt` - Re-pick prompt
- `app/src/main/AndroidManifest.xml` - allowBackup false
- `app/build.gradle.kts` - R8 enabled
- `app/proguard-rules.pro` - Minimal keep rules
- `app/src/test/java/org/shppointcap/app/map/GrantValidityTest.kt` - Unit tests

## Decisions Made

- Used string-free Uri comparison in helper to stay testable under Robolectric.
- Updated `~/.gradle/gradle.properties` keystore path to the backup location.

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered

- Release build initially failed because gradle.properties still pointed to the in-repo keystore; updated path to backup location.

## User Setup Required

None.

## Next Phase Readiness

- Release builds succeed with R8; no keystore or APK tracked by git.
- Grant revocation is detected and surfaced to the user.

---
*Phase: 03-security-permission-hardening*
*Completed: 2026-11-20*
EOF
echo done