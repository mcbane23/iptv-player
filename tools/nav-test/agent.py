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
