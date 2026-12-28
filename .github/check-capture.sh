#!/usr/bin/env bash
# Disposable CI emulator only, after instrumentation has uninstalled the test packages.
set -eu
adb install -r Auvia-candidate.apk
adb shell am start -W -n dev.auvia.candidate10/dev.auvia.MainActivity
sleep 4
adb shell dumpsys activity activities | grep -E '(ResumedActivity|topResumedActivity).*dev.auvia.candidate10'
mkdir -p capture-check
adb exec-out screencap -p > capture-check/chat.png
# The encoder may emit a single frame if there are no display changes.
# Resolve the control by accessibility label so this works at different densities.
adb shell uiautomator dump /sdcard/auvia-ui.xml
adb pull /sdcard/auvia-ui.xml "$RUNNER_TEMP/auvia-ui.xml"
adb shell rm -f /sdcard/auvia-ui.xml
point=$(python3 - "$RUNNER_TEMP/auvia-ui.xml" <<'PYTHON'
import re, sys, xml.etree.ElementTree as ET
node = next(n for n in ET.parse(sys.argv[1]).iter("node") if n.get("content-desc") == "All tools and settings")
x, y, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
print((x+right)//2, (y+bottom)//2)
PYTHON
)
read -r x y <<< "$point"
timeout 30 adb shell screenrecord --size 480x800 --time-limit 10 /sdcard/auvia-check.mp4 &
recorder=$!
sleep 2
adb shell input tap "$x" "$y"
sleep 2
adb exec-out screencap -p > capture-check/settings.png
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input tap "$x" "$y"
sleep 1
adb shell input keyevent KEYCODE_BACK
wait "$recorder"
adb pull /sdcard/auvia-check.mp4 capture-check/chat.mp4
adb shell rm -f /sdcard/auvia-check.mp4
