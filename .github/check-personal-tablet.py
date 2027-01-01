"""Check real, unsent app state across Personal reinstall on the disposable tablet viewport."""
import re
import subprocess
import sys
import time
from xml.etree import ElementTree

PACKAGE = "dev.auvia.personal"
DRAFT = "AuviaRestoreCheck58"


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25).decode(errors="replace").strip()


def control(label):
    for _ in range(6):
        try:
            path = "/sdcard/personal-check.xml"
            adb("shell", "rm", "-f", path)
            adb("shell", "uiautomator", "dump", path)
            root = ElementTree.fromstring(adb("exec-out", "cat", path))
            for n in root.iter("node"):
                if n.get("package") != PACKAGE:
                    continue
                if not any(label == n.get(k, "").split("\n")[0].split(", ")[0] for k in ("text", "content-desc")):
                    continue
                x, y, r, b = map(int, re.findall(r"-?\d+", n.get("bounds", "")))
                if r > x and b > y:
                    return str((x+r)//2), str((y+b)//2)
        except (ValueError, ElementTree.ParseError, subprocess.SubprocessError):
            pass
        time.sleep(1)
    sys.exit("Missing Personal control: " + label)


def tap(label):
    adb("shell", "input", "tap", *control(label))
    time.sleep(1)


if adb("shell", "getprop", "ro.kernel.qemu") != "1":
    sys.exit("Disposable emulator required")
if sys.argv[1:] == ["before"]:
    for _ in range(5):
        tap("Continue")
    tap("Open Auvia")
    control("Live")
    tap("Message Auvia")
    adb("shell", "input", "text", DRAFT)
    control(DRAFT)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(4)
elif sys.argv[1:] == ["after"]:
    control(DRAFT)
    control("Live")
    print("Personal retained onboarding and the unsent draft after same-build reinstall.")
else:
    sys.exit("Expected before or after")
