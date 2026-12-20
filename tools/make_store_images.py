"""Makes the Amazon Appstore images in store/amazon from the app's own icon and the Roku
channel's StreamGo artwork: python3 tools/make_store_images.py"""
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..")
OUT = os.path.join(ROOT, "store", "amazon")

def defs(path, stop):
    """The definitions at the top of a generator script, without the part that writes files."""
    src = open(path).read()
    return src[:src.index(stop)]

icons = {}
exec(defs(os.path.join(HERE, "make_icons.py"), "for folder, px in"), icons)
roku = {"__file__": os.path.join(ROOT, "roku", "tools", "make_images.py")}
src = open(roku["__file__"]).read()
exec(src[:src.index("def save(img")] + src[src.index("def brand("):src.index('save(brand((540')], roku)

os.makedirs(OUT, exist_ok=True)
def out(img, name):
    path = os.path.join(OUT, name)
    img.convert("RGB").save(path, optimize=True) if name.endswith(".jpg") else img.save(path, optimize=True)
    print(path, img.size)

out(icons["icon"](512), "icon-512.png")
out(icons["icon"](114), "icon-114.png")
# The tile on the Fire TV home screen, and the full-screen background behind the listing.
out(roku["brand"]((1280, 720), 170), "firetv-icon-1280x720.png")
out(roku["background"](roku["THEMES"]["glass"], (1920, 1080)), "firetv-background-1920x1080.png")
