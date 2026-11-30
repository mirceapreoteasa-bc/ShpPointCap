# Phase 3: Security & Permission Hardening - Research

**Researched:** 2026-11-20
**Domain:** Android SAF grants, atomic writes, R8/backup, bounded caches, UI-thread I/O
**Confidence:** HIGH

<user_constraints>
## User Constraints (from CONTEXT.md)

### Locked Decisions
- **D-01:** Re-pick prompt on revoked grant; detect on launch and prompt user to re-pick. — **Reversibility:** reversible.
- **D-02:** Temp+rename where supported (File backend); SAF rename best-effort with documented fallback. — **Reversibility:** costly — changes write path.
- **D-03:** allowBackup false; field data stays in user-owned storage. R8 enabled with keep rules. — **Reversibility:** reversible.
- **D-04:** Both: bound bytesCache + 40MB bitmap budget; move commitEdits off UI thread. — **Reversibility:** costly — touches MapActivity.

### the agent's Discretion
- Exact keep rules, cache sizes, worker pool sizing left to planner.

### Deferred Ideas (OUT OF SCOPE)
- Full SAF atomic-write implementation (if spike infeasible) — Phase 4.
- None — discussion stayed within phase scope.
</user_constraints>

<phase_requirements>
## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| SEC-01 | SAF grants persist/re-picked correctly; no silent fallback failures | Grant validity detection on launch via `ContentResolver.persistedUriPermissions` + `DocumentFile.exists()` probe; explicit re-pick prompt instead of silent `InternalStorage` fallback; internal fallback retained for Android 11+ (D-01). |
| SEC-02 | R8 enabled with keep rules; allowBackup false or dataExtractionRules set | `isMinifyEnabled=true` + `isShrinkResources=true` + `proguard-android-optimize.txt` + new `proguard-rules.pro`; SAF atomic strategy temp+rename on File backend, best-effort on SAF (D-02). |
| SEC-03 | Keystore and signed APKs removed from repo; .gitignore added | Already gitignored/not tracked (verified via `git ls-files`); remove working-tree artifacts and rotate key if ever shared; document verification. |
| SEC-04 | Cache bounds (bytesCache, 40 MB bitmap budget) enforced; no unbounded growth | Convert `bytesCache` `mutableMapOf` to LRU bounded by total byte budget; 40 MB bitmap budget already present in `MapCanvasView`; autosave `<=0` disables. |
| SEC-05 | UI-thread I/O in commitEdits moved off main thread | Route `commitEdits` through `runWrite()` (worker thread) with UI state updates on `runOnUiThread`; autosave tick invokes worker path. |
</phase_requirements>

## Summary

Phase 3 hardens the already-verified data path. No new user-facing features: it makes SAF grants fail-loud (re-pick prompt instead of silent fallback to internal storage), makes shapefile writes atomic where the storage backend supports rename (File backend fully; SAF best-effort with direct-overwrite fallback), enables R8 with sensible keep rules and disables backup, bounds the in-memory byte caches that currently grow without limit, and moves the one remaining UI-thread write (`commitEdits`) onto a worker.

The 40 MB bitmap budget already exists and works (`MapCanvasView.CACHE_BYTE_BUDGET`); the gap is `SafMapDir.bytesCache` / `FileMapDir.bytesCache`, which are plain `mutableMapOf` with no eviction. The `commitEdits` move is the riskiest change because it touches `MapActivity` lifecycle and edit state; it must preserve the existing `writeBusy` re-entrancy guard and run UI updates (reload editable, dirty flag, toasts) on the main thread.

**Primary recommendation:** Implement in five independent workstreams matching SEC-01..05, keep R8 keep rules minimal (rely on bundled consumer rules for AndroidX/Kotlin; add narrow rules only for reflection entry points if any), and make SAF atomic writes best-effort with re-read validation rather than asserting rename success.

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| SAF grant persistence & revocation detection | API / Backend (Android framework) | — | `ContentResolver.persistedUriPermissions` is the source of truth; app layer only probes and prompts. |
| Atomic file write (temp + rename) | Database / Storage | — | Storage backend owns bytes; rename feasibility is provider-dependent. |
| R8 shrink/obfuscate + backup rules | Build (Gradle/AGP) | — | Compile-time; no runtime component. |
| Byte cache (bytesCache) | API / Backend (storage layer) | — | `SafMapDir`/`FileMapDir` own the cache. |
| Bitmap cache (40 MB) | Browser / Client (view) | — | `MapCanvasView` owns rendering cache. |
| commitEdits off UI thread | API / Backend (worker thread) | Frontend (activity) | Work on worker; UI state/toasts on main thread. |

## Standard Stack

### Core
| Library | Version | Purpose | Why Standard |
|---------|---------|---------|--------------|
| Android Gradle Plugin | 8.5.2 | Build, R8, shrink | Already in use; enables `isMinifyEnabled`. |
| Kotlin | 2.0.20 | Language | Already in use. |
| androidx.documentfile | 1.0.1 | SAF DocumentFile/rename | Already in use; `renameTo` is the rename primitive. |
| org.json (platform) | platform | JSON parse | Already in use; remove explicit `org.json:json` dep (concerns doc). |

### Supporting
| Library | Version | Purpose | When to Use |
|---------|---------|---------|-------------|
| proguard-android-optimize.txt | AGP default | Baseline keep rules + optimizations | Release build only. |

### Alternatives Considered
| Instead of | Could Use | Tradeoff |
|------------|-----------|----------|
| Custom LRU bytesCache | Caffeine/Guava cache | No JVM cache lib needed; a `LinkedHashMap` with access-order + byte budget is ~20 lines and avoids a dependency. |
| Full SAF atomic (temp+rename) | Direct overwrite + re-read validation | SAF rename is provider-dependent; documented fallback avoids asserting unsupported behaviour. |

**Installation:** No new dependencies. R8 is provided by AGP.

**Version verification:** AGP 8.5.2 and Kotlin 2.0.20 verified against `gradle/libs.versions.toml` (read this session). [VERIFIED: gradle/libs.versions.toml]

## Package Legitimacy Audit

No new external packages are introduced in Phase 3. R8/ProGuard is provided by AGP; `androidx.documentfile` is already a declared dependency (verified via `gradle/libs.versions.toml`). SEC-03 requires removing the committed `shp-cap-release.keystore` and signed APKs from the working tree; they are already absent from git history (`git ls-files` returns nothing for `*.keystore`/`*.apk`, and `git ls-tree 409202b` shows none) — only the working-tree files remain and must be deleted/moved.

| Package | Registry | Verdict | Disposition |
|---------|----------|---------|-------------|
| (none new) | — | — | — |

**Packages removed due to [SLOP] verdict:** none.
**Packages flagged as suspicious [SUS]:** none.

## Architecture Patterns

### System Architecture Diagram

```
Launch
  └─ CollectorApp.onCreate()
       ├─ restore safTreeUri from prefs
       ├─ NEW: validateGrant(uri)  ── revoked? ──> show re-pick dialog (Settings)
       │                                          (do NOT silently fall back)
       └─ storage() backend
            ├─ SafStorage (if grant valid)
            └─ InternalStorage (only if no grant ever picked)

Write path (commitEdits / MOB / track)
  └─ runWrite(label) on worker thread
       ├─ atomicWrite(name, bytes)
       │    ├─ File backend: temp file + renameTo + re-read validation
       │    └─ SAF backend: temp createFile + renameTo (best-effort)
       │                      └─ on false: direct overwrite + re-read validation
       ├─ sidecars (writeCrsSidecars, only if missing)
       └─ runOnUiThread: reload editable, dirty=false, toast

Read path (bytesCache)
  └─ SafMapDir/FileMapDir.readFile(name)
       └─ LRU bytesCache (bounded total bytes) -> provider read on miss
```

### Pattern 1: SAF grant validity detection on launch
**What:** On `CollectorApp.onCreate`, if a `safTreeUri` is persisted, verify the grant is still live before using it. Probe via `contentResolver.persistedUriPermissions` (must contain the URI with READ|WRITE) **and** a cheap `DocumentFile.fromTreeUri(...).exists()`/`listFiles()` probe. If either fails, clear the cached grant and surface a re-pick prompt (do not silently fall back to `InternalStorage`).
**When to use:** Every cold start and on return from Settings.
**Example:**
```kotlin
fun hasPersistedGrant(uri: Uri): Boolean {
    val perm = contentResolver.persistedUriPermissions
        .firstOrNull { it.uri == uri }
    if (perm == null || !perm.isReadPermission || !perm.isWritePermission) return false
    return try {
        DocumentFile.fromTreeUri(this, uri)?.exists() == true
    } catch (e: Exception) { false }
}
```
Source: Android docs / persistedUriPermissions pattern. [CITED: developer.android.com/guide/topics/providers/document-provider]

### Pattern 2: Bounded LRU bytesCache
**What:** Replace `mutableMapOf<String, ByteArray>()` with a `LinkedHashMap<String, ByteArray>(..., accessOrder = true)` whose `removeEldestEntry` evicts the least-recently-used entries while total bytes exceed a budget (suggest 64 MB, or make configurable; clear on folder switch already happens via new instance).
**When to use:** Both `SafMapDir` and `FileMapDir`.
**Example:**
```kotlin
private val bytesCache = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean {
        if (eldest == null) return false
        var total = values.sumOf { it.size.toLong() }
        // evict until under budget
        return total > BYTE_BUDGET
    }
}
```
Note: `removeEldestEntry` only removes one entry per put; to enforce a hard cap, loop eviction in `put` or track total bytes. Simpler: override `put` to evict while over budget. Planner decides exact size (discretion).

### Pattern 3: Atomic write helper
**What:** Add `atomicWrite(name, bytes): Boolean` to `MapFileDir` (or a helper) that writes to `<name>.tmp`, validates by re-reading, then renames to `<name>`. File backend uses `java.io.File.renameTo`; SAF uses `DocumentFile.renameTo` (best-effort) and falls back to direct overwrite when rename returns false/throws. Always re-read and compare byte counts after.
**When to use:** All shapefile writes (commitEdits, MOB, track) and project JSON.

### Pattern 4: R8 enable + keep rules
**What:** Set `isMinifyEnabled = true`, `isShrinkResources = true` in release; add `proguard-rules.pro` with `getDefaultProguardFile("proguard-android-optimize.txt")`. Keep rules minimal: rely on bundled consumer rules for AndroidX/Kotlin; add narrow rules for reflection entry points only if R8 breaks a build (verify by running release build + smoke). `allowBackup="false"` in manifest.

### Anti-Patterns to Avoid
- **Silent internal fallback on revoked grant:** Hides permission loss; user thinks data is being saved to their folder. Always prompt re-pick.
- **Asserting SAF rename success:** Provider-dependent; must be best-effort with fallback.
- **Broad `-keep class org.shppointcap.app.** { *; }`: defeats R8; keep narrow.
- **Running commitEdits on UI thread:** ANR risk; move to worker.

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| LRU cache | Custom eviction logic | `LinkedHashMap(accessOrder=true)` | Standard, ~10 lines. |
| Grant validity | Custom try/catch on every read | `persistedUriPermissions` + exists probe on launch | Centralised, once per launch. |
| R8 keep rules | Hand-written exhaustive rules | `proguard-android-optimize.txt` + bundled consumer rules | AndroidX/Kotlin ship their own. |
| Atomic rename on SAF | Assume rename works | Best-effort + re-read validation + direct-overwrite fallback | Provider-dependent. |

**Key insight:** SAF rename is not guaranteed; the safe contract is "write temp, validate, rename if supported, else overwrite + validate", never "rename or fail".

## Common Pitfalls

### Pitfall 1: Silent fallback to InternalStorage on revoked grant
**What goes wrong:** `storage()` catches exception and returns `InternalStorage`, so writes succeed to app-private dir while user thinks they're writing to their SAF folder; data appears "lost".
**How to avoid:** Detect revoked grant on launch, clear cache, show re-pick dialog; only use internal storage when no grant was ever picked.

### Pitfall 2: commitEdits UI state updated from worker thread
**What goes wrong:** `loadEditable()`, `dirty = false`, Toasts touch views from worker → crash or undefined behaviour.
**How to avoid:** Keep all file I/O on worker; marshal `loadEditable()`, `dirty = false`, Toasts to `runOnUiThread`.

### Pitfall 3: R8 breaking reflection-based code
**What goes wrong:** `org.json` reflection or `ShpFormat` field access stripped; release build crashes.
**How to avoid:** Run release build + on-device smoke after enabling R8; add narrow keep rules only for the failing class; verify with `mapping.txt`.

### Pitfall 4: bytesCache eviction removing still-needed large layer
**What goes wrong:** Aggressive cap evicts the 21 MB Delineation layer mid-pan, causing re-reads.
**How to avoid:** Set budget generously (64 MB+) and clear on Close_MAP only; eviction is LRU so active layer stays.

### Pitfall 5: autosave 0/negative busy-loop
**What goes wrong:** `autosaveSeconds = 0` schedules immediate repeats.
**How to avoid:** Coerce `<= 0` to null in `SettingsActivity` parse and `autosaveStart`.

### Pitfall 6: Worker touching destroyed activity
**What goes wrong:** `runWrite`'s final callback runs after destroy.
**How to avoid:** Guard with `isDestroyed`/`isFinishing` in the `runOnUiThread` callback; cancel writes on destroy.

## Code Examples

### R8 enable (app/build.gradle.kts release block)
```kotlin
buildTypes {
    release {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro",
        )
        if (project.hasProperty("SHPCAP_KEYSTORE")) signingConfig = signingConfigs.getByName("release")
    }
}
```

### proguard-rules.pro (minimal)
```proguard
# Keep application entry points (AAPT2 already keeps Activities/Services/Views; listed for clarity)
-keep public class org.shppointcap.app.MapActivity
-keep public class org.shppointcap.app.SettingsActivity
-keep public class org.shppointcap.app.LayerSettingsActivity
-keep public class org.shppointcap.app.CollectorApp

# Keep native methods (JNI) — default file already covers; redundant but harmless
-keepclasseswithmembernames class * { native <methods>; }
```
Rely on bundled consumer keep rules for AndroidX/Kotlin/org.json. Add narrow rules only if a release smoke test fails.

### Atomic write (File backend)
```kotlin
fun atomicWrite(file: java.io.File, bytes: ByteArray): Boolean {
    val tmp = java.io.File(file.parentFile, file.name + ".tmp")
    return try {
        tmp.writeBytes(bytes)
        // re-read validation
        val readBack = tmp.readBytes()
        if (!readBack.contentEquals(bytes)) return false
        if (file.exists() && !file.delete()) return false
        tmp.renameTo(file)
    } catch (e: Exception) { tmp.delete(); false }
}
```

### Grant validity probe
```kotlin
fun CollectorApp.isGrantValid(): Boolean {
    val uri = safTreeUri ?: return false
    val perm = contentResolver.persistedUriPermissions.firstOrNull { it.uri == uri }
    if (perm == null || !perm.isReadPermission || !perm.isWritePermission) return false
    return try { DocumentFile.fromTreeUri(this, uri)?.exists() == true } catch (e: Exception) { false }
}
```

## State of the Art

| Old Approach | Current Approach | When Changed | Impact |
|--------------|------------------|--------------|--------|
| `allowBackup="true"` | `allowBackup="false"` | D-03 | No adb backup of crash log/SAF URI. |
| UI-thread writes in commitEdits | Worker via runWrite | SEC-05 | No ANR on slow storage. |
| Unbounded bytesCache | Bounded LRU | SEC-04 | No OOM on large folders. |

**Deprecated/outdated:**
- `proguard-android.txt` (non-optimizing) — use `proguard-android-optimize.txt`.

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|-------|---------|---------------|
| A1 | SAF `renameTo` is supported by ExternalStorageProvider/MediaDocumentsProvider for same-parent renames | Architecture Patterns (atomic) | If unsupported, fallback to direct overwrite + re-read validation (already specified). |
| A2 | `org.json` platform copy is sufficient at runtime (remove explicit dep) | Standard Stack | If a specific 20240303 feature is used, keep the dep; verify by release build. |
| A3 | No reflection entry points beyond Activities require keep rules | proguard-rules.pro | Release smoke test will reveal; add narrow rules. |
| A4 | 64 MB bytesCache budget is safe on 3 GB phones | Pitfalls | Tune down if OOM; planner decides exact size. |

## Open Questions (RESOLVED)

1. **SAF rename feasibility on the target AVDs** — RESOLVED: treat as unsupported-by-default; Phase 3 uses direct-overwrite + re-read validation for SAF and temp+rename+re-read for the File backend (fallback documented). Full SAF atomic rename is deferred to Phase 4 if provider support is confirmed. Spike (`SafAtomicWriteSmokeTest`) remains a manual verification step.
2. **Exact bytesCache budget and eviction policy** — RESOLVED: 64 MB total-byte budget with LRU eviction (`BytesCache(64L * 1024 * 1024)`); never evicts the single remaining entry even if it alone exceeds budget. Tunable downward if OOM observed on 3 GB phones.
3. **Whether `org.json:json:20240303` can be removed** — RESOLVED: keep the explicit dependency unless the R8 release build (`assembleStandardRelease`) proves the platform copy suffices; verify during Task 2 of plan 03-02 and retain the dependency if any 20240303-specific feature is used.

## Environment Availability

| Dependency | Required By | Available | Version | Fallback |
|------------|------------|-----------|---------|----------|
| Android SDK / AGP | Build | ✓ | 8.5.2 | — |
| JDK | Build | ✓ | 17 | — |
| Emulator (standard/bv9800) | Smoke tests | ✓ | per AVDs | — |
| Persisted SAF grant | SAF spike | ✗ (agent run) | — | Run manually via Settings → Change… |

**Missing dependencies with no fallback:** none blocking.
**Missing dependencies with fallback:** persisted SAF grant (manual step).

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | JUnit 4 (app, `testStandardDebugUnitTest`), JUnit 5 (gcap-core) |
| Config file | none (Gradle defaults) |
| Quick run command | `./gradlew :app:testStandardDebugUnitTest` |
| Full suite command | `./gradlew test` |

### Phase Requirements → Test Map
| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| SEC-01 | Grant validity probe returns false on revoked URI; re-pick prompt shown | unit (pure helper) + on-device smoke | `./gradlew :app:testStandardDebugUnitTest` | ❌ Wave 0 |
| SEC-02 | R8 release build succeeds; atomic write leaves no truncated file | androidTest smoke | `./gradlew :app:connectedStandardDebugAndroidTest --tests "org.shppointcap.app.AtomicWriteSmokeTest"` | ✅ |
| SEC-03 | No keystore/APK tracked in git | manual/git check | `git ls-files | grep -E 'keystore|\.apk'` (expect empty) | ✅ |
| SEC-04 | bytesCache bounded; autosave `<=0` disables | unit (pure helper) | `./gradlew :app:testStandardDebugUnitTest` | ❌ Wave 0 |
| SEC-05 | commitEdits runs on worker; UI updates on main thread | on-device smoke (ANR absence) | manual | ❌ Wave 0 |

### Sampling Rate
- **Per task commit:** `./gradlew :app:testStandardDebugUnitTest`
- **Per wave merge:** `./gradlew test`
- **Phase gate:** Full suite green + release build (`./gradlew :app:assembleStandardRelease`) succeeds before `/gsd-verify-work`.

### Wave 0 Gaps
- [ ] `app/src/test/java/org/shppointcap/app/map/GrantValidityTest.kt` — covers SEC-01 pure helper.
- [ ] `app/src/test/java/org/shppointcap/app/map/BytesCacheBoundTest.kt` — covers SEC-04 LRU eviction.
- [ ] `app/src/test/java/org/shppointcap/app/map/AutosaveCoerceTest.kt` — covers SEC-04 `<=0` → null.
- [ ] `proguard-rules.pro` creation (no test; verified by release build).
- [ ] `SafAtomicWriteSmokeTest` run with a real grant (manual step).

## Security Domain

### Applicable ASVS Categories

| ASVS Category | Applies | Standard Control |
|---------------|---------|------------------|
| V2 Authentication | no | — (no auth) |
| V3 Session Management | no | — |
| V4 Access Control | yes | SAF persisted grants + re-pick on revocation; no silent fallback |
| V5 Input Validation | yes | autosave interval coercion; grant URI validation |
| V6 Cryptography | no | — (no crypto; signing key handled separately) |

### Known Threat Patterns for Android/SAF

| Pattern | STRIDE | Standard Mitigation |
|---------|--------|---------------------|
| Revoked SAF grant → silent fallback to internal storage (data split) | Spoofing/Tampering | Detect on launch, prompt re-pick, clear cache |
| Partial write leaving truncated shapefile | Tampering | Temp+rename + re-read validation (File); best-effort + validation (SAF) |
| Backup extracting SAF URI / crash log | Information Disclosure | `allowBackup="false"` |
| Committed signing key / APKs | Information Disclosure | .gitignore + remove from working tree + rotate if shared |
| Unbounded caches → OOM / data exposure in memory | DoS | Bounded LRU bytesCache + 40 MB bitmap budget |
| UI-thread I/O → ANR / killed mid-write | DoS/Integrity | Move commitEdits to worker via runWrite |

## Sources

### Primary (HIGH confidence)
- `gradle/libs.versions.toml` — AGP/Kotlin/AndroidX versions (read this session).
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml` — current build/manifest (read this session).
- `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt` — bytesCache + MapFileDir (read this session).
- `app/src/main/java/org/shppointcap/app/MapActivity.kt` — commitEdits/runWrite (read this session).
- `app/src/main/java/org/shppointcap/app/CollectorApp.kt` — grant storage (read this session).
- Android Developers: DocumentFile.renameTo, persistedUriPermissions, R8 keep rules (web search, 2026).

### Secondary (MEDIUM confidence)
- Phase 1 summaries (atomic write spike findings) — `.planning/phases/01-verification-foundation/01-05-SUMMARY.md`.

### Tertiary (LOW confidence)
- Provider-specific SAF rename support (assumed supported on ExternalStorageProvider; not exercised in agent run).

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH — versions verified against gradle files.
- Architecture: HIGH — code read this session; SAF rename caveat flagged as assumption.
- Pitfalls: HIGH — derived from CONCERNS.md + code.

**Research date:** 2026-11-20
**Valid until:** 2026-12-20 (30 days for stable Android tooling)
