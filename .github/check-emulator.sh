#!/usr/bin/env bash
# Only called on the disposable CI Android 35 emulator.
# Quickstep can ANR during cold boot, leaving a system dialog above the test app.
set -euo pipefail
adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
# On a fresh AOSP image sys.boot_completed can precede the SDK setup
# activity's self-disable. Allow provisioning to finish; never skip app tests.
home=""
for attempt in $(seq 1 45); do
    home=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)
    [[ "$home" == com.android.launcher3/* ]] && break
    if [[ "$home" == com.android.sdksetup/* ]]; then
        if [[ "$attempt" == 1 ]]; then
            adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME || true
        fi
    fi
    sleep 2
done
if [[ "$home" != com.android.launcher3/* ]]; then
    echo "Emulator provisioning never reached the launcher: $home" >&2
    adb shell dumpsys activity activities | grep -E 'ResumedActivity|topResumedActivity' || true
    exit 1
fi
# Restart the cold-boot launcher, not the application under test. Do not
# suppress ANR dialogs globally, clear app data, or retry failing app tests.
adb shell am force-stop com.android.launcher3
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME
for attempt in $(seq 1 20); do
    focus=$(adb shell dumpsys window | grep -E 'mCurrentFocus=' || true)
    if [[ "$focus" == *com.android.launcher3/* && "$focus" != *"Application Not Responding"* ]]; then
        # A cold accessibility service can return success without writing a hierarchy.
        # Never reuse a stale dump or abort the readiness loop on a missing file.
        timeout 8 adb shell rm -f /sdcard/auvia-home.xml >/dev/null 2>&1 || true
        if timeout 15 adb shell uiautomator dump /sdcard/auvia-home.xml >/dev/null 2>&1 &&
           xml=$(timeout 8 adb shell cat /sdcard/auvia-home.xml 2>/dev/null); then
            # A real, accessible home screen must be present, not a system ANR popup.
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
