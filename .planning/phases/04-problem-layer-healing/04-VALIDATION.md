---
phase: "4"
slug: "problem-layer-healing"
status: draft
nyquist_compliant: true
wave_0_complete: true
created: "2026-11-20"
---

# Phase 4 — Validation Strategy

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
| 4-01-01 | 01 | 1 | HL-01..04 | unit | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` | ✅ | ⬜ pending |

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Heal button on Settings | HL-01 | UI | Tap Heal; verify per-issue fixes |

## Validation Sign-Off

- [x] All tasks have `<automated>` verify
- [x] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
