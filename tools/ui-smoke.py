"""ADB smoke test for the frozen ezBPM UI and connected backend.

Run after installing a debug APK on an Android device/emulator:
    python3 tools/ui-smoke.py
The script checks UI state and AudioTrack start/pause integration; it cannot verify
what the speaker physically sounds like.
"""
import re
import subprocess
import time
from pathlib import Path
import xml.etree.ElementTree as ET

OUT = Path("ui-check")
OUT.mkdir(exist_ok=True)


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], timeout=30)


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
    xml = adb("exec-out", "cat", "/sdcard/window.xml")
    return list(ET.fromstring(xml).iter("node"))


def find_text(value):
    return next((n for n in nodes() if n.get("text") == value), None)


def find_desc(value):
    return next((n for n in nodes() if n.get("content-desc") == value), None)


def bounds(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap_node(node, delay=0.25):
    if node is None:
        raise AssertionError("UI node not found")
    adb("shell", "input", "tap", *bounds(node))
    time.sleep(delay)


def tap_text(value, delay=0.25):
    tap_node(find_text(value), delay)


def tap_desc(value, delay=0.25):
    tap_node(find_desc(value), delay)


def tap_last_text(value, delay=0.25):
    matches = [node for node in nodes() if node.get("text") == value]
    if not matches:
        raise AssertionError(f"UI text not found: {value}")
    tap_node(matches[-1], delay)


def wait_text(value, timeout=6):
    deadline = time.time() + timeout
    while time.time() < deadline:
        node = find_text(value)
        if node is not None:
            return node
        time.sleep(0.2)
    raise AssertionError(f"Text did not appear: {value}")


def screenshot(name):
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))
    (OUT / f"{name}.xml").write_bytes(adb("exec-out", "cat", "/sdcard/window.xml"))


def assert_enabled(node, expected):
    if node is None:
        raise AssertionError("Expected control was not found")
    actual = node.get("enabled") == "true"
    if actual != expected:
        raise AssertionError(f"enabled={actual}, expected {expected}: {node.attrib}")


# Start from a clean Activity instance, retaining the app's saved project.
adb("shell", "am", "force-stop", "com.iqonli.ezbpm")
adb("shell", "am", "start", "-W", "-n", "com.iqonli.ezbpm/.MainActivity")
time.sleep(2)
assert find_text("TAP") is not None
screenshot("01-tap")

# Timed TAP input and idle expiry are checked by BackendInstrumentation.
# UIAutomator waits for accessibility idle; its dump can outlast the 3s tempo expiry.
tap_text("Reset")
wait_text("TAP")
tap_text("Normal")
wait_text("Swing")
tap_text("Swing")
wait_text("Normal")

# Drum page: validate the initial 1/3 and 2/3 waits.
tap_text("鼓机")
wait_text("= 181.62 ms")
# The last card can be virtualized below a small emulator viewport.
if find_text("= 363.24 ms") is None:
    adb("shell", "input", "swipe", "540", "1600", "540", "1000", "300")
    time.sleep(.4)
    wait_text("= 363.24 ms")
    tap_text("点击测速")
    tap_text("鼓机")
for sample in "12345678":
    if find_text(sample) is None:
        raise AssertionError(f"Missing sample slot {sample}")
screenshot("03-drum")

# Exercise AWAIT/BLOCK state transitions.
tap_text("AWAIT")
wait_text("BLOCK")
tap_text("BLOCK")
wait_text("AWAIT")

# Locked playback disables editing, while pause restores editing.
tap_text("热渲染")
wait_text("锁定")
tap_text("Play loop")
wait_text("暂停")
assert_enabled(find_text("AWAIT"), False)
assert_enabled(find_desc("音色 1，Kick，点击加载音频"), False)
screenshot("04-locked-playing")
tap_text("暂停")
wait_text("Play loop")
assert_enabled(find_text("AWAIT"), True)
tap_text("锁定")
wait_text("热渲染")

# Hot-render mode keeps card controls editable during playback.
tap_text("Play loop")
wait_text("暂停")
assert_enabled(find_text("AWAIT"), True)
tap_text("AWAIT")
wait_text("BLOCK")
time.sleep(0.5)  # allow the replacement loop to render and switch at its boundary
tap_text("BLOCK")
wait_text("AWAIT")
tap_text("暂停")
wait_text("Play loop")
screenshot("05-paused")

# Persist a changed sequence, force-stop, and confirm it returns.
tap_desc("在底部添加卡片")
wait_text("添加")
tap_last_text("WAIT")
time.sleep(1)
# Scroll to a stable anchor; otherwise viewport visibility changes can fake a persistence failure.
tap_text("点击测速")
tap_text("鼓机")
before = [node.get("content-desc") for node in nodes() if "，卡片 " in node.get("content-desc", "")]
adb("shell", "am", "force-stop", "com.iqonli.ezbpm")
adb("shell", "am", "start", "-W", "-n", "com.iqonli.ezbpm/.MainActivity")
time.sleep(2)
tap_text("鼓机")
time.sleep(0.5)
after = [node.get("content-desc") for node in nodes() if "，卡片 " in node.get("content-desc", "")]
if after != before:
    raise AssertionError(f"Card persistence mismatch: before={before}, after={after}")
screenshot("06-restored")

(OUT / "result.txt").write_text(
    "PASS: TAP, mode reset, WAIT timing, eight slots, AWAIT/BLOCK, "
    "locked editing, hot-render editing, playback state, project persistence\n"
)
