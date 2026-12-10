#!/usr/bin/env python3
"""Lažni Xtream Codes server sa izmišljenim sadržajem, samo za snimke ekrana za Google Play.

Svi kanali, filmovi, serije, emisije, imena i slike su izmišljeni i generišu se ovde (slike
pomoću Pillow-a, video pomoću ffmpeg-a ako postoji). Pokreće ga workflow „Snimci za Play”;
emulator ga vidi na http://10.0.2.2:8080.

    python3 demo_server.py --port 8080 --data /tmp/demo
"""
import argparse
import colorsys
import datetime as dt
import hashlib
import json
import os
import random
import shutil
import subprocess
import sys
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

from PIL import Image, ImageDraw, ImageFilter, ImageFont

LIVE_CATEGORIES = [
    ("1", "News"), ("2", "Sports"), ("3", "Movies & Drama"), ("4", "Kids"),
    ("5", "Documentary"), ("6", "Music"), ("7", "Lifestyle"),
]

# (id, naziv, kategorija, boja logotipa)
CHANNELS = [
    (101, "Northwind News", "1", 210), (102, "Meridian 24", "1", 5), (103, "Saltmarsh Weather", "1", 190),
    (104, "Civic Report", "1", 230),
    (201, "Bluefield Sports", "2", 140), (202, "Arcade Sports 2", "2", 25), (203, "Summit Motor", "2", 0),
    (204, "Fairway Golf", "2", 100),
    (301, "Lumen Cinema", "3", 280), (302, "Hollow Pine Drama", "3", 330), (303, "Classic Reel", "3", 40),
    (401, "Pebble Kids", "4", 50), (402, "Toybox Toons", "4", 300),
    (501, "Terra Vista", "5", 120), (502, "Kestrel Docs", "5", 170), (503, "Deep Blue Planet", "5", 200),
    (601, "Copperline Music", "6", 15), (602, "Velvet Jazz", "6", 260),
    (701, "Orchard Food", "7", 35), (702, "Nest & Garden", "7", 90),
]

SHOWS = {
    "1": ["Morning Briefing", "World Today", "Market Watch", "Evening Edition", "The Interview",
          "Headlines at Noon", "Night Desk", "Weekend Review"],
    "2": ["Match Day Live", "Goal Rush", "Inside the Paddock", "Courtside", "Highlights Hour",
          "Coach's Corner", "Championship Replay"],
    "3": ["The Lantern Keeper", "Glass Harbor", "Midnight Orchard", "Ember Road", "Copper Skies",
          "A Quiet Tide"],
    "4": ["Bramble & Bun", "Rocket Pals", "The Puzzle Club", "Doodle Town", "Story Time"],
    "5": ["Secrets of the Reef", "Mountain Kingdoms", "Ancient Roads", "The Living Desert",
          "Wings over Water"],
    "6": ["Top 20 Countdown", "Live Session", "Late Night Grooves", "Unplugged", "Classics Hour"],
    "7": ["Kitchen Stories", "Garden Weekend", "Street Food Trail", "Home Makeover", "Bake It Simple"],
}

MOVIE_CATEGORIES = [("11", "New Releases"), ("12", "Drama"), ("13", "Adventure"), ("14", "Comedy"),
                    ("15", "Sci-Fi")]

PLOTS = [
    "A lighthouse keeper on a remote island finds letters that change how she sees her family's past.",
    "Two estranged brothers drive across the country to deliver a piano before winter arrives.",
    "A young cartographer maps a city that seems to rearrange itself every night.",
    "When the town's only radio station goes silent, a teenager sets out to find the missing host.",
    "An engineer aboard a research station must decide who to trust as the storm closes in.",
    "A retired chef returns to the village where she learned to cook for one last summer festival.",
    "A group of friends build a paper kite large enough to carry a message over the mountains.",
    "A detective with a perfect memory searches for the one day he cannot remember.",
]

FIRST = ["Ava", "Liam", "Nora", "Elias", "Maya", "Theo", "Iris", "Jonah", "Clara", "Felix", "Lena", "Owen"]
LAST = ["Hartwell", "Morrow", "Vance", "Ellery", "Quinlan", "Ashby", "Corwin", "Lindqvist", "Marlowe", "Pryce"]

MOVIES = [
    # (id, naziv, kategorija, godina, ocena, minuti)
    (1001, "The Lantern Keeper", "11", 2026, 8.1, 118), (1002, "Glass Harbor", "11", 2026, 7.6, 104),
    (1003, "Midnight Orchard", "11", 2025, 7.9, 126), (1004, "Ember Road", "11", 2025, 7.2, 97),
    (1005, "Copper Skies", "11", 2026, 8.4, 132), (1006, "A Quiet Tide", "11", 2024, 7.4, 101),
    (1007, "The Last Paper Kite", "11", 2025, 8.0, 112), (1008, "Northbound Lights", "11", 2024, 6.9, 95),
    (1009, "The Cartographer's Daughter", "11", 2025, 7.8, 121), (1010, "Signal at Dusk", "11", 2026, 7.3, 108),
    (1011, "Saltmarsh Summer", "14", 2024, 6.8, 92), (1012, "Iron Meridian", "11", 2025, 7.7, 129),
    (1013, "Paper Moons", "14", 2026, 7.1, 99), (1014, "The Clockmaker's Garden", "11", 2024, 8.2, 115),
    (1015, "Wild Cedar", "13", 2025, 7.0, 103), (1016, "Orbit of Small Things", "15", 2026, 7.5, 110),
]

SERIES_CATEGORIES = [("21", "Popular Series"), ("22", "Crime"), ("23", "Family")]
SERIES = [
    # (id, naziv, kategorija, godina, ocena, sezone)
    (2001, "Harbor Lights", "21", 2026, 8.3, 3), (2002, "The Kestrel Files", "21", 2025, 8.0, 2),
    (2003, "Orbit Station Nine", "21", 2026, 7.9, 2), (2004, "Willow Lane", "21", 2024, 7.2, 4),
    (2005, "Salt & Cedar", "21", 2025, 7.6, 1), (2006, "Quiet Precinct", "21", 2026, 7.8, 2),
    (2007, "The Lighthouse Diaries", "21", 2025, 7.4, 3), (2008, "Copperfield Road", "22", 2024, 7.1, 2),
]

GENRES = {"11": "Drama, Mystery", "12": "Drama", "13": "Adventure", "14": "Comedy", "15": "Sci-Fi, Thriller",
          "21": "Drama", "22": "Crime, Mystery", "23": "Family, Comedy"}


GENRE_LIST = ["Drama, Mystery", "Adventure, Family", "Sci-Fi, Thriller", "Drama, Romance", "Comedy",
              "Mystery, Crime", "Adventure, Fantasy", "Drama"]

MORE = [
    " Along the way, old secrets surface and every choice comes with a price.",
    " What starts as a small favour turns into the journey of a lifetime.",
    " Beautifully shot and quietly moving, it is a story about home and the people who make it.",
    " Nothing is quite what it seems, and time is running out.",
]


def seeded(text):
    return random.Random(int(hashlib.md5(text.encode()).hexdigest()[:8], 16))


def font(size, bold=True):
    names = ["DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"]
    dirs = ["/usr/share/fonts/truetype/dejavu", "/usr/share/fonts/dejavu", "/usr/share/fonts/TTF"]
    for d in dirs:
        for n in names:
            path = os.path.join(d, n)
            if os.path.exists(path):
                return ImageFont.truetype(path, size)
    return ImageFont.load_default(size=size)


def rgb(h, s, v):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360, s, v)
    return int(r * 255), int(g * 255), int(b * 255)


def gradient(w, h, top, bottom):
    img = Image.new("RGB", (w, h), top)
    draw = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        draw.line([(0, y), (w, y)], fill=tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    return img


def wrap(draw, text, fnt, width):
    words, lines, line = text.split(), [], ""
    for word in words:
        test = (line + " " + word).strip()
        if draw.textlength(test, font=fnt) <= width:
            line = test
        else:
            lines.append(line)
            line = word
    lines.append(line)
    return lines


def art(w, h, key, title=None, subtitle=None):
    """Apstraktna slika (planine, sunce, talasi) sa naslovom; ista za isti ključ."""
    rnd = seeded(key)
    hue = rnd.randrange(360)
    img = gradient(w, h, rgb(hue, 0.55, 0.35), rgb(hue + 40, 0.75, 0.12))
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    r = rnd.randint(w // 7, w // 4)
    cx, cy = rnd.randint(w // 4, 3 * w // 4), rnd.randint(h // 6, h // 2)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=rgb(hue + 180, 0.45, 1.0) + (230,))
    for layer_i in range(3):
        base = h * (0.55 + 0.12 * layer_i)
        pts = [(0, h)]
        x = 0
        while x <= w:
            pts.append((x, base - rnd.randint(0, int(h * 0.18))))
            x += rnd.randint(w // 8, w // 4)
        pts.append((w, base - rnd.randint(0, int(h * 0.1))))
        pts.append((w, h))
        d.polygon(pts, fill=rgb(hue + 15 * layer_i, 0.65, 0.5 - 0.13 * layer_i) + (255,))
    img = Image.alpha_composite(img.convert("RGBA"), layer.filter(ImageFilter.GaussianBlur(1)))
    if title:
        mask = Image.linear_gradient("L").resize((w, h // 2))
        dark = Image.new("RGBA", (w, h // 2), (0, 0, 0, 255))
        dark.putalpha(mask.point(lambda v: int(v * 0.85)))
        img.alpha_composite(dark, (0, h - h // 2))
        d = ImageDraw.Draw(img)
        fnt = font(max(18, w // 9))
        lines = wrap(d, title.upper(), fnt, w * 0.86)
        y = h - h * 0.08 - len(lines) * fnt.size * 1.15 - (fnt.size if subtitle else 0)
        for line in lines:
            d.text(((w - d.textlength(line, font=fnt)) / 2, y), line, font=fnt, fill=(255, 255, 255))
            y += fnt.size * 1.15
        if subtitle:
            sf = font(max(12, w // 20), bold=False)
            d.text(((w - d.textlength(subtitle, font=sf)) / 2, y + sf.size * 0.4), subtitle, font=sf,
                   fill=(220, 220, 220))
    return img.convert("RGB")


def logo(name, hue):
    size = 256
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([8, 8, size - 8, size - 8], radius=48, fill=rgb(hue, 0.7, 0.85))
    d.rounded_rectangle([8, 8, size - 8, size // 2], radius=48, fill=rgb(hue, 0.55, 0.95))
    d.rectangle([8, size // 2 - 48, size - 8, size // 2], fill=rgb(hue, 0.55, 0.95))
    words = [w for w in name.replace("&", "").split() if w[0].isalpha()]
    initials = "".join(w[0] for w in words[:2]).upper()
    digits = "".join(c for c in name if c.isdigit())
    text = initials + digits
    fnt = font(110 if len(text) <= 2 else 80)
    tw = d.textlength(text, font=fnt)
    d.text(((size - tw) / 2, size / 2 - fnt.size * 0.62), text, font=fnt, fill=(255, 255, 255))
    return img


def build_images(data, base):
    os.makedirs(os.path.join(data, "img"), exist_ok=True)
    for cid, name, _, hue in CHANNELS:
        logo(name, hue).save(os.path.join(data, "img", f"logo{cid}.png"))
    for mid, name, cat, year, *_ in MOVIES:
        art(400, 600, name, name, str(year)).save(os.path.join(data, "img", f"poster{mid}.jpg"), quality=88)
        for i in range(2):
            art(1280, 720, f"{name}#{i}").save(os.path.join(data, "img", f"backdrop{mid}_{i}.jpg"), quality=85)
    for sid, name, cat, year, _, seasons in SERIES:
        art(400, 600, name, name, f"{seasons} season" + ("s" if seasons > 1 else "")).save(
            os.path.join(data, "img", f"cover{sid}.jpg"), quality=88)
        art(1280, 720, f"{name}#0").save(os.path.join(data, "img", f"backdrop{sid}_0.jpg"), quality=85)
        for s in range(1, seasons + 1):
            for e in range(1, 9):
                art(480, 270, f"{name}S{s}E{e}").save(os.path.join(data, "img", f"ep{sid}_{s}_{e}.jpg"), quality=80)


def build_video(data):
    """Kratak apstraktan video (prelivi boja) za pregled kanala i plejer; bez ffmpeg-a ga nema."""
    if not shutil.which("ffmpeg"):
        print("ffmpeg ne postoji, video se preskače", file=sys.stderr)
        return
    out_ts = os.path.join(data, "video.ts")
    out_mp4 = os.path.join(data, "video.mp4")
    src = "gradients=s=1280x720:c0=0x1b3a6b:c1=0x7a2a6e:c2=0x0f6a6a:c3=0xc0704a:n=4:speed=0.015:d=90:r=25"
    # Dva zvuka (eng, srp) i dva titla (eng, srp), da se u testu može menjati zvuk i titl.
    srt_en = os.path.join(data, "en.srt")
    srt_sr = os.path.join(data, "sr.srt")
    for path, word in ((srt_en, "Test subtitle"), (srt_sr, "Probni titl")):
        with open(path, "w") as f:
            for i in range(30):
                a, b = i * 3, i * 3 + 2
                f.write(f"{i + 1}\n00:{a // 60:02d}:{a % 60:02d},000 --> 00:{b // 60:02d}:{b % 60:02d},500\n{word} {i + 1}\n\n")
    common = ["-f", "lavfi", "-i", src, "-f", "lavfi", "-i", "sine=f=440:r=48000:d=90",
              "-f", "lavfi", "-i", "sine=f=660:r=48000:d=90",
              "-map", "0:v", "-map", "1:a", "-map", "2:a", "-shortest",
              "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "-b:v", "1500k",
              "-c:a", "aac", "-b:a", "64k", "-ac", "2",
              "-metadata:s:a:0", "language=eng", "-metadata:s:a:1", "language=srp"]
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *common, "-f", "mpegts", out_ts], check=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", out_ts, "-i", srt_en, "-i", srt_sr,
                    "-map", "0:v", "-map", "0:a", "-map", "1", "-map", "2", "-c:v", "copy", "-c:a", "copy",
                    "-c:s", "mov_text", "-metadata:s:s:0", "language=eng", "-metadata:s:s:1", "language=srp",
                    "-movflags", "+faststart", out_mp4], check=True)


def people(key, n):
    rnd = seeded(key)
    return ", ".join(f"{rnd.choice(FIRST)} {rnd.choice(LAST)}" for _ in range(n))


class Handler(BaseHTTPRequestHandler):
    data = "."
    base = ""

    def log_message(self, fmt, *args):
        sys.stderr.write("%s\n" % (fmt % args))

    def send(self, body, ctype="application/json", status=200):
        if isinstance(body, (dict, list)):
            body = json.dumps(body).encode()
        elif isinstance(body, str):
            body = body.encode()
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def send_file(self, path, ctype):
        if not os.path.exists(path):
            return self.send({"error": "not found"}, status=404)
        size = os.path.getsize(path)
        start, end = 0, size - 1
        rng = self.headers.get("Range")
        if rng and rng.startswith("bytes="):
            a, _, b = rng[6:].partition("-")
            start = int(a) if a else 0
            end = int(b) if b else size - 1
            self.send_response(206)
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        else:
            self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        if self.command == "HEAD":
            return
        with open(path, "rb") as f:
            f.seek(start)
            left = end - start + 1
            try:
                while left > 0:
                    chunk = f.read(min(65536, left))
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    left -= len(chunk)
            except (BrokenPipeError, ConnectionResetError):
                pass

    do_HEAD = lambda self: self.do_GET()

    def do_GET(self):
        url = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(url.query).items()}
        path = url.path
        if path == "/player_api.php":
            return self.send(self.api(q))
        if path == "/xmltv.php":
            return self.send(xmltv(), "application/xml")
        if path.startswith("/img/"):
            name = os.path.basename(path)
            return self.send_file(os.path.join(self.data, "img", name),
                                  "image/png" if name.endswith(".png") else "image/jpeg")
        if path.startswith(("/live/", "/timeshift/")):
            return self.send_file(os.path.join(self.data, "video.ts"), "video/mp2t")
        if path.startswith(("/movie/", "/series/")):
            return self.send_file(os.path.join(self.data, "video.mp4"), "video/mp4")
        return self.send({"error": "not found"}, status=404)

    def img(self, name):
        return f"{self.base}/img/{name}"

    def api(self, q):
        action = q.get("action")
        now = int(dt.datetime.now(dt.timezone.utc).timestamp())
        if action is None:
            return {
                "user_info": {"username": q.get("username", ""), "auth": 1, "status": "Active",
                              "exp_date": str(now + 365 * 86400), "max_connections": "2", "active_cons": "0",
                              "is_trial": "0", "allowed_output_formats": ["ts", "m3u8"]},
                "server_info": {"url": "10.0.2.2", "port": "8080", "server_protocol": "http",
                                "timezone": "UTC", "timestamp_now": now},
            }
        cat = q.get("category_id")
        if action == "get_live_categories":
            return [{"category_id": c, "category_name": n, "parent_id": 0} for c, n in LIVE_CATEGORIES]
        if action == "get_live_streams":
            return [{"num": i + 1, "name": name, "stream_type": "live", "stream_id": cid,
                     "stream_icon": self.img(f"logo{cid}.png"), "epg_channel_id": f"ch{cid}.demo",
                     "category_id": c, "tv_archive": 1, "tv_archive_duration": 3, "added": str(now - 86400)}
                    for i, (cid, name, c, _) in enumerate(CHANNELS) if cat in (None, c)]
        if action == "get_vod_categories":
            return [{"category_id": c, "category_name": n, "parent_id": 0} for c, n in MOVIE_CATEGORIES]
        if action == "get_vod_streams":
            return [{"num": i + 1, "name": name, "stream_type": "movie", "stream_id": mid,
                     "stream_icon": self.img(f"poster{mid}.jpg"), "rating": str(rating), "category_id": c,
                     "container_extension": "mp4", "added": str(now - i * 86400 * 3), "year": str(year)}
                    for i, (mid, name, c, year, rating, _) in enumerate(MOVIES) if cat in (None, c)]
        if action == "get_vod_info":
            mid = int(q.get("vod_id", "0"))
            m = next((m for m in MOVIES if m[0] == mid), None)
            if not m:
                return {"info": [], "movie_data": {}}
            mid, name, c, year, rating, minutes = m
            return {
                "info": {"name": name, "movie_image": self.img(f"poster{mid}.jpg"),
                         "backdrop_path": [self.img(f"backdrop{mid}_0.jpg"), self.img(f"backdrop{mid}_1.jpg")],
                         "plot": PLOTS[mid % len(PLOTS)] + MORE[mid % len(MORE)], "genre": GENRE_LIST[mid % len(GENRE_LIST)], "cast": people(name, 4),
                         "director": people(name + "dir", 1), "releasedate": f"{year}-0{mid % 9 + 1}-14",
                         "rating": str(rating), "duration_secs": minutes * 60,
                         "duration": f"{minutes // 60:02d}:{minutes % 60:02d}:00"},
                "movie_data": {"stream_id": mid, "name": name, "container_extension": "mp4", "category_id": c},
            }
        if action == "get_series_categories":
            return [{"category_id": c, "category_name": n, "parent_id": 0} for c, n in SERIES_CATEGORIES]
        if action == "get_series":
            return [{"num": i + 1, "name": name, "series_id": sid, "cover": self.img(f"cover{sid}.jpg"),
                     "category_id": c, "rating": str(rating), "last_modified": str(now - i * 86400 * 2),
                     "year": str(year), "releaseDate": f"{year}-03-01"}
                    for i, (sid, name, c, year, rating, _) in enumerate(SERIES) if cat in (None, c)]
        if action == "get_series_info":
            sid = int(q.get("series_id", "0"))
            s = next((s for s in SERIES if s[0] == sid), None)
            if not s:
                return {"info": [], "episodes": {}}
            sid, name, c, year, rating, seasons = s
            episodes = {}
            for season in range(1, seasons + 1):
                episodes[str(season)] = [
                    {"id": str(sid * 1000 + season * 100 + e), "episode_num": e, "season": season,
                     "title": f"Episode {e}", "container_extension": "mp4",
                     "info": {"plot": PLOTS[(sid + season + e) % len(PLOTS)],
                              "movie_image": self.img(f"ep{sid}_{season}_{e}.jpg"), "duration_secs": 2700}}
                    for e in range(1, 9)]
            return {
                "info": {"name": name, "cover": self.img(f"cover{sid}.jpg"),
                         "plot": PLOTS[sid % len(PLOTS)] + MORE[sid % len(MORE)],
                         "genre": GENRE_LIST[(sid + 3) % len(GENRE_LIST)], "cast": people(name, 4), "releaseDate": f"{year}-03-01",
                         "rating": str(rating), "backdrop_path": [self.img(f"backdrop{sid}_0.jpg")]},
                "episodes": episodes,
            }
        if action == "get_simple_data_table":
            return {"epg_listings": []}
        return []


def xmltv():
    now = dt.datetime.now(dt.timezone.utc).replace(minute=0, second=0, microsecond=0)
    start = now - dt.timedelta(hours=6)
    out = ['<?xml version="1.0" encoding="UTF-8"?>', '<tv generator-info-name="demo">']
    for cid, name, c, _ in CHANNELS:
        out.append(f'<channel id="ch{cid}.demo"><display-name>{name}</display-name></channel>')
    fmt = "%Y%m%d%H%M%S +0000"
    for cid, name, c, _ in CHANNELS:
        rnd = seeded(name)
        t = start - dt.timedelta(minutes=rnd.choice([0, 15, 30, 45]))
        shows = SHOWS[c]
        i = rnd.randrange(len(shows))
        while t < now + dt.timedelta(hours=30):
            length = dt.timedelta(minutes=rnd.choice([30, 45, 60, 60, 90, 120]))
            title = shows[i % len(shows)]
            desc = PLOTS[(cid + i) % len(PLOTS)]
            out.append(f'<programme start="{t.strftime(fmt)}" stop="{(t + length).strftime(fmt)}" '
                       f'channel="ch{cid}.demo"><title>{title}</title><desc>{desc}</desc></programme>')
            t += length
            i += 1
    out.append("</tv>")
    return "\n".join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8080)
    ap.add_argument("--data", default="demo-data")
    ap.add_argument("--base", default="http://10.0.2.2:8080")
    args = ap.parse_args()
    os.makedirs(args.data, exist_ok=True)
    build_images(args.data, args.base)
    build_video(args.data)
    Handler.data = args.data
    Handler.base = args.base
    print(f"Demo server na portu {args.port}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
