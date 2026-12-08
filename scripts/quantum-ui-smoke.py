#!/usr/bin/env python3
"""Exercise real Android navigation and tool-to-chat handoff."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=30)

def snapshot():
    adb("shell", "uiautomator", "dump", "/sdcard/quantum-window.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/quantum-window.xml"))

def find(predicate):
    for _ in range(8):
        for node in snapshot().iter("node"):
            if predicate(node.attrib):
                return node.attrib
        time.sleep(2)
    raise AssertionError("Expected UI element missing")

def tap(predicate):
    a = find(predicate)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1)

def text(value):
    return lambda a: a.get("text") == value

def rid(value):
    return lambda a: a.get("resource-id") == "com.termux:id/" + value

find(text("QUANTUM NEXUS"))
tap(rid("orbit_chat"))
find(text("Auftrag eingeben …"))
tap(lambda a: a.get("text", "").endswith("Tools"))
find(text("Werkzeuge"))
tap(text("Dateien anzeigen"))
find(text("Zeige Dateien"))
tap(rid("orbit_shell"))
find(rid("terminal_view"))
tap(rid("orbit_sessions"))
find(text("SITZUNGEN"))
print("Quantum Nexus navigation and tool handoff passed")
