#!/usr/bin/env python3
"""Interaktivni test navigacije na emulatoru (samo CI, izmišljen sadržaj sa demo_server.py).

Čita komande iz fajla nav-cmd.txt na grani testa, izvršava ih preko adb-a i rezultat
(snimci + šta je u fokusu) šalje kao ZIP u skriveno izdanje „nav-test”. Fajl:
    id: 7
    key DPAD_DOWN*3 DPAD_CENTER
    probe ime
Komande: key K[*N]..., longkey K, wait S, probe IME, text T, tap X Y, swipe X1 Y1 X2 Y2 [ms],
shell ..., focus (samo tekst fokusa), auto on|off (fokus posle svakog tastera), logcat, quit.
"""
import json, os, re, subprocess, sys, time, zipfile
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw

TAG = "nav-test"
KIND = os.environ.get("NAV_KIND", "tv")
CMD = "nav-cmd.txt" if KIND == "tv" else f"nav-cmd-{KIND}.txt"
OUT = sys.argv[1]
IDLE_LIMIT = int(os.environ.get("IDLE_MIN", "45")) * 60
os.makedirs(OUT, exist_ok=True)


def sh(args, timeout=30):
    try:
        return subprocess.run(args, capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return b""


def adb(*a, timeout=30):
    return sh(["adb", *a], timeout)


def focus_info():
    adb("shell", "rm", "-f", "/sdcard/u.xml")
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml", timeout=12)
    raw = adb("shell", "cat", "/sdcard/u.xml", timeout=10)
    try:
        root = ET.fromstring(raw)
    except Exception:
        return "FOKUS: (dump nije uspeo)", None
    best = None
    for n in root.iter("node"):
        if n.get("focused") == "true":
            best = n  # poslednji = najdublji
    if best is None:
        return "FOKUS: nema", None
    texts = []
    for d in best.iter("node"):
        t = (d.get("text") or d.get("content-desc") or "").strip()
        if t and t not in texts:
            texts.append(t)
    b = best.get("bounds")
    m = re.findall(r"\d+", b or "")
    box = tuple(map(int, m)) if len(m) == 4 else None
    s = " | ".join(texts)[:160]
    return f"FOKUS {b}: {s}", box


def dump_root():
    adb("shell", "rm", "-f", "/sdcard/u.xml")
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml", timeout=12)
    try:
        return ET.fromstring(adb("shell", "cat", "/sdcard/u.xml", timeout=10))
    except Exception:
        return None


def node_label(n):
    texts = []
    for d in n.iter("node"):
        t = (d.get("text") or d.get("content-desc") or "").strip()
        if t and t not in texts:
            texts.append(t)
    return " | ".join(texts)[:90]


def center(n):
    m = list(map(int, re.findall(r"\d+", n.get("bounds") or "")))
    return (m[0] + m[2]) // 2, (m[1] + m[3]) // 2


def find(root, text, nth=1):
    """Najmanji klikabilan/fokusabilan čvor čiji natpis sadrži tekst (bez obzira na velika slova)."""
    hits = []
    for n in root.iter("node"):
        own = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower()
        if text.lower() in own:
            hits.append(n)
    return hits[nth - 1] if len(hits) >= nth else None


def probe(name, log, with_focus=True):
    png = os.path.join(OUT, "tmp.png")
    with open(png, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))
    info, box = focus_info() if with_focus else ("", None)
    try:
        im = Image.open(png).convert("RGB")
        if box:
            d = ImageDraw.Draw(im)
            for k in range(4):
                d.rectangle((box[0] - k, box[1] - k, box[2] + k, box[3] + k), outline=(255, 0, 255))
        im = im.resize((im.width // 2, im.height // 2))
        im.save(os.path.join(OUT, f"{name}.jpg"), quality=70)
    except Exception as e:
        info += f" (snimak nije uspeo: {e})"
    log.append(f"[{name}] {info}")


def run_batch(lines, log):
    auto = False
    for line in lines:
        parts = line.split()
        if not parts or parts[0].startswith("#"):
            continue
        cmd, args = parts[0], parts[1:]
        if cmd == "key":
            for k in args:
                n = 1
                if "*" in k:
                    k, n = k.split("*")
                    n = int(n)
                for _ in range(n):
                    adb("shell", "input", "keyevent", "KEYCODE_" + k)
                    time.sleep(0.6)
                    if auto:
                        log.append(f"  {k}: {focus_info()[0]}")
        elif cmd == "longkey":
            adb("shell", "input", "keyevent", "--longpress", "KEYCODE_" + args[0])
            time.sleep(0.8)
        elif cmd == "until":
            # until TEKST TASTER [max]: pritiska taster dok fokus ne sadrži tekst (razmak = _)
            text = args[0].replace("_", " ").lower()
            mx = int(args[2]) if len(args) > 2 else 15
            info = focus_info()[0]
            n = 0
            while text not in info.lower() and n < mx:
                adb("shell", "input", "keyevent", "KEYCODE_" + args[1])
                time.sleep(0.7)
                info = focus_info()[0]
                n += 1
            log.append(f"  until {text} ({n}x {args[1]}): {'OK' if text in info.lower() else 'NIJE NAĐENO'} {info}")
        elif cmd == "has":
            # has TEKST: da li se tekst vidi bilo gde na ekranu (razmak = _)
            text = args[0].replace("_", " ").lower()
            root = dump_root()
            hits = [node_label(n) for n in root.iter("node") if text in ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower()] if root is not None else []
            log.append(f"  has {text}: {'DA ' + str(hits[:3]) if hits else 'NE'}")
        elif cmd == "applog":
            pid = adb("shell", "pidof", "com.bane23.iptvplayer.dev").decode().strip()
            out = adb("logcat", "-d", "-t", "600", "--pid=" + pid, "*:W", timeout=30).decode(errors="replace") if pid else "(nema procesa)"
            crash = adb("logcat", "-d", "-b", "crash", timeout=30).decode(errors="replace")
            log.append("APPLOG W:\n" + out[-5000:] + "\nCRASH:\n" + crash[-4000:])
            adb("logcat", "-c")
        elif cmd == "bench":
            # bench [UPIT]: merenje upita (BenchReceiver, samo debug), rezultat iz logcat-a
            adb("logcat", "-c")
            extra = ["--es", "query", args[0]] if args else []
            adb("shell", "am", "broadcast", "-n", "com.bane23.iptvplayer.dev/com.bane23.iptvplayer.demo.BenchReceiver", *extra)
            out = ""
            for _ in range(200):
                time.sleep(3)
                out = adb("logcat", "-d", "-s", "GlowboxBench:*", timeout=30).decode(errors="replace")
                if "BENCH DONE" in out:
                    break
            log.append("BENCH:\n" + "\n".join(l.split("GlowboxBench: ", 1)[-1] for l in out.splitlines() if "BENCH" in l))
        elif cmd == "mem":
            # mem [IME]: Java heap i ukupna memorija aplikacije
            out = adb("shell", "dumpsys", "meminfo", "com.bane23.iptvplayer.dev", timeout=60).decode(errors="replace")
            keep = [l for l in out.splitlines() if any(k in l for k in ("Java Heap", "Native Heap", "TOTAL PSS", "TOTAL:", "Graphics", "Objects", "Views:", "AppContexts"))]
            log.append(f"MEM {' '.join(args)}:\n  " + "\n  ".join(l.strip() for l in keep))
        elif cmd == "gc":
            # Sakupljanje smeća pre merenja (aplikacija je debuggable).
            pid = adb("shell", "pidof", "com.bane23.iptvplayer.dev").decode().strip()
            if pid:
                adb("shell", "run-as", "com.bane23.iptvplayer.dev", "kill", "-10", pid)  # SIGUSR1 = GC u ART-u
            time.sleep(3)
        elif cmd == "heap":
            # heap IME: snimak heap-a, pregled klasa (hprof.py) u log, ceo snimak kao heap-ID-IME.hprof.gz
            name = args[0]
            adb("shell", "rm", "-f", "/data/local/tmp/h.hprof")
            adb("shell", "am", "dumpheap", "com.bane23.iptvplayer.dev", "/data/local/tmp/h.hprof", timeout=180)
            last = -1
            for _ in range(60):
                time.sleep(3)
                sz = adb("shell", "stat", "-c", "%s", "/data/local/tmp/h.hprof").decode().strip()
                if sz.isdigit() and int(sz) > 0 and int(sz) == last:
                    break
                last = int(sz) if sz.isdigit() else -1
            raw, conv = "/tmp/h-raw.hprof", f"/tmp/heap-{name}.hprof"
            adb("pull", "/data/local/tmp/h.hprof", raw, timeout=300)
            tool = os.path.join(os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", "")), "platform-tools", "hprof-conv")
            sh([tool, raw, conv], 300)
            here = os.path.dirname(os.path.abspath(__file__))
            out = sh(["python3", os.path.join(here, "hprof.py"), conv, "45"], 900).decode(errors="replace")
            log.append(f"HEAP {name}:\n{out}")
            sh(["gzip", "-f", conv], 300)
            log.append("  upload: " + str(sh(["gh", "release", "upload", TAG, conv + ".gz", "--clobber"], 600)[-200:]))
        elif cmd == "wait":
            time.sleep(float(args[0]))
        elif cmd == "probe":
            probe(args[0], log)
        elif cmd == "shot":
            probe(args[0], log, with_focus=False)
        elif cmd == "focus":
            log.append(f"  {' '.join(args)}: {focus_info()[0]}")
        elif cmd == "auto":
            auto = args and args[0] == "on"
        elif cmd == "text":
            adb("shell", "input", "text", " ".join(args).replace(" ", "%s"))
        elif cmd in ("tapt", "longt"):
            # tapt TEKST [N]: dodir na N-ti element sa tim tekstom (razmak u tekstu = _)
            text = args[0].replace("_", " ")
            nth = int(args[1]) if len(args) > 1 else 1
            root = dump_root()
            n = find(root, text, nth) if root is not None else None
            if n is None:
                log.append(f"  {cmd} {text}: NEMA")
            else:
                x, y = center(n)
                if cmd == "tapt":
                    adb("shell", "input", "tap", str(x), str(y))
                else:
                    adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
                log.append(f"  {cmd} {text}: ({x},{y})")
        elif cmd == "nodes":
            root = dump_root()
            if root is not None:
                rows = []
                for n in root.iter("node"):
                    if n.get("clickable") == "true" or n.get("long-clickable") == "true" or n.get("scrollable") == "true":
                        rows.append(f"{n.get('bounds')} {'S ' if n.get('scrollable') == 'true' else ''}{node_label(n)}")
                log.append(f"NODES {' '.join(args)}:\n  " + "\n  ".join(rows[:80]))
        elif cmd == "rotate":
            adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
            adb("shell", "settings", "put", "system", "user_rotation", args[0])
            time.sleep(2)
        elif cmd == "tap":
            adb("shell", "input", "tap", *args)
        elif cmd == "swipe":
            adb("shell", "input", "swipe", *args)
        elif cmd == "shell":
            out = adb("shell", " ".join(args), timeout=60).decode(errors="replace")
            log.append(f"$ {' '.join(args)}\n{out[-3000:]}")
        elif cmd == "logcat":
            out = adb("logcat", "-d", "-t", "400", "*:E", timeout=30).decode(errors="replace")
            log.append("LOGCAT E:\n" + out[-6000:])
            adb("logcat", "-c")
        elif cmd == "quit":
            return False
        else:
            log.append(f"Nepoznata komanda: {line}")
        if cmd not in ("wait", "probe", "focus", "auto"):
            time.sleep(0.4)
    return True


def body():
    ref = os.environ.get("NAV_REF", "")
    out = sh(["gh", "api", f"repos/{os.environ['GH_REPO']}/contents/{CMD}?ref={ref}",
              "-H", "Accept: application/vnd.github.raw"], 30)
    return out.decode(errors="replace")


def main():
    print(f"agent {KIND} {CMD}", flush=True)
    done = None
    last = time.time()
    while time.time() - last < IDLE_LIMIT:
        b = body().replace("\r", "")
        m = re.match(r"\s*id:\s*(\S+)\s*\n", b)
        if m and m.group(1) != done:
            bid = m.group(1)
            lines = b[m.end():].splitlines()
            for f in os.listdir(OUT):
                os.remove(os.path.join(OUT, f))
            log = []
            t0 = time.time()
            try:
                go = run_batch(lines, log)
            except Exception as e:
                log.append(f"GREŠKA: {e}")
                go = True
            log.append(f"(trajalo {time.time() - t0:.0f} s)")
            with open(os.path.join(OUT, "log.txt"), "w") as f:
                f.write("\n".join(log))
            z = f"/tmp/r-{bid}.zip" if KIND == "tv" else f"/tmp/r-{KIND}-{bid}.zip"
            with zipfile.ZipFile(z, "w") as zf:
                for f in sorted(os.listdir(OUT)):
                    if f != "tmp.png":
                        zf.write(os.path.join(OUT, f), f)
            up = subprocess.run(["gh", "release", "upload", TAG, z, "--clobber"], capture_output=True, timeout=120)
            print(f"batch {bid} gotov ({KIND}, {z}): {up.returncode} {up.stderr.decode(errors='replace')[-300:]}", flush=True)
            done = bid
            last = time.time()
            if not go:
                return
        time.sleep(5)


if __name__ == "__main__":
    main()
