#!/usr/bin/env bash
# Poziva ga workflow „Test navigacije” kad se emulator podigne: start.sh <phone|tv> <apk>
set -uo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
PKG=com.bane23.iptvplayer.dev
export NAV_KIND=$1
adb wait-for-device
if [ "$1" = phone ]; then
  adb shell wm size 1080x2400 || true
  adb shell wm density 420 || true
  adb shell settings put system accelerometer_rotation 0 || true
fi
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'
adb install -r -g "$2"
adb shell settings put secure immersive_mode_confirmations confirmed || true
adb logcat -c
adb shell am broadcast -n "$PKG/com.bane23.iptvplayer.demo.DemoSeedReceiver" \
  --es server http://10.0.2.2:8080 --es username demo --es password demo --es name Home
for i in $(seq 1 120); do
  if adb logcat -d -s GlowboxDemo:* | grep -q "SEED"; then break; fi
  sleep 1
done
adb logcat -d -s GlowboxDemo:*
# Druga, prava lista iz GitHub Secret-a TEST_LISTA (get.php link), ako postoji. Ne ispisuje se.
if [ -n "${TEST_LISTA:-}" ]; then
  read -r SRV USR PASS < <(python3 -c '
import os, urllib.parse as u
p = u.urlparse(os.environ["TEST_LISTA"].strip()); q = u.parse_qs(p.query)
print(f"{p.scheme}://{p.netloc}", q.get("username", [""])[0], q.get("password", [""])[0])')
  adb logcat -c
  adb shell am broadcast -n "$PKG/com.bane23.iptvplayer.demo.DemoSeedReceiver" \
    --es server "$SRV" --es username "$USR" --es password "$PASS" --es name Prava > /dev/null
  for i in $(seq 1 180); do
    if adb logcat -d -s GlowboxDemo:* | grep -q "SEED"; then break; fi
    sleep 1
  done
  adb logcat -d -s GlowboxDemo:* | grep -o "SEED [A-Z]*" || true
fi
sleep 15
adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity"
sleep 8
python3 "$DIR/agent.py" /tmp/navout
