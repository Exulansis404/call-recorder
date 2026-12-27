#!/bin/bash
PKG=io.github.exulansis404.callrecorder; D=/data/data/$PKG; API=$1; OUT=shots; mkdir -p $OUT
say(){ echo "SMOKE [$API] $*"; }
shot(){ adb exec-out screencap -p > $OUT/$API-$1.png; }
files(){ adb shell "ls -l $D/files/recordings; sqlite3 $D/databases/recordings.db 'select * from recordings'" | sed "s/^/SMOKE [$API] /"; }
adb root; sleep 3; adb wait-for-device
adb logcat -c
adb install -r Kothon.apk; adb install -r -g callsim.apk
adb shell am start -W -n $PKG/.ui.MainActivity; sleep 3; shot setup
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>&1 | head -1; done
adb shell dumpsys deviceidle whitelist +$PKG
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService
adb shell settings put secure accessibility_enabled 1; sleep 3
say "service: $(adb shell dumpsys accessibility | grep -c 'Service\[label=Kothon')"
adb shell input keyevent BACK; sleep 1
adb shell am start -W -n $PKG/.ui.MainActivity; sleep 2; shot empty
adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s:
adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:"Rafi"
adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:01711000222
say "--- phone call"
adb emu gsm call 01711000222; sleep 5; adb shell input keyevent KEYCODE_CALL; sleep 6
adb shell am start -W -n $PKG/.ui.MainActivity; sleep 2; shot recording
adb shell dumpsys audio | grep -iE "silenced|pack.*callrec" | sed "s/^/SMOKE [$API] /" | head -8
adb shell dumpsys activity services $PKG | grep -E "isForeground|foregroundId" | sed "s/^/SMOKE [$API] /"
adb shell input keyevent KEYCODE_SLEEP; sleep 6
say "screen off:"; adb shell dumpsys audio | grep -iE "silenced" | sed "s/^/SMOKE [$API] /" | tail -3
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
files; adb emu gsm cancel 01711000222; sleep 5; files; shot after
say "--- outgoing call"
adb shell am start -a android.intent.action.CALL -d tel:01855000333; sleep 12; adb shell input keyevent KEYCODE_ENDCALL; sleep 5; files
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
say "--- internet call"
adb shell am start -n com.whatsapp/sim.CallActivity; sleep 12
adb shell dumpsys audio | grep -iE "silenced" | tail -4 | sed "s/^/SMOKE [$API] /"
adb shell am start -W -n $PKG/.ui.PhoneTestActivity 2>&1 | head -2; adb shell su 0 am start -n $PKG/.ui.PhoneTestActivity; sleep 3
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); adb shell input tap $((${W%x*}/2)) $((${W#*x}*88/100)); sleep 2; shot testing; sleep 19; shot tested
sleep 12; files
adb logcat -d | grep -E "CallSim|CallRecorder" | sed "s/^/SMOKE [$API] /" | tail -20
adb shell am start -W -n $PKG/.ui.MainActivity; sleep 2; shot list
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull -q /sdcard/u.xml u.xml
XY=$(python3 - <<'P'
import re
s=open('u.xml').read(); m=re.search(r'resource-id="[^"]*:id/name"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print("300 700")
P
); adb shell input tap $XY; sleep 3; shot player
adb shell su 0 am start -n $PKG/.ui.SettingsActivity; sleep 2; shot settings
adb shell input swipe 300 1200 300 200; sleep 1; shot settings2
adb shell su 0 am start -n $PKG/.ui.SkipListActivity; sleep 2; shot skip
adb shell cmd uimode night yes; adb shell cmd locale set-app-locales $PKG --locales bn; sleep 2
adb shell su 0 am start -n $PKG/.ui.MainActivity --activity-clear-task; sleep 3; shot bangla
adb shell su 0 am start -n $PKG/.ui.SetupActivity; sleep 2; shot bangla-setup
mkdir -p rec; adb pull -q $D/files/recordings rec/$API; for f in rec/$API/*.aac; do echo "SMOKE [$API] $f $(ffprobe -v error -show_entries format=duration,format_name -of csv=p=0 $f) $(ffmpeg -i $f -af volumedetect -f null - 2>&1 | grep -oE '(mean|max)_volume.*' | tr '\n' ' ')"; done
adb logcat -d -b crash | sed "s/^/SMOKE CRASH [$API] /" | head -40
true
