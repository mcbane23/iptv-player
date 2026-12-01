#!/usr/bin/env bash
# Poziva ga workflow „Snimci za Play” kad se emulator podigne: run.sh <phone|tv> <apk> <izlaz>
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
KIND=$1
if [ "$KIND" = phone ]; then
  # Play prihvata odnos stranica najviše 2:1, pa telefon snima u 1080x1920.
  adb shell wm size 1080x1920
  adb shell wm density 420
fi
bash "$DIR/shoot.sh" "$2" "$DIR/$KIND.steps" "$3" || { adb logcat -d > "$3/logcat.txt" 2>/dev/null; exit 1; }
adb logcat -d > "$3/logcat.txt" || true
