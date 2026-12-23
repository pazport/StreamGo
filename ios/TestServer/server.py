"""A fake Plex Media Server for testing the iOS app in the simulator, with no real server or
account: python3 ios/TestServer/server.py [port]

Serves 300 movies (for measuring how smoothly long lists scroll), a TV show with seasons and
episodes, search, artwork, and a 30-second sample video, both as an MP4 file (direct play, with
byte ranges like a real server) and as an HLS stream (what the server sends when it repackages
or converts). Every request is printed with its time, so a test run shows what the app asked for.
Only the Python standard library is used.
"""
import json, os, re, sys, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 32400
MEDIA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "media")
T0 = time.time()
NAMES = ["Frankenstein", "The Santa Clause", "Snowglobe", "Lilo & Stitch", "Alpha", "Beta", "Gamma Rays",
         "Delta Force", "Echoes", "Foxtrot"]


def media(rk, container="mp4"):
    return [{"id": rk, "duration": 30000, "bitrate": 400, "width": 854, "height": 480, "container": container,
             "videoCodec": "h264", "audioCodec": "aac", "audioChannels": 2, "videoResolution": "480",
             "Part": [{"id": rk, "key": f"/library/parts/{rk}/1/file.{container}", "duration": 30000, "container": container,
                       "Stream": [{"id": rk * 10 + 1, "streamType": 1, "codec": "h264"},
                                  {"id": rk * 10 + 2, "streamType": 2, "codec": "aac", "language": "English",
                                   "languageCode": "eng", "selected": True, "displayTitle": "English (AAC Stereo)"}]}]}]


def movie(i):
    title = NAMES[i - 1] if i <= len(NAMES) else f"Test Movie {i}"
    m = {"ratingKey": str(i), "key": f"/library/metadata/{i}", "type": "movie", "title": title, "year": 1980 + i % 45,
         "duration": 30000, "thumb": f"/library/metadata/{i}/thumb/1", "art": f"/library/metadata/{i}/art/1",
         "contentRating": "PG-13", "audienceRating": 7.5, "librarySectionID": 1, "librarySectionTitle": "Movies",
         "summary": "A test film from StreamGo's fake server. It plays a 30-second test pattern with a tone.",
         "Genre": [{"tag": "Adventure"}, {"tag": "Comedy"}], "Director": [{"tag": "A. Director"}],
         "Role": [{"tag": "Actor One", "role": "Hero"}, {"tag": "Actor Two", "role": "Sidekick"}]}
    if i <= 3:
        m["viewOffset"] = 2000 + 1000 * i  # part-watched, near the start of the 30 s sample
    if i % 7 == 0:
        m["viewCount"] = 1
    m["Media"] = media(i, "mkv" if i == 2 else "mp4")
    return m


MOVIES = [movie(i) for i in range(1, 301)]
SHOW = {"ratingKey": "1000", "key": "/library/metadata/1000/children", "type": "show", "title": "Test Show", "year": 2021,
        "thumb": "/library/metadata/1000/thumb/1", "art": "/library/metadata/1000/art/1", "leafCount": 12, "viewedLeafCount": 2,
        "childCount": 2, "librarySectionID": 2, "librarySectionTitle": "TV Shows", "summary": "A test show with two seasons."}
SEASONS = [{"ratingKey": str(1000 + s), "key": f"/library/metadata/{1000 + s}/children", "type": "season", "title": f"Season {s}",
            "index": s, "parentRatingKey": "1000", "parentTitle": "Test Show", "thumb": f"/library/metadata/{1000 + s}/thumb/1",
            "leafCount": 6, "viewedLeafCount": 2 if s == 1 else 0} for s in (1, 2)]


def episode(s, e):
    rk = 1100 + s * 10 + e
    ep = {"ratingKey": str(rk), "key": f"/library/metadata/{rk}", "type": "episode", "title": f"Episode {e}", "index": e,
          "parentIndex": s, "parentRatingKey": str(1000 + s), "grandparentRatingKey": "1000", "grandparentTitle": "Test Show",
          "duration": 30000, "thumb": f"/library/metadata/{rk}/thumb/1", "grandparentThumb": "/library/metadata/1000/thumb/1",
          "art": "/library/metadata/1000/art/1", "summary": f"Episode {e} of season {s}.", "librarySectionID": 2,
          "librarySectionTitle": "TV Shows"}
    if s == 1 and e <= 2:
        ep["viewCount"] = 1
    if s == 1 and e == 3:
        ep["viewOffset"] = 10000
    ep["Media"] = media(rk)
    return ep


EPISODES = {s: [episode(s, e) for e in range(1, 7)] for s in (1, 2)}
SHOWS = [SHOW] + [{"ratingKey": str(2000 + i), "type": "show", "title": f"Test Series {i}", "year": 2000 + i,
                   "thumb": f"/library/metadata/{2000 + i}/thumb/1", "leafCount": 10, "viewedLeafCount": 0,
                   "librarySectionID": 2, "librarySectionTitle": "TV Shows"} for i in range(1, 25)]
ALL = {m["ratingKey"]: m for m in MOVIES + [SHOW] + SEASONS + EPISODES[1] + EPISODES[2] + SHOWS}


def mc(**kw):
    return json.dumps({"MediaContainer": kw}).encode()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def send(self, body, ctype="application/json", code=200, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def file(self, path, ctype):
        size = os.path.getsize(path)
        rng = self.headers.get("Range")
        with open(path, "rb") as f:
            if rng:
                m = re.match(r"bytes=(\d*)-(\d*)", rng)
                start = int(m.group(1)) if m.group(1) else size - int(m.group(2))
                end = int(m.group(2)) if m.group(1) and m.group(2) else size - 1
                end = min(end, size - 1)
                f.seek(start)
                body = f.read(end - start + 1)
                return self.send(body, ctype, 206, {"Content-Range": f"bytes {start}-{end}/{size}", "Accept-Ranges": "bytes"})
            return self.send(f.read(), ctype, 200, {"Accept-Ranges": "bytes"})

    def do_HEAD(self):
        self.do_GET()

    def do_POST(self):
        self.do_GET()

    def do_PUT(self):
        self.do_GET()

    def do_GET(self):
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        p = u.path
        print(f"{time.time() - T0:8.2f} {self.command} {p} {json.dumps({k: v for k, v in q.items() if k not in ('X-Plex-Token', 'X-Plex-Client-Profile-Extra')})}", flush=True)

        if p == "/identity":
            return self.send(mc(machineIdentifier="test-server", version="1.0"))
        if p == "/photo/:/transcode":
            m = re.search(r"/metadata/(\d+)/(thumb|art)", q.get("url", ""))
            n = int(m.group(1)) if m else 0
            name = f"art{n % 4}.jpg" if m and m.group(2) == "art" else f"poster{n % 12}.jpg"
            return self.file(os.path.join(MEDIA, name), "image/jpeg")
        if p.startswith("/library/parts/"):
            return self.file(os.path.join(MEDIA, "sample.mp4"), "video/mp4")
        if p == "/video/:/transcode/universal/start.m3u8":
            return self.file(os.path.join(MEDIA, "hls", "index.m3u8"), "application/vnd.apple.mpegurl")
        if p.startswith("/video/:/transcode/universal/seg"):
            return self.file(os.path.join(MEDIA, "hls", os.path.basename(p)), "video/mp2t")
        if p in ("/:/timeline", "/:/scrobble", "/:/unscrobble", "/video/:/transcode/universal/stop") or p.startswith("/library/parts/"):
            return self.send(mc())

        if p == "/library/sections":
            return self.send(mc(Directory=[{"key": "1", "type": "movie", "title": "Movies"}, {"key": "2", "type": "show", "title": "TV Shows"}]))
        if p == "/hubs/continueWatching":
            return self.send(mc(Hub=[{"title": "Continue Watching", "hubIdentifier": "home.continue", "Metadata": MOVIES[:3] + [EPISODES[1][2]]}]))
        if p == "/hubs":
            return self.send(mc(Hub=[
                {"title": "Recently Added Movies", "hubIdentifier": "movie.recentlyadded.1", "Metadata": MOVIES[:20]},
                {"title": "Recently Added TV", "hubIdentifier": "tv.recentlyadded.2", "Metadata": EPISODES[2]},
                {"title": "Top Rated", "hubIdentifier": "movie.toprated.1", "Metadata": MOVIES[20:40]},
                {"title": "More Movies", "hubIdentifier": "movie.more.1", "Metadata": MOVIES[40:60]},
                {"title": "TV Shows", "hubIdentifier": "tv.shows.2", "Metadata": SHOWS[:15]}]))
        m = re.fullmatch(r"/library/sections/(\d+)/all", p)
        if m:
            items = MOVIES if m.group(1) == "1" else SHOWS
            start = int(q.get("X-Plex-Container-Start", 0))
            size = int(q.get("X-Plex-Container-Size", 50))
            return self.send(mc(size=len(items[start:start + size]), totalSize=len(items), Metadata=items[start:start + size]))
        m = re.fullmatch(r"/library/metadata/(\d+)", p)
        if m and m.group(1) in ALL:
            return self.send(mc(Metadata=[ALL[m.group(1)]]))
        m = re.fullmatch(r"/library/metadata/(\d+)/children", p)
        if m:
            rk = m.group(1)
            if rk == "1000":
                return self.send(mc(Metadata=SEASONS))
            if rk in ("1001", "1002"):
                return self.send(mc(Metadata=EPISODES[int(rk) - 1000]))
            return self.send(mc(Metadata=[]))
        if p == "/hubs/search":
            text = q.get("query", "").lower()
            hits = [x for x in MOVIES + SHOWS if text in x["title"].lower()][:30]
            return self.send(mc(Hub=[{"title": "Results", "hubIdentifier": "search", "Metadata": hits}]))
        return self.send(mc())


ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
