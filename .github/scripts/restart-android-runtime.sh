#!/usr/bin/env bash
# The API 29 emulator sometimes starts Android before its heap size setting is applied. Apps then get
# a 16 MB heap instead of 512 MB and ML Kit runs out of memory. Restarting the runtime applies it.
set -euo pipefail
adb root; sleep 3; adb wait-for-device
echo "heapsize=$(adb shell getprop dalvik.vm.heapsize) heapgrowthlimit=$(adb shell getprop dalvik.vm.heapgrowthlimit)"
adb shell stop
adb shell setprop sys.boot_completed 0
adb shell start
timeout 180 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
sleep 5
adb shell input keyevent 82
adb unroot; sleep 3; adb wait-for-device
