# Phase 6: Raster Basemap Overlay - Discussion Log

**Date:** 2026-11-20
**Phase:** 6-Raster Basemap Overlay
**Areas discussed:** Format, Rendering, CRS handling, Memory limits

## Format
User's choice: MBTiles first.

## Rendering
User's choice: Bottom layer via Canvas.

## CRS Handling
User's choice: Follow .prj/sidecar, skip unclassifiable.

## Memory Limits
User's choice: 8-bit, <=50MB, tiled.

## Deferred Ideas
- GeoTIFF direct decode (RB-04) — may be deferred.
