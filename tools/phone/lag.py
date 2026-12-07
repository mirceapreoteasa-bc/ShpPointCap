#!/usr/bin/env python3
"""Drive Forest Point Collector on one phone and measure how each action loads the main thread.

usage: lag.py SERIAL OUTFILE
Read-only for the user's data: nothing is added, edited, saved, recorded or healed.
"""
import re, subprocess, sys, time, json

S, OUT = sys.argv[1], sys.argv[2]
PKG = "org.shppointcap.app"
log = open(OUT, "w")


def out(*a):
    line = " ".join(str(x) for x in a)
    print(line, file=log, flush=True)


def adb(*args, timeout=60):
    return subprocess.run(["adb", "-s", S, *args], capture_output=True, text=True, timeout=timeout).stdout


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


def nodes():
    x = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    res = []
    for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
        t = m.group(1)
        x0, y0, x1, y1 = map(int, m.group(2, 3, 4, 5))
        res.append((t, (x0 + x1) // 2, (y0 + y1) // 2))
    return res


def find(text, nth=0):
    hits = [n for n in nodes() if n[0] == text]
    return hits[nth] if len(hits) > nth else None


def wait_text(text, timeout=30, nth=0):
    t0 = time.time()
    while time.time() - t0 < timeout:
        n = find(text, nth)
        if n:
            return n, time.time() - t0
        time.sleep(0.2)
    return None, time.time() - t0


def tap(x, y):
    sh(f"input tap {x} {y}")


def tap_text(text, nth=0, timeout=15):
    n, _ = wait_text(text, timeout, nth)
    if not n:
        out(f"  !! '{text}' not found")
        return False
    tap(n[1], n[2])
    return True


def scroll_to(text, nth=0, tries=10):
    w, h = map(int, re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
    for _ in range(tries):
        n = find(text, nth)
        if n and n[2] < h * 0.9:
            return n
        sh(f"input swipe {w // 3} {int(h * .8)} {w // 3} {int(h * .35)} 300")
        time.sleep(0.6)
    return None


def pid():
    return sh(f"pidof {PKG}").strip()


def reset():
    sh(f"dumpsys gfxinfo {PKG} reset")
    sh("logcat -c")


def stats(label, extra=""):
    g = sh(f"dumpsys gfxinfo {PKG}")
    p = pid()
    lc = sh(f"logcat -d --pid={p}") if p else ""
    sysl = sh("logcat -d -s ActivityTaskManager:I")

    def num(pat):
        m = re.search(pat, g)
        return m.group(1) if m else "?"
    frames = num(r"Total frames rendered: (\d+)")
    janky = num(r"Janky frames: (\d+ \([\d.]+%\))")
    p50, p90, p99 = num(r"50th percentile: (\d+)ms"), num(r"90th percentile: (\d+)ms"), num(r"99th percentile: (\d+)ms")
    slow_ui = num(r"Number Slow UI thread: (\d+)")
    hist = re.search(r"HISTOGRAM: (.*)", g)
    mx = 0
    if hist:
        for b, c in re.findall(r"(\d+)ms=(\d+)", hist.group(1)):
            if int(c) > 0:
                mx = max(mx, int(b))
    daveys = [int(d) for d in re.findall(r"Davey! duration=(\d+)ms", lc)]
    skipped = [int(d) for d in re.findall(r"Skipped (\d+) frames", lc)]
    shown = re.findall(r"Displayed (\S+): \+(\S+)", sysl)
    out(f"[{label}] frames={frames} janky={janky} p50/p90/p99={p50}/{p90}/{p99}ms slowUI={slow_ui} "
        f"longest~{mx}ms daveys={daveys} skipped={skipped} {extra}"
        + (f" displayed={shown}" if shown else ""))


model = sh("getprop ro.product.model").strip()
android = sh("getprop ro.build.version.release").strip()
out(f"# {model} (Android {android}) {S} {time.strftime('%H:%M:%S')}")
sh("input keyevent KEYCODE_WAKEUP")

# 1 cold start
sh(f"am force-stop {PKG}")
sh("logcat -c")
r = sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MapActivity")
tt = re.search(r"TotalTime: (\d+)", r)
time.sleep(2)
stats("cold start", f"TotalTime={tt.group(1) if tt else '?'}ms")

# 2 Settings, 3 Layer settings: open and close
for btn, title in (("Settings", "SETTINGS"), ("Layer settings", "Layers Settings")):
    reset()
    t0 = time.time()
    tap_text(btn)
    n, _ = wait_text(title, 40)
    el = time.time() - t0
    time.sleep(1)
    stats(f"open {btn}", f"visible after ~{el:.1f}s (poll)")
    tap_text("Cancel")
    wait_text("Start_MAP", 20)

# 4 Start_MAP
reset()
t0 = time.time()
tap_text("Start_MAP")
n, _ = wait_text("Open", 8)
if n:
    tap(n[1], n[2])
time.sleep(15)
stats("Start_MAP + 15 s", "(basemap on)")

# 5 zoom out x4, in x4
reset()
zo, zi = find("Zoom_OUT"), find("Zoom_IN")
for _ in range(4):
    tap(zo[1], zo[2]); time.sleep(1.5)
for _ in range(4):
    tap(zi[1], zi[2]); time.sleep(1.5)
time.sleep(2)
stats("zoom out x4, in x4")

# 6 pan: 6 drags
pan = find("Pan")
tap(pan[1], pan[2]); time.sleep(1.5)
w, h = map(int, re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
reset()
for i in range(6):
    dx = -1 if i % 2 else 1
    sh(f"input swipe {w // 2 - dx * w // 4} {int(h * .7)} {w // 2 + dx * w // 4} {int(h * .55)} 500")
    time.sleep(0.8)
time.sleep(2)
stats("pan 6 drags")
tap_text("Center at your location")
time.sleep(3)

# 7 idle with GPS
reset()
time.sleep(10)
stats("idle 10 s (GPS ticks)")

# 8 Go to…
reset()
t0 = time.time()
tap_text("Go to…")
n, _ = wait_text("Cancel", 30)
el = time.time() - t0
time.sleep(1)
stats("Go to… list", f"visible after ~{el:.1f}s (poll)" + ("" if n else " (no list)"))
sh("input keyevent KEYCODE_BACK"); time.sleep(1.5)

# 9 select feature at the centre
reset()
tap_text("Select feature"); time.sleep(0.8)
tap(w // 2, int(h * .7)); time.sleep(2)
stats("select feature")
tap_text("Unselect feature"); time.sleep(1)

# 10 Verify layers, Verify data (read-only), from Settings
for nth, label in ((0, "Verify layers"), (1, "Verify data")):
    tap_text("Settings")
    wait_text("SETTINGS", 40)
    time.sleep(1)
    n = scroll_to("Verify…", nth)
    if not n:
        out(f"[{label}] button not found"); sh("input keyevent KEYCODE_BACK"); continue
    reset()
    t0 = time.time()
    tap(n[1], n[2])
    done = None
    while time.time() - t0 < 180:
        texts = [t for t, _, _ in nodes()]
        if any(t in ("OK", "Close") for t in texts):
            done = time.time() - t0
            break
        time.sleep(0.5)
    p = pid()
    prog = re.findall(r"^(\S+ \S+).*ProgressRun: (.*)$", sh(f"logcat -d --pid={p} -s ProgressRun:I"), re.M)
    stats(label, f"result after ~{done:.1f}s" if done else "no result in 180 s")
    if prog:
        out(f"   progress: first '{prog[0][1][:60]}' at {prog[0][0]}, last '{prog[-1][1][:60]}' at {prog[-1][0]}, {len(prog)} updates")
    sh("input keyevent KEYCODE_BACK"); time.sleep(1)
    c = find("Cancel")
    if c: tap(c[1], c[2])
    wait_text("Start_MAP", 20)

mi = sh(f"dumpsys meminfo {PKG}")
m = re.search(r"Java Heap:\s+(\d+)", mi); t = re.search(r"TOTAL PSS:\s+(\d+)", mi) or re.search(r"TOTAL\s+(\d+)", mi)
out(f"memory: java heap {int(m.group(1)) // 1024 if m else '?'} MB, total PSS {int(t.group(1)) // 1024 if t else '?'} MB")
out(f"# done {time.strftime('%H:%M:%S')}")
