---
phase: "1"
slug: "verification-foundation"
status: draft
nyquist_compliant: false
wave_0_complete: false
created: "2026-11-20"
---

# Phase 1 — Validation Strategy

> Per-phase validation contract for feedback sampling during execution.

---

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | JUnit 4 (`:app`), JUnit 5 (`:gcap-core`); jqwik 1.9.3 (property-based) |
| **Config file** | `gcap-core/build.gradle.kts`, `app/build.gradle.kts` |
| **Quick run command** | `./gradlew :gcap-core:test :app:testStandardDebugUnitTest` |
| **Full suite command** | `./gradlew test` |
| **Estimated runtime** | ~60 seconds |

---

## Sampling Rate

- **After every task commit:** Run `./gradlew :gcap-core:test :app:testStandardDebugUnitTest`
- **After every plan wave:** Run `./gradlew test`
- **Before `/gsd-verify-work`:** Full suite must be green
- **Max feedback latency:** 120 seconds

---

## Per-Task Verification Map

| Task ID | Plan | Wave | Requirement | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|-----------|-------------------|-------------|--------|
| 1-01-01 | 01 | 1 | DI-01 | unit | `./gradlew :gcap-core:test --tests "*ShpRoundTrip*"` | ❌ W0 | ⬜ pending |
| 1-01-02 | 01 | 1 | DI-02 | unit | `./gradlew :app:testStandardDebugUnitTest --tests "*UtmCrsTest"` | ✅ | ⬜ pending |
| 1-01-03 | 01 | 1 | DI-03 | unit | `./gradlew :gcap-core:test --tests "*Sidecar*"` | ❌ W0 | ⬜ pending |
| 1-01-04 | 01 | 1 | DI-04 | unit | `./gradlew :gcap-core:test --tests "*AtomicWrite*"` | ❌ W0 | ⬜ pending |
| 1-01-05 | 01 | 2 | DI-05 | manual | on-device smoke (both flavors) | N/A | ⬜ pending |

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

- [ ] `gcap-core/src/test/kotlin/org/gcap/core/ShpRoundTripTest.kt` — round-trip stubs for DI-01
- [ ] `gcap-core/src/test/kotlin/org/gcap/core/SidecarIdentityTest.kt` — sidecar sentinel for DI-03
- [ ] `gcap-core/src/test/kotlin/org/gcap/core/ShpFuzzTest.kt` — property-based fuzz for DI-01/DI-03
- [ ] jqwik 1.9.3 dependency added to `gcap-core/build.gradle.kts`

*If none: "Existing infrastructure covers all phase requirements."*

---

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Rotation preserves in-memory edits | DI-05 | Android lifecycle not unit-testable | Rotate device during edit; verify edits persist on both flavors |
| Save Edits on device | DI-01 | SAF storage | Run on gcap_test + bv9800 AVDs; verify file sizes/counts |

*If none: "All phase behaviors have automated verification."*

---

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify or Wave 0 dependencies
- [ ] Sampling continuity: no 3 consecutive tasks without automated verify
- [ ] Wave 0 covers all MISSING references
- [ ] No watch-mode flags
- [ ] Feedback latency < 120s
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending