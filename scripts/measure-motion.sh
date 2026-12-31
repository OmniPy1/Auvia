#!/usr/bin/env bash
# Run only with your own connected Android phone, with Auvia open.
set -euo pipefail
package="${1:?Usage: bash scripts/measure-motion.sh APPLICATION_ID [output-dir]}"
output="${2:-motion-device-results}"
[[ "$package" =~ ^[a-z][a-zA-Z0-9_.]+$ ]] || exit 2
adb shell pm path "$package" | grep -q '^package:'
mkdir -p "$output"
adb shell getprop ro.product.model > "$output/device.txt"
adb shell getprop ro.build.version.release >> "$output/device.txt"
adb shell dumpsys display | grep -Ei 'activeMode|refreshRate|renderFrameRate|modeId|supportedModes' > "$output/display.txt" || true
adb shell dumpsys gfxinfo "$package" reset >/dev/null
printf '%s\n' 'On the phone: open and close the keyboard repeatedly, type and retain an unsent draft, swipe tabs both ways, cancel short swipes, scroll a chat, open and close settings, and try voice visuals.' 'Keep the app in the foreground; press Enter when done.'
read -r
adb shell dumpsys gfxinfo "$package" > "$output/frame-summary.txt"
adb shell dumpsys gfxinfo "$package" framestats > "$output/frame-timings.txt"
grep -Ei 'Total frames rendered|Janky frames|percentile|Missed Vsync|Slow UI thread|Slow bitmap uploads|Slow issue draw commands|Frame deadline missed' "$output/frame-summary.txt" || true
printf 'Saved frame evidence in %s. Inspect actual display mode and deadline misses; a capture is not a guarantee of zero future jank.\n' "$output"
