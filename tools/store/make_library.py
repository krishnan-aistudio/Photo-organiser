"""Builds the sample photo library shown in the Google Play screenshots.

Photos are CC0 (public domain) pictures listed in photos.json, without people; the paperwork in docs/ is
invented. Usage: make_library.py OUT_DIR  (then push OUT_DIR to /sdcard with `adb push -a`).
"""
import datetime as dt, io, json, os, pathlib, shutil, sys, urllib.request
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageEnhance, ImageFilter, ImageOps

here = pathlib.Path(__file__).parent
out = pathlib.Path(sys.argv[1])
now = dt.datetime.now(dt.timezone.utc).replace(tzinfo=None)

def save(im, path, when):
    """Saves a JPEG with its taken date in the EXIF and as the file time."""
    path = out / path
    path.parent.mkdir(parents=True, exist_ok=True)
    exif = Image.Exif()
    stamp = when.strftime("%Y:%m:%d %H:%M:%S")
    exif[0x0132] = stamp
    exif.get_ifd(0x8769)[0x9003] = stamp
    im.save(path, quality=93, exif=exif)
    t = when.replace(tzinfo=dt.timezone.utc).timestamp()
    os.utime(path, (t, t))
    return path

def taken(p):
    # Newest first in list order; "today" stays before the current time.
    return now - dt.timedelta(days=p["days"], minutes=2 + p["order"])

def fetch(p):
    raw = urllib.request.urlopen(p["url"], timeout=60).read()
    im = Image.open(io.BytesIO(raw))
    im = ImageOps.exif_transpose(im).convert("RGB")
    im.thumbnail((2600, 2600))
    return im

photos = json.load(open(here / "photos.json"))
with ThreadPoolExecutor(8) as ex:
    images = list(ex.map(fetch, photos))
paths = []
for p, im in zip(photos, images):
    t = taken(p)
    trip = p["days"] == 2
    folder = "Pictures/Hill trip" if trip else "Pictures/Edited" if p["days"] == 21 else "DCIM/Camera"
    paths.append(save(im, f"{folder}/IMG_{t:%Y%m%d_%H%M%S}.jpg", t))

# Exact copies, look-alikes and blurred shots, for Clean up.
for n, i in enumerate((1, 2, 11, 17, 34, 40)):
    dst = out / "Download" / f"{paths[i].stem}_copy.jpg"
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(paths[i], dst)
    t = (now - dt.timedelta(days=95 + n)).timestamp()
    os.utime(dst, (t, t))
for n, i in enumerate((12, 10, 28, 35)):
    im = images[i]
    w, h = im.size
    for k, (cut, light) in enumerate(((0.985, 1.05), (0.975, 0.96))):
        v = im.crop((0, 0, int(w * cut), int(h * cut)))
        save(ImageEnhance.Brightness(v).enhance(light), f"DCIM/Camera/IMG_burst_{n}{k}.jpg", now - dt.timedelta(days=110 + n, seconds=5 * k))
for n, i in enumerate((15, 50, 58)):
    save(images[i].filter(ImageFilter.GaussianBlur(16)), f"DCIM/Camera/IMG_blur_{n}.jpg", now - dt.timedelta(days=120 + n))

# Paperwork and screenshots.
for n, f in enumerate(sorted((here / "docs").iterdir())):
    t = now - dt.timedelta(days=16 + n)
    if f.suffix == ".png":
        dst = out / "Pictures/Screenshots" / f"Screenshot_{t:%Y%m%d-%H%M%S}.png"
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(f, dst)
        os.utime(dst, (t.timestamp(), t.timestamp()))
    else:
        save(Image.open(f).convert("RGB"), f"Pictures/Papers/{f.name}", t)
print(sum(1 for f in out.rglob("*") if f.is_file()), "files")
