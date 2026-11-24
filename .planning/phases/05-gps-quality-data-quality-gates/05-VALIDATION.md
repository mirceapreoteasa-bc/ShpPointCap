---
phase: "5"
slug: "gps-quality-data-quality-gates"
status: draft
nyquist_compliant: true
wave_0_complete: true
created: "2026-11-20"
---

# Phase 5 — Validation Strategy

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
| 5-01-01 | 01 | 1 | GQ-01..03, CA-02 | unit | `./gradlew :app:testStandardDebugUnitTest :gcap-core:test` | ✅ | ⬜ pending |

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| GPS gating on device | GQ-01 | GPS | Record point under threshold; verify refusal above |
| Export checksums | GQ-03 | UI | Run export integrity command; verify integrity.json |

## Validation Sign-Off

- [x] All tasks have `<automated>` verify
- [x] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
