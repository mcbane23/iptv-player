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
if [ -f "${RUNNER_TEMP:-/tmp}/old.apk" ]; then
  # Provera nadogradnje: stara verzija uvozi listu, pa se preko nje instalira nova.
  adb uninstall "$PKG" > /dev/null 2>&1
  timeout 300 adb install -r -g "${RUNNER_TEMP:-/tmp}/old.apk"
  status old-installed
fi
# Velika lista (lažni server, ~44.500 kanala) sa uključenim „spoji istoimene”, za merenje memorije.
adb logcat -c
adb shell am broadcast -n "$PKG/com.bane23.iptvplayer.demo.DemoSeedReceiver" \
  --es server http://10.0.2.2:8081 --es username big --es password big --es name Velika --ez merge true > /dev/null
# Čeka red „SEED” (blokirajući logcat; ranije provera na svaku sekundu nije stizala za velik dnevnik).
SEED_START=$(date +%s)
timeout 5400 adb logcat -s GlowboxDemo:* -e SEED -m 1 | tail -1
status "seeded after $(( $(date +%s) - SEED_START )) s"
if [ -f "${RUNNER_TEMP:-/tmp}/old.apk" ]; then
  adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity" > /dev/null
  sleep 20
  adb logcat -c
  timeout 300 adb install -r -g "$2"
  status new-installed
  adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity"
  sleep 30
  adb logcat -d | grep -E "FATAL|AndroidRuntime|Migration|IllegalState|SQLite" | head -40 > /tmp/upgrade.txt
  status "upgrade log $(wc -l < /tmp/upgrade.txt) lines"
  gh release upload nav-test /tmp/upgrade.txt --clobber > /dev/null 2>&1 || true
fi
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
