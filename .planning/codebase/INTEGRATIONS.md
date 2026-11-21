# External Integrations

**Analysis Date:** 2026-11-20

## APIs & External Services

**None:**
- The app declares no `INTERNET` permission and contains no HTTP/network client code
- No cloud APIs, no backend, no authentication provider
- All functionality is on-device and offline by design

## Data Storage

**Databases:**
- None (no SQL/NoSQL database). Sample/point data lives in shapefiles

**File Storage:**
- User-owned folder via Storage Access Framework (SAF): a persisted tree URI (`DocumentsContract`) pointing at `Documents/SHP_CAP` (or a flat folder containing `.shp` files)
- Internal fallback: app-private directory `filesDir/points` (`InternalStorage`) used when no SAF folder is picked
- Shapefiles and sidecars (`GPS_MAP/`): `.shp`, `.shx`, `.dbf`, `.prj`, `.cpg`, `.shp.xml`, `.apl`
- Project settings: `<name>.json` (default `mirshp.json`) at the data-folder root; bundled default in `app/src/main/assets/mirshp.json`
- Crash log: `crash.log` in `getExternalFilesDir(null)` (app-private external storage)

**Caching:**
- In-memory SAF directory listing cache (`folderChildren` in `SafMapDir`, `childrenCache` in `SafStorage`)
- Raw file byte cache (`bytesCache`) keyed by file name, cleared on write/folder switch
- Map layer render-bitmap cache (40 MB global LRU budget in `MapCanvasView`)

## Authentication & Identity

**Auth Provider:**
- None. No user accounts, no login flow

## Monitoring & Observability

**Error Tracking:**
- None external. In-app crash handler in `CollectorApp`:
  - `Thread.setDefaultUncaughtExceptionHandler` writes the stack trace to `crashFile()` (`crash.log`)
  - One-line summary stored in SharedPreferences under `spc_last_crash`
  - Shown as a dialog on next launch via `MapActivity.showCrashIfAny()`, then cleared

**Logs:**
- Android `Log` (tagged `CollectorApp`, `InternalStorage`, `SafStorage`) to logcat
- Startup logs the SAF folder URI and some layer filenames (accepted, low severity)

## CI/CD & Deployment

**Hosting:**
- None. Distributed as signed APK files copied to `release/` and `archive/`

**CI Pipeline:**
- None detected. Builds are manual via `./gradlew`

**Build/Release:**
- Gradle tasks: `:app:assembleStandardRelease`, `:app:assembleBv9800Release`, `:app:testStandardDebugUnitTest`, `:gcap-core:test`
- Release signing optional via `SHPCAP_*` Gradle properties and `shp-cap-release.keystore`
- APKs archived under `archive/` and `release/`

## Environment Configuration

**Required env vars:**
- None for the app. Build uses `sdk.dir` (in `local.properties`)

**Secrets location:**
- Signing keystore `shp-cap-release.keystore` at project root (present); passwords in `~/.gradle/gradle.properties` (never committed)
- No API keys or tokens anywhere in the codebase

**Persisted app state (SharedPreferences, name `shp_point_cap`):**
- `spc_saf_tree_uri` - persisted SAF tree URI
- `spc_active_project` - active project name (default `mirshp`)
- `spc_last_crash` - one-line crash summary

## Webhooks & Callbacks

**Incoming:**
- None. `MapActivity` is exported only as launcher and reads no intent extras

**Outgoing:**
- None

---

*Integration audit: 2026-11-20*