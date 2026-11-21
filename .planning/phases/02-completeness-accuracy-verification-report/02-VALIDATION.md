---
phase: "2"
slug: "completeness-accuracy-verification-report"
status: draft
nyquist_compliant: true
wave_0_complete: true
created: "2026-11-20"
---

# Phase 2 — Validation Strategy

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | JUnit 4 (`:app`) |
| **Quick run command** | `./gradlew :app:testStandardDebugUnitTest` |
| **Full suite command** | `./gradlew test` |
| **Estimated runtime** | ~30 seconds |

## Sampling Rate

- **After every task commit:** Run `./gradlew :app:testStandardDebugUnitTest`
- **Before `/gsd-verify-work`:** Full suite must be green

## Per-Task Verification Map

| Task ID | Plan | Wave | Requirement | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|-----------|-------------------|-------------|--------|
| 2-01-01 | 01 | 1 | CA-01 | unit | `./gradlew :app:testStandardDebugUnitTest --tests "*LayerVerification*"` | ❌ W0 | ⬜ pending |

## Wave 0 Requirements

- [ ] `app/src/test/java/org/shppointcap/app/map/LayerVerificationTest.kt` — rule tests

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| In-app scan dialog | CA-01 | UI | Tap scan button; verify dialog lists issues |

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending