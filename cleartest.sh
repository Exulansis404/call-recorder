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
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 3; shot t1terms
tap "Agree and continue"; say "still on: $(adb shell dumpsys activity activities | grep -m1 -oE 'topResumedActivity.*' | grep -oE 'ui\.[A-Za-z]+')"
for i in 1 2 3 4 5; do adb shell input swipe 500 1800 500 500 200; done; sleep 1; shot t2terms; tap "I have read this and I agree"; tap "Agree and continue"; shot t3main
call; account; shot 2signin; tap "Continue with Google"; shot 3browser
SECRET=$(adb shell cat /data/data/$PKG/shared_prefs/account.xml | grep -oP 'name="secret">\K[^<]+'); say "secret length ${#SECRET}"
CH=$(printf %s "$SECRET" | openssl dgst -sha256 -binary | base64 | tr '+/' '-_' | tr -d '=')
signin(){ ST=$(curl -s -D - -o /dev/null "$B/auth/start?$1" | grep -oP '[?&]state=\K[\w-]+'); curl -s -D head.txt "$B/auth/callback?who=$2&state=$ST&code=x" -H "cookie: login=$ST"; }
CODE=$(signin "challenge=$CH" rahim | grep -oP 'code=\K[\w-]+' | head -1); say "code length ${#CODE}"
adb shell am start -a android.intent.action.VIEW -d "callshed://signin?code=$CODE" >/dev/null; sleep 3; shot 4approval
adb shell input keyevent KEYCODE_BACK; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; shot 5main-waiting
signin "for=admin" Owner >/dev/null; sed -i 's/x/x/' head.txt; ADMIN=$(grep -oiP 'set-cookie: \Kadmin=[^;]+' head.txt); say "admin cookie ${#ADMIN}"
adm '{"action":"tester","user":1,"on":true}'; account; sleep 2; sleep 20; shot 6tester

settings_screen(){ adb shell am start -a android.settings.ADB_WIFI_SETTINGS >/dev/null; sleep 3; }
dumpui(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml 2>/dev/null; }
adb shell svc wifi enable; adb shell settings put global development_settings_enabled 1; for c in DevelopmentSettingsDashboardActivity DevelopmentSettingsActivity; do adb shell "pm enable 'com.android.settings/com.android.settings.Settings\$$c'" 2>&1 | tail -1 | cut -c1-120; done; sleep 4
say "wifi: $(adb shell dumpsys wifi | grep -m1 -oE 'mWifiInfo SSID: [^,]*')"
adb shell settings put global adb_wifi_enabled 1; sleep 3; shot c1allow; case $API in 31) A=1435;C=1269;; 34) A=1497;C=1334;; *) A=1466;C=1300;; esac; adb shell input tap 147 $C; sleep 1; adb shell input tap 891 $A; sleep 3
say "wireless debugging: $(adb shell settings get global adb_wifi_enabled) port $(adb shell getprop service.adb.tls.port)"
adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; shot c2steps
adb logcat -c; tap "3. Pair with a code"; sleep 4; shot c3wireless
tap "Wireless debugging"; if [ -z "$XY" ]; then adb shell am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS --es :settings:fragment_args_key toggle_adb_wireless; sleep 4; for i in 1 2 3 4 5 6; do tap "Wireless debugging"; [ -n "$XY" ] && break; adb shell input swipe 500 1700 500 700 400; sleep 1; done; fi; sleep 3
tap "Pair device with pairing code"; sleep 5; shot c4code; dumpui
CODE=$(python3 -c "
import re
m=re.findall(r'text=\"(\d{6})\"',open('u.xml').read());print(m[0] if m else '')"); say "code: $CODE"
adb shell cmd statusbar expand-notifications; sleep 3; dumpui; if ! grep -q 'text="Type code"' u.xml; then read X Y <<<$(python3 - <<'P'
import re
ns=[(re.search(r'text="([^"]*)"',n)[1],re.search(r'content-desc="([^"]*)"',n)[1],list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()))) for n in re.findall(r'<node [^>]*bounds[^>]*>',open('u.xml').read())]
t=[b for x,_,b in ns if x=="Type the pairing code"]
e=[b for _,d,b in ns if d.startswith("Expand")]
if t and e:
    b=min(e,key=lambda b:abs(b[1]-t[0][1]));print((b[0]+b[2])//2,(b[1]+b[3])//2)
P
); say "folded, arrow at $X $Y"; [ -n "$Y" ] && adb shell input tap $X $Y; sleep 1; fi; shot c5shade; tap "Type code"; [ -z "$XY" ] && [ $API = 31 ] && adb shell input tap 263 999; sleep 1; adb shell input text "$CODE"; sleep 1; shot c6typed; adb shell input keyevent KEYCODE_ENTER; sleep 2; shot c7connecting; sleep 14; shot c8result; adb logcat -d | grep -E 'CallRecorder|adbd|AdbDebugging|System.err|libadb|muntashir' | tail -25 | cut -c1-230 | sed "s/^/SMOKE [$API] pairlog /"
adb shell cmd statusbar collapse; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; sleep 2; tap "Check that it works"; sleep 8; shot c9check
left(){ say "capture left running after $1: $(adb shell ps -A | grep -c callshed_capture)"; }; left check
simcall(){ adb logcat -c; adb shell input keyevent KEYCODE_HOME; adb shell am start -n com.whatsapp/sim.CallActivity >/dev/null; sleep 48; adb logcat -d | grep -E "CallRecorder|CallSim" | cut -c1-200 | sed "s/^/SMOKE [$API] $1 /"; }
helper(){ say "helper $1: $(adb shell ps -A -o PID,PPID,USER,ARGS | grep -c '[n]c -s 127')  wifi-debug $(adb shell settings get global adb_wifi_enabled) adbd $(adb shell pidof adbd)"; }
log(){ adb logcat -d | grep -E "CallRecorder|avc.*(callrec| nc )" | tail -14 | cut -c1-220 | sed "s/^/SMOKE [$API] $1 /"; }
shade(){ adb shell cmd statusbar expand-notifications; shot $1; dumpui; say "notice $1: $(grep -oE 'text="[^"]*(Clear sound|Wi-Fi|debugging)[^"]*"' u.xml | tr '\n' ' ')"; adb shell cmd statusbar collapse; sleep 1; }
country(){ adb shell settings put global test_country $1; }
files(){ say "files after $1: $(adb shell ls /data/data/$PKG/files | tr '\r\n' '  ') recordings $(adb shell ls -R /data/data/$PKG/files | grep -cE '\.(aac|m4a)')"; }
simcall(){ adb logcat -c; adb shell input keyevent KEYCODE_HOME; adb shell am start -n com.whatsapp/sim.CallActivity >/dev/null; sleep ${2:-12}; adb shell cmd statusbar expand-notifications; shot s$1; dumpui; say "shade $1: $(grep -oE 'text="[^"]{3,}"' u.xml | head -14 | tr '\n' ' ' | cut -c1-600)"; [ -n "$3" ] && tap "$3"; adb shell cmd statusbar collapse; sleep $((48-${2:-12})); adb logcat -d | grep -v Dialer | grep -E " CallRecorder|AndroidRuntime: (FATAL|java)|CallSim : .*(own|peak=[1-9][0-9][0-9])" | cut -c1-190 | head -24 | sed "s/^/SMOKE [$API] $1 /"; files $1; left $1; }
adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; sleep 2; tap "Keep Clear sound on"; sleep 12
say "voice: $(adb shell settings get secure tts_default_synth) engines $(adb shell cmd package query-services -a android.intent.action.TTS_SERVICE | grep -oE 'name=[a-zA-Z.]+' | sort -u | tr '\n' ' ')"
country US; adb shell am force-stop $PKG; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; sleep 15; files voice
simcall us-notice
country BD; simcall bd-free
country QA; simcall qa-off
country US; adb emu gsm call 5551234 >/dev/null; adb logcat -c; sleep 6; say "ringing: $(adb shell dumpsys telecom | grep -oE 'Call id=[^,]*, state=[A-Z_]*' | tr '\n' ' ')"; adb shell input keyevent KEYCODE_CALL; sleep 14; say "answered: $(adb shell dumpsys telecom | grep -oE 'Call id=[^,]*, state=[A-Z_]*' | tr '\n' ' ')"; adb emu gsm cancel 5551234 >/dev/null; sleep 3; adb logcat -d | grep -E " CallRecorder" | cut -c1-190 | sed "s/^/SMOKE [$API] phone /"; files phone
say "after: $(adb shell dumpsys telecom | grep -oE 'Call id=[^,]*, state=[A-Z_]*' | tr '\n' ' ')"
adb logcat -c; adb shell am start -a android.intent.action.CALL -d tel:5559876 >/dev/null; for i in 1 2 3 4 5 6; do sleep 1; say "outgoing $i: $(adb shell dumpsys telecom | grep -oE 'Call id=[^,]*, state=[A-Z_]*' | tr '\n' ' ')"; done; sleep 10; adb emu gsm cancel 5559876 >/dev/null; sleep 3; adb logcat -d | grep -E " CallRecorder" | cut -c1-190 | sed "s/^/SMOKE [$API] outgoing /"; files outgoing
adb logcat -c; adb shell am start -a android.intent.action.CALL -d tel:+97455512345 >/dev/null; sleep 12; adb emu gsm list | tr '\n' ' '; adb shell input keyevent KEYCODE_ENDCALL; sleep 3; adb logcat -d | grep -E " CallRecorder" | cut -c1-190 | sed "s/^/SMOKE [$API] to-qatar /"; files to-qatar
adb pull -q /data/data/$PKG/files rec 2>/dev/null; for f in $(find rec -name '*.aac' | sort); do say "$f $(ffmpeg -i $f -af volumedetect -f null - 2>&1 | grep -E 'Duration|mean_vol|max_vol' | tr '\n' ' ' | cut -c1-200)"; done
mkdir -p shots; for f in $(find rec -name '*.aac'); do cp $f shots/$API-$(basename $f); done; cp rec/notice_*.wav shots/ 2>/dev/null
adb shell settings put secure sms_default_application none 2>/dev/null; adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; shot u1us; country QA; adb shell input keyevent KEYCODE_HOME; adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; shot u2qa; adb shell input keyevent KEYCODE_BACK; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; shot u3qamain
country BD; adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; sleep 1; tap "Recording notice"; shot u4bd; tap "TURN OFF"; [ -z "$XY" ] && tap "Turn off"; sleep 1; tap "Call recording"; shot u5off; adb shell input keyevent KEYCODE_BACK; shot u6mainoff; tap "Turn on"; shot u7mainon
adb shell settings put secure enabled_accessibility_services '""'
country US
for l in ar ur hi es bn; do adb shell cmd locale set-app-locales $PKG --locales $l; sleep 2; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; sleep 1; adb shell cmd statusbar collapse; shot v-$l-1main; adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; shot v-$l-2set; adb shell am start -n $PKG/.ui.TermsActivity >/dev/null; shot v-$l-3terms; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; done
adb shell cmd locale set-app-locales $PKG --locales ar; sleep 1; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; sleep 2; adb shell input tap 540 860; shot v-ar-4player; adb shell am start -n $PKG/.ui.TermsActivity >/dev/null; sleep 1; tap "اللغة"; shot v-ar-5choose
say "crashes: $(adb logcat -d -b crash | grep -c 'Process: '$PKG)"; adb logcat -d -b crash | grep -A8 $PKG | head -20 | sed "s/^/SMOKE [$API] crash /"
say done
