# Phase 1: Verification Foundation - Discussion Log

> **Audit trail only.** Do not use as input to planning, research, or execution agents.
> Decisions are captured in CONTEXT.md — this log preserves the alternatives considered.

**Date:** 2026-11-20
**Phase:** 1-Verification Foundation
**Areas discussed:** Test scope & writers

---

## Test Scope & Writers

| Option | Description | Selected |
|--------|-------------|----------|
| All save paths | MOB append, Save Edits, track.shp, GPX, sidecars | ✓ |
| Core writers only | ShpFormat read/write + sidecars only | |
| Point layers only | POINTS.shp + MOB only | |

**User's choice:** All (Recommended)
**Notes:** Full round-trip coverage across all save paths.

---

## Module Placement

| Option | Description | Selected |
|--------|-------------|----------|
| gcap-core first | Pure JVM round-trip/fuzz in :gcap-core | |
| app module only | All tests in :app unit tests | |
| Both equally | Split by concern | ✓ |

**User's choice:** Both equally
**Notes:** Split verification tests across both modules.

---

## the agent's Discretion

- Tolerances, fuzz input ranges, on-device smoke checklist details, test method naming.

## Deferred Ideas

- BC UTM zones 7-11 and BC Albers verification depth for shapefile layers and eventual rasters (user note).
