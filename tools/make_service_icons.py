"""StreamGo's own pictures for the three kinds of server on the Roku's first screen (the same
designs as the Android app's ServerIcon): not the services' logos. Writes
roku/images/service_{emby,plex,jellyfin}.png."""
import math
from pathlib import Path
from PIL import Image, ImageDraw

S = 4  # drawn 4x larger, then shrunk, for smooth edges
SIZE = 220
out = Path(__file__).resolve().parent.parent / "roku" / "images"


def gradient(w, h, a, b):
    img = Image.new("RGBA", (w, h))
    px = img.load()
    for y in range(h):
        for x in range(w):
            t = (x + y) / (w + h - 2)
            px[x, y] = tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)
    return img


def play(d, cx, cy, s):
    cx += s * 0.12
    d.polygon([(cx - s * 0.5, cy - s * 0.6), (cx + s * 0.6, cy), (cx - s * 0.5, cy + s * 0.6)], fill="white")


def make(kind):
    n = SIZE * S
    if kind == "plex":
        img = gradient(n, n, (0xF5, 0xB8, 0x2E), (0xD9, 0x8A, 0x00))
        d = ImageDraw.Draw(img)
        play(d, n / 2, n / 2, n * 0.36)
    elif kind == "jellyfin":
        img = gradient(n, n, (0xAA, 0x5C, 0xC3), (0x00, 0xA4, 0xDC))
        d = ImageDraw.Draw(img)
        cx, cy = n / 2, n * 0.68
        w = int(n * 0.055)
        for r in (0.34, 0.24, 0.14):
            rad = n * r
            d.arc([cx - rad, cy - rad, cx + rad, cy + rad], 180, 360, fill="white", width=w)
            for ang in (180, 360):  # round ends
                x = cx + rad * math.cos(math.radians(ang)); y = cy
                d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill="white")
        dot = n * 0.045
        d.ellipse([cx - dot, cy - dot, cx + dot, cy + dot], fill="white")
    else:
        img = gradient(n, n, (0x6C, 0xCB, 0x5F), (0x2E, 0x8B, 0x3A))
        d = ImageDraw.Draw(img)
        r = n * 0.30
        d.ellipse([n / 2 - r, n / 2 - r, n / 2 + r, n / 2 + r], outline="white", width=int(n * 0.06))
        play(d, n / 2, n / 2, n * 0.22)
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, n - 1, n - 1], radius=int(n * 0.16), fill=255)
    img.putalpha(mask)
    img.resize((SIZE, SIZE), Image.LANCZOS).save(out / f"service_{kind}.png", optimize=True)


for k in ("emby", "plex", "jellyfin"):
    make(k)
print("ok")
