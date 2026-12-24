"""Adds the extras the guide videos need to the sample library: more invented papers and screenshots,
look-alike and blurred shots, one very large photo and a few videos.

Usage: more_samples.py LIBRARY_DIR   (after make_library.py)
"""
import datetime as dt, os, pathlib, shutil, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

out = pathlib.Path(sys.argv[1])
now = dt.datetime.now(dt.timezone.utc).replace(tzinfo=None)
camera = out / "DCIM/Camera"
shots = sorted(p for p in camera.glob("IMG_2*.jpg"))[::-1]          # newest first
DEJAVU = "/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf"
font = lambda size, bold=False: ImageFont.truetype(DEJAVU % ("-Bold" if bold else ""), size)

def save(im, path, when, quality=93):
    path = out / path
    path.parent.mkdir(parents=True, exist_ok=True)
    exif = Image.Exif()
    exif[0x0132] = exif.get_ifd(0x8769)[0x9003] = when.strftime("%Y:%m:%d %H:%M:%S")
    im.save(path, quality=quality, exif=exif)
    touch(path, when)

def touch(path, when):
    t = when.replace(tzinfo=dt.timezone.utc).timestamp()
    os.utime(path, (t, t))

# ---- papers on a desk, all invented
def paper(name, lines, days, accent="#1D4ED8"):
    im = Image.new("RGB", (1200, 1600), "#8A6B4B")
    d = ImageDraw.Draw(im)
    for y in range(0, 1600, 160): d.line((0, y, 1200, y), fill="#7B5E40", width=5)
    d.rectangle((130, 180, 1090, 1440), fill="#5F4830")
    d.rectangle((115, 160, 1075, 1420), fill="#FEFDF8")
    y = 220
    for i, l in enumerate(lines):
        big = i == 0
        d.text((175, y), l, font=font(54 if big else 36, big), fill=accent if big else "#1F2937")
        y += 104 if big else 66
    save(im, f"Pictures/Papers/{name}.jpg", now - dt.timedelta(days=days))

paper("prescription", ["Green Valley Clinic", "Dr. A. Sample, MBBS", "Prescription", "", "Patient name: Sample Patient", "Date: 02/12/2026", "",
    "Rx", "Tab Paracetamol 500 mg", "Dosage: 1 tablet twice a day", "for 3 days after food", "", "Diagnosis: viral fever", "Review after 5 days"], 11, "#047857")
paper("lab_report", ["City Medical Lab", "Lab report", "", "Patient name: Sample Patient", "Haemoglobin      13.8 g/dL", "Glucose          92 mg/dL",
    "Cholesterol      170 mg/dL", "Platelet count   2.4 lakh", "", "Reference range shown to doctor"], 12, "#B91C1C")
paper("warranty_card", ["Warranty Card", "Product: Table Fan", "Model no: TF-200", "Serial no: 000000123", "Date of purchase: 10/11/2026",
    "Warranty period: 2 years", "", "Keep this card for service.", "Customer care: 000 000 000"], 13, "#6D28D9")
paper("hotel_booking", ["Hotel Booking", "Blue Bay Beach Resort, Goa", "Booking confirmed", "", "Booking ID: 0000001", "Check-in: 28/12/2026", "Check-out: 31/12/2026",
    "Guests: 2 adults", "Room: Sea view", "Total: Rs 9,600"], 14, "#0E7490")

# ---- screenshots
def screen(lines, days, bg, ink, order=0):
    im = Image.new("RGB", (1080, 1920), bg)
    d = ImageDraw.Draw(im)
    y = 260
    for i, l in enumerate(lines):
        d.text((90, y), l, font=font(72 if i == 0 else 44, i == 0), fill=ink)
        y += 140 if i == 0 else 82
    t = now - dt.timedelta(days=days, minutes=order)
    p = out / "Pictures/Screenshots" / f"Screenshot_{t:%Y%m%d-%H%M%S}.png"
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p); touch(p, t)

screen(["Exam timetable", "Mon  Mathematics  9:30", "Tue  Physics  9:30", "Wed  Chemistry  9:30", "Fri  English  9:30", "", "Bring your hall ticket"], 7, "#EEF2FF", "#312E81")
screen(["Happy New Year", "Wishing you joy and", "good health in 2027"], 8, "#7F1D1D", "#FDE68A")
screen(["Order delivered", "Your parcel is here", "Order no: 000-111", "Amount paid Rs 499", "Cash on delivery"], 10, "#FFFFFF", "#111827")

# ---- replace the look-alikes and blurred shots with ones named like normal photos
for p in list(camera.glob("IMG_burst_*")) + list(camera.glob("IMG_blur_*")): p.unlink()
def name(t): return f"DCIM/Camera/IMG_{t:%Y%m%d_%H%M%S}.jpg"
for n, i in enumerate((12, 25, 30, 42)):
    im = Image.open(shots[i]).convert("RGB")
    if im.height > im.width:        # wide, so that the Compare page's buttons fit on a 1080 x 1920 screen
        t = im.height // 5; im = im.crop((0, t, im.width, t + im.width * 3 // 4))
    w, h = im.size
    for k in range(3):
        c = 1 + 2 * k
        v = im.crop((c * 2, c, w - 12 + c * 2, h - 8 + c)).resize((w, h))
        t = now - dt.timedelta(days=60 + 4 * n, seconds=6 * k)
        v = ImageEnhance.Brightness(v).enhance((1.0, 1.03, 0.97)[k])
        if k == 2: v = v.filter(ImageFilter.GaussianBlur(3))
        save(v, name(t), t)
for n, i in enumerate((5, 15, 36, 50, 58)):
    t = now - dt.timedelta(days=80 + 3 * n)
    save(Image.open(shots[i]).convert("RGB").filter(ImageFilter.GaussianBlur(16)), name(t), t)

# ---- very large photos
for n, i in enumerate((3, 20)):
    im = Image.open(shots[i]).convert("RGB")
    im = im.resize((im.width * 2, im.height * 2), Image.LANCZOS)
    a = np.asarray(im).astype(np.int16) + np.random.default_rng(n).integers(-9, 10, (im.height, im.width, 1), dtype=np.int16)
    t = now - dt.timedelta(days=100 + n)
    save(Image.fromarray(a.clip(0, 255).astype(np.uint8)), name(t), t, 99)

# ---- videos: slow camera moves over the sample photos
def video(src, path, when, seconds, rate, move="in", noise=0):
    path = out / path
    path.parent.mkdir(parents=True, exist_ok=True)
    z = {"in": "1+0.18*on/{n}", "out": "1.18-0.18*on/{n}", "pan": "1.15"}[move].format(n=seconds * 30)
    x = f"(iw-iw/zoom)*on/{seconds * 30}" if move == "pan" else "iw/2-(iw/zoom/2)"
    vf = f"scale=2880:1620:force_original_aspect_ratio=increase,crop=2880:1620,zoompan=z='{z}':x='{x}':y='ih/2-(ih/zoom/2)':d={seconds * 30}:s=1280x720:fps=30"
    if noise: vf += f",noise=alls={noise}:allf=t"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", src, "-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo", "-vf", vf, "-t", str(seconds),
        "-c:v", "libx264", "-preset", "veryfast", "-b:v", rate, "-pix_fmt", "yuv420p", "-c:a", "aac", "-movflags", "+faststart",
        "-metadata", f"creation_time={when:%Y-%m-%dT%H:%M:%SZ}", path], check=True)
    touch(path, when)
    return path
def vid(days, i, move, **k):
    t = now - dt.timedelta(days=days, minutes=40)
    return video(shots[i], f"DCIM/Camera/VID_{t:%Y%m%d_%H%M%S}.mp4", t, k.pop("seconds", 12), k.pop("rate", "4M"), move, **k)
with ThreadPoolExecutor(4) as ex:
    first = ex.submit(vid, 0, 7, "pan", seconds=14)
    t = now - dt.timedelta(days=3)
    jobs = [first, ex.submit(vid, 1, 12, "in"), ex.submit(vid, 2, 24, "pan", seconds=18), ex.submit(vid, 5, 33, "out"), ex.submit(vid, 9, 42, "pan", seconds=9),
        ex.submit(vid, 33, 60, "in", seconds=40, rate="30M", noise=40),    # over 100 MB
        ex.submit(vid, 800, 61, "out", seconds=20),                        # over two years old
        ex.submit(video, shots[48], f"WhatsApp/Media/WhatsApp Video/VID-{t:%Y%m%d}-WA0004.mp4", t, 8, "1500k", "in")]
    first = [j.result() for j in jobs][0]
copy = out / "Download" / first.name
copy.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(first, copy)
print(sum(1 for f in out.rglob("*") if f.is_file()), "files,", sum(f.stat().st_size for f in out.rglob("*") if f.is_file()) // 2**20, "MB")
