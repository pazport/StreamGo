"""White-on-black icon images -> white with see-through background, for the Roku player's buttons.
Usage: python3 icons_to_alpha.py <in dir> <out dir>"""
import os, sys
from PIL import Image

src, dst = sys.argv[1], sys.argv[2]
os.makedirs(dst, exist_ok=True)
for name in sorted(os.listdir(src)):
    if not name.endswith(".png"):
        continue
    grey = Image.open(os.path.join(src, name)).convert("L")
    out = Image.new("RGBA", grey.size, (255, 255, 255, 0))
    out.putalpha(grey)
    out.save(os.path.join(dst, name))
    print(name, grey.size)
