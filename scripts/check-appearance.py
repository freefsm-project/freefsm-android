"""Run on a fresh disposable AOSP emulator with adb on PATH and Pillow installed."""
import io
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

from PIL import Image

serial = os.environ["ANDROID_SERIAL"]
if not serial.startswith("emulator-"):
    raise SystemExit("Requires a disposable emulator")


def adb(*args):
    return subprocess.check_output(["adb", "-s", serial, *args])


def shell(*args):
    return adb("shell", *args).decode().strip()


def hierarchy():
    time.sleep(1)
    shell("uiautomator", "dump", "/sdcard/appearance.xml")
    return ET.fromstring(shell("cat", "/sdcard/appearance.xml"))


def launch():
    shell("am", "start", "-S", "-W", "-n", "org.freefsm.android.debug/org.freefsm.android.MainActivity")
    account = hierarchy().find(".//node[@text='Account']")
    if account is not None:
        x, y, right, bottom = map(int, re.findall(r"\d+", account.get("bounds")))
        tap(((x + right) // 2, (y + bottom) // 2))


def check(choice, dark):
    root = hierarchy()
    targets = {}
    for label in ("System", "Light", "Dark"):
        node = root.find(f".//node[@text='{label}']")
        assert node is not None, (label, [n.get("text") for n in root.iter("node")])
        if node.get("checkable") != "true":
            node = root.find(f".//node[@text='{label}']/..")
        assert node.get("checkable") == "true", node.attrib
        assert (node.get("checked") == "true") == (choice == label), node.attrib
        if choice != label:
            assert node.get("clickable") == "true", node.attrib
        x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        assert min(right - x, bottom - y) >= 48 * density - 1, node.attrib
        targets[label] = ((x + right) // 2, (y + bottom) // 2)
    shot = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p"))).convert("RGB")
    background = max(shot.getcolors(100000))[1]
    print(shot.size, choice, background, targets)
    assert background == ((16, 29, 28) if dark else (246, 250, 249))
    return targets


def tap(point):
    shell("input", "tap", *map(str, point))


print(shell("getprop", "ro.build.fingerprint"))
packages = shell("pm", "list", "packages")
for package in ("com.google.android.gms", "com.android.vending", "com.google.android.gsf"):
    assert package not in packages
assert "com.google" not in shell("dumpsys", "account")
print(adb("install", "app/build/outputs/apk/debug/app-debug.apk").decode())
density = int(shell("wm", "density").split()[-1]) / 160
shell("settings", "put", "global", "animator_duration_scale", "0")
shell("cmd", "uimode", "night", "no")
launch()
tap(check("System", False)["Dark"])
check("Dark", True)
launch()
tap(check("Dark", True)["Light"])
shell("cmd", "uimode", "night", "yes")
check("Light", False)
launch()
tap(check("Light", False)["System"])
check("System", True)
shell("cmd", "uimode", "night", "no")
check("System", False)

# Reflow on rotation, tablet/unfolded and narrow split-window constraints.
shell("wm", "user-rotation", "lock", "1")
landscape = check("System", False)
assert landscape["Dark"][1] == landscape["System"][1], landscape
shell("wm", "user-rotation", "lock", "0")
for width, height in ((840, 900), (320, 480)):
    shell("wm", "size", f"{round(width * density)}x{round(height * density)}")
    positions = check("System", False)
    assert (positions["Dark"][1] == positions["System"][1]) == (width == 840)
