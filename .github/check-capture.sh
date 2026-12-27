#!/usr/bin/env bash
# Disposable CI emulator only, after instrumentation has uninstalled the test packages.
set -eu
adb install -r Auvia-candidate.apk
adb shell am start -W -n dev.auvia.candidate8/dev.auvia.MainActivity
sleep 4
adb shell dumpsys activity activities | grep -E '(ResumedActivity|topResumedActivity).*dev.auvia.candidate8'
mkdir -p capture-check
adb exec-out screencap -p > capture-check/chat.png
# A runner without a usable H.264 encoder can still supply the screenshot and test APK.
if timeout 30 adb shell screenrecord --size 540x960 --time-limit 4 /sdcard/auvia-check.mp4; then
    adb pull /sdcard/auvia-check.mp4 capture-check/chat.mp4
else
    echo "::warning::Screen recording unavailable on this emulator. Verify on hardware."
fi
adb shell rm -f /sdcard/auvia-check.mp4
