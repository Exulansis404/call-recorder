#!/bin/bash
API=$1; P=io.github.exulansis404.callrecorder; mkdir -p shots; say(){ echo "SMOKE [$API] $*"; }
adb install -r CallShed.apk 2>&1 | tail -1; adb install -r -g callsim.apk 2>&1 | tail -1
APK=$(adb shell pm path $P | cut -d: -f2 | tr -d '\r'); say "as $(adb shell id -un) $APK"
for x in CALL_AUDIO_INTERCEPTION MODIFY_PHONE_STATE MODIFY_AUDIO_ROUTING; do say "$x $(adb shell dumpsys package com.android.shell | grep -c "$x: granted=true")"; done
notice(){ adb shell "CLASSPATH=$APK app_process /system/bin $P.capture.NoticeMain 2>&1" | tr -d '\r' | cut -c1-220 | sed "s/^/SMOKE [$API] $1 /"; }
sim(){ adb logcat -c; adb shell am start -n com.whatsapp/sim.CallActivity >/dev/null; sleep 8; }
end(){ sleep 6; adb logcat -d | grep -E "CallSim|APM_|AudioPolicy.*(E|W) |AudioTrack.*E " | cut -c1-190 | tail -70 | sed "s/^/SMOKE [$API] $1 /"; sleep 26; adb shell am force-stop com.whatsapp; }
sim; notice alone; end alone
sim; adb shell "CLASSPATH=$APK timeout 20 app_process /system/bin $P.capture.CaptureMain internet > /data/local/tmp/cap.raw 2>/data/local/tmp/cap.err" & sleep 14; notice with-capture; end with-capture; wait
say "captured $(adb shell wc -c /data/local/tmp/cap.raw) $(adb shell cat /data/local/tmp/cap.err)"
adb pull -q /data/local/tmp/cap.raw shots/$API-cap.raw
adb emu gsm call 5551234 >/dev/null; sleep 4; adb shell input keyevent KEYCODE_CALL; sleep 5; notice phone; adb emu gsm cancel 5551234 >/dev/null
say finished
