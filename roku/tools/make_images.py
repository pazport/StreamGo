"""Generates the Roku channel's images: per-theme backgrounds, buttons, focus rings, gloss
and masks, plus the channel icon and splash. Run: python3 roku/tools/make_images.py"""
import os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..", "images")
FONT = "/usr/share/fonts/opentype/inter/Inter-ExtraBold.otf"
FONT_LIGHT = "/usr/share/fonts/opentype/inter/Inter-Light.otf"

THEMES = {
    # id: bg, glowA, glowB, primary, secondary, surfaceHigh, edge, glossy, cardR, btnR
    "glass":  ("#070B18", (29, 78, 216, 85), (124, 58, 237, 85), "#22D3EE", "#8B5CF6", "#1C2438", (255, 255, 255, 36), True, 20, 999),
    "aurora": ("#0A0618", (15, 118, 110, 102), (190, 24, 93, 102), "#2DD4BF", "#EC4899", "#261B42", (255, 255, 255, 56), True, 26, 24),
    "oled":   ("#000000", None, None, "#22D3EE", "#22D3EE", "#1F1F1F", (31, 31, 31, 255), False, 12, 14),
    "slate":  ("#1B1F2A", None, None, "#818CF8", "#6366F1", "#2C3244", (44, 50, 68, 255), False, 24, 20),
    "frost":  ("#E8EEFB", (199, 210, 254, 255), (186, 230, 253, 255), "#4F46E5", "#0EA5E9", "#FFFFFF", (255, 255, 255, 230), True, 20, 999),
}

def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))

def glow(img, center, radius, color):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x, y = center
    d.ellipse([x - radius, y - radius, x + radius, y + radius], fill=color)
    layer = layer.filter(ImageFilter.GaussianBlur(radius * 0.45))
    img.alpha_composite(layer)

def background(t, size):
    bg, ga, gb = rgb(t[0]) + (255,), t[1], t[2]
    img = Image.new("RGBA", size, bg)
    w, h = size
    if ga: glow(img, (int(w * 0.12), int(h * 0.05)), int(max(w, h) * 0.38), ga)
    if gb: glow(img, (int(w * 0.9), int(h * 0.95)), int(max(w, h) * 0.42), gb)
    return img

def hgradient(size, c1, c2):
    w, h = size
    base = Image.new("RGBA", size)
    a, b = rgb(c1), rgb(c2)
    px = base.load()
    for x in range(w):
        f = x / max(1, w - 1)
        col = tuple(int(a[i] + (b[i] - a[i]) * f) for i in range(3)) + (255,)
        for y in range(h): px[x, y] = col
    return base

def rounded_mask(size, r):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], radius=min(r, min(size) // 2), fill=255)
    return m

def gloss_overlay(size, strength, r):
    """Top-half shine for buttons."""
    w, h = size
    g = Image.new("RGBA", size, (0, 0, 0, 0))
    px = g.load()
    for y in range(h // 2):
        a = int(255 * strength * (1 - y / (h / 2)) + 255 * strength * 0.15)
        for x in range(w): px[x, y] = (255, 255, 255, min(255, a))
    g.putalpha(Image.composite(g.getchannel("A"), Image.new("L", size, 0), rounded_mask(size, r)))
    return g

def nine_patch(img, stretch_x, stretch_y, content=None):
    """Adds Android/Roku 9-patch guides: 1px border, black where it may stretch."""
    w, h = img.size
    out = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0))
    out.paste(img, (1, 1))
    d = ImageDraw.Draw(out)
    d.line([(1 + stretch_x[0], 0), (1 + stretch_x[1], 0)], fill=(0, 0, 0, 255))
    d.line([(0, 1 + stretch_y[0]), (0, 1 + stretch_y[1])], fill=(0, 0, 0, 255))
    if content:
        cx, cy = content
        d.line([(1 + cx[0], h + 1), (1 + cx[1], h + 1)], fill=(0, 0, 0, 255))
        d.line([(w + 1, 1 + cy[0]), (w + 1, 1 + cy[1])], fill=(0, 0, 0, 255))
    return out

def button(t, focused):
    h = 72
    r = min(t[9], h // 2)
    w = max(2 * r + 40, 120)
    body = hgradient((w, h), t[3], t[4])
    if t[7]: body.alpha_composite(gloss_overlay((w, h), 0.38 if focused else 0.3, r))
    if not focused: body = Image.blend(body, Image.new("RGBA", (w, h), rgb(t[0]) + (255,)), 0.12)
    body.putalpha(rounded_mask((w, h), r))
    if focused:
        ring = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        ImageDraw.Draw(ring).rounded_rectangle([1, 1, w - 2, h - 2], radius=r, outline=(255, 255, 255, 235), width=4)
        body.alpha_composite(ring)
    return nine_patch(body, (r, w - r - 1), (r, h - r - 1))

def plain_button(t, focused):
    h = 72
    r = min(t[9], h // 2)
    w = max(2 * r + 40, 120)
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    fill = rgb(t[5]) + (255,)
    d.rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=fill,
                        outline=(255, 255, 255, 235) if focused else t[6], width=4 if focused else 2)
    if t[7]: img.alpha_composite(gloss_overlay((w, h), 0.14, r))
    return nine_patch(img, (r, w - r - 1), (r, h - r - 1))

def focus_ring(t, r):
    """The list's focus ring. Its 9-patch content area (the guides on the right and bottom) is
    the inside of the ring, so Roku draws the ring just outside the selected item, hugging it:
    the ring's inner edge is nearly square, like the cards."""
    pad = 11
    R = 4 + pad  # the cards' corners are square (rounding them is slow to draw in lists)
    s = 2 * R + 40
    grad = hgradient((s, s), t[3], t[4])
    ring = Image.new("L", (s, s), 0)
    ImageDraw.Draw(ring).rounded_rectangle([0, 0, s - 1, s - 1], radius=R, outline=255, width=9)
    grad.putalpha(ring)
    # A white line inside the colour, so the ring shows on any picture and on a TV across the room.
    ImageDraw.Draw(grad).rounded_rectangle([8, 8, s - 9, s - 9], radius=max(R - 8, 2), outline=(255, 255, 255, 255), width=3)
    return nine_patch(grad, (R, s - R - 1), (R, s - R - 1), ((pad, s - pad - 1), (pad, s - pad - 1)))

def card_gloss(size, glossy):
    w, h = size
    g = Image.new("RGBA", size, (0, 0, 0, 0))
    if glossy:
        px = g.load()
        for y in range(h):
            for x in range(w):
                f = (x / w + y / h) / 0.7
                if f < 1: px[x, y] = (255, 255, 255, int(80 * (1 - f)))
    return g

def shade(t, size):
    """Fades artwork into the background: dimmed everywhere so text reads on any picture,
    and more from the left (where the text is), the top and the bottom."""
    w, h = size
    c = rgb(t[0])
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    px = img.load()
    for y in range(h):
        fy = max(0.0, (y / h - 0.5) / 0.5)
        ft = max(0.0, (0.3 - y / h) / 0.3)
        for x in range(w):
            fx = max(0.0, 1 - x / w)
            a = min(1.0, 0.6 + 0.37 * fx ** 1.2 + 0.9 * fy ** 1.5 + 0.2 * ft)
            px[x, y] = c + (int(255 * a),)
    return img

def swatch(t):
    w, h = 300, 170
    img = background(t, (w, h))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([18, 18, 68, 92], radius=max(4, t[8] // 3), fill=(96, 165, 250, 255))
    b = hgradient((120, 40), t[3], t[4])
    if t[7]: b.alpha_composite(gloss_overlay((120, 40), 0.4, 20))
    b.putalpha(rounded_mask((120, 40), min(t[9], 20)))
    img.alpha_composite(b, (w - 138, h - 58))
    return img

def save(img, *parts):
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if path.endswith(".jpg"): img.convert("RGB").save(path, quality=88)
    else: img.save(path, optimize=True)

for tid, t in THEMES.items():
    # Backgrounds are drawn at half size and scaled up: they're soft glows anyway.
    save(background(t, (960, 540)).resize((1920, 1080), Image.BILINEAR), "themes", tid, "bg.jpg")
    save(shade(t, (480, 270)).resize((1920, 1080), Image.BILINEAR), "themes", tid, "shade.png")
    save(button(t, False), "themes", tid, "btn.9.png")
    save(button(t, True), "themes", tid, "btn_focus.9.png")
    save(plain_button(t, False), "themes", tid, "btn2.9.png")
    save(plain_button(t, True), "themes", tid, "btn2_focus.9.png")
    save(focus_ring(t, 4), "themes", tid, "focus.9.png")
    save(card_gloss((240, 360), t[7]), "themes", tid, "gloss.png")
    m = rounded_mask((240, 360), t[8]); save(Image.merge("RGBA", (m, m, m, m)), "themes", tid, "mask_poster.png")
    m = rounded_mask((426, 240), t[8]); save(Image.merge("RGBA", (m, m, m, m)), "themes", tid, "mask_wide.png")
    save(swatch(t), "themes", tid, "swatch.png")

m = Image.new("L", (200, 200), 0); ImageDraw.Draw(m).ellipse([0, 0, 199, 199], fill=255)
save(Image.merge("RGBA", (m, m, m, m)), "mask_circle.png")
# Small lock for PIN-protected users.
lock = Image.new("RGBA", (40, 48), (0, 0, 0, 0)); d = ImageDraw.Draw(lock)
d.rounded_rectangle([8, 2, 32, 30], radius=12, outline=(255, 255, 255, 255), width=5)
d.rounded_rectangle([2, 20, 38, 46], radius=6, fill=(255, 255, 255, 255))
save(lock, "lock.png")
# Darkens the lower part of a selected poster, under its description.
fade = Image.new("RGBA", (8, 256), (0, 0, 0, 0))
for y in range(256):
    f = y / 255
    a = 0.15 + (0.7 - 0.15) * min(f / 0.35, 1) + (0.92 - 0.7) * max((f - 0.35) / 0.65, 0)
    for x in range(8): fade.putpixel((x, y), (0, 0, 0, int(a * 255)))
save(fade, "fade_bottom.png")
# Tick on watched tiles: a white check on a dark circle.
S = 4  # drawn large, then shrunk, for smooth edges
tk = Image.new("RGBA", (40 * S, 40 * S), (0, 0, 0, 0)); d = ImageDraw.Draw(tk)
d.ellipse([0, 0, 40 * S - 1, 40 * S - 1], fill=(0, 0, 0, 170))
d.line([(11 * S, 21 * S), (17 * S, 27 * S), (29 * S, 14 * S)], fill=(255, 255, 255, 255), width=4 * S, joint="curve")
save(tk.resize((40, 40), Image.LANCZOS), "tick.png")
# White pixel, tinted by blendColor for bars and fills.
save(Image.new("RGBA", (4, 4), (255, 255, 255, 255)), "white.png")

def brand(size, title_px):
    t = THEMES["glass"]
    img = background(t, size)
    text = "StreamGo"
    tw = img.size[0]
    # Shrinks the name until it fits with a margin either side.
    while True:
        f = ImageFont.truetype(FONT, title_px)
        bbox = ImageDraw.Draw(img).textbbox((0, 0), text, font=f)
        if bbox[2] - bbox[0] <= tw * 0.8 or title_px <= 10: break
        title_px -= 2
    w, h = bbox[2] - bbox[0], bbox[3] - bbox[1]
    grad = hgradient((w + 4, h + 4), t[3], t[4])
    mask = Image.new("L", grad.size, 0)
    ImageDraw.Draw(mask).text((-bbox[0] + 2, -bbox[1] + 2), text, font=f, fill=255)
    grad.putalpha(mask)
    img.alpha_composite(grad, ((tw - w) // 2, (size[1] - h) // 2 - title_px // 8))
    return img

save(brand((540, 405), 120), "icon_fhd.png")
save(brand((290, 218), 64), "icon_hd.png")
save(brand((1920, 1080), 220), "splash_fhd.jpg")
save(brand((1280, 720), 150), "splash_hd.jpg")
print("ok")
