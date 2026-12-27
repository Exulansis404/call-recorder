#!/bin/bash
PKG=io.github.exulansis404.callrecorder; API=$1; OUT=shots; mkdir -p $OUT rec
CLS=$PKG.capture.CaptureMain
say(){ echo "SMOKE [$API] $*"; }
adb root; sleep 3; adb wait-for-device; adb logcat -c; adb emu avd hostmicon
adb install -r Earshot.apk; adb install -r -g callsim.apk
APKP=$(adb shell pm path $PKG | head -1 | tr -d '\r'); APKP=${APKP#package:}
say "apk: $APKP"
run_capture(){ # $1=mode $2=outfile  -- runs AS SHELL (uid 2000), the real privilege level
  adb shell "export CLASSPATH=$APKP; timeout 7 app_process /system/bin $CLS $1 2>/data/local/tmp/err.txt >/data/local/tmp/$2; echo CAP_EXIT=\$?" | sed "s/^/SMOKE [$API] $1 /"
  adb shell "head -c 200 /data/local/tmp/err.txt" | sed "s/^/SMOKE [$API] $1 err: /"
  adb pull -q /data/local/tmp/$2 rec/$API-$2
}
say "whoami via app_process: $(adb shell "export CLASSPATH=$APKP; app_process /system/bin $CLS 2>/dev/null | head -c 4; echo" 2>&1 | head -1)"
# ---- phone call (VOICE_CALL, which an ordinary app may NOT open) ----
adb emu gsm call 01711000222; sleep 4; adb shell input keyevent KEYCODE_CALL; sleep 3
say "mode before: $(adb shell dumpsys audio | grep -m1 'mode=')"
run_capture phone phone.bin &
CPID=$!; sleep 8; wait $CPID
adb emu gsm cancel 01711000222; sleep 3
# ---- internet call (mic + playback tap) ----
adb shell am start -n com.whatsapp/sim.CallActivity; sleep 5
run_capture internet net.bin &
CPID=$!; sleep 8; wait $CPID
adb logcat -d | grep -iE "CallRecorder|AudioPolicy.*callrec|app_process" | tail -15 | sed "s/^/SMOKE [$API] log: /"
# ---- quick UI check of the new screens ----
mkdir -p shots
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell svc wifi enable 2>/dev/null
adb shell su 0 am start -n $PKG/.ui.SettingsActivity; sleep 2; adb shell input swipe 500 1600 500 400; sleep 1
adb exec-out screencap -p > shots/$API-settings.png
adb shell su 0 am start -n $PKG/.ui.ClearSoundActivity; sleep 2
adb exec-out screencap -p > shots/$API-clearsound.png
adb shell su 0 cmd uimode night yes; sleep 1; adb exec-out screencap -p > shots/$API-clearsound-dark.png
say "crash: $(adb logcat -d -b crash | grep -c AndroidRuntime)"
adb logcat -d -b crash | grep -A3 "exulansis" | sed "s/^/SMOKE [$API] crash: /" | head -12
true