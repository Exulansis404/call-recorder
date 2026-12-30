#!/bin/bash
which tesseract >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq tesseract-ocr; } >/dev/null 2>&1; python3 -c 'import PIL' 2>/dev/null || pip install -q --break-system-packages pillow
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
find(){ XY=; for t in 1 2 3 4; do find1 "$1"; [ -n "$XY" ] && break; sleep 2; done; say "find '$1' -> $XY"; }
find1(){ dumpui; XY=$(python3 - "$1" <<'P'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if 'text="%s"'%sys.argv[1] in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); }
dev(){ adb shell am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS --es :settings:fragment_args_key toggle_adb_wireless >/dev/null; sleep 4; }
dev; find "Wireless debugging"; [ -z "$XY" ] && { dev; adb shell input swipe 500 1700 500 700 400; sleep 1; find "Wireless debugging"; }; W=${XY:-294 2208}; adb shell input tap $W; sleep 3; find "Pair device with pairing code"; P=${XY:-526 1509}; adb shell input keyevent KEYCODE_HOME; adb shell am force-stop com.android.settings; sleep 1
adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; sleep 2; find "3. Pair with a code"; S=$XY; sleep 6; adb logcat -c
adb shell input tap $S; sleep 5; shot p1pad; adb shell input tap $W; sleep 2; shot p2wireless; adb shell input tap $P; sleep 3; shot p3code
type(){ read GX GY GW GH <<<$(adb logcat -d | grep -oE 'SMOKE pad [0-9 ]+' | tail -1 | cut -c11-); say "keys at $GX $GY $GW $GH"; for d in $(echo $1 | grep -o .); do n=$(echo "12345<67890" | grep -bo $d | cut -d: -f1); adb shell input tap $((GX+GW*(2*(n%6)+1)/12)) $((GY+GH*(2*(n/6)+1)/4)); done; }
code(){ L=$(adb logcat -d | grep -oE 'updateUIPairCode: [0-9]{6}' | tail -1 | grep -oE '[0-9]{6}$'); [ -n "$L" ] && { echo $L; return; }; adb exec-out screencap -p >o.png; python3 - o.png <<'P'
import subprocess,sys
from PIL import Image,ImageOps
im=Image.open(sys.argv[1]).convert('L');w,h=im.size
c=im.crop((int(w*.1),int(h*.47),int(w*.45),int(h*.507)))
ImageOps.expand(c.resize((int(c.width*.6),int(c.height*.6)),3).point(lambda v:255 if v>140 else 0),30,255).save('c.png')
print(subprocess.run(['tesseract','c.png','-','--psm','7'],capture_output=True,text=True).stdout.strip().replace(' ',''))
P
}
for q in 33001 47001 60001; do adb shell "nohup nc -s 127.0.0.1 -p $q -L sleep 900 >/dev/null 2>&1 &"; done; adb shell 'cat /proc/net/tcp' | grep -ciE ':(80E9|B799|EA61) ' | sed "s/^/SMOKE [$API] code silent ports /"; C0=$(code); adb shell input keyevent KEYCODE_BACK; sleep 3; shot p3closed; adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input tap $P; sleep 4; shot p3again; C1=$(code); say "code first $C0 reopened $C1"; FIRST=123456; [ "$API" = 36 ] && FIRST=$C1; type ${FIRST:0:4}; shot p4typing; type ${FIRST:4}; sleep 3; shot p5connecting; sleep 45; shot p6wrong; adb logcat -d | grep " CallRecorder" | tail -8 | cut -c1-200 | sed "s/^/SMOKE [$API] wrong /"
C2=$(code); say "code after wrong $C2"; [ "$API" = 36 ] || type $C2; shot p7again; sleep 14; shot p8done; sleep 14; shot p9back; adb logcat -d | grep -iE "pairing|adbwifi|AdbDebugging|WirelessDebug" | tail -40 | cut -c1-200 | sed "s/^/SMOKE [$API] pairlog /"; adb logcat -d | grep " CallRecorder" | tail -8 | cut -c1-200 | sed "s/^/SMOKE [$API] right /"
adb shell cmd statusbar collapse; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; sleep 2; tap "Check that it works"; sleep 16; shot c9check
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
country BD; simcall bd
outcall(){ adb logcat -c; adb shell input keyevent KEYCODE_HOME; adb shell "am start -n com.whatsapp/sim.CallActivity --es number '$2'" >/dev/null; sleep 48; F=$(adb shell ls -t /data/data/$PKG/files/recordings | head -1 | tr -d '\r'); adb exec-out cat /data/data/$PKG/files/recordings/$F > out-$1.aac
ffmpeg -hide_banner -ss 20 -t 10 -i out-$1.aac -af volumedetect -f null - 2>&1 | grep -oE '(mean|max)_volume.*' | tr '\n' ' ' | sed "s/^/SMOKE [$API] files volume $1 /"; echo; adb logcat -d | grep -E " CallRecorder" | tail -6 | cut -c1-180 | sed "s/^/SMOKE [$API] $1 code /"; }
adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:x --bind account_name:s:x" ; adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Karim"; adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:+8801812345678"
outcall unsaved "+880_1712-345678"; outcall saved "+880_1812-345678"; outcall named "Nusrat_Jahan"; outcall nobody "Nobody"
adb shell sqlite3 /data/data/$PKG/databases/recordings.db "'select id,source,number,name,duration from recordings order by id desc limit 5'" | sed "s/^/SMOKE [$API] files db /"
adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; shot a1settings
count(){ adb shell sqlite3 /data/data/$PKG/databases/recordings.db "'select count(*) from recordings where duration>0'" | tr -d '\r'; }
adb shell am force-stop $PKG; adb shell "sed -i 's#</map>#<boolean name=\"ask_first\" value=\"true\" /></map>#' /data/data/$PKG/shared_prefs/settings.xml"; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; sleep 12
askcall(){ adb logcat -c; adb shell input keyevent KEYCODE_HOME; N0=$(count); adb shell "am start -n com.whatsapp/sim.CallActivity --es number 'Nusrat_Jahan'" >/dev/null; sleep 12; shot a2$1; adb shell input tap $2 395; sleep 3; shot a3$1; sleep 32; say "files ask $1: before $N0 after $(count)"; }
askcall record 800; askcall skip 280
adb shell am start -n $PKG/.ui.SettingsActivity >/dev/null; shot a4settings
for p in WHEN CALLS SOUND STORAGE LOOK HELP; do adb root >/dev/null; adb shell am start -f 0x10008000 -n $PKG/.ui.SettingsActivity --es page $p >/dev/null; shot b$p; done
n=0; for a in PHONE MESSENGER INSTAGRAM TELEGRAM SIGNAL IMO VIBER OTHER; do n=$((n+1)); adb shell "sqlite3 /data/data/$PKG/databases/recordings.db \"insert into recordings(started_at,duration,source,direction,name) values(strftime('%s','now')*1000-$n,65000,'$a',1,'Test $a')\""; done
adb shell am force-stop $PKG; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; sleep 3
adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; shot c1icons
adb shell cmd locale set-app-locales $PKG --locales ar; sleep 1; adb shell am start -f 0x10008000 -n $PKG/.ui.SettingsActivity >/dev/null; shot c2ar; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; shot c3ar; adb shell cmd locale set-app-locales $PKG --locales en; sleep 1

# Phantom phone call: a "phone" recording that never reaches the call log must be deleted (issue #4).
adb shell am force-stop $PKG; adb shell "sed -i 's#\"ask_first\" value=\"true\"#\"ask_first\" value=\"false\"#' /data/data/$PKG/shared_prefs/settings.xml" 2>/dev/null; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; sleep 10
pcount(){ adb shell sqlite3 /data/data/$PKG/databases/recordings.db "'select count(*) from recordings where duration>0 and source=\"PHONE\"'" | tr -d '\r'; }
P0=$(pcount)
adb emu gsm call 5551999 >/dev/null; sleep 3; adb shell input keyevent KEYCODE_CALL; sleep 7; adb emu gsm cancel 5551999 >/dev/null
for i in $(seq 1 11); do adb shell content delete --uri content://call_log/calls >/dev/null 2>&1; sleep 1; done
P1=$(pcount); say "files phantom phone: before $P0 after $P1 (want equal)"
P2=$(pcount)
adb emu gsm call 5552888 >/dev/null; sleep 3; adb shell input keyevent KEYCODE_CALL; sleep 7; adb emu gsm cancel 5552888 >/dev/null; sleep 13
P3=$(pcount); say "files real phone: before $P2 after $P3 (want +1)"
adb logcat -d | grep " CallRecorder" | tail -4 | cut -c1-150 | sed "s/^/SMOKE [$API] phantom /"
# Keep Clear sound on: the helper must still start and answer after the new, harder-to-kill launch.
PINGPORT=$(adb shell "run-as $PKG cat /data/data/$PKG/shared_prefs/clear_sound_helper.xml 2>/dev/null" | grep -oE 'name="port" value="[0-9]+"' | grep -oE '[0-9]+')
say "helper port=$PINGPORT running=$(adb shell "echo ping | nc -w1 127.0.0.1 ${PINGPORT:-0} 2>/dev/null" | tr -d '\r')"
NCLINE=$(adb shell "ps -A -o PID,ARGS 2>/dev/null | grep '[n]c -s 127.0.0.1'" | head -1)
NCPID=$(echo "$NCLINE" | awk '{print $1}')
say "helper nc pid=$NCPID cgroup=$(adb shell "cat /proc/$NCPID/cgroup 2>/dev/null" | tr '\n' ',' | cut -c1-120)"
# Pause for banking apps: CallShed switches its own accessibility off while a chosen app is open (issue: banking).
adb shell pm grant $PKG android.permission.WRITE_SECURE_SETTINGS 2>&1 | tail -1
adb shell appops set $PKG android:get_usage_stats allow 2>&1 | tail -1
adb shell am force-stop $PKG
adb shell "sed -i 's#</map>#<boolean name=\"pause_for_apps\" value=\"true\" /><set name=\"pause_apps\"><string>com.whatsapp</string></set></map>#' /data/data/$PKG/shared_prefs/settings.xml" 2>&1 | tail -1
adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 8
acc(){ adb shell settings get secure enabled_accessibility_services | tr -d '\r'; }
hasacc(){ acc | grep -qi callrecorder && echo yes || echo no; }
say "pause before: callshed_on=$(hasacc) wifi=$(adb shell settings get global adb_wifi_enabled | tr -d '\r')"
adb shell input keyevent KEYCODE_HOME; sleep 1; adb logcat -c; adb shell am start -n com.whatsapp/sim.CallActivity >/dev/null; for i in $(seq 1 20); do [ "$(hasacc)" = no ] && { say "pause disabled after ~$((i*300))ms"; break; }; sleep 0.3; done; sleep 4
say "pause during bank: callshed_on=$(hasacc) wifi=$(adb shell settings get global adb_wifi_enabled | tr -d '\r') pausesvc=$(adb shell dumpsys activity services $PKG 2>/dev/null | grep -c PauseService)"
adb shell am force-stop com.whatsapp; adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; sleep 12
say "pause after leaving: callshed_on=$(hasacc)"
adb logcat -d | grep -iE " PauseService|SecureSettings" | tail -6 | cut -c1-160 | sed "s/^/SMOKE [$API] pause /"
adb shell settings get global adb_wifi_enabled >/dev/null
playing(){ say "playing $1: $(adb shell dumpsys audio | grep -A40 'players:' | grep USAGE_MEDIA | grep -c state:started)"; }
adb shell am start -f 0x10008000 -n $PKG/.ui.MainActivity >/dev/null; shot l1list; find "Ayesha Rahman"; A=$XY; adb shell input tap $A; sleep 1; playing open; shot l2popup
adb shell input tap 540 250; sleep 1; playing outside; shot l3closed; adb shell input tap $A; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; playing back
adb shell input tap $A; sleep 3; dumpui; D=$(python3 - <<'P'
import re
s=open('u.xml').read()
for d in ("More","Write a note"):
    for n in re.findall(r'<node [^>]*>',s):
        if 'content-desc="%s"'%d in n:
            a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2);break
P
); M=$(echo "$D" | head -1); N=$(echo "$D" | tail -1); say "more $M note $N"; adb shell input tap $M; shot l4more; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input tap $N; sleep 1; adb shell input text "Ask_about_rent"; shot l5note; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; shot l6after
adb shell input swipe $A $A 900; shot l7select; adb shell input keyevent KEYCODE_BACK; shot l8unselect; adb shell input swipe $A $A 900; sleep 1
desc(){ dumpui; XY=$(python3 - "$1" <<'P'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if 'content-desc="%s"'%sys.argv[1] in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); say "'$1' -> $XY"; adb shell input tap $XY; }
desc "Select all"; shot l9all; desc "Delete"; shot l10ask; tap "DELETE"; [ -z "$XY" ] && tap "Delete"; shot l11gone; files deleted
adb shell cmd locale set-app-locales $PKG --locales ar; sleep 1; adb shell am start -n $PKG/.ui.ClearSoundActivity >/dev/null; sleep 1; find "إعادة الإعداد"; adb shell input tap $XY; shot l12arsteps; adb shell input keyevent KEYCODE_BACK; adb shell cmd locale set-app-locales $PKG --locales en
say "crashes: $(adb logcat -d -b crash | grep -c 'Process: '$PKG)"; adb logcat -d -b crash | grep -A8 $PKG | head -20 | sed "s/^/SMOKE [$API] crash /"
say done
