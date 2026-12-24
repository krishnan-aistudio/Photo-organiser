#!/usr/bin/env bash
# Runs on the emulator: loads the sample library and films one group of the how-to videos.
# Usage: guide-videos.sh GROUP
set -uo pipefail
WANT=$(find store-library -type f | wc -l)
adb shell wm size 1080x1920; adb shell wm density 440
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural
# Shared storage refuses files for a while after the first boot, so try until everything is there.
for try in 1 2 3 4 5 6 7 8; do
  adb shell mkdir -p /sdcard/DCIM /sdcard/Pictures /sdcard/Download /sdcard/WhatsApp
  adb push -a store-library/. /sdcard/ | tail -1
  adb shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null
  HAVE=$(( $(adb shell content query --uri content://media/external/images/media --projection _id | grep -c Row) + $(adb shell content query --uri content://media/external/video/media --projection _id | grep -c Row) ))
  echo "sample files on the emulator: $HAVE of $WANT"
  [ "$HAVE" -ge "$WANT" ] && break
  sleep 15
done
[ "$HAVE" -ge "$WANT" ] || exit 1
# Group a films the first start, so it must be asked for photo access.
[ "$1" = a ] && adb install -r apk/app.apk || adb install -r -g apk/app.apk
sleep 15
python3 tools/guides/film.py "$1" guide-raw
