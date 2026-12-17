"""Smoke test of the downloaded APK on a fresh CI emulator, never a personal device."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
import hashlib

apk = Path(sys.argv[1])
api = sys.argv[2]
pkg = "dev.sentinel.android"
activity = pkg + "/.MainActivity"

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=90).strip()

def report_failure(exc_type, exc, tb):
    for args in [
        ("shell", "dumpsys", "activity", "activities"),
        ("logcat", "-d", "-b", "crash", "-t", "180"),
        ("logcat", "-d", "-t", "300", "AndroidRuntime:E", "ActivityManager:W", "ActivityTaskManager:W", "*:S"),
    ]:
        try:
            print("DIAGNOSTICS", args, adb(*args), flush=True)
        except Exception as error:
            print("Could not retrieve diagnostics:", error, flush=True)
    sys.__excepthook__(exc_type, exc, tb)

sys.excepthook = report_failure

def dump():
    for _ in range(3):
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/sentinel-smoke.xml")
            root = ET.fromstring(adb("shell", "cat", "/sdcard/sentinel-smoke.xml"))
            return [n.attrib for n in root.iter("node") if n.get("package") == pkg]
        except (subprocess.SubprocessError, ET.ParseError):
            time.sleep(2)
    raise RuntimeError("Unable to read Sentinel accessibility hierarchy")

def find(nodes, *texts):
    return next((n for n in nodes if any(t in n.get("text", "") for t in texts)), None)

def tap(node):
    if node is None:
        raise AssertionError("Required control not visible")
    nums = list(map(int, re.findall(r"\d+", node["bounds"])))
    assert len(nums) == 4 and nums[2] > nums[0] and nums[3] > nums[1], node
    adb("shell", "input", "tap", str((nums[0]+nums[2])//2), str((nums[1]+nums[3])//2))
    time.sleep(1)

def seek(*texts):
    for _ in range(16):
        nodes = dump()
        node = find(nodes, *texts)
        if node:
            return node
        adb("shell", "input", "swipe", "540", "1550", "540", "650", "400")
        time.sleep(0.7)
    raise AssertionError("Not reachable: " + repr(texts))

assert adb("shell", "getprop", "ro.build.version.sdk") == api
print("APK SHA-256:", hashlib.sha256(apk.read_bytes()).hexdigest(), flush=True)
print("Install:", adb("install", str(apk)), flush=True)
adb("shell", "wm", "size", "1080x1920")
adb("shell", "wm", "density", "420")
adb("shell", "input", "keyevent", "82")
adb("logcat", "-c")
print(adb("shell", "am", "start", "-n", activity), flush=True)
for _ in range(12):
    time.sleep(3)
    nodes = dump()
    if find(nodes, "SENTINEL"):
        break
    crash = adb("logcat", "-d", "-b", "crash")
    if pkg in crash and "FATAL EXCEPTION" in crash:
        raise AssertionError("Sentinel crashed during launch: " + crash)
else:
    raise AssertionError("Main screen did not render; visible app nodes: " + repr(nodes))
assert find(nodes, "Device capability profile", "Профиль возможностей устройства"), "Profile not rendered"
assert find(nodes, "API " + api), "Wrong or absent API in profile"
tap(find(nodes, "Overview", "Основной вид"))
seek("Android Keystore:")
tap(seek("Refresh device profile", "Обновить профиль устройства"))
assert find(dump(), "Android Keystore:"), "Profile disappeared after refresh"
print("PASS: launch, Android API profile, detailed mode, profile refresh", flush=True)
# Reach downstream screens with ordinary scrolling; no microphone capture or external requests.
seek("Acoustic diagnostics", "Акустическая диагностика")
print("PASS: acoustic section reachable", flush=True)
seek("Cellular security", "Безопасность сотовой сети")
print("PASS: cellular section reachable", flush=True)
seek("Privacy inspector", "Проверка приватности")
seek("Microphone:", "Микрофон:")
print("PASS: privacy inspector and microphone permission row reachable", flush=True)
adb("shell", "am", "force-stop", pkg)
