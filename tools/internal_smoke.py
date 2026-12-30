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
activity = pkg + "/.MainActivityAliasDefault"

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
            result = adb("shell", "uiautomator", "dump", "/sdcard/sentinel-smoke.xml")
            if "dumped to: /sdcard/sentinel-smoke.xml" not in result:
                time.sleep(2)
                continue
            root = ET.fromstring(adb("shell", "cat", "/sdcard/sentinel-smoke.xml"))
            return [n.attrib for n in root.iter("node") if n.get("package") == pkg]
        except (subprocess.SubprocessError, ET.ParseError):
            time.sleep(2)
    raise RuntimeError("Unable to read Sentinel accessibility hierarchy")

def find(nodes, *texts):
    return next((n for n in nodes if any(t in n.get("text", "") for t in texts)), None)

def center(node):
    assert node, "Required control not visible"
    left, top, right, bottom = map(int, re.findall(r"-?\d+", node["bounds"]))
    assert right > left and bottom > top, node
    return (left + right) // 2, (top + bottom) // 2

def tap(node):
    # On the fixed 1080x1920 display, edge-to-edge content can overlap system bars.
    x, y = center(node)
    if not 110 <= y <= 1760:
        start, end = ("650", "1150") if y < 110 else ("1400", "900")
        adb("shell", "input", "swipe", "540", start, "540", end, "450")
        time.sleep(1)
        x, y = center(find(dump(), node["text"]))
    assert 0 < x < 1080 and 110 <= y <= 1760, (node, x, y)
    print("Tap", node["text"], x, y, flush=True)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)

def seek(*texts, toward_top=False, exact=False):
    for _ in range(20):
        nodes = dump()
        node = next((n for n in nodes if n.get("text") in texts), None) if exact else find(nodes, *texts)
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
def tap_nav(node):
    x, y = center(node)
    assert 0 < x < 1080 and 110 <= y <= 1910, (node, x, y)
    print("TapNav", node["text"], x, y, flush=True)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)

def open_settings_category(*titles):
    tap_nav(seek("Settings", "Настройки", exact=True))
    nodes = dump()
    back = find(nodes, "← All settings categories", "← Все категории настроек")
    if back:
        tap(back)
    cat = find(dump(), *titles)
    if cat:
        tap(cat)

launch()
tap(seek("Overview", "Основной вид", toward_top=True, exact=True))
open_settings_category("Modules, sensors & device hygiene", "Модули, датчики и гигиена устройства")
seek("Device capability profile", "Профиль возможностей устройства")
seek("API " + api)
seek("Android Keystore:")
tap(seek("Refresh device profile", "Обновить профиль устройства"))
assert find(dump(), "Android Keystore:"), "Profile disappeared after refresh"
print("PASS: launch, Android API profile, detailed mode, profile refresh", flush=True)
tap_nav(seek("Audio", "Звук", exact=True))
seek("Acoustic diagnostics", "Акустическая диагностика")
seek("Level threshold:", "Порог уровня:")
print("PASS: acoustic section and threshold control reachable", flush=True)
tap_nav(seek("Network", "Сеть", exact=True))
seek("Cellular security", "Безопасность сотовой сети")
seek("Grant access to cell information", "Разрешить доступ к параметрам соты")
open_settings_category("Privacy, PIN, Duress & reset", "Приватность, PIN, Duress и сброс")
seek("Privacy inspector", "Проверка приватности")
seek("Microphone: Not granted", "Микрофон: Не разрешено")
print("PASS: fresh installation reports microphone permission not granted", flush=True)
# Grant only on the fresh CI emulator; no permission dialog coverage is implied.
adb("shell", "am", "force-stop", pkg)
for permission in ("RECORD_AUDIO", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION"):
    adb("shell", "pm", "grant", pkg, "android.permission." + permission)
launch()
open_settings_category("Privacy, PIN, Duress & reset", "Приватность, PIN, Duress и сброс")
seek("Privacy inspector", "Проверка приватности")
seek("Microphone: Granted", "Микрофон: Разрешено")
print("PASS: permission inspector reflects granted microphone permission", flush=True)
# Exercise read-only local cellular diagnostics. No OpenCellID request or real SIM.
tap_nav(seek("Network", "Сеть", exact=True))
tap(seek("Refresh cell information", "Обновить сведения о сотах"))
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
