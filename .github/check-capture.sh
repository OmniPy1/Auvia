#!/usr/bin/env bash
# Disposable CI emulator only, after instrumentation has uninstalled the test packages.
set -eu
adb install -r Auvia-candidate.apk
adb shell am start -W -n dev.auvia.candidate12/dev.auvia.MainActivity
sleep 4
adb shell dumpsys activity activities | grep -E '(ResumedActivity|topResumedActivity).*dev.auvia.candidate12'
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
