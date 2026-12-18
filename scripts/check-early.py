"""#15–22: run each mode on a fresh English AOSP phone emulator, default debug APKs."""
import argparse
from datetime import datetime, timezone
import io
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path


PACKAGE = "org.freefsm.android"
APP = PACKAGE + ".debug"
APK = Path(__file__).resolve().parents[1] / "app/build/outputs/apk"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def adb(*args):
    return subprocess.check_output(["adb", "-s", os.environ["ANDROID_SERIAL"], *args], timeout=180)


def shell(*args):
    return adb("shell", *args).decode().strip()


def install():
    require(re.fullmatch(r"emulator-\d+", os.environ["ANDROID_SERIAL"]) and
            shell("getprop ro.kernel.qemu") == "1", "Disposable emulator required")
    api = shell("getprop ro.build.version.sdk")
    require(api in ("31", "37") and shell("am get-current-user") == "0", "Expected API 31/37, user 0")
    packages = shell("pm list packages")
    require("package:android\n" in packages and APP not in packages and
            not re.search(r"com\.google\.android\.(gms|gsf)|com\.android\.vending|microg", packages)
            and re.findall(r"Accounts: (\d+)", shell("dumpsys account")) == ["0"],
            "Expected a fresh Google-free emulator without accounts")
    print(shell("getprop ro.build.fingerprint"))
    for file, package in (("debug/app-debug.apk", APP),
                          ("androidTest/debug/app-debug-androidTest.apk", APP + ".test")):
        path = APK / file
        tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/37.0.0"
        info = subprocess.check_output([tools / "aapt2", "dump", "badging", path], text=True)
        require(info.startswith(f"package: name='{package}' "), "Build default debug APKs first")
        subprocess.run(["sha256sum", path], check=True)
        adb("install", "-t", "-R", path)
    return api


def check_result(output, expected):
    summary = re.findall(r"^OK \((\d+) tests?\)$", output, re.M)
    require(summary == [str(expected)] and
            not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|Error in |Process crashed|:[.I]*I[.I]*$", output, re.M),
            f"Expected a clean instrumentation run of {expected} tests")


def run(expected, selector, value, *extras):
    output = shell("am", "instrument", "-w", "-e", selector, value, *extras,
                   APP + ".test/androidx.test.runner.AndroidJUnitRunner")
    print(output)
    check_result(output, expected)


def regional():
    shell("settings put global auto_time_zone 0")
    for keyboard in (1, 0):
        shell(f"settings put secure show_ime_with_hard_keyboard {keyboard}")
        for zone, clock in (("Asia/Tokyo", "12"), ("Pacific/Honolulu", "24")):
            print(f"keyboard={keyboard}, {zone}, {clock}h")
            shell("cmd alarm set-timezone", zone)
            shell("settings put system time_12_24", clock)
            require(shell("settings get secure show_ime_with_hard_keyboard") == str(keyboard)
                    and shell("settings get system time_12_24") == clock
                    and shell("getprop persist.sys.timezone") == zone, "Regional settings not applied")
            run(2, "package", PACKAGE + ".regional", "-e", "zone", zone, "-e", "clock", clock)


def screen():
    # The launcher and picker animate outside the app's Compose clock.
    time.sleep(1.6)
    path = "/data/local/tmp/freefsm-early.xml"
    shell("rm -f", path)
    shell("uiautomator dump", path)
    return ET.fromstring(shell("cat", path))


def tap(tree, text):
    node = next(n for n in tree.iter("node") if n.get("text").casefold() == text.casefold())
    l, t, r, b = map(int, re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")


def selected(name):
    tree = screen()
    require(tree.find(f".//node[@selected='true']//node[@text='{name}']") is not None,
            f"{name} is not selected")
    return tree


def launch():
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "
          f"-n {APP}/{PACKAGE}.MainActivity")
    tree = selected("Jobs")
    require(tree.find(f".//node[@package='{APP}'][@text='FreeFSM']") is not None, "Missing launcher title")
    return tree


def offline():
    shell("cmd connectivity airplane-mode enable")
    shell("svc wifi disable")
    require(shell("settings get global airplane_mode_on") == "1", "Expected airplane mode")


def history():
    offline()
    now = int(shell("date +%s"))

    def stamp(age):
        return datetime.fromtimestamp(now - age, timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ").encode()

    # Supply only fictional data to the fresh debug app. Expect the newest
    # canonical rows to fill the budget, without the malformed trailing line.
    row = stamp(60) + b" Sync 1\n"
    retained = row * (5_000_000 // len(row))
    data = (stamp(15 * 86400) + b" Connection 0\n" + stamp(120) + b" Sync 0\n" +
            retained + stamp(1) + b" Sync 3 private\n")
    run_as = f"run-as {APP}"
    shell(run_as, "mkdir -p no_backup")
    subprocess.run(["adb", "-s", os.environ["ANDROID_SERIAL"], "shell", "-T",
                    f"{run_as} sh -c 'cat >no_backup/diagnostics'"], input=data, check=True, timeout=90)
    tap(launch(), "Account")
    tap(selected("Account"), "Diagnostics")
    deadline = time.monotonic() + 90
    tree = screen()
    while tree.find(".//node[@text='Clear diagnostics']") is None:
        require(time.monotonic() < deadline and shell("pidof", APP), "History preview unavailable")
        tree = screen()
    require(adb("exec-out", f"{run_as} cat no_backup/diagnostics") == retained,
            "Unexpected retained history")
    tap(tree, "Clear diagnostics")
    require(screen().find(".//node[@text='No recent failures on this device.']") is not None
            and "diagnostics" not in shell(run_as, "ls no_backup"), "History not cleared")
    print(f"Retained {len(retained)} canonical bytes, then cleared history")


def diagnostics():
    offline()
    run(9, "package", PACKAGE + ".diagnostics")
    run(1, "class", PACKAGE + ".diagnostics.AccountDiagnosticsTest")
    tap(launch(), "Account")
    tap(selected("Account"), "Diagnostics")
    tree = screen()
    rows = [n.get("text") for n in tree.iter("node")
            if n.get("text").startswith("FreeFSM build") or "Retries:" in n.get("text")]
    require(len(rows) == 3 and "Sync failed" in rows[1] and "File transfer failed" in rows[2],
            "Expected the two seeded failures")
    preview = "\n".join(rows)
    tap(tree, "Save report")
    tap(screen(), "Save")
    tree = screen()
    require(tree.find(".//node[@text='Report saved.']") is not None and
            adb("shell", "cat", "/sdcard/Download/FreeFSM-diagnostics.txt").decode() == preview,
            "Picker output differs from preview")
    tap(tree, "Share report")
    chooser = screen()
    require(any(n.get("text") == preview for n in chooser.iter("node")) and
            re.search(r"ResumedActivity.*ChooserActivity", shell("dumpsys activity activities")),
            "Missing system chooser or incorrect report")
    shell("input keyevent BACK")
    require(screen().find(".//node[@text='Report preview']") is not None, "Preview lost after Back")
    print("Picker and chooser matched the preview")


def split(api):
    from PIL import Image

    require("Physical size: 1080x2400" in shell("wm size"), "Recents coordinates require 1080x2400")
    shell("cmd uimode night no")
    shell("am start -W -a android.settings.SETTINGS")
    time.sleep(2)
    tap(launch(), "Time")
    tap(selected("Time"), "Sync")
    selected("Sync")
    shell("wm user-rotation lock 1")
    require(selected("Sync").get("rotation") == "1", "Rotation failed")
    shell("wm size 960x1500")
    require("960" in selected("Sync")[0].get("bounds"), "Resize failed")
    shell("input keyevent BACK")
    selected("Time")
    shell("wm user-rotation free")
    time.sleep(2)
    shell("wm size reset")
    time.sleep(2)
    shell("wm user-rotation lock 0")
    tap(selected("Time"), "Account")
    selected("Account")
    # On API 31 the launcher menu isn't exposed in the focused app's UI tree.
    shell("input keyevent 187" if api == "31" else "input tap 820 2336")
    time.sleep(2)
    shell("input tap 540 206" if api == "31" else "input tap 563 308")
    if api == "31":
        time.sleep(2)
        shell("input tap 420 660")
    else:
        tap(screen(), "Split screen")
    time.sleep(2)
    shell("input tap 540 1244")
    time.sleep(3)
    shell("input swipe 480 828 480 268 400")
    tree = screen()
    for label in ("Dark", "Light", "System"):
        tap(tree, label)
        tree = screen()
        resumed = [s for s in shell("dumpsys activity activities").splitlines() if "ResumedActivity" in s]
        for package in (APP, "com.android.settings"):
            require(any(package in s for s in resumed), f"{package} not resumed in split screen")
        checked = [c.get("text") for n in tree.iter("node") if n.get("checked") == "true"
                   for c in n.iter("node") if c.get("text")]
        image = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p"))).convert("RGB")
        rgb = max(image.crop((0, 100, 1080, 900)).getcolors(100000))[1]
        print("Split screen:", checked, rgb)
        require(checked == [label] and rgb == ((16, 29, 28) if label == "Dark" else (246, 250, 249)),
                "Appearance selection or visible background mismatch")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["ui", "regional", "split", "history", "diagnostics"])
    args = parser.parse_args()
    api = install()
    if args.mode == "split":
        split(api)
    elif args.mode == "regional":
        regional()
    elif args.mode == "history":
        history()
    elif args.mode == "diagnostics":
        diagnostics()
    else:
        launch()
        run(2, "class", f"{PACKAGE}.NavigationTest,{PACKAGE}.NavigationShellTest")
        run(6, "class", PACKAGE + ".FormTest")
        run(4, "package", PACKAGE + ".presentation")
        diagnostics()
