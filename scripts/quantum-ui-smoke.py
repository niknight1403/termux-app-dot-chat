#!/usr/bin/env python3
"""Exercise real Android navigation, shell exit gates and GitHub chat routing."""
import re
import os
import pathlib
import subprocess
import time
import xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=30)

def snapshot():
    adb("shell", "uiautomator", "dump", "/sdcard/quantum-window.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/quantum-window.xml"))

def find(predicate, timeout=45):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            for node in snapshot().iter("node"):
                if predicate(node.attrib):
                    return node.attrib
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            pass
        time.sleep(2)
    try:
        root = snapshot()
        print("Visible UI:", [(n.get("text"), n.get("content-desc"), n.get("resource-id")) for n in root.iter("node") if n.get("text") or n.get("content-desc") or n.get("resource-id")], flush=True)
    except Exception as exc:
        print("UI diagnostic failed:", str(exc), flush=True)
    target = pathlib.Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "quantum-diagnostics"
    target.mkdir(parents=True, exist_ok=True)
    try:
        (target / "window.xml").write_text(adb("shell", "cat", "/sdcard/quantum-window.xml"))
        (target / "screen.png").write_bytes(subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=15))
        (target / "logcat.txt").write_text(adb("logcat", "-d", "-t", "1500"))
    except Exception as exc:
        print("Diagnostic artifact error:", exc, flush=True)
    raise AssertionError("Expected UI element missing")

def tap(predicate):
    a = find(predicate)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1)

def text(value):
    return lambda a: a.get("text") == value

def text_casefold(value):
    return lambda a: a.get("text", "").casefold() == value.casefold()

def contains(value):
    return lambda a: value in a.get("text", "")

def rid(value):
    return lambda a: a.get("resource-id") == "com.termux:id/" + value

def type_command(command, *, ime_variant=None):
    tap(text("Auftrag eingeben …"))
    adb("shell", "input", "text", command.replace(" ", "%s"))
    expected = (command,) if ime_variant is None else (command, ime_variant)
    find(lambda node: node.get("text") in expected)
    tap(text("Senden"))

workflow = lambda a: a.get("content-desc") == "Live-Workflow auf- oder zuklappen"

find(text("QUANTUM NEXUS"))
tap(rid("orbit_chat"))
find(text("Auftrag eingeben …"))
find(lambda a: a.get("content-desc") == "Agent-Einstellungen")
find(lambda a: workflow(a) and a.get("text", "").startswith("▸ Live-Workflow"))
assert not any(n.get("text") in {"DOT Chat", "Noch kein Auftrag."} for n in snapshot().iter("node"))
tap(lambda a: a.get("text", "").endswith("Tools"))
find(text("Werkzeuge"))
quick_section = lambda a: a.get("content-desc", "").startswith("Schnellzugriff, ")
tap(quick_section)
tap(text("Start-Autopilot"))
find(contains("Status: Aus."))
find(text_casefold("Automatische Wartung erlauben"))
tap(text_casefold("Schließen"))
tap(quick_section)
file_section = lambda a: a.get("content-desc", "").startswith("Dateien & Suche, ")
find(lambda a: file_section(a) and a.get("content-desc", "").endswith("zugeklappt"))
assert not any(n.get("text", "").startswith("Dateien anzeigen") for n in snapshot().iter("node"))
tap(file_section)
find(lambda a: a.get("text", "").startswith("Dateisuche und JSON"))
tap(file_section)
find(lambda a: file_section(a) and a.get("content-desc", "").endswith("zugeklappt"))
tap(text("Werkzeuge suchen"))
adb("shell", "input", "text", "Dateien")
find(text("Dateien"))
tap(lambda a: a.get("text", "").startswith("Dateien anzeigen"))
find(text("Zeige Dateien"))
# Real two-step command. The first input is populated by the tool button.
tap(text("Zeige Dateien"))
adb("shell", "input", "keyevent", "123")
adb("shell", "input", "text", "%sund%sdanach%spwd")
find(text("Zeige Dateien und danach pwd"))
find(text("Senden"))
print("Composer and Send visible while editing a multi-step command", flush=True)
tap(text("Senden"))
find(contains("2/2 bestätigt"), timeout=90)
find(lambda a: workflow(a) and a.get("text", "").startswith("▸ Live-Workflow"))
tap(workflow)
find(lambda a: "[OK 1/2]" in a.get("text", "") and "[OK 2/2]" in a.get("text", "") and "[OUT]" in a.get("text", ""))
tap(workflow)
find(lambda a: a.get("text", "").startswith("▸ Live-Workflow"))
tap(workflow)
find(contains("[OK 2/2]"))

# The next command must never run after a real nonzero exit.
type_command("Zeige Dateien und danach false und danach pwd")
find(contains("Fehler · 2/3"), timeout=90)
failed = find(lambda a: "[ERR]" in a.get("text", "") and "[STEP 2/3]" in a.get("text", ""))
assert "[STEP 3/3]" not in failed["text"]
assert "Exit-Code 1" in failed["text"]

# Public read-only live GitHub API operation from the same chat.
# The Android keyboard may correct this specific spelling before Send.
# Both inputs must still open the same real public repository below.
request = "lade jetzt mein Github Repositery Projekt octocat/Hello-World zum weiterentwickeln"
type_command(request, ime_variant=request.replace("Repositery", "Repository", 1))
find(contains("Repository geladen: octocat/Hello-World"), timeout=90)

tap(rid("orbit_shell"))
find(rid("terminal_view"))
tap(rid("orbit_sessions"))
find(text("SITZUNGEN"))
print("Quantum Nexus real shell, failure gate, collapsible workflow, GitHub load and navigation passed")
