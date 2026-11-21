# Technology Stack (Additions)

**Project:** Forest Point Collector (ShpPointCap)
**Researched:** 2026-11-20
**Confidence:** HIGH (testing/security) · MEDIUM (raster, pending format decision)

> Scope note: This document covers only what must be **added** for the next milestones — data-integrity verification, security/permission hardening, and the later raster capability. It does **not** re-research the existing system (Kotlin 2.0.20, AGP 8.5.2, Gradle 8.9, AndroidX Core/AppCompat/DocumentFile/Material, SAF, two-module `:app`/`:gcap-core` split), which stays as-is. Every version below was verified against Maven Central / AndroidX release notes, not training data.

## Recommended Stack (Additions)

### Data-Integrity Verification

| Library | Version | Purpose | Why |
|---------|---------|---------|-----|
| `androidx.test:core` (+ `-ktx`) | 1.7.0 (Jul 2025) | Activity/Application context, `ApplicationProvider` for on-device tests | Stable; minSdk 21; pairs with runner 1.7.0 |
| `androidx.test:runner` | 1.7.0 | `AndroidJUnitRunner` for instrumented tests | Same release train as core/rules |
| `androidx.test:rules` | 1.7.0 | `ActivityScenarioRule`, `ServiceTestRule`, `GrantPermissionRule` | Replaces hand-rolled setup/teardown |
| `androidx.test.ext:junit` (+ `-ktx`) | 1.3.0 | `AndroidJUnit4` runner | Current stable; works on Robolectric and device |
| `androidx.test.ext:truth` | 1.7.0 | Fluent assertions (`assertThat(...)`) for collections/bytes | Cleaner than JUnit asserts for round-trip checks |
| `org.robolectric:robolectric` | 4.13 (Jul 2024) | Runs Android-dependent unit tests on the JVM (no emulator) | Last Robolectric whose AGP (8.5.0) matches this project's AGP 8.5.2; supports SDK 21–34, covering targetSdk 34. See compat note below |
| `net.jqwik:jqwik` | 1.9.3 (Jun 2025) | Property-based testing of shapefile round-trips | Pure JVM; runs on JUnit Platform alongside JUnit Jupiter. **1.9.3 chosen deliberately over 1.10.x**: 1.10 requires JUnit Platform ≥1.14.4 and Java ≥21 and ships an anti-AI usage clause; 1.9.3 is Java-17 friendly and clause-free |
| `org.junit.jupiter:junit-jupiter` | 5.10.2 (already in `:gcap-core`) | Unit tests in `:gcap-core` | Keep; jqwik needs JUnit Platform 1.x which 5.10.2 provides |

### Security / Permission Hardening

| Technology | Version | Purpose | Why |
|------------|---------|---------|-----|
| Android Keystore (platform API) | API 26+ (no dependency) | Key storage for any secret that must not leave the device | **Do not add `androidx.security:security-crypto`**: deprecated at 1.1.0 (Jul 2025); Google now directs teams to platform Keystore directly. This app has no tokens/secrets to encrypt anyway — the only app-private data is the SAF tree URI and `crash.log` |
| R8 / ProGuard (AGP built-in) | AGP 8.5.2 | Code shrinking + obfuscation for release APKs | Currently `isMinifyEnabled = false`. Enable with `proguard-android-optimize.txt` + a small `proguard-rules.pro`. No new dependency |
| Backup rules XML (`res/xml/`) | platform | Exclude app-private data from Auto Backup / D2D transfer | `allowBackup="true"` is currently set; either flip to `false` (recommended for this app) or add `dataExtractionRules`/`fullBackupContent` excluding `sharedpref`/`crash.log` |
| `.gitignore` (new file) | — | Stop committing `*.keystore`, `local.properties`, `release/`, `archive/` | `shp-cap-release.keystore` is currently in the repo root with no ignore file (CONCERNS.md) |

### Raster Capability (later phase)

| Library | Version | Purpose | Why |
|---------|---------|---------|-----|
| `mil.nga:tiff` | 3.0.0 (Maven Central) | Pure-Java GeoTIFF read/write, Android-targeted, MIT license | Designed specifically for Android; reads TIFF/GeoTIFF IFDs and rasters into arrays without JNI/GDAL. No network, no native libs — fits the offline, no-INTERNET constraint |
| `mil.nga.geopackage:geopackage-android` | 6.7.5 (Oct 2025) | Alternative raster container (tile pyramids) if GeoTIFF proves too heavy | NGA GeoPackage SDK, maintenance mode but stable; MIT. Only if the team chooses GeoPackage over raw GeoTIFF for raster storage |
| In-house Canvas raster layer | — (no lib) | Draw decoded raster into `MapCanvasView` with the existing UTM/Albers transform | Reuses `Utm`/`Albers` and the existing render cache. Avoids MapLibre/OSMDroid/Google Maps (network-oriented, heavy, violate offline-first) |

### Development Tools

| Tool | Purpose | Notes |
|------|---------|-------|
| Android Studio (current) | IDE + emulator AVDs (`gcap_test`, `bv9800`) | Keep; required for instrumented SAF tests |
| `./gradlew` wrapper (Gradle 8.9) | Builds both flavors | Keep |
| Android Test Orchestrator | `androidTestUtil "androidx.test:orchestrator:1.6.1"` | Isolates instrumented tests; prevents state bleed between SAF-grant tests |
| JaCoCo (AGP built-in) | Coverage for `:gcap-core` round-trip tests | Enable via `jacoco` plugin; no new dependency |

## Installation (Gradle additions)

`app/build.gradle.kts` — verification + security:
```kotlin
android {
    testOptions { unitTests { isIncludeAndroidResources = true } }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}
dependencies {
    // Verification (local JVM)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    // Verification (instrumented / on-device)
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation("androidx.test.ext:truth:1.7.0")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
}
```

`gcap-core/build.gradle.kts` — property-based round-trip tests:
```kotlin
dependencies {
    testImplementation("net.jqwik:jqwik:1.9.3")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
}
tasks.test {
    useJUnitPlatform { includeEngines("jqwik", "junit-jupiter") }
}
```

`app/build.gradle.kts` — raster (later phase, separate module/gradle config):
```kotlin
dependencies {
    implementation("mil.nga:tiff:3.0.0")   // GeoTIFF decode
    // OR, if choosing GeoPackage tiles instead:
    // implementation("mil.nga.geopackage:geopackage-android:6.7.5")
}
```

## Alternatives Considered

| Recommended | Alternative | When to Use Alternative |
|-------------|-------------|-------------------------|
| Robolectric 4.13 (AGP 8.5-compatible) | Robolectric 4.16/4.17 | Only after bumping AGP to 8.12+/9.x and JDK to 21; unlocks SDK 36 support and native graphics. Worth it if the team also upgrades AGP for other reasons |
| jqwik 1.9.3 | jqwik 1.10.x / Kotest property testing | 1.10.x needs Java 21 + JUnit Platform 1.14.4 (not available on this AGP); Kotest is Kotlin-native but heavier and pulls a different test engine. Stay on 1.9.3 unless AGP is bumped |
| Android Keystore (platform) | `androidx.security:security-crypto` 1.1.0 | Don't — it's deprecated and would add a dead dependency. If encrypted prefs are ever needed, use Tink + DataStore (see KINTO migration pattern) |
| `mil.nga:tiff` 3.0.0 | GeoTools `gt-geotiff` / GDAL JNI / ArcGIS Runtime | GeoTools is a full GIS stack (huge, Android-hostile); GDAL JNI needs native libs and breaks offline packaging; ArcGIS Runtime is commercial and network-licensed. tiff-java is the only dependency-free, Android-first option |
| `allowBackup="false"` | Backup rules excluding app-private data | If the team wants settings/project.json to survive reinstall, keep `allowBackup="true"` and add `dataExtractionRules` excluding `sharedpref` (crash.log) + `no-backup` for shapefiles (which live in user storage anyway) |
| R8 full mode (default since AGP 8.0) | `-dontoptimize`/compat mode | Only temporarily while bringing up keep rules; remove before release |

## What NOT to Use

| Avoid | Why | Use Instead |
|-------|-----|-------------|
| `androidx.security:security-crypto` | Deprecated at 1.1.0 (Jul 2025); all APIs deprecated; no further releases | Platform `AndroidKeyStore` directly, or Tink + DataStore if encrypted prefs are needed |
| MapLibre / OSMDroid / Google Maps SDK | Network-oriented, heavy, violate the no-INTERNET constraint; overkill for a single raster overlay | In-house Canvas bitmap draw with the existing `Utm`/`Albers` transform |
| GeoTools (`org.geotools:gt-geotiff`) | Full GIS stack with AWT/Swing deps; not Android-compatible without major surgery | `mil.nga:tiff` 3.0.0 |
| GDAL via JNI (`gdal-android`) | Native libraries, ABI packaging, large APK, complicates offline distribution | `mil.nga:tiff` 3.0.0 (pure Java) |
| `org.json:json` as a second copy in `:app` | Version skew with the platform copy (CONCERNS.md) | Rely on the platform `org.json` in `:app`; keep the explicit dependency only in `:gcap-core` JVM tests |
| Apache POI in `:app` | Already confined to `:gcap-core`; leaking it into the app module bloats the APK | Keep POI in `:gcap-core` only |
| committed release keystore / signed APKs in VCS | Signing key + stale artifacts exposed (CONCERNS.md) | Move keystore out of repo, add `.gitignore`, publish APKs via a release channel |

## Stack Patterns by Variant

**If running tests on the JVM (fast, no emulator):**
- Use Robolectric 4.13 + AndroidX Test core 1.7.0 with `isIncludeAndroidResources = true`.
- Because Robolectric 4.13's AGP (8.5.0) matches this project's AGP 8.5.2; no toolchain bump needed.

**If bumping AGP to 8.12+ / JDK 21:**
- Move to Robolectric 4.16+ and jqwik 1.10.x; re-run the full test suite (R8 keep rules and minSdk-24 removal in androidx.test 1.8 may affect the bv9800 flavor).

**If the raster phase chooses GeoTIFF:**
- Use `mil.nga:tiff` 3.0.0; enforce an 8-bit, ≤50 MB, tiled/striped TIFF limit; decode off the UI thread with the existing `shapeLoader`-style executor; cache decoded bitmaps in the existing 40 MB LRU budget.

**If the raster phase chooses GeoPackage tiles:**
- Use `mil.nga.geopackage:geopackage-android` 6.7.5; treat it as a tile pyramid layer in `MapCanvasView`, not a vector layer.

## Version Compatibility

| Package A | Compatible With | Notes |
|-----------|-----------------|-------|
| AGP 8.5.2 | Robolectric 4.13 (AGP 8.5.0) | Robolectric 4.14+ requires AGP 8.7.1+; 4.16+ requires AGP 8.12+ |
| Kotlin 2.0.20 | jqwik 1.9.3 | jqwik 1.10.x requires Kotlin 2.3.x / JUnit Platform 1.14.4 — do not mix |
| minSdk 26 (standard) / 28 (bv9800) | androidx.test 1.7.0 (minSdk 21) | androidx.test 1.8.x bumps minSdk to 24 — would break the bv9800 (API 28) only if combined with other 1.8 deps; keep 1.7.0 for consistency |
| `mil.nga:tiff` 3.0.0 | Android API 21+ (pure Java) | No native libs; works on both flavors; LZW/deflate compression supported; 16-bit/float rasters need custom rendering |
| JUnit Jupiter 5.10.2 | jqwik 1.9.3 (JUnit Platform 1.x) | Do not upgrade Jupiter to 5.14+ without checking jqwik's platform requirement |

## Sources

- AndroidX Test release notes (developer.android.com/jetpack/androidx/releases/test) — versions 1.7.0 stable (Jul 30, 2025), 1.8.0-alpha; ext.truth 1.7.0; orchestrator 1.6.1 — HIGH
- Robolectric releases (github.com/robolectric/robolectric) + compatibility table (robolectric.org/compatibility_table) — 4.13 AGP 8.5.0, 4.16 AGP 8.12.0 — HIGH
- jqwik (jqwik.net, mvnrepository.com) — 1.9.3 (Jun 2025), 1.10.2 latest; maintenance mode; anti-AI clause from 1.10 — HIGH
- AndroidX Security (developer.android.com/jetpack/androidx/releases/security) — security-crypto 1.1.0 deprecated Jul 30, 2025 — HIGH
- Android backup rules (developer.android.com/guide/topics/data/autobackup, identity/data/autobackup) — allowBackup / fullBackupContent / dataExtractionRules — HIGH
- R8 keep rules (developer.android.com/blog/posts/configure-and-troubleshoot-r8-keep-rules, Nov 18, 2025) — proguard-android-optimize.txt, isMinifyEnabled/isShrinkResources — HIGH
- NGA tiff-java (github.com/ngageoint/tiff-java, Maven Central mil.nga:tiff 3.0.0) — MIT, Android-targeted — MEDIUM (maintenance, issue list shows OOM on large files)
- NGA geopackage-android (libraries.io, 6.7.5, Oct 2025) — maintenance mode — MEDIUM
- OWASP MASTG-TEST-0262 (backup configs) — allowBackup/dataExtractionRules expectations — HIGH

---
*Stack research for: Android offline-first shapefile point collection — verification, security hardening, raster*
*Researched: 2026-11-20*
EOF
echo done