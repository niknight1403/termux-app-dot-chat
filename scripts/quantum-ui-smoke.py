#!/usr/bin/env python3
"""Exercise real Android navigation, shell exit gates and GitHub chat routing."""
import re
import os
import pathlib
import shlex
import struct
import subprocess
import time
import xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=30)

def snapshot():
    adb("shell", "uiautomator", "dump", "/sdcard/quantum-window.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/quantum-window.xml"))

def capture_screenshot(name, dashboard_coverage=None):
    target = pathlib.Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "quantum-diagnostics"
    target.mkdir(parents=True, exist_ok=True)
    image = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=15)
    (target / (name + ".png")).write_bytes(image)
    root = snapshot()
    (target / (name + ".xml")).write_text(ET.tostring(root, encoding="unicode"))
    width, height = struct.unpack_from(">II", image, 16)
    density_output = adb("shell", "wm", "density")
    densities = re.findall(r"(?:Physical|Override) density: (\d+)", density_output)
    if not densities:
        raise AssertionError("Cannot determine emulator density for touch-target check: " + density_output)
    pixels_per_dp = int(densities[-1]) / 160.0
    failures = []
    parents = {child: parent for parent in root.iter() for child in parent}
    for node in root.iter("node"):
        if node.get("package") != "com.termux" or node.get("clickable") != "true" or node.get("enabled") != "true":
            continue
        bounds = list(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
        if len(bounds) != 4:
            failures.append("clickable without valid bounds: " + str(node.attrib))
            continue
        x1, y1, x2, y2 = bounds
        label = node.get("content-desc") or node.get("text") or node.get("resource-id") or node.get("class")
        if x1 < 0 or y1 < 0 or x2 > width or y2 > height:
            failures.append(f"{label!r} outside {width}x{height}: {bounds}")
        wide_enough = (x2 - x1) / pixels_per_dp >= 48
        tall_enough = (y2 - y1) / pixels_per_dp >= 48
        if dashboard_coverage is not None and label in dashboard_coverage and wide_enough:
            if tall_enough:
                dashboard_coverage[label] = True
                continue
            # UIAutomator reports only the visible slice of a partially scrolled
            # control. Defer that slice; require a full-size view in the next capture.
            parent = parents.get(node)
            while parent is not None and parent.get("scrollable") != "true":
                parent = parents.get(parent)
            if parent is not None:
                clip = list(map(int, re.findall(r"-?\d+", parent.get("bounds", ""))))
                if len(clip) == 4 and (y1 == clip[1] or y2 == clip[3]):
                    continue
        if not wide_enough or not tall_enough:
            failures.append(f"{label!r} target is {(x2-x1)/pixels_per_dp:.1f}x{(y2-y1)/pixels_per_dp:.1f}dp")
    if failures:
        raise AssertionError(f"Touch target/display bounds check failed for {name}: " + "; ".join(failures[:12]))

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

def dialog_message():
    for node in snapshot().iter("node"):
        if node.get("resource-id") == "android:id/message":
            return node.get("text", "")
    return ""

def rid(value):
    return lambda a: a.get("resource-id") == "com.termux:id/" + value

def type_command(command, *, ime_variant=None):
    tap(text("Auftrag eingeben …"))
    adb("shell", "input", "text", command.replace(" ", "%s"))
    expected = (command,) if ime_variant is None else (command, ime_variant)
    find(lambda node: node.get("text") in expected)
    tap(text("Senden"))

def ensure_chat():
    try:
        find(text("Auftrag eingeben …"), timeout=5)
    except AssertionError:
        tap(rid("orbit_chat"))
        find(text("Auftrag eingeben …"))

workflow = lambda a: a.get("content-desc") == "Live-Workflow auf- oder zuklappen"

find(text("Termux DOT Chat"))
capture_screenshot("before-dashboard-shell-narrow")
# Android reserves the extreme screen edge for system-back gestures, which can
# consume a DrawerLayout edge swipe on the emulator. Use the app's real,
# accessible session control to open the same drawer deterministically.
tap(rid("orbit_sessions"))
find(rid("settings_button"))
capture_screenshot("after-drawer-narrow")
adb("shell", "input", "keyevent", "4")
find(text("Termux DOT Chat"))
tap(lambda a: a.get("content-desc") == "Quantum Nexus Startseite")
find(text("DEIN WORKSPACE"))
find(text("Shell / Termux öffnen"))
dashboard_coverage = dict.fromkeys((
    "Shell / Termux öffnen", "DOT Chat · Auftrag eingeben", "Sitzungen verwalten",
    "Werkzeuge & Linux", "GitHub Projekte",
), False)
capture_screenshot("after-dashboard-narrow", dashboard_coverage)
dashboard_scroll = find(lambda a: a.get("package") == "com.termux" and
                        a.get("class") == "android.widget.ScrollView" and
                        a.get("scrollable") == "true")
left, top, right, bottom = map(int, re.findall(r"\d+", dashboard_scroll["bounds"]))
x = str((left + right) // 2)
margin = (bottom - top) // 6
adb("shell", "input", "swipe", x, str(bottom - margin), x, str(top + margin), "450")
time.sleep(1)
find(text("GitHub Projekte"))
capture_screenshot("after-dashboard-narrow-scrolled", dashboard_coverage)
assert all(dashboard_coverage.values()), "Dashboard controls not verified at full size: " + str(dashboard_coverage)
tap(rid("orbit_chat"))
find(text("Auftrag eingeben …"))
find(lambda a: a.get("content-desc") == "Agent-Einstellungen")
find(lambda a: workflow(a) and a.get("text", "").startswith("▸ Live-Workflow"))
assert not any(n.get("text") in {"DOT Chat", "Noch kein Auftrag."} for n in snapshot().iter("node"))
capture_screenshot("after-chat-narrow")
adb("shell", "wm", "size", "1080x2400")
adb("shell", "wm", "density", "420")
time.sleep(2)
# Density changes recreate TermuxActivity so all pixel sizes are recalculated.
ensure_chat()
find(text("Auftrag eingeben …"))
find(text("Senden"))
capture_screenshot("after-chat-typical")
adb("shell", "settings", "put", "system", "font_scale", "1.4")
time.sleep(2)
ensure_chat()
find(text("Auftrag eingeben …"))
find(text("Senden"))
capture_screenshot("after-chat-large-text")
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
adb("shell", "settings", "put", "system", "user_rotation", "1")
time.sleep(3)
ensure_chat()
find(text("Auftrag eingeben …"))
find(text("Senden"))
capture_screenshot("after-chat-landscape-large-text")
tap(rid("orbit_shell"))
find(text("ESC"))
capture_screenshot("after-shell-landscape-large-text")
adb("shell", "settings", "put", "system", "user_rotation", "0")
adb("shell", "settings", "put", "system", "accelerometer_rotation", "1")
adb("shell", "settings", "put", "system", "font_scale", "1.0")
adb("shell", "wm", "size", "reset")
adb("shell", "wm", "density", "reset")
adb("shell", "am", "force-stop", "com.termux")
adb("shell", "am", "start", "-W", "-n", "com.termux/.app.TermuxActivity")
time.sleep(8)
ensure_chat()
tap(lambda a: a.get("text", "").endswith("Tools"))
find(text("Werkzeuge"))
quick_section = lambda a: a.get("content-desc", "").startswith("Schnellzugriff, ")
tap(quick_section)
tap(text("Start-Autopilot"))
find(contains("Status: Aus."))
find(text_casefold("Automatische Wartung erlauben"))
tap(text_casefold("Automatische Wartung erlauben"))
autopilot_deadline = time.monotonic() + 30 * 60
last_autopilot_log = 0.0
while time.monotonic() < autopilot_deadline:
    message = dialog_message()
    state = message.partition("\n")[0].removeprefix("Status: ").strip()
    if "Werkzeugpakete geprüft." in state:
        print("Isolated Termux autopilot verified installed packages and tool versions", flush=True)
        tap(text_casefold("Ausschalten"))
        tap(text_casefold("Schließen"))
        break
    failures = (
        "Wartet auf eine ungetaktete Internetverbindung",
        "Termux-Grundinstallation ist noch nicht bereit",
        "mindestens 3 GiB frei",
        "Paketquellen nicht erreichbar",
        "Paketverwaltung belegt",
        "Einige Pakete fehlen noch",
        "Abhängigkeiten oder Werkzeugstart konnten nicht bestätigt werden",
        "Zeitlimit erreicht",
        "Wartung nicht bestätigt",
        "Wartung konnte nicht abgeschlossen werden",
    )
    failure = next((text for text in failures if text in state), None)
    if failure:
        raise AssertionError("Isolated Termux autopilot failed: " + state)
    now = time.monotonic()
    if now - last_autopilot_log >= 60:
        print("Waiting for real Termux package verification: " + state[:300], flush=True)
        last_autopilot_log = now
    try:
        tap(text_casefold("Status aktualisieren"))
    except AssertionError:
        pass
    time.sleep(10)
else:
    raise AssertionError("Isolated Termux package verification did not complete within 30 minutes")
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
capture_screenshot("after-chat-keyboard-open")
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

# Workspace actions may be below the fold on a narrow or restored window.
# Exercise real scrolling and only tap the full visible touch target.
def tap_workspace_action(label):
    output = adb("shell", "wm", "density")
    density = int(re.findall(r"(?:Physical|Override) density: (\d+)", output)[-1])
    target_height = 48 * density / 160
    for attempt in range(7):
        tree = snapshot()
        pane = next(n for n in tree.iter("node") if rid("dot_chat_container")(n.attrib))
        viewport = next(n for n in pane.iter("node")
                        if n.get("class") == "android.widget.ScrollView" and n.get("scrollable") == "true")
        left, top, right, bottom = map(int, re.findall(r"\d+", viewport.get("bounds", "")))
        for node in viewport.iter("node"):
            if node.get("text") != label or node.get("enabled") != "true" or node.get("clickable") != "true":
                continue
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
            if top <= y1 < y2 <= bottom and y2 - y1 >= target_height:
                adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                time.sleep(1)
                return
        if attempt == 6:
            break
        x = str((left + right) // 2)
        margin = max(1, (bottom - top) // 6)
        start, end = (top + margin, bottom - margin) if attempt == 0 else (bottom - margin, top + margin)
        adb("shell", "input", "swipe", x, str(start), x, str(end), "400")
        time.sleep(0.5)
    raise AssertionError(f"Workspace action not reachable after scrolling: {label}")

github_tab_for_workspace = lambda a: a.get("text", "").endswith("GitHub")
tap(github_tab_for_workspace)
tap(text("owner/repository oder GitHub-URL"))
adb("shell", "input", "text", "octocat/Hello-World")
find(text("octocat/Hello-World"))
adb("shell", "input", "keyevent", "KEYCODE_BACK")
tap(text("Repository öffnen"))
find(contains("Lokalen Workspace vorbereiten: octocat/Hello-World"), timeout=90)
find(contains("1/1 bestätigt"), timeout=180)

# The screenshot's exact question must be handled as project advice, never as shell.
type_command("was wuerdest Du als naechstes machen")
find(lambda a: "Projektstand: octocat/Hello-World" in a.get("text", "")
     and "Nächste Schritte (nach Priorität)" in a.get("text", ""), timeout=120)
type_command("Installiere alle Werkzeuge")
find(contains("Fehlende registrierte Termux-Pakete"), timeout=45)
tap(text_casefold("Abbrechen"))
type_command("Was machst du gerade")
find(lambda a: "Agent im Überblick" in a.get("text", "") and
     "octocat/Hello-World" in a.get("text", ""), timeout=45)
type_command("Welche Integrationen empfiehlst du")
find(contains("Integrationsvorschläge: octocat/Hello-World"), timeout=120)
type_command("Entwickle das Projekt autonom weiter")
find(contains("Lokaler Entwicklungsschritt"), timeout=120)
tap(text_casefold("Nur prüfen"))
# After completion the chat scrolls to the evidence bubble; the start
# message may be outside the viewport. Assert the live proof and report.
find(lambda a: workflow(a) and "2/2 bestätigt" in a.get("text", ""), timeout=90)
if find(workflow)["text"].startswith("▸"):
    tap(workflow)
find(lambda a: "Lokales Ergebnis · octocat/Hello-World" in a.get("text", "") and
     "Diff-Prüfung bestanden" in a.get("text", "") and
     "Keine Projekt- oder Buildtests ausgeführt" in a.get("text", ""), timeout=90)
print("Project cockpit confirmed: natural advice, explanation, integrations and local Git checks", flush=True)

tap(github_tab_for_workspace)
tap_workspace_action("Neues lokales Projekt")
tap(text("Projektname"))
adb("shell", "input", "text", "dot-smoke-local")
tap(text_casefold("Anlegen"))
find(contains("Neues Projekt anlegen: dot-smoke-local"))
find(contains("1/1 bestätigt"), timeout=90)

tap(github_tab_for_workspace)
tap_workspace_action("Offline-Projekte anzeigen")
tap(lambda a: a.get("text") == "octocat/Hello-World" and a.get("class", "").endswith("Button"))
find(contains("Projekt-Gedächtnis"))
tap(text("Projektnotiz"))
adb("shell", "input", "text", "Offline-Nachweis")
tap(text_casefold("Notiz speichern"))
tap(text("dot-local/dot-smoke-local"))
tap(text_casefold("Lokal öffnen"))
find(contains("Offline-Workspace öffnen: dot-local/dot-smoke-local"))
find(contains("1/1 bestätigt"), timeout=90)

adb("shell", "am", "force-stop", "com.termux")
adb("shell", "am", "start", "-W", "-n", "com.termux/.app.TermuxActivity")
tap(github_tab_for_workspace)
tap_workspace_action("Offline-Projekte anzeigen")
tap(lambda a: a.get("text") == "octocat/Hello-World" and a.get("class", "").endswith("Button"))
find(text("Offline-Nachweis"))
tap(text_casefold("Schließen"))
print("GitHub checkout, local repository creation and offline project memory verified", flush=True)
adb("shell", "am", "force-stop", "com.termux")
adb("shell", "am", "start", "-W", "-n", "com.termux/.app.TermuxActivity")
ensure_chat()

# Public read-only live GitHub API operation from the same chat.
# The Android keyboard may correct this specific spelling before Send.
# Both inputs must still open the same real public repository below.
request = "lade jetzt mein Github Repositery Projekt niknight1403/Agentforge2 zum weiterentwickeln"
type_command("Zeige Git Verlauf")
find(contains("Noch kein GitHub-Projekt"), timeout=20)
type_command(request, ime_variant=request.replace("Repositery", "Repository", 1))
find(contains("Repository geladen: niknight1403/Agentforge2"), timeout=90)
type_command("Zeige Git Verlauf")
find(lambda a: "GitHub-Verlauf: niknight1403/Agentforge2" in a.get("text", "") and
     re.search(r"\n[0-9a-f]{10} \S", a.get("text", "")), timeout=90)
print("GitHub commit history verified without a local checkout", flush=True)
type_command("Suche nach Fehlern und behebe sie autonom")
find(lambda a: "Projekt-Diagnose: niknight1403/Agentforge2" in a.get("text", "") and
     "Projektstruktur" in a.get("text", "") and "Keine Dateien geändert" in a.get("text", ""), timeout=100)
type_command("Pruefe Git Status")
if find(workflow)["text"].startswith("▸"):
    tap(workflow)
find(contains("Projekt ist noch nicht lokal geklont"), timeout=90)
print("Natural-language repair request verified against the selected GitHub project", flush=True)


tap(rid("orbit_shell"))
find(rid("terminal_view"))
tap(rid("orbit_sessions"))
find(text("SITZUNGEN"))
print("Quantum Nexus real shell, failure gate, collapsible workflow, GitHub load and navigation passed")

# Synthetic storage-only fixture. Never submit it in a GitHub request.
token_fixture = "offlineStorageFixture0123456789"
github_tab = lambda a: a.get("text", "").endswith("GitHub")
stored = text("GitHub-Token auf diesem Gerät gespeichert.")
not_stored = text("Kein GitHub-Token gespeichert.")
def restart_to_github():
    adb("shell", "am", "force-stop", "com.termux")
    adb("shell", "am", "start", "-W", "-n", "com.termux/.app.TermuxActivity")
    tap(github_tab)

restart_to_github()
find(not_stored)
tap(text("GitHub-Token"))
adb("shell", "input", "text", token_fixture)
adb("shell", "input", "keyevent", "KEYCODE_BACK")
tap(text("GitHub-Token speichern"))
find(stored)
restart_to_github()
find(stored)
assert not any(token_fixture in n.get("text", "") for n in snapshot().iter("node"))
tap(text("GitHub-Token entfernen"))
find(not_stored)
restart_to_github()
find(not_stored)
print("Local GitHub token storage verified after process restart and removal", flush=True)

# Isolate this check from the online workspace flow with a fresh app process.
ensure_chat()
# No Ollama daemon is started by this CI fixture. Verify that a real failed
# loopback connection becomes an actionable chat error, never a success.
type_command("Teste Ollama offline")
if find(workflow)["text"].startswith("▸"):
    tap(workflow)
find(lambda a: "Kein lokaler Ollama-Dienst" in a.get("text", "") and
     "Exit-Code 7" in a.get("text", ""), timeout=90)
print("Ollama no-listener diagnosis verified in the Android chat", flush=True)

ollama_live = os.environ.get("DOT_REAL_OLLAMA") == "1"
ollama_model = "qwen2.5:0.5b"
ollama_dir = "/data/data/com.termux/files/home/.dot-ollama-acceptance"

def as_test_app(command, timeout=30):
    # The runner has just installed its own debuggable APK; run-as drops to
    # precisely this app UID on the isolated emulator, without root.
    files = "/data/data/com.termux/files"
    env = {
        "HOME": files + "/home",
        "PREFIX": files + "/usr",
        "TMPDIR": files + "/usr/tmp",
        "PATH": files + "/usr/bin:/system/bin",
        "OLLAMA_HOST": "127.0.0.1:11434",
        "OLLAMA_NO_CLOUD": "1",
        "OLLAMA_CONTEXT_LENGTH": "2048",
        "OLLAMA_MODELS": ollama_dir + "/models",
    }
    inner = "; ".join("export " + key + "=" + shlex.quote(value) for key, value in env.items())
    remote = shlex.join(["run-as", "com.termux", files + "/usr/bin/bash", "--noprofile", "--norc",
                         "-c", inner + "; " + command])
    subprocess.run(["adb", "shell", remote], text=True, timeout=timeout, check=True)

def start_test_ollama():
    location = shlex.quote(ollama_dir)
    as_test_app(f"mkdir -p {location}; nohup ollama serve > {location}/server.log 2>&1 < /dev/null & "
                f"printf '%s\\n' $! > {location}/pid")
    deadline = time.monotonic() + 40
    while time.monotonic() < deadline:
        try:
            as_test_app("curl -q --noproxy '*' -fsS --max-time 2 http://127.0.0.1:11434/api/tags >/dev/null",
                        timeout=5)
            return
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            time.sleep(2)
    as_test_app(f"tail -30 {location}/server.log")
    raise AssertionError("Termux Ollama listener failed to start")

if ollama_live:
    print("Installing published Termux Ollama in the disposable debug emulator", flush=True)
    as_test_app("apt-get -o Acquire::Retries=2 install -y ollama jq", timeout=250)
    start_test_ollama()
    as_test_app("ollama pull " + shlex.quote(ollama_model), timeout=600)
    as_test_app("ollama list | grep -F " + shlex.quote(ollama_model), timeout=15)
    location = shlex.quote(ollama_dir)
    as_test_app(f'pid=$(cat {location}/pid); '
                'case "$pid" in ""|*[!0-9]*) exit 1;; esac; kill -TERM "$pid"; '
                'for i in 1 2 3 4 5 6 7 8 9 10; do '
                'curl -q --noproxy "*" -s --max-time 1 http://127.0.0.1:11434/api/tags >/dev/null '
                '|| { test "$?" -eq 7 && exit 0; }; sleep 1; done; exit 1', timeout=25)

# Prove the existing note survives a process restart with radios disabled.
# Keep this after every live request, and restore the emulator even on failure.
def global_setting(name):
    return adb("shell", "settings", "get", "global", name).strip()

airplane_before = global_setting("airplane_mode_on")
wifi_before = global_setting("wifi_on")
assert airplane_before in {"0", "1"} and wifi_before in {"0", "1", "2"}, (
    f"Cannot determine initial radio state: airplane={airplane_before}, wifi={wifi_before}"
)
try:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "svc", "wifi", "disable")
    radio_deadline = time.monotonic() + 30
    while time.monotonic() < radio_deadline:
        if global_setting("airplane_mode_on") == "1" and global_setting("wifi_on") in {"0", "3"}:
            break
        time.sleep(1)
    else:
        raise AssertionError("Emulator did not enter airplane mode with Wi-Fi off")
    restart_to_github()
    tap_workspace_action("Offline-Projekte anzeigen")
    tap(lambda a: a.get("text") == "octocat/Hello-World" and a.get("class", "").endswith("Button"))
    find(text("Offline-Nachweis"))
    tap(text_casefold("Schließen"))
    assert global_setting("airplane_mode_on") == "1" and global_setting("wifi_on") in {"0", "3"}
    print("Project note reopened after process restart in airplane mode with Wi-Fi off", flush=True)
    if ollama_live:
        # The old daemon was stopped before the app restart. Open a new
        # process offline with the previously downloaded model directory.
        start_test_ollama()
        ensure_chat()
        type_command("Teste Ollama offline")
        if find(workflow)["text"].startswith("▸"):
            tap(workflow)
        log = find(lambda a: "Lokale Modellantwort vollst" in a.get("text", "")
                   and "Ende des Antwortstreams." in a.get("text", "")
                   and re.search(r"Ollama:\s+[^\s]", a.get("text", "")), timeout=150)
        assert "[ERR]" not in log["text"], log["text"]
        assert global_setting("airplane_mode_on") == "1" and global_setting("wifi_on") in {"0", "3"}
        print("Real Termux Ollama Qwen stream verified after restart in Android airplane mode", flush=True)
finally:
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if airplane_before == "1" else "disable")
    adb("shell", "svc", "wifi", "enable" if wifi_before in {"1", "2"} else "disable")
