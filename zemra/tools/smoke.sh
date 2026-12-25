#!/bin/bash
# Starts the app on an Android emulator, does what a person would do first and takes pictures.
set -x
export ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
sdk=$ANDROID_HOME; bin=$(ls -d "$sdk"/cmdline-tools/*/bin | sort -V | tail -1); image='system-images;android-35;google_apis;x86_64'
mkdir -p ci && rm -f ci/*.jpg ci/*.txt
pip -q install pillow || true
"$bin/sdkmanager" --install emulator platform-tools "$image" < /dev/null | tr '\r' '\n' | tail -2
echo no | "$bin/avdmanager" create avd -n z -k "$image" --force
printf 'hw.lcd.width=540\nhw.lcd.height=1170\nhw.lcd.density=220\nhw.ramSize=4096\nhw.gpu.enabled=yes\nhw.keyboard=yes\n' >> "$ANDROID_AVD_HOME/z.avd/config.ini"
"$sdk/emulator/emulator" -avd z -no-window -no-boot-anim -no-snapshot -no-audio -gpu swiftshader_indirect -skin 540x1170 -cores 4 > emulator.log 2>&1 &
adb=$sdk/platform-tools/adb
sleep 5; kill -0 $! || { tail -30 emulator.log | tee ci/emulator.txt; exit 1; }
timeout 300 $adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { tail -30 emulator.log | tee ci/emulator.txt; exit 1; }
$adb shell settings put system screen_off_timeout 1800000
$adb shell settings put secure immersive_mode_confirmations confirmed
$adb logcat -c
n=0
shot() { $adb exec-out screencap -p > shot.png && python3 -c "from PIL import Image; Image.open('shot.png').convert('RGB').save('ci/$(printf %02d $n)-$1.jpg', quality=82)"; n=$((n + 1)); }
tap() { $adb shell input tap "$1" "$2"; }
$adb install zemra-test.apk
$adb shell am start -W -n de.drmanima.zemra/.MainActivity | tee ci/start.txt
sleep 14; shot start
$adb shell input swipe 270 505 270 505 4500; sleep 1; shot greeting
sleep 14; shot greeting2
sleep 14; shot home
$adb shell input swipe 420 700 90 700 200; sleep 4; shot day
$adb shell input swipe 420 700 90 700 200; sleep 4; shot monopol
tap 400 1095; sleep 4; shot build
tap 270 325; sleep 1; tap 463 943; sleep 1; tap 390 340; sleep 2; shot edited
tap 440 1102; sleep 2; shot save
tap 200 795; sleep 25; shot saved
$adb shell input keyevent BACK; sleep 2
$adb shell am start -n de.drmanima.zemra/.MainActivity; sleep 2
$adb shell ls -la /sdcard/Download/Zemra | tee ci/files.txt
$adb shell input keyevent BACK; sleep 2; shot back
tap 130 1095; sleep 15; shot fly
$adb shell input keyevent BACK; sleep 1; shot pause
$adb shell input keyevent BACK; sleep 2; tap 60 55; sleep 2; shot today
$adb shell input keyevent BACK; sleep 1; tap 480 55; sleep 2; shot order
$adb shell input keyevent HOME; sleep 2
$adb shell am start -a de.drmanima.zemra.DAY -n de.drmanima.zemra/.MainActivity; sleep 4; shot shortcut
$adb shell dumpsys gfxinfo de.drmanima.zemra | head -20 > ci/frames.txt
$adb shell dumpsys package com.google.android.webview | grep versionName | head -1 >> ci/start.txt
$adb logcat -d -v time | grep -E 'Zemra|AndroidRuntime|FATAL|chromium' | tail -150 > ci/log.txt
$adb emu kill
exit 0
