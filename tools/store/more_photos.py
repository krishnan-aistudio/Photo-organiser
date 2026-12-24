"""Fills the sample library with extra crops of its photos, so a scan lasts long enough to film.

Usage: more_photos.py LIBRARY_DIR COUNT  (after make_library.py)
"""
import datetime as dt, os, pathlib, random, sys
from concurrent.futures import ProcessPoolExecutor
from PIL import Image, ImageOps

out = pathlib.Path(sys.argv[1])
count = int(sys.argv[2])
camera = out / "DCIM/Camera"
originals = sorted(camera.glob("IMG_2*.jpg"))
now = dt.datetime.now(dt.timezone.utc).replace(tzinfo=None)

def make(n):
    rnd = random.Random(n)
    im = Image.open(originals[n % len(originals)]).convert("RGB")
    w, h = im.size
    cut = rnd.uniform(0.55, 0.8)
    x, y = rnd.uniform(0, 1 - cut) * w, rnd.uniform(0, 1 - cut) * h
    im = im.crop((int(x), int(y), int(x + w * cut), int(y + h * cut)))
    if rnd.random() < 0.5:
        im = ImageOps.mirror(im)
    when = now - dt.timedelta(days=130 + n // 4, minutes=n * 7)
    exif = Image.Exif()
    exif[0x0132] = when.strftime("%Y:%m:%d %H:%M:%S")
    exif.get_ifd(0x8769)[0x9003] = exif[0x0132]
    path = camera / f"IMG_more_{n:04d}.jpg"
    im.save(path, quality=90, exif=exif)
    t = when.replace(tzinfo=dt.timezone.utc).timestamp()
    os.utime(path, (t, t))

if __name__ == "__main__":
    with ProcessPoolExecutor() as ex:
        list(ex.map(make, range(count)))
    print(count, "extra photos")
