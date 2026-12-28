#!/bin/bash
PKG=io.github.exulansis404.callrecorder; API=$1; mkdir -p shots; B=http://localhost:8787/api
say(){ echo "SMOKE [$API] $*"; }
shot(){ sleep 2; adb exec-out screencap -p > shots/$API-$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml 2>/dev/null; XY=$(python3 - "$1" <<'P'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if sys.argv[1].lower() in (re.search(r'text="([^"]*)"',n) or [0,""])[1].lower() and (('·' in sys.argv[1]) or 'text="%s"'%sys.argv[1].lower() in n.lower()):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); say "tap '$1' -> $XY"; [ -n "$XY" ] && adb shell input tap $XY; sleep 2; }
account(){ adb shell am start -n $PKG/.ui.AccountActivity >/dev/null; }
adm(){ curl -s -o out.json -w "%{http_code} " -b "$ADMIN" -H "origin: http://10.0.2.2:8787" -d "$1" $B/admin; say "admin $1"; }
call(){ adb emu gsm call 5551234 >/dev/null; sleep 4; adb shell input keyevent KEYCODE_CALL; sleep 8; [ -n "$1" ] && adb exec-out screencap -p > shots/$API-$1.png; adb emu gsm cancel 5551234 >/dev/null; sleep 4; say "recordings: $(adb shell ls /data/data/$PKG/files -R | grep -cE '\.(aac|m4a)')"; }
node test/dev-server.mjs > server.log 2>&1 & sleep 2
adb shell settings put global hide_error_dialogs 1; adb root; sleep 3; adb wait-for-device; adb logcat -c
adb install -r CallShed.apk 2>&1 | tail -1; adb install -r -g callsim.apk 2>&1 | tail -1; adb emu avd hostmicon
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>/dev/null; done
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 12
adb shell cmd statusbar expand-notifications; shot c1notice; adb shell cmd statusbar collapse
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 8; shot c2prompt; tap Later; shot c3later
adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; sleep 2; for i in 1 2 3; do adb shell input swipe 500 1500 500 300 300; done; sleep 1; shot c4settings
tap "Check for updates"; sleep 6; shot c5prompt; adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow; tap "Update now"; sleep 25; shot c6install
say "top: $(adb shell dumpsys activity activities | grep -m1 -oE '(topResumedActivity|mResumedActivity)[^/]*/[^ }]*')"
adb logcat -d -b crash | grep -A12 exulansis | sed "s/^/SMOKE CRASH /" | head -30; say done
