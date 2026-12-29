#!/usr/bin/env bash
# Only called on the disposable CI Android 35 emulator.
# Quickstep can ANR during cold boot, leaving a system dialog above the test app.
set -euo pipefail
adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
home=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)
if [[ "$home" != com.android.launcher3/* ]]; then
    echo "Unexpected emulator home activity: $home" >&2
    exit 1
fi
# Restart the cold-boot launcher, not the application under test. Do not
# suppress ANR dialogs globally, clear app data, or retry failing app tests.
adb shell am force-stop com.android.launcher3
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME
for attempt in $(seq 1 20); do
    focus=$(adb shell dumpsys window | grep -E 'mCurrentFocus=' || true)
    if [[ "$focus" == *com.android.launcher3/* && "$focus" != *"Application Not Responding"* ]]; then
        if timeout 15 adb shell uiautomator dump /sdcard/auvia-home.xml >/dev/null 2>&1; then
            # A real, accessible home screen must be present, not a system ANR popup.
            xml=$(adb shell cat /sdcard/auvia-home.xml)
            if [[ "$xml" == *'package="com.android.launcher3"'* && "$xml" != *"isn't responding"* && "$xml" != *"not responding"* ]]; then
                adb shell rm -f /sdcard/auvia-home.xml
                echo "Emulator home ready: $focus"
                exit 0
            fi
        fi
    fi
    sleep 2
done
echo "Emulator home failed to become ready; refusing to run screenshot checks behind a system dialog." >&2
adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
adb shell dumpsys activity lastanr || true
exit 1
