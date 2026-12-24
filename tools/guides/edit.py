"""Turns the raw recordings (film.py) and the spoken lines into the finished how-to videos.

Each step shows the phone doing it while the voice explains; still moments are held until the line is
over, and the waiting for scans is sped up. Look: the owner's cinematic template (navy and amber, gold
lines, two-tone serif titles). Usage: edit.py GUIDE_ID WORK_DIR [--stills]
WORK_DIR holds audio/ (index.json and one WAV per line), fonts/, photos/ (backgrounds), raw/ and out/.
"""
import json, pathlib, re, subprocess, sys
import cv2, numpy as np, soundfile as sf
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from guides import GUIDES

here = pathlib.Path(__file__).parent
gid, work = sys.argv[1], pathlib.Path(sys.argv[2])
stills = "--stills" in sys.argv
g = next(g for g in GUIDES if g["id"].startswith(gid))
number = GUIDES.index(g) + 1
W, H, FPS, SR = 1080, 1920, 30, 24000
NAVY, AMBER, CREAM, CORAL, TEAL, GOLD, WHITE = "#0E2233", "#C8642A", "#F3E6CF", "#E8735A", "#6FC7AE", "#C9A45C", "#FFFFFF"
PX, PY, PW, PH = 211, 385, 658, 1170                 # the phone's screen
SW, SH = 864, 1536                                   # recordings are read at this size
KEY = (CORAL, TEAL)[number % 2]
BACK = dict(zip("01 02 03 04 05 06 07 08 09 10 11 12 13 14 15 16 17".split(), (25, 2, 77, 75, 60, 57, 47, 30, 43, 12, 20, 13, 18, 71, 38, 45, 17)))

def font(name, size, weight=None):
    f = ImageFont.truetype(str(work / "fonts" / name), size)
    if weight: f.set_variation_by_axes([weight])
    return f
serif = lambda s: font("PlayfairDisplay%5Bwght%5D.ttf", s, 900)
mono = lambda s: font("IBMPlexMono-Medium.ttf", s)
bold = lambda s: font("Poppins-Bold.ttf", s)

# ---------------------------------------------------------------- pictures that don't change

def spaced(d, x, y, text, f, fill, gap):
    """Text with wide letter spacing; returns the end x."""
    for c in text: d.text((x, y), c, font=f, fill=fill, anchor="lm"); x += d.textlength(c, font=f) + gap
    return x - gap
def spaced_len(text, f, gap):
    d = ImageDraw.Draw(Image.new("L", (1, 1))); return sum(d.textlength(c, font=f) + gap for c in text) - gap

def shadowed(im, blur=9, dy=5, strength=0.85):
    a = im.getchannel("A").point(lambda v: int(v * strength))
    s = Image.new("RGBA", im.size); s.paste(Image.new("RGBA", im.size, (4, 10, 18, 255)), (0, dy), a)
    s = s.filter(ImageFilter.GaussianBlur(blur)); s.alpha_composite(im); return s

def words_of(title):
    """[(word, is key)] from 'Tap *Scan*'."""
    out, key = [], False
    for part in re.split(r"(\*)", title):
        if part == "*": key = not key
        else: out += [(w, key) for w in part.upper().split()]
    return out

def title_layer(title, size, y, width=960, lines=1, center=False):
    ws = words_of(title); d0 = ImageDraw.Draw(Image.new("L", (1, 1)))
    def wrap(f):
        rows, row, x = [], [], 0
        for w, k in ws:
            l = d0.textlength(w, font=f)
            if row and x + l > width: rows.append(row); row, x = [], 0
            row.append((w, k)); x += l + size * 0.24
        return rows + [row]
    while True:
        f = serif(size); rows = wrap(f)
        if len(rows) <= lines and all(sum(d0.textlength(w, font=f) for w, _ in r) + size * .24 * (len(r) - 1) <= width for r in rows): break
        size -= 2
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im)
    for r in rows:
        x = 60 if not center else (W - sum(d.textlength(w, font=f) for w, _ in r) - size * .24 * (len(r) - 1)) / 2
        for w, k in r: d.text((x, y), w, font=f, fill=KEY if k else CREAM, anchor="lt"); x += d.textlength(w, font=f) + size * .24
        y += int(size * 1.06)
    return shadowed(im), y

def tag_layer(text, y=120):
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im); f = serif(27)
    w = spaced_len(text, f, 3)
    d.rounded_rectangle((60, y, 60 + w + 48, y + 50), 25, fill="#0E2233D9", outline=GOLD, width=2)
    spaced(d, 84, y + 24, text, f, GOLD, 3)
    return im

def divider(y, sub, reach=1.0):
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im); half = int(480 * reach)
    if half > 24:
        d.line((540 - half, y, 540 - 20, y), fill=GOLD, width=2); d.line((540 + 20, y, 540 + half, y), fill=GOLD, width=2)
    d.polygon([(540, y - 9), (549, y), (540, y + 9), (531, y)], fill=GOLD)
    if sub: f = mono(20); spaced(d, 540 - spaced_len(sub, f, 5) / 2, y + 26, sub, f, GOLD, 5)
    return im

def info_layer(label, text, y):
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im); s = 25
    while True:
        f = mono(s); a, b = spaced_len(label, f, 2), spaced_len(text, f, 1)
        if a + b + 90 < 980: break
        s -= 1
    w = a + b + 90; x = 540 - w / 2
    d.rounded_rectangle((x, y, x + w, y + 50), 25, fill="#0E2233D9", outline="#C9A45C66", width=1)
    e = spaced(d, x + 30, y + 25, label, f, GOLD, 2); spaced(d, e + 30, y + 25, text, f, WHITE, 1)
    return im

def sub_layer(text, keys, y=1690, size=48):
    d0 = ImageDraw.Draw(Image.new("L", (1, 1)))
    while d0.textlength(text, font=bold(size)) > 1000: size -= 2
    f = bold(size); im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im)
    x = 540 - d.textlength(text, font=f) / 2; sp = d.textlength(" ", font=f)
    for w in text.split():
        hot = re.sub(r"\W", "", w).lower() in keys
        d.text((x, y), w, font=f, fill=CORAL if hot else WHITE, anchor="lm"); x += d.textlength(w, font=f) + sp
    return shadowed(im, 7, 3, 0.95)

class Layer:
    """An RGBA picture cut down to its used part, blended onto a frame with an opacity and a vertical shift."""
    def __init__(self, im):
        box = im.getbbox() or (0, 0, 1, 1); a = np.asarray(im.crop(box)); self.x, self.y = box[:2]
        self.rgb, self.a = a[..., :3].astype(np.uint16), a[..., 3:].astype(np.uint16)
    def draw(self, frame, opacity=1.0, dy=0):
        if opacity <= 0: return
        h, w = self.a.shape[:2]; y = self.y + int(dy); roi = frame[y:y + h, self.x:self.x + w]
        h, w = roi.shape[:2]; a = self.a[:h, :w]
        if opacity < 1: a = a * int(opacity * 256) >> 8
        roi[:] = (self.rgb[:h, :w] * a + roi * (255 - a) + 127) // 255

def background():
    im = Image.open(work / "photos" / f"{BACK[g['id'][:2]]}.jpg").convert("RGB")
    bw, bh = 1188, 2112; k = max(bw / im.width, bh / im.height)
    im = im.resize((int(im.width * k) + 1, int(im.height * k) + 1), Image.LANCZOS)
    x, y = (im.width - bw) // 2, (im.height - bh) // 2; im = im.crop((x, y, x + bw, y + bh)).filter(ImageFilter.GaussianBlur(5))
    a = np.asarray(im).astype(np.float32) / 255; l = a @ np.array([.3, .59, .11], np.float32); l = l[..., None]
    c = lambda h: np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], np.float32) / 255
    grade = c(NAVY) * (1 - l) + np.array([.95, .56, .30], np.float32) * l       # navy shadows, warm highlights
    a = (a * .45 + grade * .55) * .62
    yy, xx = np.mgrid[-1:1:bh * 1j, -1:1:bw * 1j]
    a *= np.clip(1.12 - .62 * (xx ** 2 * .7 + yy ** 2 * .75), .18, 1)[..., None].astype(np.float32)
    return (a.clip(0, 1) * 255).astype(np.uint8)

def phone_shell():
    """Bezel, thin gold edge and shadow round the phone's screen."""
    k = 3; b = 13; im = Image.new("RGBA", (W, H))
    m = Image.new("L", ((PW + 60) * k, (PH + 60) * k)); d = ImageDraw.Draw(m)
    d.rounded_rectangle(((30 - b) * k, (30 - b) * k, (PW + 30 + b) * k, (PH + 30 + b) * k), 56 * k, fill=255); outer = m.resize((PW + 60, PH + 60), Image.LANCZOS)
    m = Image.new("L", m.size); d = ImageDraw.Draw(m)
    d.rounded_rectangle(((30 - b + 2) * k, (30 - b + 2) * k, (PW + 30 + b - 2) * k, (PH + 30 + b - 2) * k), 54 * k, fill=255); inner = m.resize((PW + 60, PH + 60), Image.LANCZOS)
    sh = Image.new("L", (W, H)); sh.paste(outer, (PX - 30, PY - 14)); sh = sh.filter(ImageFilter.GaussianBlur(28)).point(lambda v: int(v * .75))
    im.paste((3, 8, 14, 255), (0, 0), sh); im2 = Image.new("RGBA", (W, H))
    im2.paste(GOLD, (PX - 30, PY - 30), outer); im2.paste("#0A0F14", (PX - 30, PY - 30), inner); im.alpha_composite(im2)
    return im
m = Image.new("L", (PW * 3, PH * 3)); ImageDraw.Draw(m).rounded_rectangle((0, 0, PW * 3 - 1, PH * 3 - 1), 44 * 3, fill=255)
SCREEN = np.asarray(m.resize((PW, PH), Image.LANCZOS)).astype(np.uint16)[..., None]

# ---------------------------------------------------------------- the recordings

def changes(path):
    """How much each 1/30 s frame differs from the one before (small grey copy)."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-vf", f"fps={FPS},scale=108:192,format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
    if not raw: return np.zeros(1)
    a = np.frombuffer(raw, np.uint8).reshape(-1, 192, 108).astype(np.int16)[:, 9:]
    return np.r_[0, np.abs(np.diff(a, axis=0)).mean((1, 2))]

def align(ch, step):
    """Seconds to add to (event time - recording start) to land on the first frame that reacts."""
    ev = [e["t"] - step["start"] for e in step["events"] if e["kind"] in ("tap", "scroll", "swipe", "hold", "key")]
    if not ev: return None
    on = ch > 0.12; best = (0, None)
    for D in np.arange(-1.8, 1.2, 1 / FPS):
        s = 0
        for t in ev:
            f = int(round((t + D) * FPS))
            if 8 < f < len(on) and on[f:f + 2].any() and not on[f - 7:f].any(): s += 1
        if s > best[0]: best = (s, D)
    return best[1]

raw = work / "raw" / g["id"]
log = json.loads((raw / "events.json").read_text())
diffs = [changes(raw / f"{i}.mp4") for i in range(len(g["steps"]))]
shifts = [align(c, s) for c, s in zip(diffs, log)]
usual = float(np.median([s for s in shifts if s is not None] or [-0.4]))
shifts = [usual if s is None or abs(s - usual) > 0.7 else s for s in shifts]

def still(path, vf, pix):
    """The only picture of a recording in which nothing moved: the fps filter returns none for those."""
    return subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-vf", vf, "-fps_mode", "passthrough", "-frames:v", "1", "-pix_fmt", pix, "-f", "rawvideo", "-"], capture_output=True, check=True).stdout

def reader(path):
    p = subprocess.Popen(["ffmpeg", "-v", "error", "-i", path, "-vf", f"fps={FPS},scale={SW}:{SH}:flags=area", "-pix_fmt", "rgb24", "-f", "rawvideo", "-"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    n = -1; last = None
    while True:
        want = yield last
        while n < want:
            b = p.stdout.read(SW * SH * 3)
            if len(b) < SW * SH * 3:
                if n >= 0: break
                b = still(path, f"scale={SW}:{SH}:flags=area", "rgb24")
            last = np.frombuffer(b, np.uint8).reshape(SH, SW, 3); n += 1

# ---------------------------------------------------------------- timing

index = json.loads((work / "audio/index.json").read_text())
def speech(line):
    a, _ = sf.read(work / "audio" / f"{index[line]}.wav", dtype="float32")
    loud = np.flatnonzero(np.abs(a) > 0.01); return a[max(0, loud[0] - 600): loud[-1] + 1800]

def chunks(line, limit=30):
    """Subtitle pieces with their share of the line's time."""
    out = []
    for part in re.findall(r"[^,.?!:]+[,.?!:]*", line):
        ws, row = part.split(), []
        n = -(-len(part.strip()) // limit); aim = len(part.strip()) / n
        for w in ws:
            if row and (len(" ".join(row + [w])) > limit + 4 or len(" ".join(row)) >= aim - 2): out.append(" ".join(row)); row = []
            row.append(w)
        if row: out.append(" ".join(row))
    merged = []
    for c in out:
        if merged and len(merged[-1]) + len(c) < 24 and not merged[-1][-1] in ".?!": merged[-1] += " " + c
        elif merged and len(c) < 7: merged[-1] += " " + c
        else: merged.append(c)
    weight = [len(re.sub(r"\W", "", c)) + 1.2 * c.count(" ") + (7 if c[-1] in ".?!:" else 4 if c[-1] == "," else 0) for c in merged]
    return merged, weight

def plan(i):
    """Which recording frame to show at each moment of step i, and when the taps land."""
    c, step = diffs[i], log[i]; voice = speech(g["steps"][i]["say"]); vd = len(voice) / SR
    off = shifts[i] - step["start"]; parts = []                          # (first frame, last frame, output length, event)
    for e in step["events"]:
        a, b = e["t"] + off, e["end"] + off
        if e["kind"] == "wait":
            # Keep a wait only where something moves in it.
            f0, f1 = int(a * FPS), int(b * FPS); moving = np.flatnonzero(c[f0:f1] > 0.05)
            if not len(moving): continue
            b = (f0 + moving[-1] + 6) / FPS
            parts.append([a, b, b - a, e])
        elif e["kind"] == "fast": parts.append([a, b, min(b - a, 3.2), e])
        else: parts.append([a - 0.45, b, b - a + 0.45, e])
    limit = (len(c) - 1) / FPS
    for p, q in zip(parts, parts[1:]): p[1] = min(p[1], q[0]); 
    for p in parts:
        p[0], p[1] = min(max(p[0], 0), limit), min(max(p[1], 0), limit)
        if p[3]["kind"] != "fast": p[2] = max(p[1] - p[0], 0.1)
        # Drop still time at the end of an action; holds are placed below.
        if p[3]["kind"] not in ("fast", "wait"):
            f0, f1 = int(p[0] * FPS), int(p[1] * FPS); mv = np.flatnonzero(c[f0:f1] > 0.05)
            keep = min(p[1], (f0 + (mv[-1] if len(mv) else 15) + 9) / FPS); p[1] = max(keep, p[0] + .8); p[2] = p[1] - p[0]
    busy = sum(p[2] for p in parts); lead = 0.35 if i else 0.6
    total = max(lead + vd + 0.55, busy + 1.5)
    rest = total - busy; first = min(rest * .28, 1.1) if parts else rest
    last = max((rest - first) / max(len(parts), 1), min(1.0, rest - first)); between = (rest - first - last) / max(len(parts) - 1, 1)
    frames, taps, t = [], [], 0.0
    start = parts[0][0] if parts else limit
    frames += [start] * int(round(first * FPS)); t = first
    for k, (a, b, l, e) in enumerate(parts):
        after = last if k == len(parts) - 1 else between
        n = max(1, int(round(l * FPS)))
        if e["kind"] in ("tap", "hold", "scroll", "swipe") : taps.append((t + e["t"] + off - a, e))
        frames += list(np.linspace(a, b, n)); t += l
        n = int(round(t * FPS)) + int(round(after * FPS)) - len(frames)
        # "settle": hold the finished screen, not the one still loading right after the last tap.
        done = k == len(parts) - 1 and g["steps"][i].get("settle")
        frames += [limit if done else b] * max(n, 0); t += after
    return dict(frames=[int(round(f * FPS)) for f in frames], taps=taps, voice=voice, lead=lead, line=g["steps"][i]["say"])

def talk(line, lead, tail):
    v = speech(line); return dict(frames=[0] * int((lead + len(v) / SR + tail) * FPS), taps=[], voice=v, lead=lead, line=line)
scenes = [talk(g["hook"], 0.5, 0.7)] + [plan(i) for i in range(len(g["steps"]))] + [talk(g["end"], 0.45, 1.5)]
starts = np.cumsum([0] + [len(s["frames"]) for s in scenes]); total = int(starts[-1])

# ---------------------------------------------------------------- layers per scene

shell = phone_shell(); names = g["name"].upper()
def subs(scene, first, keys):
    ch, w = chunks(scene["line"]); t = first / FPS + scene["lead"]; d = len(scene["voice"]) / SR; out = []
    for c, x in zip(ch, w): l = d * x / sum(w); out.append((t, t + l, c, Layer(sub_layer(c, keys)))); t += l
    return out
keyset = lambda title: {re.sub(r"\W", "", w).lower() for w, k in words_of(title) if k} | {"framesort"}
layers, lines = [], []
for i, s in enumerate(scenes):
    step = g["steps"][i - 1] if 0 < i < len(scenes) - 1 else None
    if step:
        layers.append(dict(static=[Layer(tag_layer(f"STEP {i} OF {len(g['steps'])}"))], title=Layer(title_layer(step["title"], 92, 196)[0]),
            rule=(322, names), info=Layer(info_layer("WHERE", step["where"].replace(" > ", " › ").upper(), 1582))))
        lines += subs(s, starts[i], keyset(step["title"]))
    else: layers.append(None); lines += subs(s, starts[i], keyset(g["title"]))

def icon(size):
    im = Image.open(here / "icon.png").convert("RGBA").resize((size, size), Image.LANCZOS)
    m = Image.new("L", (size * 2, size * 2)); ImageDraw.Draw(m).rounded_rectangle((0, 0, size * 2 - 1, size * 2 - 1), size * .46, fill=255); im.putalpha(m.resize((size, size), Image.LANCZOS)); return im

def screen_at(i, back=1):
    r = reader(raw / f"{i}.mp4"); next(r); return r.send(scenes[i + 1]["frames"][-back])

def cover_layers(big):
    """Opening picture: tag, big title, divider, and the phone leaning in the middle."""
    static = Image.new("RGBA", (W, H))
    title, y = title_layer(g["title"], 150 if big else 140, 262, lines=3)
    shot = Image.fromarray(screen_at(g.get("cover", len(g["steps"]) - 2)))
    ph = Image.new("RGBA", (W, H)); ph.paste(shot.resize((PW, PH), Image.LANCZOS), (PX, PY), Image.fromarray(SCREEN[..., 0].astype(np.uint8)))
    base = shell.copy(); base.alpha_composite(ph)
    top = y + 90; k = min(.92, (1540 - top) / PH if not big else (1800 - top) / PH)
    small = base.crop((PX - 90, PY - 90, PX + PW + 90, PY + PH + 90)).rotate(-5, Image.BICUBIC, expand=True)
    small = small.resize((int(small.width * k), int(small.height * k)), Image.LANCZOS)
    static.alpha_composite(small, (max(0, (W - small.width) // 2), max(0, top - 60)))
    ic = icon(130); static.alpha_composite(shadowed(ImageOpsPad(ic)), (W - 220, 66))
    return static, tag_layer(f"GUIDE {number}", 168), title, y + 24
def ImageOpsPad(im, p=30):
    o = Image.new("RGBA", (im.width + 2 * p, im.height + 2 * p)); o.paste(im, (p, p)); return o

intro_static, intro_tag, intro_title, intro_rule = cover_layers(False)
intro = dict(static=[Layer(intro_static), Layer(intro_tag), Layer(info_layer("LEARN", f"{names}", 1582))], title=Layer(intro_title), rule=(intro_rule, "FRAMESORT HOW-TO"))
end_static = Image.new("RGBA", (W, H)); end_static.alpha_composite(shadowed(ImageOpsPad(icon(340)), 22, 14), (340, 560))
f = serif(112); d = ImageDraw.Draw(end_static); t2 = Image.new("RGBA", (W, H)); d2 = ImageDraw.Draw(t2)
a, b = d2.textlength("FRAME", font=f), d2.textlength("SORT", font=f)
d2.text((540 - (a + b) / 2, 1010), "FRAME", font=f, fill=CREAM, anchor="lt"); d2.text((540 - (a + b) / 2 + a, 1010), "SORT", font=f, fill=KEY, anchor="lt")
end = dict(static=[Layer(end_static)], title=Layer(shadowed(t2)), rule=(1185, "FIND  CLEAN  ORGANISE"))
layers[0], layers[-1] = intro, end
shell_l = Layer(shell)

# ---------------------------------------------------------------- drawing

ease = lambda x: (lambda x: x * x * (3 - 2 * x))(min(max(x, 0.0), 1.0))
bg = background(); rng = np.random.default_rng(3)
grain = [np.repeat(rng.normal(0, 1.5, (H, W, 1)), 3, 2) for _ in range(5)]
grain = [(np.maximum(n, 0).astype(np.uint8), np.maximum(-n, 0).astype(np.uint8)) for n in grain]
rule_cache = {}
def rule(y, sub, reach):
    reach = 1.0 if reach >= 1 else min(round(reach, 1), .9); k = (y, sub, reach)
    if k not in rule_cache: rule_cache[k] = Layer(divider(y, sub if reach >= 1 else "", reach))
    return rule_cache[k]
readers = {}
def phone(i, n):
    s, step, l = scenes[i], g["steps"][i - 1], n / FPS
    if i not in readers: readers.clear(); readers[i] = reader(raw / f"{i - 1}.mp4"); next(readers[i])
    src = readers[i].send(s["frames"][n]).copy()
    for t, e in s["taps"]:                                               # touch marks
        k = SW / 1080; dt = l - t; span = e.get("ms", 900 if e["kind"] == "hold" else 0) / 1000
        if -0.35 < dt < span + 0.35:
            p = min(max(dt / span, 0), 1) if span else 0
            x, y = e["x"] + (e.get("x2", e["x"]) - e["x"]) * p, e["y"] + (e.get("y2", e["y"]) - e["y"]) * p
            o = ease((dt + .35) / .2) * ease((span + .35 - dt) / .3); r = int(44 + 26 * ease((dt - span) / .35))
            x, y = int(x * k), int(y * k); y0, x0 = max(y - 80, 0), max(x - 80, 0); roi = src[y0:y + 80, x0:x + 80]; top = roi.copy()
            cv2.circle(top, (x - x0, y - y0), r, (255, 193, 92), -1, cv2.LINE_AA); roi[:] = cv2.addWeighted(top, .42 * o, roi, 1 - .42 * o, 0); top = roi.copy()
            cv2.circle(top, (x - x0, y - y0), r, (255, 226, 160), 5, cv2.LINE_AA); roi[:] = cv2.addWeighted(top, o, roi, 1 - o, 0)
    z, cx, cy = step.get("zoom", (1, .5, .5)); T = len(s["frames"]) / FPS
    z = 1 + (z - 1) * ease((l - .5) / .8) * ease((T - .05 - l) / .7)
    w, h = SW / z, SH / z; x, y = min(max(cx * SW - w / 2, 0), SW - w), min(max(cy * SH - h / 2, 0), SH - h)
    M = np.array([[w / PW, 0, x], [0, h / PH, y]], np.float32)
    return cv2.warpAffine(src, M, (PW, PH), flags=cv2.INTER_LINEAR | cv2.WARP_INVERSE_MAP) if z > 1.001 else cv2.resize(src, (PW, PH), interpolation=cv2.INTER_AREA)

def scene_frame(base, i, n, opacity=1.0):
    """Draws scene i at its frame n over base; the words slide in and out, the phone stays."""
    f = base if opacity >= 1 else base.copy(); l = n / FPS; T = len(scenes[i]["frames"]) / FPS; L = layers[i]; step = 0 < i < len(scenes) - 1
    if step:
        shell_l.draw(f); roi = f[PY:PY + PH, PX:PX + PW]; roi[:] = (phone(i, n).astype(np.uint16) * SCREEN + roi * (255 - SCREEN) + 127) // 255
    out = ease((T - l) / .25) if step and i < len(scenes) - 2 else 1
    into = ease(l / .4) if i else 1
    for s in L["static"]: s.draw(f, min(into, out) if step else 1)
    L["title"].draw(f, min(into, out), (1 - into) * 26)
    y, sub = L["rule"]; reach = 1.0 if (step and i > 1) else ease((l + (0 if i else .4)) / .6); rule(y, sub, reach).draw(f)
    if L.get("info"): L["info"].draw(f, min(into, out))
    return f if opacity >= 1 else cv2.addWeighted(f, opacity, base, 1 - opacity, 0)

def frame(n):
    i = int(np.searchsorted(starts, n, "right")) - 1; k = n - int(starts[i]); t = n / FPS
    z = 1.0 + .10 * n / total; w, h = W / z, H / z; dx = 54 + 30 * np.sin(n / total * 3) - 0
    M = np.array([[1 / z, 0, dx + (W - w) / 2], [0, 1 / z, 96 + (H - h) / 2]], np.float32)
    f = cv2.warpAffine(bg, M, (W, H), flags=cv2.INTER_LINEAR | cv2.WARP_INVERSE_MAP)
    fade = int(.55 * FPS)
    if i in (1, len(scenes) - 1) and k < fade:                           # crossfade from the opening, and to the end card
        f = scene_frame(f, i - 1, len(scenes[i - 1]["frames"]) - 1, 1 - ease(k / fade)); f = scene_frame(f, i, k, ease(k / fade))
    else: f = scene_frame(f, i, k)
    for a, b, _, s in lines:
        if a - .06 <= t < b + .02: s.draw(f, min(ease((t - a + .06) / .12), 1)); break
    p, m_ = grain[n // 3 % 5]; return cv2.subtract(cv2.add(f, p), m_)

out = work / "out"; out.mkdir(exist_ok=True); stem = f"framesort-{g['id']}"
if stills:
    marks = [int(starts[0]) + 40] + [int(starts[i + 1] - 12) for i in range(1, len(scenes) - 1)] + [total - 20]
    ims = []
    for n in marks: ims.append(cv2.resize(frame(n), (405, 720), interpolation=cv2.INTER_AREA))
    sheet = np.concatenate(ims, 1); Image.fromarray(sheet).save(out / f"{stem}-stills.jpg", quality=88)
    print(g["id"], f"{total / FPS:.1f}s", "shifts", [round(s, 2) for s in shifts]); sys.exit()

# ---------------------------------------------------------------- sound, subtitles, cover, video
mix = np.zeros(int(total / FPS * SR) + SR, np.float32)
tt = np.arange(int(.05 * SR)) / SR; click = (np.sin(2 * np.pi * 1500 * tt) * np.exp(-tt * 130) * .05).astype(np.float32)
for i, s in enumerate(scenes):
    a = int((starts[i] / FPS + s["lead"]) * SR); mix[a:a + len(s["voice"])] += s["voice"]
    for t, e in s["taps"]:
        if e["kind"] in ("tap", "hold"): a = int((starts[i] / FPS + max(t - .05, 0)) * SR); mix[a:a + len(click)] += click
sf.write(out / f"{stem}.wav", mix[:int(total / FPS * SR)], SR)
stamp = lambda t: f"{int(t // 3600):02}:{int(t // 60 % 60):02}:{int(t % 60):02},{int(t % 1 * 1000):03}"
(out / f"{stem}.srt").write_text("\n".join(f"{k}\n{stamp(a)} --> {stamp(b)}\n{c}\n" for k, (a, b, c, _) in enumerate(lines, 1)))
(out / f"{stem}.json").write_text(json.dumps(dict(id=g["id"], name=g["name"], length=total / FPS, scenes=[(float(starts[i] / FPS), s["line"]) for i, s in enumerate(scenes)])))
cs, ct, ctt, cy = cover_layers(True); cov = Image.fromarray((bg[96:96 + H, 54:54 + W] * .8).astype(np.uint8)).convert("RGBA")
for l in (cs, ct, ctt, divider(cy, "FRAMESORT HOW-TO")): cov.alpha_composite(l)
cov.convert("RGB").save(out / f"{stem}-cover.jpg", quality=92)
v = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-i", out / f"{stem}.wav",
    "-af", "loudnorm=I=-15:TP=-1.5:LRA=9", "-ar", "48000", "-ac", "2", "-c:a", "aac", "-b:a", "160k", "-c:v", "libx264", "-preset", "veryfast", "-crf", "17", "-threads", "2",
    "-pix_fmt", "yuv420p", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-vf", "scale=out_color_matrix=bt709", "-movflags", "+faststart", out / f"{stem}.mp4"], stdin=subprocess.PIPE)
for n in range(total): v.stdin.write(frame(n).tobytes())
v.stdin.close(); v.wait(); (out / f"{stem}.wav").unlink(); print("done", stem, f"{total / FPS:.1f}s")
