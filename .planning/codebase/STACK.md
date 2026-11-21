# Technology Stack

**Analysis Date:** 2026-11-20

## Languages

**Primary:**
- Kotlin 2.0.20 - All application code in `:app` and `:gcap-core` (activities, map engine, shapefile I/O helpers)
- Java 17/21 - Compile/runtime target for the Android and JVM modules

**Secondary:**
- XML - `AndroidManifest.xml`, resources (`res/values/`, drawables, mipmap)
- JSON - Project/layer settings (`mirshp.json`, `project.json`), Gradle version catalog is TOML
- TOML - `gradle/libs.versions.toml` version catalog
- Gradle Kotlin DSL - `build.gradle.kts`, `settings.gradle.kts`

## Runtime

**Environment:**
- Android (minSdk 26 for `standard` flavor, 28 for `bv9800`; targetSdk 34 / 28; compileSdk 34)
- AndroidX with Jetifier disabled (`android.enableJetifier=false`)
- JVM toolchain 17 for `:app`, 21 for `:gcap-core`

**Package Manager:**
- Gradle 8.9 (wrapper `gradle/wrapper/gradle-wrapper.properties`)
- Android Gradle Plugin 8.5.2
- Kotlin Gradle Plugin 2.0.20
- Version catalog: `gradle/libs.versions.toml`
- Lockfile: none (Gradle resolves from `google()` + `mavenCentral()`)

## Frameworks

**Core:**
- AndroidX Core KTX 1.13.1 - Kotlin extensions over Android framework
- AndroidX AppCompat 1.7.0 - Activity/compat baseline
- AndroidX DocumentFile 1.0.1 - SAF tree/file access (`SafMapDir`, `SafStorage`)
- Material Components 1.12.0 - UI theme (`Theme.Material3.Light`)

**Testing:**
- JUnit 4.13.2 - `:app` unit tests (`app/src/test/...`)
- JUnit Jupiter 5.10.2 - `:gcap-core` unit tests (JUnit Platform, `useJUnitPlatform()`)
- JUnit Platform Launcher - test runtime for `:gcap-core`

**Build/Dev:**
- Android Application Plugin - builds the `:app` APKs (two product flavors)
- Kotlin Android Plugin - compiles `:app` Kotlin
- Kotlin JVM Plugin - compiles the pure-JVM `:gcap-core` module

## Key Dependencies

**Critical:**
- `org.json:json` (app 20240303, core 20231013) - Project/layer settings parse + serialize (`LayerStyle`)
- Apache POI `poi-ooxml` 5.2.3 - spreadsheet export helpers carried in `:gcap-core` (ODS/XLSX exporters)
- `androidx.documentfile:documentfile` 1.0.1 - Storage Access Framework tree access for the data folder

**Infrastructure:**
- Android location APIs (`android.location.LocationManager`, `LocationListener`, `GnssStatus`) - GPS fix, satellite count
- Android SAF (`DocumentsContract`, `DocumentFile`) - user-owned data folder, no storage permissions
- Java standard library (`java.io`, `java.net.URI`, `java.text`) - file/encoding helpers

## Configuration

**Environment:**
- No environment variables required at runtime
- `local.properties` holds `sdk.dir` (Android SDK path) - not committed ideally, present here
- Signing credentials are optional Gradle properties (`SHPCAP_KEYSTORE`, `SHPCAP_KEY_ALIAS`, `SHPCAP_STORE_PASSWORD`, `SHPCAP_KEY_PASSWORD`) read from `~/.gradle/gradle.properties`

**Build:**
- `settings.gradle.kts` - module list (`:app`, `:gcap-core`)
- `build.gradle.kts` (root) - plugin aliases only
- `app/build.gradle.kts` - Android config, flavors, signing, deps
- `gcap-core/build.gradle.kts` - JVM toolchain 21, deps, JUnit Platform
- `gradle/libs.versions.toml` - version catalog
- `gradle.properties` - `android.useAndroidX`, `android.enableJetifier`, JVM args
- `app/src/main/assets/mirshp.json` - bundled default project/layer styling

## Platform Requirements

**Development:**
- Linux/macOS/Windows with Android SDK (`/home/mircea/Android/Sdk` here)
- JDK 17 (app) and JDK 21 (gcap-core)
- Gradle 8.9 wrapper (no global install needed)
- Emulator AVD `gcap_test` / `bv9800` for on-device testing

**Production:**
- Android 8.0+ (API 26) for `standard` flavor; Android 9 (API 28) for `bv9800` flavor
- Target device: Blackview BV 5200 Pro (3 GB RAM, field use)
- No network capability (no `INTERNET` permission); works offline
- Requires user-picked SAF tree URI pointing at a `Documents/SHP_CAP` folder

---

*Stack analysis: 2026-11-20*
*Update after major dependency changes*
