---
phase: "6"
slug: "raster-basemap-overlay"
status: draft
nyquist_compliant: true
wave_0_complete: false
created: "2026-11-20"
---

# Phase 6 — Validation Strategy

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | JUnit 4 (`:app`), JUnit 5 (`:gcap-core`) |
| **Quick run command** | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` |

## Sampling Rate

- **After every task commit:** Run `./gradlew :app:testStandardDebugUnitTest :gcap-core:test`

## Per-Task Verification Map

| Task ID | Plan | Wave | Requirement | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|-----------|-------------------|-------------|--------|
| 6-01-01 | 01 | 1 | RB-01..04 | unit | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` | ✅ | ⬜ pending |

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Raster renders on canvas | RB-01 | Visual | Load MBTiles; verify bottom layer visible |

## Validation Sign-Off

- [x] All tasks have `<automated>` verify
- [x] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
