"""A fake Plex server for trying the Roku channel in the BrightScript emulator (brs-node),
without a real server or account. Serves Home's requests and generated cover images, and
prints each request with its time.

    python3 roku/tools/fake_plex.py [seconds to wait before each image]

Then point the channel at http://127.0.0.1:32400 (token "faketoken") in the emulator's
registry (~/.local/share/brs-cli/registry.json) and run: brs-cli FlixGoPlxy-Roku.zip -y
"""
import io, json, sys, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs
from PIL import Image, ImageDraw

DELAY = float(sys.argv[1]) if len(sys.argv) > 1 else 0.0
T0 = time.time()

def movie(i, title):
    return {"ratingKey": str(i), "type": "movie", "title": title, "year": 1990 + i, "duration": 6000000,
            "viewOffset": 1200000, "thumb": f"/library/metadata/{i}/thumb/1", "art": f"/library/metadata/{i}/art/1"}

def episode(i, show):
    return {"ratingKey": str(100 + i), "type": "episode", "title": f"Episode {i}", "grandparentTitle": show,
            "parentIndex": 2, "index": i, "duration": 3000000, "viewOffset": 600000,
            "thumb": f"/library/metadata/{100+i}/thumb/1", "grandparentThumb": f"/library/metadata/{200+i}/thumb/1"}

MOVIES = [movie(i, t) for i, t in enumerate(["Frankenstein", "The Santa Clause", "Snowglobe", "Lilo & Stitch", "Alpha", "Beta"], 1)]
EPS = [episode(i, s) for i, s in enumerate(["Time", "Gold Rush", "Nemesis", "Britain's Got Talent", "Monarch", "IT"], 1)]

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, body, ctype="application/json"):
        self.send_response(200); self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(body)))
        self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        u = urlparse(self.path); q = parse_qs(u.query); p = u.path
        print(f"{time.time()-T0:7.2f} GET {p} {q.get('width', [''])[0]}x{q.get('height', [''])[0]}", flush=True)
        if p == "/photo/:/transcode" or "/thumb/" in p or "/art/" in p:
            time.sleep(DELAY)
            w = int(q.get("width", ["300"])[0]); h = int(q.get("height", ["450"])[0])
            img = Image.new("RGB", (w, h), (40, 90, 160)); d = ImageDraw.Draw(img); d.rectangle([10, 10, w-10, h-10], outline=(250, 200, 0), width=8)
            b = io.BytesIO(); img.save(b, "JPEG"); return self.send(b.getvalue(), "image/jpeg")
        mc = {}
        if p == "/library/sections":
            mc = {"Directory": [{"key": "1", "type": "movie", "title": "Movies"}, {"key": "2", "type": "show", "title": "TV Shows"}]}
        elif p == "/hubs/continueWatching":
            mc = {"Hub": [{"title": "Continue Watching", "Metadata": MOVIES[:4]}]}
        elif p == "/hubs":
            mc = {"Hub": [{"title": "On Deck", "hubIdentifier": "home.ondeck", "Metadata": EPS}, {"title": "Recently Added Movies", "Metadata": MOVIES}]}
        self.send(json.dumps({"MediaContainer": mc}).encode())

ThreadingHTTPServer(("127.0.0.1", 32400), H).serve_forever()
