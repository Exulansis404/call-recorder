#!/bin/bash
PKG=io.github.exulansis404.callrecorder; D=/data/data/$PKG; API=ui$1; OUT=shots; mkdir -p $OUT
say(){ echo "SMOKE [$API] $*"; }
shot(){ adb exec-out screencap -p > $OUT/$API-$1.png; }
tapt(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml; XY=$(python3 - "$1" <<'P'
import re,sys
s=open('u.xml').read()
for n in re.findall(r'<node [^>]*>',s):
    if any(f'{k}="{sys.argv[1]}"' in n for k in('text','content-desc')):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); say "tap '$1' at $XY"; [ -n "$XY" ] && adb shell input tap $XY; sleep 1; }
adb root; sleep 3; adb wait-for-device; adb logcat -c
adb install -r Kothon.apk
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>&1 | head -1; done
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell su 0 am start -n $PKG/.ui.MainActivity; sleep 2
adb emu gsm call 01711000222; sleep 5; adb shell input keyevent KEYCODE_CALL; sleep 10
say "kill during recording"; adb shell "kill -9 \$(pidof $PKG)"; sleep 6
adb shell "ls -l $D/files/recordings; sqlite3 $D/databases/recordings.db 'select * from recordings'" | sed "s/^/SMOKE [$API] killed: /"
adb emu gsm cancel 01711000222; sleep 4
adb shell am force-stop com.android.dialer; adb shell am force-stop com.google.android.dialer
adb shell "sqlite3 $D/databases/recordings.db 'select * from recordings'" | sed "s/^/SMOKE [$API] ended: /"
# replace the silent audio with a real sound for the player
adb push -q tone.aac /data/local/tmp/t.aac; adb shell "cat /data/local/tmp/t.aac > $D/files/recordings/1.aac"
adb shell su 0 am start -n $PKG/.ui.PlayerActivity --el id 1; sleep 3; shot player
tapt Play; sleep 3; tapt "Normal volume"; tapt "Speed 1×"; shot playing
adb shell dumpsys audio | grep -iE "loudness|AudioPlaybackConfiguration.*started" | tail -2 | sed "s/^/SMOKE [$API] /"
tapt "Forward 10 seconds"; sleep 1; shot forward
tapt "Write a note"; adb shell input text "Rent%sis%s500"; shot note; adb shell input keyevent BACK; sleep 1; tapt Favourite; tapt Share; sleep 2; shot share; adb shell input keyevent BACK; sleep 1; tapt "Save a copy"; sleep 3; shot save; adb shell input keyevent BACK; sleep 1
adb shell input keyevent BACK; sleep 2
adb shell "sqlite3 $D/databases/recordings.db 'select * from recordings'" | sed "s/^/SMOKE [$API] db: /"
adb shell locksettings set-pin 1234; adb shell su 0 am start -n $PKG/.ui.SettingsActivity; sleep 2
adb shell input swipe 300 1200 300 200; sleep 1; tapt "Delete old recordings"; shot dialog; tapt "After 30 days, except favourites"; adb shell input swipe 300 1200 300 200; sleep 1; tapt "App lock"; shot lockon
adb shell input keyevent HOME; sleep 3; adb shell su 0 am start -n $PKG/.ui.MainActivity; sleep 5
say "locked focus $(adb shell dumpsys window | grep mCurrentFocus)"
adb shell input keyevent BACK; sleep 3
say "cancelled focus $(adb shell dumpsys window | grep mCurrentFocus)"
adb shell su 0 am start -n $PKG/.ui.MainActivity; sleep 5
adb shell input text 1234; adb shell input keyevent ENTER; sleep 4
say "unlocked focus $(adb shell dumpsys window | grep mCurrentFocus)"
adb shell su 0 am start -n $PKG/.ui.SkipListActivity; sleep 3
say "inside focus $(adb shell dumpsys window | grep mCurrentFocus)"
adb shell su 0 am start -n $PKG/.ui.PlayerActivity --el id 1; sleep 2; tapt Delete; sleep 1; shot delete; tapt Delete; tapt DELETE; sleep 2; shot deleted
adb shell "ls $D/files/recordings; cat $D/shared_prefs/settings.xml" | sed "s/^/SMOKE [$API] end: /"
adb logcat -d -b crash | sed "s/^/SMOKE CRASH [$API] /" | head -30
true
