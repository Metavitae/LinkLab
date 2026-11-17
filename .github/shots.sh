#!/bin/bash
# Screenshots for the founder before Link Lab goes on his phones (GitHub's emulator: no real Bluetooth).
set -x
mkdir -p shots
P=com.metavitae.linklab
adb install -r app-debug.apk
adb shell am start -n $P/.MainActivity; sleep 8
adb exec-out screencap -p > shots/1-first-open.png
for perm in BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT NEARBY_WIFI_DEVICES; do adb shell pm grant $P android.permission.$perm || true; done
adb shell am broadcast -n $P/.TestDoor -a $P.DO --es cmd start --es role host --es links 1,2,3
sleep 8
adb exec-out screencap -p > shots/2-running-as-host.png
adb shell input swipe 540 1900 540 700 400; sleep 2
adb exec-out screencap -p > shots/3-tests-and-events.png
adb shell input swipe 540 1900 540 700 400; sleep 2
adb exec-out screencap -p > shots/4-bottom.png
adb logcat -d -s LinkLab KitheLink AndroidRuntime > shots/logcat.txt
adb shell run-as $P cat files/logs/status.txt > shots/status.txt 2>/dev/null || adb shell cat /sdcard/Android/data/$P/files/logs/status.txt > shots/status.txt
exit 0
