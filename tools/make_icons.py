"""Draws the launcher icon as PNGs for Android 7 and earlier (Fire OS 5 and 6), which have no
adaptive icons and can't draw the gradient in the vector one: python3 tools/make_icons.py"""
from PIL import Image, ImageDraw

def quad(p0, p1, p2, n=12):
    return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0],
             (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1]) for t in (i / n for i in range(1, n + 1))]

# The play shape from drawable/ic_launcher_foreground.xml, in its 108-unit space.
shape = [(30, 28), (30, 80)] + quad((30, 80), (30, 86), (36, 83)) + [(80, 58)] + quad((80, 58), (85, 54), (80, 50)) \
    + [(36, 25)] + quad((36, 25), (30, 22), (30, 28))
hole = [(44, 44), (44, 64), (61, 54)]

def icon(px):
    S = 4  # drawn large, then shrunk, for smooth edges
    big = px * S
    # A legacy icon shows the middle 72 of the 108 units (the adaptive icon's safe zone).
    scale = big / 72.0
    def at(pts): return [((x - 18) * scale, (y - 18) * scale) for x, y in pts]
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    ImageDraw.Draw(img).rounded_rectangle([0, 0, big - 1, big - 1], radius=big // 6, fill=(0x0B, 0x0E, 0x17, 255))
    grad = Image.new("RGBA", (big, big))
    c1, c2 = (0x22, 0xD3, 0xEE), (0x8B, 0x5C, 0xF6)
    gp = grad.load()
    for y in range(big):
        for x in range(big):
            t = max(0.0, min(1.0, ((x / scale + 18 - 30) + (y / scale + 18 - 28)) / ((82 - 30) + (80 - 28))))
            gp[x, y] = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (255,)
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).polygon(at(shape), fill=255)
    img.paste(grad, (0, 0), mask)
    ImageDraw.Draw(img).polygon(at(hole), fill=(0x0B, 0x0E, 0x17, 255))
    return img.resize((px, px), Image.LANCZOS)

for folder, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    import os
    d = f"app/src/main/res/mipmap-{folder}"
    os.makedirs(d, exist_ok=True)
    icon(px).save(f"{d}/ic_launcher.png", optimize=True)
    print(d)
