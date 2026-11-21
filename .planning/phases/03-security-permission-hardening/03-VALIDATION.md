---
phase: "3"
slug: "security-permission-hardening"
status: draft
nyquist_compliant: true
wave_0_complete: true
created: "2026-11-20"
---

# Phase 3 — Validation Strategy

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | JUnit 4 (`:app`), JUnit 5 (`:gcap-core`) |
| **Quick run command** | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` |
| **Full suite command** | `./gradlew test` |

## Sampling Rate

- **After every task commit:** Run `./gradlew :app:testStandardDebugUnitTest :gcap-core:test`

## Per-Task Verification Map

| Task ID | Plan | Wave | Requirement | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|-----------|-------------------|-------------|--------|
| 3-01-01 | 01 | 1 | SEC-01..05 | unit | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` | ✅ | ⬜ pending |

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| SAF re-pick prompt | SEC-01 | UI | Revoke grant, relaunch, verify prompt |
| R8 release build | SEC-03 | Build | `./gradlew :app:assembleStandardRelease` |

## Validation Sign-Off

- [x] All tasks have `<automated>` verify
- [x] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
