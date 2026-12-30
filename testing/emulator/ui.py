"""Finds and taps what the screen shows: ui.py wait|tap|show <mark or text> [seconds]"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

ADB = os.environ["ADB"]


def adb(*args):
    return subprocess.run([ADB, *args], capture_output=True, text=True).stdout


def nodes():
    out = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    begin, end = out.find("<?xml"), out.rfind("</hierarchy>")
    return list(ET.fromstring(out[begin:end + 12]).iter("node")) if begin >= 0 and end > 0 else []


def find(what):
    for node in nodes():
        if what in (node.get("resource-id", "").split("/")[-1], node.get("text"), node.get("content-desc")):
            return node


def wait(what, seconds):
    end = time.time() + seconds
    while time.time() < end:
        node = find(what)
        if node is not None:
            return node
        time.sleep(0.5)


command, what, *rest = [*sys.argv[1:], ""][:4] if len(sys.argv) > 2 else [sys.argv[1], ""]
if command == "show":
    for node in nodes():
        if node.get("text") or node.get("content-desc") or node.get("resource-id"):
            print(node.get("resource-id", ""), "|", node.get("text", ""), "|", node.get("content-desc", ""), node.get("bounds"))
    sys.exit()
node = wait(what, float(rest[0]) if rest and rest[0] else 30)
if node is None:
    sys.exit(f"not on the screen: {what}")
if command == "tap":
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
print(command, what)
