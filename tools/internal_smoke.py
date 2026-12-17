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

def seek(*texts, toward_top=False):
    for _ in range(20):
        nodes = dump()
        node = find(nodes, *texts)
        if node:
            return node
        start, end = ("650", "1550") if toward_top else ("1550", "650")
        adb("shell", "input", "swipe", "540", start, "540", end, "400")
        time.sleep(0.7)
    raise AssertionError("Not reachable: " + repr(texts))

def launch():
    adb("logcat", "-c")
    print(adb("shell", "am", "start", "-n", activity), flush=True)
    for _ in range(12):
        time.sleep(3)
        nodes = dump()
        if find(nodes, "SENTINEL", "Cellular security", "Безопасность сотовой сети",
                "Acoustic diagnostics", "Акустическая диагностика",
                "Device capability profile", "Профиль возможностей устройства",
                "OpenCellID API key", "API-ключ OpenCellID"):
            if not find(nodes, "SENTINEL"):
                print("NOTICE: initial viewport did not show heading; navigating to top", flush=True)
                seek("SENTINEL", toward_top=True)
            else:
                print("PASS: initial viewport shows heading", flush=True)
            return
        crash = adb("logcat", "-d", "-b", "crash")
        if pkg in crash and "FATAL EXCEPTION" in crash:
            raise AssertionError("Sentinel crashed during launch: " + crash)
    raise AssertionError("Main screen did not render; visible app nodes: " + repr(nodes))

assert adb("shell", "getprop", "ro.build.version.sdk") == api
print("APK SHA-256:", hashlib.sha256(apk.read_bytes()).hexdigest(), flush=True)
install = adb("install", str(apk))
print("Install:", install, flush=True)
assert "Success" in install, install
adb("shell", "wm", "size", "1080x1920")
adb("shell", "wm", "density", "420")
adb("shell", "input", "keyevent", "82")
launch()
seek("Device capability profile", "Профиль возможностей устройства")
seek("API " + api)
tap(seek("Overview", "Основной вид", toward_top=True))
seek("Android Keystore:")
tap(seek("Refresh device profile", "Обновить профиль устройства"))
assert find(dump(), "Android Keystore:"), "Profile disappeared after refresh"
print("PASS: launch, Android API profile, detailed mode, profile refresh", flush=True)
seek("Acoustic diagnostics", "Акустическая диагностика")
seek("Level threshold:", "Порог уровня:")
print("PASS: acoustic section and threshold control reachable", flush=True)
seek("Cellular security", "Безопасность сотовой сети")
seek("Grant access to cell information", "Разрешить доступ к параметрам соты")
seek("Privacy inspector", "Проверка приватности")
seek("Microphone: Not granted", "Микрофон: Не разрешено")
print("PASS: fresh installation reports microphone permission not granted", flush=True)
# Grant only on the fresh CI emulator; no permission dialog coverage is implied.
adb("shell", "am", "force-stop", pkg)
for permission in ("RECORD_AUDIO", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION"):
    adb("shell", "pm", "grant", pkg, "android.permission." + permission)
launch()
seek("Privacy inspector", "Проверка приватности")
seek("Microphone: Granted", "Микрофон: Разрешено")
print("PASS: permission inspector reflects granted microphone permission", flush=True)
# Exercise read-only local cellular diagnostics. No OpenCellID request or real SIM.
tap(seek("Refresh cell information", "Обновить сведения о сотах", toward_top=True))
seek("Cellular security", "Безопасность сотовой сети", toward_top=True)
outcomes = ("Observations received:", "Получено наблюдений:",
            "Android did not provide cell information", "Android не предоставил сведения о сотах",
            "No cellular modem was detected", "Телефонный модем не обнаружен",
            "The telephony service is unavailable", "Служба телефонии недоступна",
            "Android denied access to cell information", "Android отказал в доступе",
            "This firmware does not support", "Эта прошивка не поддерживает")
for _ in range(12):
    nodes = dump()
    status = find(nodes, *outcomes)
    if status:
        print("PASS: local cellular request completed:", status["text"], flush=True)
        break
    time.sleep(2)
else:
    raise AssertionError("No completed cellular diagnostic status: " + repr(nodes))
adb("shell", "am", "force-stop", pkg)
