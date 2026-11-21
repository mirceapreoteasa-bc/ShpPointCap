# Coding Conventions

**Analysis Date:** 2026-11-20

## Naming Patterns

**Files:**
- One primary declaration per file, named after it in PascalCase: `LayerStyle.kt`, `MapCanvasView.kt`, `Utm.kt`
- Activities: `*Activity.kt` (`MapActivity.kt`, `SettingsActivity.kt`, `LayerSettingsActivity.kt`)
- Storage/backends: `*Storage.kt`, `*MapDir.kt` (`GCapStorage.kt`, `SafMapDir.kt`)
- Tests: `*Test.kt` (`UtmCrsTest.kt`, `LayerStyleTest.kt`)
- Nested helpers may live in the parent file (e.g. `Albers` nested in `Utm.kt`; `MapLayer` nested in `MapCanvasView.kt`)

**Functions:**
- camelCase, verb-led: `colorOf`, `borderOf`, `pointSymbolOf`, `cleanLayerName`, `decodePrj`, `wgs84ToUtm`
- Boolean predicates: `isShp`, `isSidecar`, `visible`
- Pure helpers often top-level on an `object` (e.g. `LayerStyle.colorOf(...)`, `Utm.wgs84ToUtm(...)`)
- Test functions: camelCase (`exactMatchWinsOverPrefix`) or backtick-quoted readable names (`end to end xlsx and shp export to tmp e2e`)

**Variables:**
- camelCase for locals/properties: `activeProject`, `workBusy`, `layerLoader`
- Private backing fields prefixed with underscore: `private var _visible`, `private var _shapes`
- Constants: `UPPER_SNAKE_CASE` on `const val` inside `object`/`companion object` — `WGS84_A`, `K0`, `FALSE_E`, `EDITABLE_DEFAULT`, `ASSUMED_ZONE`, `CACHE_BYTE_BUDGET`, `TYPE_POINT`
- Mutable session state on activities uses camelCase `var` (`layers`, `trackPts`, `editBuffer`)

**Types:**
- Classes/objects/enums: PascalCase — `LayerStyle`, `MapCanvasView`, `LayerSpec`, `MatchResult`, `Crs`
- Data classes: PascalCase with `data class` — `LayerSpec`, `Entry`, `MatchResult`, `Shape`, `ShpInfo`, `DbfField`, `LayerCrs`
- Enums: PascalCase type, UPPER_SNAKE values — `enum class Kind { LINE, POINT, POLYGON }`, `PointSymbol.TRIANGLE`
- Sealed hierarchies used for edit/undo ops (`EditPoint`, `UndoOp`) — sealed class with subclasses
- Nullable types written with `?`: `Float?`, `String?`, `Int?`

**Packages:**
- All lowercase, dot-separated: `org.shppointcap.app`, `org.shppointcap.app.map`, `org.gcap.core`

## Code Style

**Formatting:**
- 4-space indentation, no tabs
- Braces on the same line as the declaration (`class Foo {`, `fun bar() {`)
- Trailing commas in multi-line parameter lists and call arguments (Kotlin default style observed)
- Line wrapping at ~120–140 chars; long expressions broken one argument per line
- Blank line between members; `// ---- section ----` banner comments to delimit regions inside large objects
- No `.editorconfig`, no auto-formatter configured; style is hand-maintained

**Linting:**
- No lint/static-analysis tooling configured (no ktlint, detekt, or Android Lint custom rules in `build.gradle.kts`)
- `isMinifyEnabled = false` (no ProGuard/R8 obfuscation)
- Compiler warnings are not treated as errors

**Import Organization:**
- Grouped, in this order, with blank lines between groups:
  1. `android.*` / `androidx.*`
  2. Third-party (`org.json`, `org.gcap`, `org.apache.poi`)
  3. Project-internal (`org.shppointcap.app.*`, `org.shppointcap.app.map.*`)
  4. `java.*` / `javax.*` / `kotlin.*`
- Alphabetical within each group
- Prefer fully-qualified names only when needed to avoid a name clash (e.g. `org.shppointcap.app.map.Utm.Crs` inside `MapCanvasView`); otherwise import at top
- Wildcard imports used sparingly for assertion helpers (`import org.junit.jupiter.api.Assertions.*`)

## Import Organization

(See Code Style → Import Organization above.)

## Error Handling

**Strategy:** Defensive parsing — every I/O and provider call is wrapped in `try/catch`; a bad layer degrades to a warning instead of crashing the app.

**Patterns:**
- Expression-form try for fallback values:
  ```kotlin
  val bytes = try { mapDir.readHeader(f, 100) } catch (e: Exception) { null } ?: continue
  ```
- Block-form try around whole operations, with `catch (e: Exception)` and a `Log`/Toast:
  ```kotlin
  try { ... } catch (e: Exception) {
      android.util.Log.e("Load", "failed loading ${layer.file}", e)
  }
  ```
- `OutOfMemoryError` caught separately where large allocations occur (shapefile parser)
- Non-finite / NaN coordinates dropped during parsing rather than propagated
- File counts and record lengths validated against the declared record size before allocation (`ShpParserFuzzTest` documents the contract)
- Crash handler in `CollectorApp` records the stack trace to `crash.log` plus a one-line summary shown on next launch
- Toasts inform the user of skipped layers ("Skipped (not UTM Zone 10N)")
- Functions return `null`/`false`/empty collections on failure rather than throwing; callers check and degrade
- `reconcile(...)` returns `null` to mean "nothing changed, do not write"

## Logging

**Framework:** `android.util.Log` (no Timber/SLF4J). Tagged calls: `Log.i("GPS", ...)`, `Log.e("Load", ..., e)`, `Log.w("InternalStorage", ...)`.

**Patterns:**
- Tags are short subsystem names: `"GPS"`, `"Load"`, `"Write"`, `"Perf"`, `"Track"`, `"ForestNav"`, `"CollectorApp"`, `"InternalStorage"`
- Fully-qualified `android.util.Log.i(...)` is also used inline in `MapActivity` instead of importing
- Log levels: `i` for lifecycle/provider state, `w` for recoverable fallbacks, `e` for failures with the exception
- Startup logs the SAF tree URI, active project, and layer filenames for field debugging
- No logging in the pure-JVM `:gcap-core` module (it has no Android dependency)

## Comments

**When to Comment:**
- KDoc `/** ... */` on every public class/object and most public functions, explaining purpose and (for complex ones) threading/contract notes
- Inline `//` for non-obvious math, file-format quirks, and workarounds (e.g. "Z variants share the XY section layout")
- `// ---- section name ----` banners inside large objects to delimit regions
- Comments explain *why*, not *what*; obvious code is left uncommented

**JSDoc/TSDoc:**
- Kotlin KDoc (`/** ... */`) used; `@param`/`@return` tags are rare — prose descriptions preferred
- `@JvmOverloads` used on constructors that need Java interop (e.g. `MapCanvasView`)
- `@SuppressLint` used where Android Lint would otherwise flag intentional patterns
- `@Deprecated` with a note on platform-callback overrides required on older APIs (`onStatusChanged`)

## Function Design

**Size:** Large orchestration functions are accepted in activities (e.g. `MapActivity.startMapFlow`, `saveEdits`); pure helpers are kept small and single-purpose. No enforced max length.

**Parameters:**
- Prefer named arguments at call sites for data classes with many fields (`LayerStyle.LayerSpec(name = "roads", visible = false, ...)`)
- Default parameter values used extensively in data classes (`visible: Boolean = true`)
- Trailing-lambda style not heavily used; callbacks are usually anonymous `object : ...` implementations

**Return Values:**
- Nullable returns signal "not found / failed" (`LayerSpec?`, `MatchResult?`, `String?`)
- Boolean returns signal success of an I/O operation (`writeBytes(...) : Boolean`)
- Collections are never null; empty list is the "none" sentinel
- `Unit` (implicit) for fire-and-forget side effects

## Module Design

**Exports:**
- `object` singletons for stateless engines: `LayerStyle`, `Utm`, `Albers`, `LayerImport`, `ShpFormat`, `ShpAuxiliaryExporter`
- `class` for stateful Android components: `MapCanvasView`, `MapActivity`, `CollectorApp`
- `data class` for value types; mutable `var` only where needed (canvas layer state)
- `companion object` for factory/constant groups inside a class (e.g. `CollectorApp.Companion.sanitizeProjectName`)

**Barrel Files:** Not used. Each file declares its own package members; consumers import the concrete type.

**Visibility:** Default is `public`. `private` used for backing fields and internal helpers; `internal` is not used. Constants that are implementation details are `private val`.

**Threading conventions (cross-cutting):**
- UI thread never does file I/O
- Named executors: `layerLoader` (1 thread), `shapeLoader` (2 threads), worker thread for writes via `runWrite()`
- `writeBusy` guard prevents re-entrant writes; `runOnUiThread` for UI updates from workers
- `@Volatile` not observed; synchronization is via single-thread executors and flags

---

*Convention analysis: 2026-11-20*
*Update when patterns change*
