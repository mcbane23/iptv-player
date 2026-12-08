#!/usr/bin/env bash
# Poziva ga workflow „Test navigacije” kad se emulator podigne: start.sh <phone|tv> <apk>
set -uo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
PKG=com.bane23.iptvplayer.dev
adb wait-for-device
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
sleep 15
adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity"
sleep 8
python3 "$DIR/agent.py" /tmp/navout
