package com.nexusforge.ide

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.Locale

enum class LoopPhase { IDLE, RUNNING, COMPLETED, ERROR }

data class AgentLoopState(
    val phase: LoopPhase = LoopPhase.IDLE,
    val step: Int = 0,
    val maxSteps: Int = 1,
    val lastSummary: String = "Bereit"
)

object DotCommandPlanner {
    private val shellCommands = setOf("ls", "pwd", "cd", "echo", "cat", "git", "pkg", "apt", "apt-get", "python", "python3", "pip", "pip3", "node", "npm", "npx", "proot-distro", "uname", "df", "du", "whoami", "which", "command", "mkdir", "touch", "cp", "mv", "find", "grep", "curl", "wget", "bash", "sh", "make", "clang", "cmake", "java", "javac", "ssh", "tar", "unzip", "zip", "chmod", "sed", "awk", "head", "tail", "date", "id", "true", "false", "sleep", "printf", "exit")
    // Resolve the environment in the receiving shell, not from stale terminal prompts.
    private fun inEnvironment(termux: String, linux: String): String =
        "if [ -x /usr/bin/apt-get ] && [ -r /etc/os-release ]; then $linux; " +
            "elif [ -x /data/data/com.termux/files/usr/bin/apt ] && [ \"$(id -u)\" != 0 ]; then $termux; " +
            "else printf '%s\\n' 'Unbekannte Umgebung: keine Paketinstallation ausgeführt.' >&2; false; fi"

    fun isInteractive(command: String): Boolean =
        command.matches(Regex("proot-distro\\s+login\\s+[A-Za-z0-9_-]+")) ||
            command in setOf("bash", "sh", "python", "python3", "node")
    fun plan(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.any { it == '\n' || it == '\r' || it.isISOControl() }) return null
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.startsWith("shell:")) return raw.substringAfter(':').trim().takeIf { it.isNotEmpty() }
        if (lower.matches(Regex("installiere github cli[.!]?"))) return inEnvironment("apt update && apt full-upgrade -y && pkg install -y git gh", "/usr/bin/apt-get update && /usr/bin/apt-get install -y git gh")
        if (lower.matches(Regex("installiere (alle |alles an |die |meine )?(werkzeuge[n]?|tools|entwicklungsumgebung)[.!]?"))) {
            return inEnvironment("apt update && apt full-upgrade -y && pkg install -y git curl wget python nodejs clang make cmake pkg-config openssh zip unzip proot-distro", "/usr/bin/apt-get update && /usr/bin/apt-get install -y git curl wget python3 python3-pip nodejs npm clang make cmake pkg-config openssh-client zip unzip")
        }
        if (lower.matches(Regex("(installiere|richte ein) ubuntu[.!]?"))) {
            return inEnvironment("apt update && apt full-upgrade -y && pkg install -y proot-distro && proot-distro install ubuntu", "printf '%s\\n' 'Ubuntu ist bereits aktiv. Installation von Termux aus starten.' >&2; false")
        }
        if (lower.matches(Regex("(starte|öffne|oeffne|login) ubuntu[.!]?"))) {
            return "proot-distro login ubuntu"
        }
        if (lower.matches(Regex("(aktualisiere|update) (alle )?pakete[.!]?"))) return inEnvironment("apt update && apt full-upgrade -y", "/usr/bin/apt-get update && /usr/bin/apt-get upgrade -y")
        if (lower.matches(Regex("(aktualisiere|update) termux[.!]?"))) return inEnvironment("apt update && apt full-upgrade -y", "printf '%s\\n' 'Bitte zuerst Ubuntu mit exit verlassen.' >&2; false")
        if (lower.matches(Regex("zeige (mir )?(die )?(dateien|ordner)[.!]?"))) return "ls -la"
        if (lower.matches(Regex("zeige (mir )?(den )?(aktuellen )?(ordner|pfad)[.!]?"))) return "pwd"
        return raw.takeIf { it.substringBefore(' ').substringBefore('\t') in shellCommands }
    }
}

class AutonomousAgentLoop(
    private val sessionBridge: TermuxSessionBridge,
    private val redactor: SecretRedactor = SecretRedactor,
    private val maxSteps: Int = 1
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var currentJob: Job? = null
    private val _state = MutableStateFlow(AgentLoopState())
    val state: StateFlow<AgentLoopState> = _state.asStateFlow()

    fun start(goal: String, onLog: (String) -> Unit) {
        if (currentJob?.isActive == true) return
        val command = DotCommandPlanner.plan(goal)
        if (command == null) {
            fail("Anweisung nicht erkannt. Verwende einen bekannten Auftrag oder shell: <Befehl>.", onLog)
            return
        }
        val session = sessionBridge.currentSession()
        if (session == null || !session.isRunning) {
            fail("Keine aktive Terminal-Sitzung.", onLog)
            return
        }
        if (DotCommandPlanner.isInteractive(command) || command == "exit") {
            val payload = if (command.startsWith("proot-distro login "))
                "if [ -x /usr/bin/apt-get ] && [ -r /etc/os-release ]; then printf '%s\\n' 'Linux-Sitzung bereits aktiv.'; else " + command + "; fi"
                else command
            try {
                session.write(payload + "\n")
                _state.value = AgentLoopState(LoopPhase.IDLE, 0, 1, "Interaktive Shell: Übergabe ohne Erfolgsbestätigung")
                onLog("[SHELL] Interaktive Sitzung: Eingabe gesendet. Im Shell-Tab fortfahren; kein Erfolg bestätigt.")
            } catch (e: Exception) {
                fail("Terminalfehler: " + redactor.redact(e.message.orEmpty()), onLog)
            }
            return
        }
        _state.value = AgentLoopState(LoopPhase.RUNNING, 1, 1, "Befehl läuft")
        onLog("[EXEC] " + redactor.redact(command))
        // Split the marker in the echoed input so it cannot be mistaken for output.
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        val marker = "__DOT_" + id + "__"
        val resultPattern = Regex("(?m)^" + Regex.escape(marker) + "([0-9]{1,3})[ \\t]*$")
        val quoted = "'" + command.replace("'", "'\\''") + "'"
        val dollar = '$'
        val payload = "eval " + quoted + "; printf '\\n%s%s%d\\n' '__DOT_' '" + id + "__' \""+ dollar +"?\""
        currentJob = scope.launch {
            try {
                session.write(payload + "\n")
                val result = withTimeoutOrNull(30 * 60 * 1000L) {
                    var found: Int? = null
                    while (isActive && found == null) {
                        val transcript = session.emulator?.screen?.transcriptText.orEmpty()
                        found = resultPattern.find(transcript)?.groupValues?.get(1)?.toIntOrNull()
                        if (found == null) {
                            if (!session.isRunning) break
                            delay(500)
                        }
                    }
                    found
                }
                when (result) {
                    0 -> {
                        _state.value = AgentLoopState(LoopPhase.COMPLETED, 1, 1, "Exit-Code 0")
                        onLog("[OK] Befehl erfolgreich beendet (Exit-Code 0). Ausgabe im Shell-Tab.")
                    }
                    null -> fail("Kein bestätigter Exit-Code. Prüfe die Shell; der Prozess kann noch laufen.", onLog)
                    else -> fail("Befehl fehlgeschlagen (Exit-Code $result). Details im Shell-Tab.", onLog)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Terminalfehler: " + redactor.redact(e.message.orEmpty()), onLog)
            }
        }
    }

    private fun fail(message: String, onLog: (String) -> Unit) {
        _state.value = AgentLoopState(LoopPhase.ERROR, 1, 1, message)
        onLog("[ERR] $message")
    }

    fun stop(onLog: (String) -> Unit) {
        currentJob?.cancel()
        currentJob = null
        val msg = "Überwachung beendet. Ein laufender Shell-Prozess wurde nicht abgebrochen."
        _state.value = AgentLoopState(LoopPhase.IDLE, lastSummary = msg)
        onLog(msg)
    }
}
