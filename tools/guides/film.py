"""Films the steps in guides.py in the real app on a connected emulator, one recording per step.

Usage: film.py GROUP OUT_DIR   -> OUT_DIR/<guide id>/<step>.mp4 and events.json (when each action ran)
       film.py GROUP --needed  -> prints the guides of the group whose actions changed since they were filmed
A guide that fails leaves a screenshot and the screen's layout beside its recordings; the rest still run.
"""
import json, pathlib, re, shutil, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET
from guides import GUIDES

APP = "com.framesort.gallery"
W, H = 1080, 1920
ORDER = ["01", "03", "04", "08", "15", "09", "10", "11", "12", "14", "16", "13", "17"]
group, out = sys.argv[1], pathlib.Path(sys.argv[2])

def script(g): return json.dumps([s["do"] for s in g["steps"]], indent=1)
def needed(g):
    """False when guide-raw already holds a good recording of the same actions."""
    f = pathlib.Path("guide-raw") / g["id"] / "filmed.json"
    return not (f.exists() and f.read_text() == script(g))
mine = [g for g in GUIDES if g["group"] == group and needed(g)]
mine.sort(key=lambda g: ORDER.index(g["id"][:2]) if g["id"][:2] in ORDER else 99)
if sys.argv[2] == "--needed": print(" ".join(g["id"] for g in mine)); sys.exit()

def adb(*a, **k): return subprocess.run(["adb", *a], capture_output=True, text=True, **k).stdout
def sh(cmd): return adb("shell", cmd)

class Missing(Exception): pass

def screen():
    """Every labelled thing on screen: (label, centre x, centre y, node), top to bottom as laid out."""
    for _ in range(5):
        sh("uiautomator dump /sdcard/ui.xml")
        xml = adb("exec-out", "cat", "/sdcard/ui.xml")
        try: root = ET.fromstring(xml[xml.index("<"):])
        except (ValueError, ET.ParseError): time.sleep(1); continue
        found = []
        for n in root.iter("node"):
            a, b, c, d = map(int, re.findall(r"-?\d+", n.get("bounds")))
            for label in {n.get("text"), n.get("content-desc")} - {""}:
                if c > a and d > b: found.append((label, (a + c) // 2, (b + d) // 2, n))
        # A slow emulator may say another app isn't responding.
        wait = next((f for f in found if f[0] == "Wait"), None)
        if wait: sh(f"input tap {wait[1]} {wait[2]}"); time.sleep(2); continue
        return found
    return []

def matches(label, want): return label.startswith(want[1:]) if want.startswith("~") else label == want

def look(want, n=1, tries=5):
    for i in range(tries):
        hits, seen = [], set()
        for f in screen():
            if matches(f[0], want) and (f[1], f[2]) not in seen and 0 < f[2] < H: seen.add((f[1], f[2])); hits.append(f)
        if len(hits) >= n: return hits[n - 1]
        time.sleep(1)
    raise Missing(f"not on screen: {want} (#{n})")

events = []
def act(kind, cmd, settle=1.6, **k):
    t = time.time(); sh(cmd); done = time.time(); time.sleep(settle)
    events.append(dict(kind=kind, t=t, done=done, end=time.time(), **k))
def tap(x, y, settle=1.6): act("tap", f"input tap {x} {y}", settle, x=x, y=y)
def swipe(x1, y1, x2, y2, ms, kind="scroll", settle=1.3): act(kind, f"input swipe {x1} {y1} {x2} {y2} {ms}", settle, x=x1, y=y1, x2=x2, y2=y2, ms=ms)

def scroll(part):
    """Moves the page by `part` of the screen height (down when positive)."""
    while abs(part) > 0.01:
        p = max(-0.5, min(0.5, part)); part -= p
        a, b = (0.72, 0.72 - p) if p > 0 else (0.25, 0.25 - p)
        swipe(540, int(a * H), 540, int(b * H), 700)

def keyboard(): return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")

def do(a):
    kind, rest = a[0], a[1:]
    if kind == "tap": _, x, y, _ = look(*rest); tap(x, y)
    elif kind == "tap_at": tap(*rest)                  # for buttons the screen reader dump leaves out
    elif kind == "tab":
        hits = [f for f in screen() if f[0] == rest[0] and f[2] > 0.8 * H]
        if not hits: raise Missing(f"tab {rest[0]}")
        tap(hits[-1][1], hits[-1][2])
    elif kind == "long": _, x, y, _ = look(*rest); act("hold", f"input swipe {x} {y} {x} {y} 900", x=x, y=y)
    elif kind == "near":
        want, beside = rest
        s = screen(); ys = [f[2] for f in s if f[0] == beside]
        hits = [f for f in s if f[0] == want]
        if not (ys and hits): raise Missing(f"{want} near {beside}")
        f = min(hits, key=lambda f: min(abs(f[2] - y) for y in ys)); tap(f[1], f[2])
    elif kind == "check":
        _, _, y, _ = look(rest[0]); s = [f for f in screen()]
        tap(78, y)
    elif kind == "result":
        s = screen()
        rows = [f for f in s if re.fullmatch(r"\d+", f[0]) and f[1] > 0.8 * W and 0.12 * H < f[2] < 0.8 * H]
        if not rows: raise Missing("a result group")
        f = max(rows, key=lambda f: int(f[0])); tap(300, f[2])
    elif kind == "type":
        t = time.time()
        sh("; ".join(f"input text '{'%s' if c == ' ' else c}'" for c in rest[0]))
        events.append(dict(kind="type", t=t, done=time.time(), end=time.time() + 1)); time.sleep(1)
    elif kind == "search_key": tap(990, 1712, 2)       # Gboard at 1080 x 1920, 440 dpi
    elif kind == "hide":
        if keyboard(): act("key", "input keyevent 4", 1)
    elif kind == "back":
        if keyboard(): sh("input keyevent 4"); time.sleep(1)
        s = [f for f in screen() if f[0] == "Back"]
        if s: tap(s[0][1], s[0][2])
        else: act("key", "input keyevent 4")
    elif kind == "home": act("key", "input keyevent 3", 2)
    elif kind == "open": act("key", f"am start -n {APP}/com.promptphotos.app.MainActivity", 4)
    elif kind == "scroll": scroll(rest[0])
    elif kind == "left": swipe(900, 800, 150, 800, 250, "swipe", 1.8)
    elif kind == "find":
        before = None
        for _ in range(14):
            now = screen(); f = [g for g in now if matches(g[0], rest[0]) and g[2] < 0.95 * H]
            here = [(g[0], g[2]) for g in now]
            if f and (f[0][2] < 0.70 * H or here == before): return      # in reach, or at the end of the page
            before = here
            swipe(540, int(0.68 * H), 540, int(0.42 * H), 600, settle=1.0)
        raise Missing(f"never scrolled to {rest[0]}")
    elif kind == "wait":
        t = time.time(); time.sleep(rest[0]); events.append(dict(kind="wait", t=t, done=t, end=time.time()))
    elif kind in ("until", "until_gone"):
        t = time.time(); want, limit = rest
        while True:
            here = any((matches(l, want) or (want == "%" and re.fullmatch(r"\d+%", l))) for l, *_ in screen())
            if here == (kind == "until"): break
            if time.time() - t > limit: raise Missing(f"{kind} {want}")
            time.sleep(1)
        events.append(dict(kind="fast", t=t, done=time.time(), end=time.time()))
    elif kind == "allow":
        quiet = 0
        while quiet < 2:
            s = {f[0]: f for f in screen()}
            f = s.get("Allow all") or s.get("Allow") or s.get("ALLOW")
            if f: tap(f[1], f[2], 2.5); quiet = 0
            else: quiet += 1; time.sleep(1)
    elif kind == "consent":
        for _ in range(6):
            f = next((f for f in screen() if f[0] in ("Allow", "ALLOW", "Move to trash", "Restore")), None)
            if f: tap(f[1], f[2], 3); return
            time.sleep(1)
        raise Missing("Android's confirmation")
    elif kind == "pattern": draw(rest[0])
    else: raise ValueError(kind)

def draw(dots):
    """Draws a pattern on the app's pad, found from the words above it and the button below it."""
    s = screen()
    top = next(f for f in s if f[0] in ("Draw a pattern", "Draw it again", "Draw your pattern"))
    low = next(f for f in s if f[0] in ("Cancel", "Forgot? Use phone lock"))
    # The pad is the largest square unlabelled view between them.
    root = ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml"))
    best = None
    for n in root.iter("node"):
        a, b, c, d = map(int, re.findall(r"-?\d+", n.get("bounds")))
        if b >= top[2] and d <= low[2] + 40 and abs((c - a) - (d - b)) < 30 and c - a > 300 and (best is None or c - a > best[2] - best[0]): best = (a, b, c, d)
    if not best: raise Missing("pattern pad")
    a, b, c, d = best; cell = (c - a) / 3
    at = [(a + (k % 3 + .5) * cell, b + (k // 3 + .5) * cell) for k in dots]
    pts = [at[0]]
    for p, q in zip(at, at[1:]): pts += [(p[0] + (q[0] - p[0]) * i / 5, p[1] + (q[1] - p[1]) * i / 5) for i in range(1, 6)]
    cmds = [f"input motionevent {'DOWN' if i == 0 else 'MOVE'} {x:.0f} {y:.0f}" for i, (x, y) in enumerate(pts)]
    act("pattern", "; ".join(cmds + [f"input motionevent UP {pts[-1][0]:.0f} {pts[-1][1]:.0f}"]), 1.6, x=pts[0][0], y=pts[0][1])

def launch():
    sh(f"am force-stop {APP}"); time.sleep(1)
    sh(f"am start -W -n {APP}/com.promptphotos.app.MainActivity"); time.sleep(3)

def tidy_status_bar():
    for a in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true", "network -e mobile hide", "notifications -e visible false"):
        sh(f"am broadcast -a com.android.systemui.demo -e command {a}")

def ready():
    """Past the welcome pages, scanned and sorted, off film."""
    launch()
    if any(f[0] == "Skip" for f in screen()): do(("tap", "Skip")); time.sleep(5)
    if not any(f[0] == "Clean-up" for f in screen()): time.sleep(5)
    do(("tab", "Organise"))
    s = screen()
    if not any(f[0] == "Up to date." for f in s):
        f = next(f for f in s if f[0] in ("Scan", "Scan now")); sh(f"input tap {f[1]} {f[2]}"); time.sleep(3)
    do(("until", "Up to date.", 400))
    do(("tap", "Smart Categories")); time.sleep(6); do(("until_gone", "~Sorting ", 200))

def film(g):
    here = out / g["id"]; shutil.rmtree(here, ignore_errors=True); here.mkdir(parents=True)
    log = []
    if g.get("pin"):
        # The Locked categories page asks for the phone's lock first; do that before filming.
        sh("locksettings set-pin 1234"); launch()
        do(("tap", "Settings")); do(("find", "Locked categories")); do(("tap", "Locked categories")); time.sleep(3)
        sh("input text 1234"); sh("input keyevent 66"); time.sleep(3)
        look("Unlock with"); do(("back",)); do(("back",))
    elif not g.get("fresh"): launch()
    else: launch(); look("Next")
    tidy_status_bar(); time.sleep(5)       # thumbnails
    for i, step in enumerate(g["steps"]):
        events.clear()
        rec = subprocess.Popen(["adb", "shell", "screenrecord", "--bit-rate", "10000000", "--time-limit", "178", "/sdcard/step.mp4"])
        start = time.time(); time.sleep(1.8)
        try:
            for a in step["do"]: do(a)
            ok = None
        except Exception as e: ok = e
        time.sleep(0.5)
        sh("pkill -INT screenrecord"); rec.wait(); time.sleep(0.8)
        adb("pull", "/sdcard/step.mp4", str(here / f"{i}.mp4"))
        log.append(dict(start=start, stop=time.time(), events=list(events)))
        (here / "events.json").write_text(json.dumps(log, indent=1))
        if ok: raise ok

sh("settings put global hide_error_dialogs 1"); sh("settings put global sysui_demo_allowed 1")
sh("settings put secure show_ime_with_hard_keyboard 1")
if not mine[0].get("fresh"): ready()
bad = []
for g in mine:
    try: film(g); (out / g["id"] / "filmed.json").write_text(script(g)); print("filmed", g["id"], flush=True)
    except Exception as e:
        traceback.print_exc(); bad.append(f"{g['id']}: {e}")
        here = out / g["id"]; shutil.rmtree(here, ignore_errors=True); here.mkdir(parents=True)
        (here / "failed.txt").write_text(repr(e))
        (here / "failed.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
        (here / "failed.xml").write_text(adb("exec-out", "cat", "/sdcard/ui.xml"))
    if g.get("fresh"):
        if bad: sh(f"pm grant {APP} android.permission.READ_MEDIA_IMAGES"); sh(f"pm grant {APP} android.permission.READ_MEDIA_VIDEO")
        ready()
    if g.get("pin"): sh("locksettings clear --old 1234")
print("\n".join(bad) or "all filmed")
sys.exit(bool(bad))
