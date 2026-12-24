"""Makes the Apple TV app icon (layered, for the parallax effect) and Top Shelf images in
ios/StreamGoTV/Assets.xcassets from the Roku channel's StreamGo artwork:
python3 tools/make_tv_images.py"""
import json, os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..")
roku = {"__file__": os.path.join(ROOT, "roku", "tools", "make_images.py")}
src = open(roku["__file__"]).read()
exec(src[:src.index("def save(img")] + src[src.index("def brand("):src.index('save(brand((540')], roku)

CAT = os.path.join(ROOT, "ios", "StreamGoTV", "Assets.xcassets")
BRAND = os.path.join(CAT, "App Icon & Top Shelf Image.brandassets")
INFO = {"author": "xcode", "version": 1}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=1)


def back(size):
    return roku["background"](roku["THEMES"]["glass"], size).convert("RGB")


def front(size, text_px):
    """The StreamGo name in its gradient, on a see-through layer."""
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    t = roku["THEMES"]["glass"]
    px = text_px
    while True:
        f = ImageFont.truetype(roku["FONT"], px)
        box = ImageDraw.Draw(img).textbbox((0, 0), "StreamGo", font=f)
        if box[2] - box[0] <= size[0] * 0.78 or px <= 10:
            break
        px -= 2
    w, h = box[2] - box[0], box[3] - box[1]
    grad = roku["hgradient"]((w + 4, h + 4), t[3], t[4])
    mask = Image.new("L", grad.size, 0)
    ImageDraw.Draw(mask).text((-box[0] + 2, -box[1] + 2), "StreamGo", font=f, fill=255)
    grad.putalpha(mask)
    img.alpha_composite(grad, ((size[0] - w) // 2, (size[1] - h) // 2))
    return img


def stack(name, sizes):
    """An image stack: Back and Front layers, each at the given scales."""
    folder = os.path.join(BRAND, name)
    write(os.path.join(folder, "Contents.json"),
          {"layers": [{"filename": "Front.imagestacklayer"}, {"filename": "Back.imagestacklayer"}], "info": INFO})
    for layer, make in (("Front", lambda s: front(s, int(s[1] * 0.3))), ("Back", back)):
        lf = os.path.join(folder, f"{layer}.imagestacklayer")
        write(os.path.join(lf, "Contents.json"), {"info": INFO})
        images = []
        for scale, size in sizes:
            fn = f"{layer.lower()}{'' if scale == '1x' else '@' + scale}.png"
            make(size).save(os.path.join(lf, "Content.imageset", fn), optimize=True) if os.makedirs(os.path.join(lf, "Content.imageset"), exist_ok=True) is None else None
            images.append({"idiom": "tv", "scale": scale, "filename": fn})
        write(os.path.join(lf, "Content.imageset", "Contents.json"), {"images": images, "info": INFO})


def imageset(name, sizes):
    folder = os.path.join(BRAND, name)
    os.makedirs(folder, exist_ok=True)
    images = []
    for scale, size in sizes:
        fn = f"shelf{'' if scale == '1x' else '@' + scale}.png"
        img = back(size)
        img.paste(front(size, int(size[1] * 0.28)), (0, 0), front(size, int(size[1] * 0.28)))
        img.save(os.path.join(folder, fn), optimize=True)
        images.append({"idiom": "tv", "scale": scale, "filename": fn})
    write(os.path.join(folder, "Contents.json"), {"images": images, "info": INFO})


write(os.path.join(CAT, "Contents.json"), {"info": INFO})
write(os.path.join(BRAND, "Contents.json"), {"assets": [
    {"filename": "App Icon - App Store.imagestack", "idiom": "tv", "role": "primary-app-icon", "size": "1280x768"},
    {"filename": "App Icon.imagestack", "idiom": "tv", "role": "primary-app-icon", "size": "400x240"},
    {"filename": "Top Shelf Image Wide.imageset", "idiom": "tv", "role": "top-shelf-image-wide", "size": "2320x720"},
    {"filename": "Top Shelf Image.imageset", "idiom": "tv", "role": "top-shelf-image", "size": "1920x720"},
], "info": INFO})
stack("App Icon.imagestack", [("1x", (400, 240)), ("2x", (800, 480))])
stack("App Icon - App Store.imagestack", [("1x", (1280, 768))])
imageset("Top Shelf Image.imageset", [("1x", (1920, 720)), ("2x", (3840, 1440))])
imageset("Top Shelf Image Wide.imageset", [("1x", (2320, 720)), ("2x", (4640, 1440))])
print("ok")
