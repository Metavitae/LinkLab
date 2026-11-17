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
# the one broadcast page (Nightlife proof): the app serves it, a browser on this computer opens it through adb
adb shell am broadcast -n $P/.TestDoor -a $P.DO --es cmd page-on
sleep 6
adb forward tcp:8088 tcp:8088
curl -s -m 5 http://localhost:8088/feeds > shots/page-feeds.json
curl -s -m 5 -X POST -d "c=fake-marbles&v=ci-phone-0001" http://localhost:8088/vote > shots/page-vote-1.txt
curl -s -m 5 -X POST -d "c=fake-marbles&v=ci-phone-0002" http://localhost:8088/vote > shots/page-vote-2-same-address.txt
CH=$(command -v google-chrome || command -v chromium || command -v chromium-browser)
$CH --headless=new --no-sandbox --hide-scrollbars --window-size=1280,820 --virtual-time-budget=6000 --screenshot=$PWD/shots/5-page-laptop.png http://localhost:8088/ || true
$CH --headless=new --no-sandbox --hide-scrollbars --window-size=390,1200 --virtual-time-budget=6000 --screenshot=$PWD/shots/6-page-phone.png http://localhost:8088/ || true
adb shell input swipe 540 700 540 1900 300; adb shell input swipe 540 700 540 1900 300; sleep 1
adb shell input swipe 540 1900 540 900 400; sleep 2
adb exec-out screencap -p > shots/7-app-page-panel.png
adb logcat -d -s LinkLab KitheLink AndroidRuntime > shots/logcat.txt
adb shell run-as $P cat files/logs/status.txt > shots/status.txt 2>/dev/null || adb shell cat /sdcard/Android/data/$P/files/logs/status.txt > shots/status.txt
exit 0
