#!/usr/bin/env bash
# Runs on the emulator: puts the sample library on it, then captures the Google Play screens at each
# size Play asks for (phone 9:16; foldable outer 10:16, inner 1:1 and inner 4:3 landscape; 7-inch
# tablet 9:16 and 10-inch tablet 16:9). Usage: store-screenshots.sh phone|foldable|tablet
set -uo pipefail
APP=com.framesort.gallery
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
# The launcher draws a taskbar with other apps' icons on large screens.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher
adb install -r -g "$(ls app/build/outputs/apk/debug/*universal*.apk)"
adb install -r "$(ls app/build/outputs/apk/androidTest/debug/*.apk)"
# A tidy status bar: 10:00, full battery and signal, no notifications.
adb shell settings put global hide_error_dialogs 1
adb shell settings put global sysui_demo_allowed 1
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural
demo() {
  for a in "clock -e hhmm 1000" "battery -e level 100 -e plugged false" "network -e wifi show -e level 4 -e fully true" "network -e mobile hide" "notifications -e visible false"; do
    adb shell am broadcast -a com.android.systemui.demo -e command $a >/dev/null
  done
}
status=0
capture() { # name size density
  adb shell wm size "$2"; adb shell wm density "$3"; sleep 12
  adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null; demo
  adb shell am instrument -w -e class com.promptphotos.app.StoreScreenshotsTest -e storeShots "$1" $APP.test/androidx.test.runner.AndroidJUnitRunner | tee "/tmp/$1.log"
  grep -q "^OK" "/tmp/$1.log" || status=1
}
case "$1" in
  phone) capture phone 1080x1920 400 ;;
  foldable)
    capture fold_outer 1080x1728 400
    capture fold_square 2160x2160 420
    capture fold_landscape 2208x1656 400 ;;
  tablet)
    capture tablet_7 1440x2560 380    # about 606 x 1078 dp
    capture tablet_10 2560x1440 288 ;; # about 1422 x 800 dp
esac
rm -rf store-raw; adb pull "/sdcard/Android/data/$APP/files/store" store-raw
adb logcat -d -t 400 '*:E' | tail -40
exit $status
