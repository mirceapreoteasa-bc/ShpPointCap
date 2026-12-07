# Where Forest Point Collector lags (measured 2026-12-06, 17:58–18:02)

## How it was measured

- **The script:** `tools/phone/lag.py SERIAL OUT` drives the app over adb and reads the user's data only
  (nothing is added, edited, saved, recorded or healed). It ran on all three phones at once, with the
  17:53 build, project mirshp (21–23 layers) and the Lower Mainland basemap on.
- **What it reads for each action:**
  - Android's frame statistics (`dumpsys gfxinfo`): frames, janky share, the 50/90/99th percentile
    frame time, and the longest frame.
  - The skipped-frame and "Davey" (a frame over 700 ms) warnings.
  - The activity start times.
- **How to read the numbers:**
  - A frame over 16 ms is a stutter.
  - One frame of 2–3 s means the screen was frozen that long.
  - "Visible after" times come from screen polling and include 1–2 s of polling overhead.

| Action | BV5200 Pro (A12) | Armor 30 Pro (A15) | Active 8 Pro (A13) | Verdict |
|---|---|---|---|---|
| Cold start, first frame | **2.8 s** (screen shown at 4.1 s) | 0.75 s | 1.05 s (1.6 s) | slow on BV5200 |
| Open Layer settings | **3.6 s frozen** | **2.1 s frozen** | **2.4 s frozen** | freezes on all |
| Open Settings | no freeze (longest 0.65 s) | no freeze | no freeze | fine (loads behind a box) |
| Start_MAP, first 15 s | longest 0.3 s, p99 250 ms | longest 93 ms | longest 150 ms | acceptable |
| Zoom out ×4, in ×4 | 100 % janky, p90 89 ms, max 150 ms | 82 %, p90 69 ms | 94 %, p90 73 ms | stutters |
| Pan, 6 drags | 95 % janky (few frames drawn) | 59 % janky, p50 29 ms | 56 %, p50 32 ms | stutters |
| Idle 10 s following GPS | **100 % janky, 34–42 ms per frame, up to 200 ms** | 100 %, 36–42 ms | 100 %, 36–42 ms | works every second while standing still |
| Go to… list | longest 150 ms | 48 ms | 73 ms | fine |
| Select feature | 32–36 ms frames | 36–40 ms | 32–42 ms | slight |
| Verify layers | 1.7 s of work, no freeze | 0.6 s | 1.0 s | fine |
| Verify data | — | — | 3.2 s of work, no freeze | fine |
| Memory after the run | Java heap 135 MB | 105 MB | 72 MB | fine |

## Causes, worst first

1. **Following the GPS redraws everything every second.**
   - `onFix` sets the map centre to each new fix, so a GPS wobble of a few centimetres is a new
     viewport.
   - `MapCanvasView.onDraw` marks every layer dirty on any viewport change. Every layer with 30 or more
     shapes is then re-rendered onto a full-screen bitmap, on the main thread.
   - The basemap also starts a new decode for each new centre.
   - The result, standing still: every frame about 36–42 ms, all day. That is lag on every button press
     while the map is following, and battery spent for nothing.
2. **Panning re-renders every layer on every finger movement.** It is the same mechanism: each move
   event is a new viewport, so all big layers are redrawn inside `onDraw` while the finger moves.
3. **Layer settings freezes for 2–3.6 s when it opens.** `LayerSettingsActivity.onCreate` calls
   `loadRows()` on the main thread, which reads each layer's header through the storage framework, one
   cross-process call per layer. Settings was moved behind a progress box on 2026-12-03; Layer settings
   never was.
4. **Cold start on the BV5200 takes 2.8 s to its first frame.** It is not profiled yet. Main-thread
   suspects:
   - `onResume` reads the project file through the storage framework (`loadSettings()` →
     `CollectorApp.projectText()`, not cached). The same read happens on every return from Settings or
     Layer settings.
   - The storage-grant check when the app starts.
   - Building the 24 auto-sized buttons.
5. **Zoom steps stutter (70–150 ms frames).** A scale change has to re-render the layers, but it is done
   on the main thread inside `onDraw`.

## Proposed fixes

- **1 and 2 (one change):**
  - When the view only moves, shift the cached layer bitmaps instead of re-rendering them.
  - Re-render only after the view has moved by a set share of the screen, after the finger lifts, or
    when the scale changes.
  - Following the GPS: re-centre only when the fix has moved more than a few pixels.
  - The basemap: decode a margin around the screen, and decode again only when the view leaves it.
- **3:** load Layer settings' rows on a worker behind a `ProgressRun` box, as Settings does.
- **4:** cache the project text in `CollectorApp` (cleared when the project is written or changed), then
  profile the cold start on the BV5200.
- **5:** later: render a zoomed view on a worker, and scale the old bitmaps meanwhile.

## After the first fix (18:05 build, measured 18:06)

Fixes 1 and 2 are made:
- **Layers:** a move at the same scale shifts the cached layer images (`ViewShift.offset`). The layers
  are rendered again 250 ms after the view stops moving (`ViewShift.SETTLE_MS`); a zoom still renders at
  once.
- **Following the GPS:** the map re-centres only once the fix is more than 4 % of the screen's shorter
  side from the centre, about 20 m at 1:10 000 (`ViewShift.shouldFollow`). The GPS marker still moves on
  every fix.
- **Basemap:** it decodes only after the view has been still for the same 250 ms.

| Action | BV5200 before → after | Armor 30 before → after | Active 8 before → after |
|---|---|---|---|
| Pan, 6 drags: janky frames | 95 % → **33 %** | 59 % → **31 %** | 56 % → **13 %** |
| Pan: typical (p50) frame | 32 → 32 ms | 29 → **17 ms** | 32 → **24 ms** |
| Pan: worst frame | 36 → 57 ms | 97 → **53 ms** | 73 → **53 ms** |
| Idle, following GPS | 34–42 ms, 2 frames/s | unchanged | unchanged |
| Zoom ×8 | p90 89 → 105 ms | 69 → 73 ms | 73 → 65 ms |

(The BV5200's "before" pan run drew only 22 frames, so its before figure is weak.)

**What the idle frames are.**
- A frame-by-frame breakdown on the Armor 30 (`gfxinfo framestats`) shows each idle frame as about
  9–19 ms of main-thread recording and about 20 ms of GPU work.
- With timing logs in `onDraw`: the draw call itself is 2–5 ms, no layer is re-rendered, and the
  direct-drawn small layers cost under 3 ms together (`lakes` is the largest, 1–2.5 ms).
- The GPU time is spent layering about seven full-screen layer images plus the basemap at
  1080×2460.
- These frames come twice a second (the clock tick and the GPS fix). Nothing moves in them, so they are
  not visible stutter. Since the fix they no longer re-render layers or decode the basemap, which was
  where the battery went.

**Next, if wanted:**
- Keep the clean cached layers as **one** combined image instead of one each. That gives one
  full-screen draw per frame instead of about seven, which would cut the GPU share of panning and the
  idle frames.
- Fix 3 (Layer settings freeze) and fix 4 (cold start) are still open.

## After fix 3: Layer settings (18:15 build)

The layer headers are read on a worker behind a progress box, and the rows are added two per frame.

| Action | BV5200 | Armor 30 | Active 8 |
|---|---|---|---|
| Before: screen frozen | 3.6 s | 2.1 s | 2.4 s |
| After: longest frame while the page fills | 200–400 ms | 73–105 ms | 73–150 ms |

Reading behind the box takes 0.3–0.9 s, slowest on the BV5200. No Davey or "Skipped frames" warnings in either run on any phone. The BV5200's longest frame is the
page's first layout. Fix 4 (cold start, mainly the BV5200) is still open.

## After fix 4: cold start (18:27 build)

| Cold start to first screen | BV5200 | Armor 30 | Active 8 |
|---|---|---|---|
| Before, fresh install | 3.45 s | ~0.75 s | ~1.05 s |
| After, fresh install | 2.3–2.4 s | 0.66–0.68 s | 0.90–0.93 s |
| After, compiled (`cmd package compile -m speed-profile`) | 1.28–1.36 s | 0.41–0.45 s | 0.48–0.51 s |

**The causes:**
- the project file was read through a full listing of the data folder (1.1 s);
- the buttons used the stock button style;
- a fresh adb install is not compiled yet.

Details are in `docs/CHANGES-2026-12-06.md`. Still left on the BV5200, compiled: about 0.1 s for the
AppCompat window decor, 0.4 s for the first layout (0.16 s of it is text auto-sizing, kept so every label
stays at its largest readable size), and the first draw.

## After fix 5: zoom (18:40 build)

Big layers render on a background thread, and the old image is shown scaled meanwhile.

| Zoom out ×4, in ×4 | BV5200 | Armor 30 | Active 8 |
|---|---|---|---|
| p90 frame, before | 105 ms | 73 ms | 65 ms |
| p90 frame, after | 38–40 ms | 32–36 ms | 31–32 ms |
| Worst frame, after | 73–97 ms | 48–85 ms | 48–65 ms |

What is left in zoom, pan and idle frames is GPU layering of about seven full-screen layer images. The
next step for all three would be one combined image of the clean layers.

## After fix 6: two layer images instead of one each (18:45 build)

| | BV5200 | Armor 30 | Active 8 |
|---|---|---|---|
| Idle following GPS, typical frame | 34–42 → 14 ms | 36–42 → 20 ms | 36–42 → 21 ms |
| Zoom ×8, worst frame (first measured → now) | ~150 → 34 ms | ~100 → 38 ms | ~100 → 30 ms |
| Pan, janky frames (first measured → now) | 95 % → 6 % | 59 % → 48 % (p90 19 ms) | 56 % → 12 % |

No frame in these runs took over 65 ms, and Android logged no Davey or skipped-frame warnings. All the
fixes listed on this page are done.
