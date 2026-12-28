#!/bin/bash
PKG=io.github.exulansis404.callrecorder; API=$1; mkdir -p shots
say(){ echo "SMOKE [$API] $*"; }
shot(){ sleep 2; adb exec-out screencap -p > shots/$API-$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml 2>/dev/null; XY=$(python3 - "$1" <<'P'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if 'text="%s"'%sys.argv[1] in n or 'content-desc="%s"'%sys.argv[1] in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); say "tap '$1' -> $XY"; [ -n "$XY" ] && adb shell input tap $XY; sleep 2; }
adb root; sleep 3; adb wait-for-device; adb logcat -c
adb install -r CallShed.apk 2>&1 | tail -1
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 2
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 4; adb shell input keyevent KEYCODE_BACK; shot 1main
adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; sleep 2; for i in 1 2 3; do adb shell input swipe 500 1500 500 300 300; done; sleep 2; shot 2settings
tap "Colour theme"; shot 3picker; tap Sunset; for i in 1 2 3; do adb shell input swipe 500 1500 500 300 300; done; shot 4sunset; tap Appearance; tap Light; shot 4zlight
adb shell input keyevent KEYCODE_BACK; shot 5main-sunset
adb shell am start -n $PKG/.ui.AboutActivity >/dev/null; shot 6about
adb shell am force-stop $PKG; adb shell input keyevent KEYCODE_HOME; sleep 3; adb shell input swipe 500 1600 500 300 300; sleep 3; shot 7launcher
adb logcat -d -b crash | grep -A8 exulansis | sed "s/^/SMOKE CRASH /" | head -30
say done
