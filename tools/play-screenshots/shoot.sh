#!/usr/bin/env bash
# Snima ekrane aplikacije na emulatoru po spisku koraka (vidi phone.steps i tv.steps).
# Upotreba: shoot.sh <apk> <steps> <izlazni-folder>
# Koraci, jedan po redu:  tap X Y | swipe X1 Y1 X2 Y2 [ms] | key IME... | text TEKST | wait SEKUNDE | shot IME
set -euo pipefail
APK=$1
STEPS=$2
OUT=$3
PKG=com.bane23.iptvplayer.dev
mkdir -p "$OUT"

adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'
adb install -r -g "$APK"
# Sistemske napomene i spori pokretač na emulatoru ne smeju da upadnu u snimke.
adb shell settings put secure immersive_mode_confirmations confirmed || true
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1 || true

# Čista statusna traka (demo režim sistema): fiksno vreme, pun signal i baterija, bez obaveštenja.
adb shell settings put global sysui_demo_allowed 1 || true
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null || true; }
demo enter
demo clock -e hhmm 1200
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4
demo network -e mobile show -e datatype none -e level 4
demo notifications -e visible false

# Lista sa lažnog servera (samo debug build ima ovaj prijemnik).
adb logcat -c
adb shell am broadcast -n "$PKG/com.bane23.iptvplayer.demo.DemoSeedReceiver" \
  --es server http://10.0.2.2:8080 --es username demo --es password demo --es name "My playlist"
for i in $(seq 1 120); do
  if adb logcat -d -s GlowboxDemo:* | grep -q "SEED OK"; then break; fi
  if adb logcat -d -s GlowboxDemo:* | grep -q "SEED FAILED"; then adb logcat -d -s GlowboxDemo:*; exit 1; fi
  sleep 1
done
adb logcat -d -s GlowboxDemo:*
# Vodič se učitava u pozadini posle dodavanja liste.
sleep 15

adb shell am start -W -n "$PKG/com.bane23.iptvplayer.MainActivity"
sleep 8

exec 3< "$STEPS"
while read -r -u 3 cmd a b c d e; do
  case "$cmd" in
    ''|'#'*) continue ;;
    tap) adb shell input tap "$a" "$b" ;;
    swipe) adb shell input swipe "$a" "$b" "$c" "$d" "${e:-300}" ;;
    key) for k in $a $b $c $d $e; do adb shell input keyevent "KEYCODE_$k"; sleep 0.4; done ;;
    text) adb shell input text "$a" ;;
    wait) sleep "$a" ;;
    shot) adb exec-out screencap -p > "$OUT/$a.png"; echo "snimak $a" ;;
    *) echo "Nepoznat korak: $cmd"; exit 1 ;;
  esac
  sleep 1
done
