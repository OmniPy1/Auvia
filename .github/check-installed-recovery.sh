#!/usr/bin/env bash
# Run only on the disposable visual AVD after onboarding and visual checks.
set -euo pipefail
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
pkg=$(sed -n 's/^package=//p' Auvia-build.txt)
[[ "$pkg" =~ ^dev\.auvia\.candidate[0-9]+$ ]]
installed=$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')
[[ "$installed" == /*/base.apk ]]
adb pull "$installed" "$RUNNER_TEMP/installed-base.apk"
cmp Auvia-candidate.apk "$RUNNER_TEMP/installed-base.apk"
export AUVIA_CAPTURE_PACKAGE="$pkg"
python3 - <<'PY'
import os, subprocess, time, re, xml.etree.ElementTree as ET
package = os.environ["AUVIA_CAPTURE_PACKAGE"]
def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25).decode(errors="replace").strip()
def visible(label):
    for attempt in range(4):
        try:
            adb("shell", "rm", "-f", "/sdcard/auvia-post.xml")
            adb("shell", "uiautomator", "dump", "/sdcard/auvia-post.xml")
            root = ET.fromstring(adb("exec-out", "cat", "/sdcard/auvia-post.xml"))
            for node in root.iter("node"):
                if node.get("package") != package: continue
                if not any(node.get(k, "").split("\n")[0].split(", ")[0] == label
                           for k in ("text", "content-desc")): continue
                x,y,r,b = map(int,re.findall(r"\d+",node.get("bounds","")))
                if x < r and y < b: return str((x+r)//2), str((y+b)//2)
        except (ET.ParseError, subprocess.SubprocessError, ValueError):
            pass
        time.sleep(1)
    raise RuntimeError("Missing visible control: " + label)
def launch():
    result = adb("shell","am","start","-W","-n",package+"/dev.auvia.MainActivity")
    if "Status: ok" not in result: raise RuntimeError(result)
    time.sleep(3)
for size, scale in [("540x1080","1.0"), ("1280x800","1.3")]:
    print("Checking restart and Live controls",size,scale,flush=True)
    adb("shell","am","force-stop",package)
    adb("shell","wm","size",size)
    adb("shell","settings","put","system","font_scale",scale)
    launch()
    adb("shell","input","tap",*visible("Live"))
    time.sleep(1)
    visible("Call options")
    adb("shell","input","tap",*visible("Close"))
    time.sleep(1)
    visible("Live")
    adb("shell","input","keyevent","KEYCODE_HOME")
    time.sleep(1)
    launch()
    visible("Live")
events = adb("logcat","-b","events","-d","-s","am_crash:I","am_anr:I")
for line in events.splitlines():
    if package in line and ("am_crash" in line or "am_anr" in line):
        raise RuntimeError("Auvia crash or ANR detected: "+line[:240])
print("Installed APK matched. Restart, Live entry, dismissal and foreground recovery passed.")
PY
