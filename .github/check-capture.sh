#!/usr/bin/env bash
# Disposable CI emulator only, after instrumentation has uninstalled the test packages.
set -euo pipefail
identity=$(bash .github/check-apk.sh candidate Auvia-candidate.apk)
export AUVIA_CAPTURE_PACKAGE
AUVIA_CAPTURE_PACKAGE=$(sed -n 's/^package=//p' <<< "$identity")
mkdir -p capture-check
bash .github/check-emulator.sh || { adb exec-out screencap -p > capture-check/emulator-not-ready.png; exit 1; }
adb install -r Auvia-candidate.apk
adb shell settings put global animator_duration_scale 1
adb shell am start -W -n "$AUVIA_CAPTURE_PACKAGE/dev.auvia.MainActivity"
sleep 4
adb shell dumpsys activity activities | grep -E '(ResumedActivity|topResumedActivity)' | grep -F "$AUVIA_CAPTURE_PACKAGE/"
mkdir -p capture-check
# Exercise the 0.13 first-run flow and the two paths from the owner's recording.
python3 - <<'PY'
import os, re, subprocess, time, xml.etree.ElementTree as ET
package = os.environ["AUVIA_CAPTURE_PACKAGE"]
def bounds(label):
    for attempt in range(3):
        subprocess.run(["adb","shell","rm","-f","/sdcard/auvia.xml"], check=True)
        try:
            subprocess.run(["adb","shell","uiautomator","dump","/sdcard/auvia.xml"], capture_output=True,
                           timeout=20, check=True)
            dump = subprocess.run(["adb","exec-out","cat","/sdcard/auvia.xml"], capture_output=True,
                                  timeout=10, check=True).stdout
            root = ET.fromstring(dump[dump.index(b"<?xml"):dump.index(b"</hierarchy>")+12])
        except (subprocess.SubprocessError, ValueError, ET.ParseError):
            time.sleep(1)
            continue
        for node in root.iter("node"):
            if node.get("package") != package:
                continue
            if any(value == label or value.startswith(label + "\n") or value.startswith(label + ", ")
                   for value in (node.get("text",""),node.get("content-desc",""))):
                x,y,r,b=map(int,re.findall(r"\d+",node.get("bounds")))
                if x >= r or y >= b: continue
                return x,y,r,b
    shot("unexpected-screen")
    raise RuntimeError("Could not find " + label)
def tap(label, settle=.8):
    x,y,r,b = bounds(label)
    subprocess.run(["adb","shell","input","tap",str((x+r)//2),str((y+b)//2)], check=True)
    time.sleep(settle)
def composer_layout(expanded):
    # The same input and add button share a row only when compact.
    field, add = bounds("Message Auvia"), bounds("Add or use a tool")
    delta = (add[1]+add[3]-field[1]-field[3])/2
    if expanded:
        assert delta > (add[3]-add[1])/2, ("IME did not expand composer", field, add)
    else:
        assert abs(delta) <= (add[3]-add[1])/2, ("Composer stayed expanded after keyboard dismissal", field, add)
def shot(name):
    print("Capturing " + name, flush=True)
    result = subprocess.run(["adb","exec-out","screencap","-p"], capture_output=True, check=True, timeout=15)
    if not result.stdout.startswith(b"\x89PNG\r\n\x1a\n"):
        raise RuntimeError("Invalid display capture for " + name)
    with open("capture-check/"+name+".png","wb") as f:
        f.write(result.stdout)
def back():
    subprocess.run(["adb","shell","input","keyevent","KEYCODE_BACK"],check=True)
    time.sleep(.9)
shot("welcome")
time.sleep(1.2)
shot("welcome-motion")
# Navigate without repeatedly waiting on animated accessibility windows.
# Capture the animated welcome, real handoff and animated Home at normal speed.
subprocess.run(["adb","shell","settings","put","global","animator_duration_scale","0"], check=True)
for index in range(5):
    tap("Continue")
    shot(["setup-look", "setup-dock", "setup-voice", "setup-stay", "setup-begin"][index])
# Sample the real handoff without running a second hardware encoder alongside
# the animated app. The prior emulator disconnected during concurrent recording.
subprocess.run(["adb","shell","settings","put","global","animator_duration_scale","1"], check=True)
tap("Open Auvia", settle=.12)
for frame in range(4):
    shot("handoff-"+str(frame))
    time.sleep(.45)
time.sleep(2.0)
shot("arrived")
time.sleep(1.2)
shot("arrived-motion")
subprocess.run(["adb","shell","settings","put","global","animator_duration_scale","0"])
tap("Give me ideas")
shot("ideas")
back()
tap("Add or use a tool")
shot("files")
back()
# Require a real soft IME on this disposable emulator even if it has a
# hardware keyboard. Validate both empty and nonempty dismissal paths.
subprocess.run(["adb","shell","settings","put","secure","show_ime_with_hard_keyboard","1"],check=True)
composer_layout(False)
tap("Message Auvia", settle=1.2)
composer_layout(True)
shot("composer-ime-open")
back()
composer_layout(False)
shot("composer-ime-closed")
tap("Message Auvia", settle=1.2)
composer_layout(True)
subprocess.run(["adb","shell","input","text","whats%sthe%sweather"],check=True)
back()
composer_layout(False)
shot("draft")
# The text is still present and editable after collapsing the input.
field_dump = subprocess.run(["adb","exec-out","cat","/sdcard/auvia.xml"],capture_output=True,check=True).stdout
assert b"whats the weather" in field_dump, "Draft was lost on keyboard dismissal"
tap("Add or use a tool")
shot("files-with-draft")
back()
tap("Choose model")
shot("model-and-thinking")
tap("Browse models")
shot("model-menu")
tap("Online models")
shot("online")
tap("Choose provider")
shot("providers")
back()
back()
PY
# Verify that the approved colors actually paint and the background moves on
# both setup and empty Chat with animation enabled. Exclude system UI.
cat > "$RUNNER_TEMP/CheckBrand.java" <<'JAVA'
import java.io.File;
import javax.imageio.ImageIO;
class CheckBrand {
    static boolean close(int pixel, int r, int g, int b) {
        return Math.abs(((pixel >> 16) & 255)-r) < 22 &&
            Math.abs(((pixel >> 8) & 255)-g) < 22 && Math.abs((pixel & 255)-b) < 22;
    }
    static void check(String name, double top, double bottom) throws Exception {
        var a=ImageIO.read(new File("capture-check/"+name+".png"));
        var b=ImageIO.read(new File("capture-check/"+name+"-motion.png"));
        int warm=0, sage=0, changing=0;
        for (int y=(int)(a.getHeight()*top); y<(int)(a.getHeight()*bottom); y++)
            for (int x=a.getWidth()/12; x<a.getWidth()*11/12; x++) {
                int before=a.getRGB(x,y), after=b.getRGB(x,y);
                if (close(before,217,125,93)) warm++;
                if (close(before,173,208,183)) sage++;
                int delta=Math.abs(((before>>16)&255)-((after>>16)&255))
                    +Math.abs(((before>>8)&255)-((after>>8)&255))
                    +Math.abs((before&255)-(after&255));
                if (delta>6) changing++;
            }
        System.out.println(name+" brand pixels terracotta="+warm+" sage="+sage+" moving="+changing);
        if (warm<8 || sage<5 || changing<15)
            throw new AssertionError("Approved brand or backdrop motion missing: "+name);
    }
    public static void main(String[] args) throws Exception {
        check("welcome", .045, .28);
        check("arrived", .19, .65);
    }
}
JAVA
java -Djava.awt.headless=true "$RUNNER_TEMP/CheckBrand.java"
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
adb shell uiautomator dump /sdcard/auvia-settings.xml
adb pull /sdcard/auvia-settings.xml "$RUNNER_TEMP/auvia-settings.xml"
adb shell rm -f /sdcard/auvia-settings.xml
adb exec-out screencap -p > capture-check/settings.png
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input tap "$x" "$y"
sleep 1
adb shell input keyevent KEYCODE_BACK
wait "$recorder"
adb pull /sdcard/auvia-check.mp4 capture-check/chat.mp4
adb shell rm -f /sdcard/auvia-check.mp4

# Confirm the Settings body itself changed. Selected icons and titles alone
# cannot establish that the new destination reached the display.
python3 - "$RUNNER_TEMP/auvia-settings.xml" "$RUNNER_TEMP/search.bounds" <<'PYTHON'
import re, sys, xml.etree.ElementTree as ET
nodes = list(ET.parse(sys.argv[1]).iter("node"))
def matches(node, label):
    return label in (node.attrib.get("content-desc","") + " " + node.attrib.get("text",""))
assert any(matches(n,"Appearance Studio") for n in nodes), "Missing Settings content"
assert not any(matches(n,"Message Auvia") for n in nodes), "Composer still visible"
bar = next(n for n in nodes if matches(n,"Search settings"))
open(sys.argv[2],"w").write(" ".join(re.findall(r"\d+", bar.attrib["bounds"])))
PYTHON
cat > "$RUNNER_TEMP/CheckSearch.java" <<'JAVA'
import java.io.File;
import javax.imageio.ImageIO;
class CheckSearch {
    public static void main(String[] args) throws Exception {
        var a=ImageIO.read(new File("capture-check/chat.png"));
        var b=ImageIO.read(new File("capture-check/settings.png"));
        int pixels=0, ink=0, changed=0;
        for(int y=Integer.parseInt(args[1]);y<Integer.parseInt(args[3]);y++)
            for(int x=Integer.parseInt(args[0]);x<Integer.parseInt(args[2]);x++){
                int before=a.getRGB(x,y)&255, after=b.getRGB(x,y)&255;
                pixels++;
                if(after>110) ink++;
                if(Math.abs(after-before)>12) changed++;
            }
        System.out.println("Settings search pixels="+pixels+" bright="+ink+" changed="+changed);
        if(ink<25 || changed<pixels/8) throw new AssertionError("Search field not painted");
    }
}
JAVA
java -Djava.awt.headless=true "$RUNNER_TEMP/CheckSearch.java" $(cat "$RUNNER_TEMP/search.bounds")
