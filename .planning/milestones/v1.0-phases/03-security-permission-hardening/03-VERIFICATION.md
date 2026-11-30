---
phase: 03-security-permission-hardening
verified: 2026-11-20T21:10:00Z
status: passed
score: 5/5 must-haves verified
covered_files:
  - ".gitignore"
  - ".planning/phases/03-security-permission-hardening/03-01-PLAN.md"
  - ".planning/phases/03-security-permission-hardening/03-01-SUMMARY.md"
  - ".planning/phases/03-security-permission-hardening/03-02-PLAN.md"
  - ".planning/phases/03-security-permission-hardening/03-02-SUMMARY.md"
  - ".planning/phases/03-security-permission-hardening/03-03-PLAN.md"
  - ".planning/phases/03-security-permission-hardening/03-03-SUMMARY.md"
  - "app/build.gradle.kts"
  - "app/proguard-rules.pro"
  - "app/src/main/AndroidManifest.xml"
  - "app/src/main/java/org/shppointcap/app/CollectorApp.kt"
  - "app/src/main/java/org/shppointcap/app/MapActivity.kt"
  - "app/src/main/java/org/shppointcap/app/SettingsActivity.kt"
  - "app/src/main/java/org/shppointcap/app/map/AutosaveCoerce.kt"
  - "app/src/main/java/org/shppointcap/app/map/BytesCache.kt"
  - "app/src/main/java/org/shppointcap/app/map/GrantValidity.kt"
  - "app/src/main/java/org/shppointcap/app/map/SafMapDir.kt"
covered_digest: "v4:sha256:1e50aaaca4c0e509886ed215d29a6b9384fc6cd722c76c49cd60aebd28ee0c86"
behavior_unverified: 0
overrides_applied: 0
---

# Phase 3: Security & Permission Hardening Verification Report

**Phase Goal:** Protect collected data: SAF grant handling, atomic writes where feasible, R8 + backup rules, cache bounds, UI-thread I/O removal.
**Verified:** 2026-11-20T21:10:00Z
**Status:** passed
**Re-verification:** No — initial verification

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | SAF grants persist or prompt re-pick; no silent fallback failures; internal-storage fallback works on Android 11+. | ✓ VERIFIED | `CollectorApp.isGrantValid()` maps `persistedUriPermissions` to `PersistedGrant` and probes `DocumentFile.fromTreeUri(...).exists()`; `MapActivity` shows a "Data folder permission lost" `AlertDialog` (re-pick via Settings or use internal storage) guarded by `grantPromptShown`; `clearDataFolder()` + `clearStorageCache()` route to `InternalStorage(internalDir)`. `GrantValidityTest` passes (5 cases). |
| 2 | Save Edits uses an atomic write strategy (temp + rename where feasible) with partial-write recovery, leaving no truncated shapefile. | ✓ VERIFIED | `FileMapDir.overwriteFile`/`createFile` write to sibling `.tmp`, re-read and compare, then `renameTo` (fallback `directOverwrite` + re-read). `SafMapDir.overwriteFile`/`createFile` create a temp document, validate by re-read, attempt `renameTo`, then fall back to direct `openOutputStream("wt")` + re-read; temps cleaned up. `bytesCache` invalidated before each write. |
| 3 | `commitEdits` runs off the UI thread and rotation no longer destroys an unsaved editing session. | ✓ VERIFIED | `commitEdits(quiet)` computes payloads on the caller, then dispatches the write through `runWrite(...)` which starts a `Thread` and marshals `loadEditable()`/`dirty = false`/Toast via `runOnUiThread` guarded by `isDestroyed`/`isFinishing`. `MapActivity` declares `configChanges="orientation|screenSize|..."` so rotation does not recreate the Activity. `runWrite` gains `silent` and `writeBusy` re-entrancy guard. |
| 4 | Release builds enable R8 with keep rules; the `allowBackup` decision and backup rules are applied; keystore and signed APKs are removed from the repo with `.gitignore` added. | ✓ VERIFIED | `AndroidManifest.xml` has `android:allowBackup="false"`; `app/build.gradle.kts` release block sets `isMinifyEnabled=true`, `isShrinkResources=true`, `proguardFiles(..., "proguard-rules.pro")`; `./gradlew :app:assembleStandardRelease :app:assembleBv9800Release` BUILD SUCCESSFUL. `.gitignore` contains `*.keystore`, `*.apk`, `archive/`, `release/`. `git ls-files` shows no keystore or APK. Keystore backed up to `$HOME/.local/share/shpcap/keystore-backup/`. |
| 5 | Byte/bitmap caches (including `bytesCache` and the 40 MB bitmap budget) are bounded; autosave of `<= 0` disables autosave. | ✓ VERIFIED | `BytesCache` (access-ordered `LinkedHashMap`, `@Synchronized`, total-byte budget, LRU eviction retaining a lone oversized entry) replaces the unbounded `mutableMapOf` in both `SafMapDir` and `FileMapDir` at 64 MB. `MapCanvasView.CACHE_BYTE_BUDGET = 40 MB` with `trimCaches`. `AutosaveCoerce.coerce` returns null for blank/zero/negative; `SettingsActivity.formSettings()` and `MapActivity.autosaveStart()` honor it. `BytesCacheBoundTest` and `AutosaveCoerceTest` pass. |

**Score:** 5/5 truths verified

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt` | Atomic overwrite/create in `SafMapDir` and `FileMapDir` | ✓ VERIFIED | Both backends: temp + rename + re-read validation with direct-overwrite fallback; cache invalidation. |
| `app/src/main/java/org/shppointcap/app/MapActivity.kt` | `commitEdits` dispatched through `runWrite` with UI marshalling | ✓ VERIFIED | Async worker write, `silent` flag, `writeBusy` guard, marshalled UI updates, autosave tick coercion. |
| `app/src/main/java/org/shppointcap/app/map/GrantValidity.kt` | Pure grant-validity helper | ✓ VERIFIED | `PersistedGrant` + `GrantValidity.isGrantValid` probe logic; no Android context. |
| `app/src/main/java/org/shppointcap/app/CollectorApp.kt` | Grant validity + cache clearing | ✓ VERIFIED | `isGrantValid()`, `clearStorageCache()`, persisted-URI mapping, `DocumentFile.exists()` probe. |
| `app/src/main/AndroidManifest.xml` | `allowBackup="false"` | ✓ VERIFIED | Line 9. |
| `app/build.gradle.kts` | R8 enabled in release | ✓ VERIFIED | `isMinifyEnabled`, `isShrinkResources`, proguard files. |
| `app/proguard-rules.pro` | Minimal R8 keep rules | ✓ VERIFIED | Created. |
| `app/src/main/java/org/shppointcap/app/map/BytesCache.kt` | Bounded LRU byte cache | ✓ VERIFIED | Budgeted, synchronized, eviction. |
| `app/src/main/java/org/shppointcap/app/map/AutosaveCoerce.kt` | Autosave coercion helper | ✓ VERIFIED | Pure helper; wired in `SettingsActivity` and `MapActivity`. |
| `app/src/main/java/org/shppointcap/app/SettingsActivity.kt` | Coerced autosave in `formSettings()` | ✓ VERIFIED | Uses `AutosaveCoerce.coerce`. |
| `.gitignore` | keystore/apk/archive/release ignored | ✓ VERIFIED | Contains all required patterns. |

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|-----|--------|---------|
| `MapActivity.kt` | `SafMapDir.kt` | `writeMapFile` -> `overwriteFile`/`createFile` atomic write | ✓ WIRED | `writeMapFile` routes existing files to `overwriteFile(existing, bytes)` and new files to `createFile`. |
| `CollectorApp.kt` | `GrantValidity.kt` | `isGrantValid()` uses `GrantValidity` | ✓ WIRED | Persisted grants mapped and probed; helper invoked. |
| `SafMapDir.kt` | `BytesCache.kt` | `bytesCache` field in both backends | ✓ WIRED | Both `SafMapDir` and `FileMapDir` use `BytesCache(64 MB)`; all `get`/`put`/`remove`/`clear` calls updated. |

### Data-Flow Trace (Level 4)

| Artifact | Data Variable | Source | Produces Real Data | Status |
|----------|---------------|--------|--------------------|--------|
| `SafMapDir`/`FileMapDir` | `bytesCache` | `BytesCache` (bounded LRU) | Yes (real file bytes, evicted under budget) | ✓ FLOWING |
| `MapCanvasView` | layer bitmap cache | `CACHE_BYTE_BUDGET` trim | Yes (real rendered layer bitmaps, trimmed to 40 MB) | ✓ FLOWING |

### Behavioral Spot-Checks

| Behavior | Command | Result | Status |
|----------|---------|--------|--------|
| JVM unit tests pass | `./gradlew :app:testStandardDebugUnitTest` | BUILD SUCCESSFUL | ✓ PASS |
| Grant validity tests | `./gradlew ... --tests GrantValidityTest` | BUILD SUCCESSFUL | ✓ PASS |
| Bytes cache bound tests | `./gradlew ... --tests BytesCacheBoundTest` | BUILD SUCCESSFUL | ✓ PASS |
| Autosave coerce tests | `./gradlew ... --tests AutosaveCoerceTest` | BUILD SUCCESSFUL | ✓ PASS |
| Standard flavor compiles | `./gradlew :app:compileStandardDebugKotlin` | BUILD SUCCESSFUL | ✓ PASS |
| BV9800 flavor compiles | `./gradlew :app:compileBv9800DebugKotlin` | BUILD SUCCESSFUL | ✓ PASS |
| Standard release (R8) | `./gradlew :app:assembleStandardRelease` | BUILD SUCCESSFUL | ✓ PASS |
| BV9800 release (R8) | `./gradlew :app:assembleBv9800Release` | BUILD SUCCESSFUL | ✓ PASS |
| No keystore/APK tracked | `git ls-files \| grep -E 'keystore\|\.apk$'` | empty (exit 1) | ✓ PASS |
| No debt markers in changed files | grep TODO/FIXME/XXX/TBD | none | ✓ PASS |

### Requirements Coverage

| Requirement | Source Plan | Description | Status | Evidence |
|-------------|-------------|-------------|--------|----------|
| SEC-01 | 03-02 | SAF grants persist/re-picked correctly; no silent fallback failures | ✓ SATISFIED | Grant validity probe + re-pick dialog; internal fallback only when no grant. |
| SEC-02 | 03-02 | R8 enabled with keep rules; allowBackup false or dataExtractionRules set | ✓ SATISFIED | R8 + shrink resources + proguard rules + allowBackup false; release builds pass. |
| SEC-03 | 03-02 | Keystore and signed APKs removed from repo; .gitignore added | ✓ SATISFIED | No tracked keystore/APK; .gitignore covers patterns; keystore backed up. |
| SEC-04 | 03-03 | Cache bounds (bytesCache, 40 MB bitmap budget) enforced; no unbounded growth | ✓ SATISFIED | `BytesCache` in both backends; 40 MB bitmap budget with trimming; unit tests pass. |
| SEC-05 | 03-01 | UI-thread I/O in commitEdits moved off main thread | ✓ SATISFIED | `commitEdits` dispatches through `runWrite` worker thread; UI marshalling guarded. |

### Anti-Patterns Found

None.

### Gaps Summary

No gaps. All roadmap success criteria, plan must-haves, and declared requirements (SEC-01..SEC-05) are implemented and verified by passing JVM tests, both-flavor compiles, and both-flavor R8 release builds.

---

_Verified: 2026-11-20T21:10:00Z_
_Verifier: the agent (gsd-verifier)_