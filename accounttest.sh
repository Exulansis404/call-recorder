#!/bin/bash
PKG=io.github.exulansis404.callrecorder; API=$1; mkdir -p shots; B=http://localhost:8787/api
say(){ echo "SMOKE [$API] $*"; }
shot(){ sleep 2; adb exec-out screencap -p > shots/$API-$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml 2>/dev/null; XY=$(python3 - "$1" <<'P'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if sys.argv[1].lower() in re.search(r'text="([^"]*)"',n)[1].lower() and (('·' in sys.argv[1]) or 'text="%s"'%sys.argv[1].lower() in n.lower()):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); say "tap '$1' -> $XY"; [ -n "$XY" ] && adb shell input tap $XY; sleep 2; }
account(){ adb shell am start -n $PKG/.ui.AccountActivity >/dev/null; }
adm(){ curl -s -o out.json -w "%{http_code} " -b "$ADMIN" -H "origin: http://10.0.2.2:8787" -d "$1" $B/admin; say "admin $1"; }
call(){ adb emu gsm call 5551234 >/dev/null; sleep 4; adb shell input keyevent KEYCODE_CALL; sleep 8; [ -n "$1" ] && adb exec-out screencap -p > shots/$API-$1.png; adb emu gsm cancel 5551234 >/dev/null; sleep 4; say "recordings: $(adb shell ls /data/data/$PKG/files -R | grep -cE '\.(aac|m4a)')"; }
node test/dev-server.mjs > server.log 2>&1 & sleep 2
adb shell settings put global hide_error_dialogs 1; adb root; sleep 3; adb wait-for-device; adb logcat -c
adb install -r CallShed.apk 2>&1 | tail -1
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 3; shot 1main
call; account; shot 2signin; tap "Continue with Google"; shot 3browser
SECRET=$(adb shell cat /data/data/$PKG/shared_prefs/account.xml | grep -oP 'name="secret">\K[^<]+'); say "secret length ${#SECRET}"
CH=$(printf %s "$SECRET" | openssl dgst -sha256 -binary | base64 | tr '+/' '-_' | tr -d '=')
signin(){ ST=$(curl -s -D - -o /dev/null "$B/auth/start?$1" | grep -oP '[?&]state=\K[\w-]+'); curl -s -D head.txt "$B/auth/callback?who=$2&state=$ST&code=x" -H "cookie: login=$ST"; }
CODE=$(signin "challenge=$CH" rahim | grep -oP 'code=\K[\w-]+' | head -1); say "code length ${#CODE}"
adb shell am start -a android.intent.action.VIEW -d "callshed://signin?code=$CODE" >/dev/null; sleep 3; shot 4approval
adb shell input keyevent KEYCODE_BACK; adb shell am start -n $PKG/.ui.MainActivity >/dev/null; shot 5main-waiting
signin "for=admin" Owner >/dev/null; sed -i 's/x/x/' head.txt; ADMIN=$(grep -oiP 'set-cookie: \Kadmin=[^;]+' head.txt); say "admin cookie ${#ADMIN}"
adm '{"action":"tester","user":1,"on":true}'; account; sleep 2; sleep 20; shot 6tester
adb shell input keyevent KEYCODE_HOME; call 7call
adb shell am force-stop $PKG; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.RecorderService; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; shot 8recorded
top(){ adb shell dumpsys activity activities | grep -m1 -oE '(topResumedActivity|mResumedActivity)[^/]*/[^ }]*' | sed 's/.*\///'; }
tap "Phone · Incoming"; say "after tapping a recording: $(top)"; shot 8player; adb shell dumpsys media.audio_flinger >/dev/null; sleep 2; shot 8player2
adb shell input keyevent KEYCODE_BACK; sleep 1
read X Y <<<$XY; adb shell input swipe $X $Y $X $Y 1200; shot 8menu; adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull -q /sdcard/u.xml u.xml; STAR=$(python3 -c "
import re
n=[n for n in re.findall(r'<node [^>]*>',open('u.xml').read()) if 'avourite\"' in n and 'ImageButton' in n][0]
a=list(map(int,re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n).groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)"); adb shell input tap $STAR; sleep 1; say "star at $STAR, still on: $(top)"; shot 8star
account; tap "Report a problem"; adb shell input text "No%ssound%son%simo"; shot 9report; tap Send; sleep 1
adm '{"action":"payTo","bkash":"017XX-XXXXXX (Send Money)","cash":"Give it to Rashed"}'; adm '{"action":"mode","mode":"open"}'; adm '{"action":"tester","user":1,"on":false}'
sleep 11; account; adb shell input keyevent KEYCODE_HOME; sleep 12; account; sleep 3; shot a-plans
tap "Start 3-day free trial"; shot b-trial; tap "1 year"; tap bKash; adb shell input text "ABC1234567"; shot c-pay; tap Submit; shot d-waiting
adm '{"action":"payment","payment":1,"approve":true}'; tap "Recording is on"; shot e-year
adm '{"action":"gift","user":1,"plan":"lifetime","message":"Thank you for testing!"}'; tap "Recording is on"; shot f-lifetime
say "report stored: $(grep -o 'No sound on imo[^}]*' out.json | head -1)"
adb logcat -d -b crash | grep -A12 exulansis | sed "s/^/SMOKE CRASH /" | head -30
sed "s/^/SMOKE srv /" server.log | cut -c1-260 | tail -30
