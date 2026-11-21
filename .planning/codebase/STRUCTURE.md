# Codebase Structure

**Analysis Date:** 2026-11-20

## Directory Layout

```
ShpPointCap/
├── app/                          # Android application module
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/mirshp.json
│       │   ├── java/org/shppointcap/app/        # Activities + storage
│       │   │   └── map/                         # Canvas, styling, projection, I/O
│       │   └── res/                             # strings, themes, drawables, mipmap
│       └── test/java/org/shppointcap/app/map/   # JVM unit tests for app module
├── gcap-core/                    # Pure JVM shapefile library module
│   ├── build.gradle.kts
│   └── src/
│       ├── main/kotlin/org/gcap/core/           # ShpFormat, exporters, calc, models
│       ├── main/resources/org/gcap/              # code tables, headers
│       └── test/kotlin/org/gcap/core/            # JUnit 5 tests
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── docs/                         # BAF_CAP_LESSONS.md, PROJECT_SCAN_TODO.md
├── archive/                      # older APK builds
├── release/                      # current release APKs
├── .planning/codebase/           # this folder
├── build.gradle.kts              # root plugin aliases
├── settings.gradle.kts
├── gradle.properties
├── local.properties
├── DESIGN_REQUIREMENTS.md
├── AGENTS.md
└── README.md (if present)
```

## Directory Purposes

**`app/`:**
- Purpose: Android application module (UI, activities, storage backends, map engine)
- Contains: Kotlin sources, manifest, resources, assets, unit tests
- Key files: `MapActivity.kt`, `CollectorApp.kt`, `map/MapCanvasView.kt`

**`app/src/main/java/org/shppointcap/app/`:**
- Purpose: Activities and application class
- Contains: `CollectorApp.kt`, `MapActivity.kt`, `SettingsActivity.kt`, `LayerSettingsActivity.kt`, `GCapStorage.kt` (backends), `UiKit.kt`
- Key files: `MapActivity.kt` (main screen), `CollectorApp.kt` (global state)

**`app/src/main/java/org/shppointcap/app/map/`:**
- Purpose: Map rendering, styling, projection, file access, import helpers
- Contains: `MapCanvasView.kt`, `LayerStyle.kt`, `Utm.kt`, `SafMapDir.kt`, `LayerImport.kt`, `Albers` (in `Utm.kt`)
- Key files: `LayerStyle.kt` (project model), `Utm.kt` (projection + CRS), `SafMapDir.kt` (SAF file access)

**`app/src/main/res/`:**
- Purpose: Android resources (theme, strings, icons)
- Contains: `values/strings.xml`, `values/themes.xml`, drawables, mipmap
- Key files: `themes.xml` (Material3.Light)

**`app/src/main/assets/`:**
- Purpose: Bundled default project file
- Contains: `mirshp.json`
- Generated: No; Committed: Yes

**`app/src/test/java/org/shppointcap/app/map/`:**
- Purpose: JVM unit tests for app module (projection, CRS, styling, import, reconcile)
- Contains: `UtmCrsTest.kt`, `AlbersTest.kt`, `LayerStyleTest.kt`, `LayerImportTest.kt`, `ProjectReconcileTest.kt`, `LayerStyleTest.kt`

**`gcap-core/src/main/kotlin/org/gcap/core/`:**
- Purpose: Pure JVM shapefile library + legacy forestry helpers
- Contains: `ShpFormat.kt`, `ShpAuxiliaryExporter.kt`, `GCapStorage.kt`, plus unused forestry modules (GcapCalc, SpeciesSiteIdx, exporters, etc.)
- Key files: `ShpFormat.kt` (shapefile I/O), `ShpAuxiliaryExporter.kt` (sidecars)

**`gcap-core/src/main/resources/org/gcap/`:**
- Purpose: Code tables and header templates used by forestry helpers
- Contains: `he_codes.txt`, `spm_codes.txt`, `species_130.txt`, `header_*.txt`, `nv_codes.txt`, `se_codes.txt`

**`gcap-core/src/test/kotlin/org/gcap/core/`:**
- Purpose: JUnit 5 tests for shapefile parsing, fuzz, round-trips
- Contains: `ShpParserFuzzTest.kt`, `ShpReaderTypesTest.kt`, `ShpPolylineTest.kt`, `DatRoundTripTest.kt`, etc.

**`docs/`:**
- Purpose: Design notes and lessons
- Contains: `BAF_CAP_LESSONS.md`, `PROJECT_SCAN_TODO.md`

**`archive/`, `release/`:**
- Purpose: Built APK artifacts (archived vs current)
- Generated: Yes; Committed: mixed (release APKs present)

## Key File Locations

**Entry Points:**
- `app/src/main/java/org/shppointcap/app/CollectorApp.kt`: Application onCreate, global state
- `app/src/main/java/org/shppointcap/app/MapActivity.kt`: Launcher activity, main screen
- `app/src/main/AndroidManifest.xml`: Permissions, activities, configChanges

**Configuration:**
- `settings.gradle.kts`: module list
- `build.gradle.kts` (root): plugin aliases
- `app/build.gradle.kts`: Android config, flavors (standard/bv9800), signing
- `gcap-core/build.gradle.kts`: JVM toolchain 21, deps
- `gradle/libs.versions.toml`: version catalog
- `gradle.properties`: AndroidX/Jetifier/JVM args
- `local.properties`: SDK path
- `app/src/main/assets/mirshp.json`: default project model

**Core Logic:**
- `app/src/main/java/org/shppointcap/app/map/MapCanvasView.kt`: rendering + cache
- `app/src/main/java/org/shppointcap/app/map/LayerStyle.kt`: project model + matching
- `app/src/main/java/org/shppointcap/app/map/Utm.kt`: projection + CRS
- `app/src/main/java/org/shppointcap/app/map/SafMapDir.kt`: SAF file access
- `app/src/main/java/org/shppointcap/app/GCapStorage.kt`: storage backends
- `gcap-core/src/main/kotlin/org/gcap/core/ShpFormat.kt`: shapefile I/O
- `gcap-core/src/main/kotlin/org/gcap/core/ShpAuxiliaryExporter.kt`: sidecars

**Testing:**
- `app/src/test/java/org/shppointcap/app/map/`: app JVM tests
- `gcap-core/src/test/kotlin/org/gcap/core/`: core JVM tests

## Naming Conventions

**Files:**
- Activities: `*Activity.kt` (PascalCase) — `MapActivity.kt`, `SettingsActivity.kt`
- Objects/singletons: PascalCase — `Utm`, `Albers`, `LayerStyle`, `LayerImport`
- Storage backends: `*Storage.kt`, `*MapDir.kt`
- Tests: `*Test.kt` (PascalCase) — `UtmCrsTest.kt`

**Directories:**
- Packages: lowercase, dot-separated — `org.shppointcap.app`, `org.shppointcap.app.map`, `org.gcap.core`
- Resource dirs: Android conventions (`res/values`, `res/drawable`, `res/mipmap-*`)

**Code:**
- Classes/objects: PascalCase
- Functions/properties: camelCase
- Constants: UPPER_SNAKE_CASE (e.g., `EDITABLE_DEFAULT`, `ASSUMED_ZONE`, `CACHE_BYTE_BUDGET`)
- Enum values: UPPER_SNAKE_CASE
- Shapefile stems: lowercase (enforced by `LayerImport.cleanLayerName` and field convention)

## Where to Add New Code

**New Feature (map-related):**
- Primary code: `app/src/main/java/org/shppointcap/app/MapActivity.kt` (orchestration) + relevant `map/` helper
- UI styling: `app/src/main/java/org/shppointcap/app/UiKit.kt`
- Tests: `app/src/test/java/org/shppointcap/app/map/`

**New Component/Module:**
- Implementation: `app/src/main/java/org/shppointcap/app/` (Android) or `app/src/main/java/org/shppointcap/app/map/` (map-specific)
- Shared/pure-JVM logic: `gcap-core/src/main/kotlin/org/gcap/core/`

**New Storage Backend:**
- Implement `GCapStorage` (app) / `MapFileDir` in `app/src/main/java/org/shppointcap/app/GCapStorage.kt` or `map/SafMapDir.kt`

**New Projection/CRS:**
- Add to `app/src/main/java/org/shppointcap/app/map/Utm.kt` (`Crs`, `classify`, helpers)

**New Unit Test:**
- App module: `app/src/test/java/org/shppointcap/app/map/*Test.kt` (JUnit 4)
- Core module: `gcap-core/src/test/kotlin/org/gcap/core/*Test.kt` (JUnit 5)

**New Resource/Asset:**
- Strings/themes: `app/src/main/res/values/`
- Bundled data: `app/src/main/assets/`

## Special Directories

**`app/src/main/assets/`:**
- Purpose: Bundled default project JSON
- Generated: No
- Committed: Yes

**`app/src/main/res/`:**
- Purpose: Android resources
- Generated: No
- Committed: Yes

**`.gradle/`, `.kotlin/`:**
- Purpose: Gradle/Kotlin build caches
- Generated: Yes
- Committed: No (build artifacts)

**`archive/`, `release/`:**
- Purpose: Built APK artifacts
- Generated: Yes
- Committed: Mixed (release APKs tracked)

**`graphify-out/`:**
- Purpose: Knowledge graph output
- Generated: Yes
- Committed: Yes (present)

**`gcap-core/src/main/resources/org/gcap/`:**
- Purpose: Forestry code tables/headers (legacy, partially unused)
- Generated: No
- Committed: Yes

---

*Structure analysis: 2026-11-20*
