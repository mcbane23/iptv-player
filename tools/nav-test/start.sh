#!/usr/bin/env bash
# Poziva ga workflow „Test navigacije” kad se emulator podigne: start.sh <phone|tv> <apk>
set -uo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
PKG=com.bane23.iptvplayer.dev
export NAV_KIND=$1
# Stanje pokretanja ide u skriveno izdanje (st-<uređaj>.txt), da se vidi gde je zapelo.
status() { echo "$(date +%T) $*" >> "/tmp/st-$NAV_KIND.txt"; gh release upload nav-test "/tmp/st-$NAV_KIND.txt" --clobber 2>&1 | tail -3 || true; echo "STATUS $*"; }
status start
DEMO_DATA="${RUNNER_TEMP:-/tmp}/demo" nohup python3 "$DIR/demo_big.py" --port 8081 ${BIG_ARGS:-} > /tmp/big.log 2>&1 &
timeout 300 adb wait-for-device
status device
if [ "$1" = phone ]; then
  adb shell wm size 1080x2400 || true
  adb shell wm density 420 || true
  adb shell settings put system accelerometer_rotation 0 || true
fi
# Spori pokretač na emulatoru telefona pravi „ne odgovara” prozore preko aplikacije.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher > /dev/null 2>&1 || true
timeout 600 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'
status booted
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher > /dev/null 2>&1 || true
timeout 300 adb install -r -g "$2"
status installed
adb shell settings put secure immersive_mode_confirmations confirmed || true
# Velika lista (lažni server, ~44.500 kanala) sa uključenim „spoji istoimene”, za merenje memorije.
adb logcat -c
adb shell am broadcast -n "$PKG/com.bane23.iptvplayer.demo.DemoSeedReceiver" \
  --es server http://10.0.2.2:8081 --es username big --es password big --es name Velika --ez merge true > /dev/null
for i in $(seq 1 3600); do
  if adb logcat -d -s GlowboxDemo:* | grep -q "SEED"; then break; fi
  sleep 1
done
adb logcat -d -s GlowboxDemo:* | grep -o "SEED [A-Z]*.*" || true
status seeded
sleep 15
adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity"
sleep 8
status agent
python3 "$DIR/agent.py" /tmp/navout
# build 1796734964
# build 1796736866
# build en1-5
# build en1-6
# build en1-7
# build en1-8
# build cb-bench-1
# build cb-bench-4
# build cb-bench-5
