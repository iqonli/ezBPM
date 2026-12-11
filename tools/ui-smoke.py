"""ADB smoke test for the frozen ezBPM UI and connected backend.

Run after installing a debug APK on an Android device/emulator:
    python3 tools/ui-smoke.py
The script checks UI state and AudioTrack start/Stop integration; it cannot verify
what the speaker physically sounds like.
"""
import json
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


def assert_clickable(node, expected):
    if node is None:
        raise AssertionError("Expected control was not found")
    actual = node.get("clickable") == "true"
    if actual != expected:
        raise AssertionError(f"clickable={actual}, expected {expected}: {node.attrib}")


# Start from a clean Activity instance, retaining the app's saved project.
adb("shell", "am", "force-stop", "com.iqonli.ezbpm")
adb("shell", "am", "start", "-W", "-n", "com.iqonli.ezbpm/.MainActivity")
time.sleep(2)
assert find_text("TAP") is not None
screenshot("01-tap")

# Inject taps without UI-dump delays between them; check ratios instead of a wall-clock-exact 120.
tap_surface=find_desc("点击测速区域")
x,y=bounds(tap_surface)
adb("shell", f"input tap {x} {y}\nsleep 0.5\ninput tap {x} {y}\nsleep 0.5\ninput tap {x} {y}")
def read_bpm():
    readings=[float(n.get("text")) for n in nodes() if re.fullmatch(r"\d+\.\d{2}",n.get("text", ""))]
    if len(readings)!=1:
        raise AssertionError(f"Expected one BPM reading, got {readings}")
    return readings[0]
base=read_bpm()
if not 90<=base<=130:
    raise AssertionError(f"Unexpected measured tempo: {base}")
tap_text("× 2")
assert abs(read_bpm()-base*2)<.03
tap_text("× 2")
assert abs(read_bpm()-base*4)<.05
tap_text("× 0.5")
assert abs(read_bpm()-base*2)<.03
tap_desc("点击测速区域")
assert abs(read_bpm()-base)<.03
tap_text("Reset")
wait_text("TAP")
tap_text("Normal")
wait_text("Swing")
tap_text("Swing")
wait_text("Normal")

# First install creates SET var1=120, PLAY 1~/AWAIT and WAIT var1 BPM 1/1.
tap_text("Loop")
wait_text("= 500.00 ms")
tap_desc("编辑Loop")
wait_text("编辑Loop")
editor = next((node for node in nodes() if node.get("class") == "android.widget.EditText"), None)
if editor is None:
    raise AssertionError("Loop editor input is missing")
original_format = editor.get("text", "")
tap_text("转换")
converted_format = next((node.get("text", "") for node in nodes()
                         if node.get("class") == "android.widget.EditText"), "")
if not converted_format or converted_format == original_format:
    raise AssertionError("Loop editor conversion did not change format")
tap_text("转换")
normalized_format = next((node.get("text", "") for node in nodes()
                          if node.get("class") == "android.widget.EditText"), "")
if not normalized_format or normalized_format == converted_format:
    raise AssertionError("Loop editor could not convert back to the original format")
tap_text("确认")
wait_text("Play loop")
for sample in "12345678":
    if find_text(sample) is None:
        raise AssertionError(f"Missing sample slot {sample}")
screenshot("03-drum")

# Select a long one-shot sample and tap the already-located transport immediately.
transport = find_text("Play loop")
tx, ty = bounds(transport)
sx,sy=bounds(find_desc("PLAY Sample 5"))
adb("shell", f"input tap {sx} {sy}\ninput tap {sx} {sy}\ninput tap {tx} {ty}")
time.sleep(.25)
wait_text("Play loop")
tap_text("Play loop")
wait_text("Stop")
tap_text("Stop")
wait_text("Play loop")

# The top sample bank uses a native long-press action to restore the built-in slot.
sample_one = find_desc("Sample 1, Kick，点击导入，长按恢复内置Sample")
x, y = bounds(sample_one)
adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "1000")
time.sleep(.4)
if find_desc("Sample 1, Kick，点击导入，长按恢复内置Sample") is None:
    raise AssertionError("Long-press sample reset changed or lost the built-in slot")

# Exercise AWAIT/BLOCK state transitions.
tap_text("AWAIT")
wait_text("BLOCK")
tap_text("BLOCK")
wait_text("AWAIT")

# Locked playback disables editing, while Stop restores editing.
tap_text("热渲染")
wait_text("锁定")
tap_text("Play loop")
wait_text("Stop")
assert_enabled(find_text("AWAIT"), False)
sample_bank = find_desc("Sample 1, Kick，点击导入，长按恢复内置Sample")
assert_enabled(sample_bank, True)
assert_clickable(sample_bank, False)
if sample_bank.get("long-clickable") != "false":
    raise AssertionError(f"locked sample bank still accepts long press: {sample_bank.attrib}")
screenshot("04-locked-playing")
tap_text("Stop")
wait_text("Play loop")
assert_enabled(find_text("AWAIT"), True)
tap_text("锁定")
wait_text("热渲染")

# Hot-render mode keeps card controls editable during playback.
tap_text("Play loop")
wait_text("Stop")
assert_enabled(find_text("AWAIT"), True)
tap_text("AWAIT")
wait_text("BLOCK")
time.sleep(0.5)  # allow the replacement loop to render and switch at its boundary
tap_text("BLOCK")
wait_text("AWAIT")
tap_text("Stop")
wait_text("Play loop")
screenshot("05-stopped")

# Persist a changed sequence, force-stop, and confirm it returns.
tap_desc("在底部添加卡片")
wait_text("添加")
tap_last_text("WAIT")
time.sleep(1)
# Scroll to a stable anchor; otherwise viewport visibility changes can fake a persistence failure.
tap_text("Tap Tempo")
tap_text("Loop")
before = [node.get("content-desc") for node in nodes() if "，卡片 " in node.get("content-desc", "")]
adb("shell", "am", "force-stop", "com.iqonli.ezbpm")
adb("shell", "am", "start", "-W", "-n", "com.iqonli.ezbpm/.MainActivity")
time.sleep(2)
tap_text("Loop")
time.sleep(0.5)
after = [node.get("content-desc") for node in nodes() if "，卡片 " in node.get("content-desc", "")]
if after != before:
    raise AssertionError(f"Card persistence mismatch: before={before}, after={after}")
screenshot("06-restored")

# Copy-drag must leave the dragged card at its original index and append only the duplicate.
def saved_cards():
    raw = adb("shell", "run-as", "com.iqonli.ezbpm", "cat", "shared_prefs/ezbpm_project.xml")
    root = ET.fromstring(raw)
    value = root.find(".//string[@name='project_json']")
    if value is None or not value.text:
        raise AssertionError("ProjectStore snapshot missing")
    return json.loads(value.text)["cards"]

before_cards = saved_cards()
if len(before_cards) != 4:
    raise AssertionError(f"Expected 4 cards before copy test, got {len(before_cards)}")
original = before_cards[-1]
handle = find_desc(f"WAIT，卡片 {original['id']}")
if handle is None:
    adb("shell", "input", "swipe", "540", "1600", "540", "900", "300")
    time.sleep(.4)
    handle = find_desc(f"WAIT，卡片 {original['id']}")
if handle is None:
    raise AssertionError("Last card drag handle not visible")
target = find_desc("Sample 8, Crash，点击导入，长按恢复内置Sample")
if target is None:
    raise AssertionError("Copy drop target is not visible")
x1, y1 = bounds(handle)
x2, y2 = bounds(target)
adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), "800")
time.sleep(1)
after_cards = saved_cards()
before_ids = [card["id"] for card in before_cards]
after_ids = [card["id"] for card in after_cards]
if after_ids[:len(before_ids)] != before_ids or len(after_ids) != len(before_ids) + 1:
    raise AssertionError(f"Copy changed original order instead of restoring it: before={before_ids}, after={after_ids}")
if after_cards[-1]["id"] == original["id"]:
    raise AssertionError("Copy did not append a new card")
for key, value in original.items():
    if key != "id" and after_cards[-1].get(key) != value:
        raise AssertionError(f"Copied card field mismatch: {key}")

(OUT / "result.txt").write_text(
    "PASS: TAP, default loop, sample audition/reset, AWAIT/BLOCK, "
    "locked/hot rendering, playback, persistence and copy restores original card order\n"
)
