"""Puts a raw scan recording (scan-video.sh) beside a list of its steps, with a ring at every tap.

The recording is shown whole and at real speed.
Usage: edit_scan_video.py RAW_DIR NAME ANDROID_VERSION FINISHED_AT OUT.mp4   (FINISHED_AT: second the scan ends on film)
"""
import pathlib, subprocess, sys, tempfile
from PIL import Image, ImageDraw, ImageFont

raw, name, android, finished, out = pathlib.Path(sys.argv[1]), sys.argv[2], sys.argv[3], float(sys.argv[4]), sys.argv[5]
W, H = 2560, 1440
PW = 810                                   # phone width at full height (9:16)
PX = 150
FONT = "/usr/share/fonts/opentype/inter/Inter-%s.otf"
font = lambda weight, size: ImageFont.truetype(FONT % weight, size)

start, steps, taps = None, {}, []
for line in open(raw / f"{name}.events"):
    t, kind, *rest = line.split()
    start = start or float(t)
    t = float(t) - start
    if kind == "step": steps[rest[0]] = t
    if kind == "tap": taps.append((t, int(rest[0]), int(rest[1])))
length = float(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", raw / f"{name}.mp4"]))
STEPS = [
    (0, "Open FrameSort", ""),
    (steps["organise"], "Open the Organise tab", ""),
    (steps["scan"], "Tap Scan", "The user starts the scan. It sorts photos on the phone."),
    (steps["leave"], "Leave the app", "The scan carries on in the background."),
    (steps["shade"], "Check the notification", "It shows the live progress of the scan."),
    (steps["other"], "Use another app", "The scan is still running, and the count keeps rising."),
    (steps["back"], "Return to FrameSort", "The app shows the same scan, further along."),
    (finished, "Scan finished", "The notification goes away by itself."),
]
tmp = pathlib.Path(tempfile.mkdtemp())
def panel(now):
    im = Image.new("RGB", (W, H), "#0E1F1C"); d = ImageDraw.Draw(im)
    x = PX + PW + 170
    d.text((x, 110), "FrameSort: background photo scan", font=font("Bold", 62), fill="white")
    y = 262
    for i, (_, title, note) in enumerate(STEPS):
        on = i == now
        d.ellipse((x, y, x + 60, y + 60), fill="#7DF5C4" if on else "#2B5A50" if i < now else "#1C3732")
        d.text((x + 30, y + 30), str(i + 1), font=font("Bold", 32), fill="#0E1F1C" if on else "#B9CFC9", anchor="mm")
        d.text((x + 96, y + 30), title, font=font("Bold" if on else "Medium", 48 if on else 42), fill="white" if on else "#9DB8B1", anchor="lm")
        if on and note:
            d.text((x + 96, y + 78), note, font=font("Regular", 38), fill="#D5E5E0")
        y += 150 if on and note else 104
    d.text((x, H - 112), f"Android {android} emulator, sample photos, real speed", font=font("Regular", 34), fill="#9DB8B1")
    p = tmp / f"p{now}.png"; im.save(p); return p
ring = Image.new("RGBA", (480, 480)); ImageDraw.Draw(ring).ellipse((20, 20, 460, 460), fill=(255, 193, 60, 110), outline=(255, 193, 60, 255), width=36)
ring.resize((120, 120), Image.LANCZOS).save(tmp / "ring.png")

# The panels play as one slideshow; the phone and the rings go on top.
listing = ""
for i, s in enumerate(STEPS):
    end = STEPS[i + 1][0] if i + 1 < len(STEPS) else length
    p = panel(i); listing += f"file '{p}'\nduration {end - s[0]:.3f}\n"
(tmp / "list.txt").write_text(listing + f"file '{p}'\n")
k = PW / 1080
f = f"[0:v]fps=30[bg];[1:v]fps=30,scale={PW}:{H}[ph];[bg][ph]overlay={PX}:0:eof_action=repeat[v0];[2:v]split={len(taps)}" + "".join(f"[r{i}]" for i in range(len(taps))) + ";"
for i, (t, x, y) in enumerate(taps):
    f += f"[v{i}][r{i}]overlay={PX + x * k - 60:.0f}:{y * k - 60:.0f}:enable='between(t,{t - .7:.2f},{t + .3:.2f})'[v{i + 1}];"
f = f.rstrip(";")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", tmp / "list.txt", "-i", raw / f"{name}.mp4", "-i", tmp / "ring.png",
    "-filter_complex", f, "-map", f"[v{len(taps)}]", "-t", f"{length:.2f}", "-c:v", "libx264", "-preset", "veryfast", "-crf", "19", "-pix_fmt", "yuv420p", "-movflags", "+faststart", out], check=True)
