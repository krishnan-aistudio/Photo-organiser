#!/usr/bin/env bash
# Runs on the emulator: films the real app scanning in the background, for Google Play's foreground
# service declaration. Tap Scan, leave the app, watch the notification move on, come back.
# Usage: scan-video.sh NAME   -> scan-video-raw/NAME.mp4, NAME.events (taps and steps) and NAME.log
set -uo pipefail
APP=com.framesort.gallery
NAME=$1
OUT=scan-video-raw; mkdir -p $OUT
EV=$OUT/$NAME.events; LOG=$OUT/$NAME.log; : >"$EV"; : >"$LOG"

# Shared storage refuses files for a while after the first boot, so try until everything is there.
WANT=$(find store-library -type f | wc -l)
for try in 1 2 3 4 5 6 7 8; do
  adb shell mkdir -p /sdcard/DCIM /sdcard/Pictures /sdcard/Download
  adb push -a store-library/DCIM store-library/Pictures store-library/Download /sdcard/ | tail -1
  adb shell content call --method scan_volume --uri content://media --arg external_primary
  HAVE=$(adb shell content query --uri content://media/external/images/media --projection _id | grep -c Row)
  echo "sample photos on the emulator: $HAVE of $WANT"
  [ "$HAVE" -ge "$WANT" ] && break
  sleep 15
done
[ "$HAVE" -ge "$WANT" ] || exit 1

adb shell settings put global hide_error_dialogs 1
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural
adb shell wm size 1080x1920; adb shell wm density 400
adb install -r -g "$(ls app/build/outputs/apk/debug/*universal*.apk)"
sleep 20

# Centre of the first thing on screen with this exact text or description.
at() {
  local i p
  for i in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    p=$(python3 - "$1" <<'P'
import re, sys, xml.etree.ElementTree as E
for n in E.parse("/tmp/ui.xml").iter("node"):
    if sys.argv[1] in (n.get("text"), n.get("content-desc")):
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        print((a + c) // 2, (b + d) // 2); break
P
)
    [ -n "$p" ] && { echo "$p"; return 0; }
    # A slow emulator may say another app isn't responding; tap Wait and look again.
    [ "$1" != Wait ] && grep -q 'text="Wait"' /tmp/ui.xml && adb shell input tap 320 1109
    sleep 3
  done
  echo "not on screen: $1" >&2; cp /tmp/ui.xml "$OUT/$NAME-missing.xml"
  adb exec-out screencap -p >"$OUT/$NAME-missing.png"; return 1
}
now() { python3 -c 'import time; print(f"{time.time():.2f}")'; }
step() { echo "$(now) step $*" >>"$EV"; }
tap() { echo "$(now) tap $1 $2" >>"$EV"; adb shell input tap "$1" "$2"; }
home() { echo "$(now) home" >>"$EV"; adb shell input keyevent HOME; }
shade() { echo "$(now) shade" >>"$EV"; adb shell cmd statusbar expand-notifications; }
state() { # what Android itself says about the running service and its notification
  { echo "== $(now) $1"; adb shell dumpsys activity services $APP | grep -E 'ServiceRecord|isForeground|foregroundId|types=' ; adb shell dumpsys notification --noredact | grep -A60 "pkg=$APP" | grep -E 'android.title|android.text|android.progress' | head -8
    adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'; } >>"$LOG"
}

# Before filming: get past the welcome pages and learn where things are.
adb shell am start -W -n $APP/com.promptphotos.app.MainActivity >/dev/null; sleep 12
P=$(at Skip) && adb shell input tap $P; sleep 25 # thumbnails load once here, so they are ready on film
ORGANISE=$(at Organise) || exit 1
adb shell input tap $ORGANISE; sleep 5
SCAN=$(at Scan) || exit 1
adb shell input keyevent HOME; sleep 3; adb shell am force-stop $APP; sleep 2
# The launcher suggests the app in the bottom row once it has been opened.
ICON=$(at FrameSort) || ICON=$(at "Predicted app: FrameSort") || exit 1
adb shell cmd notification list >/dev/null 2>&1
adb exec-out screencap -p >"$OUT/$NAME-home.png"
echo "organise=$ORGANISE scan=$SCAN icon=$ICON" >>"$LOG"

adb shell screenrecord --bit-rate 12000000 --time-limit 178 /sdcard/scan.mp4 & REC=$!
echo "$(now) record" >>"$EV"
sleep 3
step open; tap $ICON; sleep 11
step organise; tap $ORGANISE; sleep 4
step scan; tap $SCAN; sleep 11
state "in the app"
step leave; home; sleep 4
step shade; shade; sleep 3; state "in the background"; sleep 9
step other; adb shell input keyevent BACK; sleep 1
adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 5
step shade2; shade; sleep 2; state "another app open"; sleep 7
step back; adb shell input keyevent BACK; sleep 1; home; sleep 3; tap $ICON; sleep 6
state "back in the app"
# Film until the scan is done, within screenrecord's three-minute limit.
for i in $(seq 1 16); do adb shell dumpsys activity services $APP | grep -q 'isForeground=true' || break; sleep 3; done
step finished; state "finished"; sleep 6
step end
adb shell pkill -INT screenrecord; wait $REC; sleep 2
adb pull /sdcard/scan.mp4 "$OUT/$NAME.mp4"
adb exec-out screencap -p >"$OUT/$NAME-end.png"
cat "$LOG" "$EV"
