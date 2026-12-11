#!/usr/bin/env python3
"""Lažni server sa velikom listom (oko 44.500 kanala, mnogo filmova i serija) za merenje memorije.

Koristi demo_server.py (izmišljen sadržaj) i samo uveća spiskove. Samo za CI test (tools/nav-test).
"""
import argparse, os, random, sys
from http.server import ThreadingHTTPServer

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "play-screenshots"))
import demo_server as ds  # noqa: E402

COUNTRIES = ["RS", "HR", "BA", "MK", "SI", "ME", "EXYU", "UK", "US", "DE", "AT", "CH", "FR", "IT", "ES", "PT",
             "NL", "BE", "PL", "CZ", "SK", "HU", "RO", "BG", "GR", "TR", "AL", "SE", "NO", "DK", "FI", "RU",
             "UA", "AR", "IN", "PK", "BR", "MX", "CA", "AU"]
KINDS = ["Sport", "Sports", "News", "Movies", "Kids", "Music", "Docs", "Series", "Life", "Info", "Cinema",
         "Action", "Comedy", "Family", "Nature", "History", "Travel", "Food", "Auto", "Fight"]
QUALITY = ["", " HD", " FHD", " 4K", " SD", " HEVC", " +1"]
WORDS = ["Arena", "Nova", "Prima", "Star", "Max", "Planet", "Super", "Total", "Euro", "Premier", "Golden",
         "Blue", "Red", "Eagle", "Delta", "Orbit", "Vista", "Zona", "Pulse", "Prime"]


def build(target):
    rnd = random.Random(7)
    cats, chans = [], []
    cid = 100000
    cat_id = 1000
    base_names = [f"{w} {k} {n}" for w in WORDS for k in KINDS for n in range(1, 4)]
    while len(chans) < target:
        country = COUNTRIES[cat_id % len(COUNTRIES)]
        kind = KINDS[cat_id % len(KINDS)]
        cat_id += 1
        cats.append((str(cat_id), f"{country} | {kind} {cat_id % 7 + 1}"))
        for _ in range(rnd.randint(40, 200)):
            # Ista imena se ponavljaju (spoji istoimene), uz razne oznake kvaliteta.
            name = f"{country}: {rnd.choice(base_names)}{rnd.choice(QUALITY)}"
            chans.append((cid, name, str(cat_id), rnd.randrange(360)))
            cid += 1
    return cats, chans[:target]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8081)
    ap.add_argument("--channels", type=int, default=44500)
    ap.add_argument("--epg", type=int, default=6000)
    ap.add_argument("--movies", type=int, default=30000)
    ap.add_argument("--series", type=int, default=8000)
    ap.add_argument("--base", default="http://10.0.2.2:8081")
    args = ap.parse_args()
    cats, chans = build(args.channels)
    ds.LIVE_CATEGORIES = ds.LIVE_CATEGORIES + cats
    ds.CHANNELS = ds.CHANNELS + chans
    shows = dict(ds.SHOWS)
    for c, _ in cats:
        shows[c] = ds.SHOWS[str(int(c) % 7 + 1)]
    ds.SHOWS = shows
    rnd = random.Random(11)
    mcats = [(str(5000 + i), f"{COUNTRIES[i % len(COUNTRIES)]} | Movies {i}") for i in range(120)]
    ds.MOVIE_CATEGORIES = ds.MOVIE_CATEGORIES + mcats
    ds.MOVIES = ds.MOVIES + [
        (900000 + i, f"{COUNTRIES[i % len(COUNTRIES)]} - {rnd.choice(WORDS)} {rnd.choice(KINDS)} {i} ({1980 + i % 46})",
         mcats[i % len(mcats)][0], 1980 + i % 46, round(4 + rnd.random() * 5, 1), rnd.choice([85, 98, 118, 132]))
        for i in range(args.movies)
    ]
    scats = [(str(6000 + i), f"{COUNTRIES[i % len(COUNTRIES)]} | Series {i}") for i in range(60)]
    ds.SERIES_CATEGORIES = ds.SERIES_CATEGORIES + scats
    ds.SERIES = ds.SERIES + [
        (800000 + i, f"{COUNTRIES[i % len(COUNTRIES)]} - {rnd.choice(WORDS)} {rnd.choice(KINDS)} S {i}",
         scats[i % len(scats)][0], 1990 + i % 36, round(4 + rnd.random() * 5, 1), 1 + i % 5)
        for i in range(args.series)
    ]
    # Vodič samo za prvih N kanala (kao kod pravih lista: nemaju svi kanali program).
    full = ds.CHANNELS
    cached = {}

    def xmltv():
        if "x" not in cached:
            ds.CHANNELS = full[: args.epg]
            try:
                cached["x"] = original()
            finally:
                ds.CHANNELS = full
        return cached["x"]

    original = ds.xmltv
    ds.xmltv = xmltv
    ds.Handler.data = os.environ.get("DEMO_DATA", "/tmp/demo")
    ds.Handler.base = args.base
    print(f"Veliki demo server: {len(ds.CHANNELS)} kanala, {len(ds.MOVIES)} filmova, {len(ds.SERIES)} serija", flush=True)
    ThreadingHTTPServer(("0.0.0.0", args.port), ds.Handler).serve_forever()


if __name__ == "__main__":
    main()
