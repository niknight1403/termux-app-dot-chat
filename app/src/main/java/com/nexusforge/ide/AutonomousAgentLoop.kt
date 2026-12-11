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
            command in setOf("bash", "sh", "python", "python3", "node", GitHubCliRead.LOGIN)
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

/** A short, per-step sentinel: shell input echoes never contain the complete line. */
internal class DotShellReceipt(private val id: String) {
    val begin = "D+B:$id"
    private val marker = "D+E:$id:"
    private val result = Regex("(?m)^[ \\t]*" + Regex.escape(marker) + "([0-9]{1,3})[ \\t]*\\r?$")

    fun wrap(command: String): String {
        val quoted = "'" + command.replace("'", "'\\''") + "'"
        return "printf '\\r\\n%s%s\\r\\n' 'D+B:' '$id'; eval $quoted; " +
            "printf '\\r\\n%s%s:%d\\r\\n' 'D+E:' '$id' \"$?\""
    }

    fun completion(transcript: String): MatchResult? =
        result.findAll(transcript).lastOrNull { it.groupValues[1].toInt() in 0..255 }
}

class AutonomousAgentLoop(
    private val sessionBridge: TermuxSessionBridge,
    private val redactor: SecretRedactor = SecretRedactor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var currentJob: Job? = null
    private var stopRequested = false
    private val _state = MutableStateFlow(AgentLoopState())
    val state: StateFlow<AgentLoopState> = _state.asStateFlow()

    fun start(goal: String, onLog: (String) -> Unit) {
        if (currentJob?.isActive == true) return
        val steps = DotToolCatalog.resolve(goal)
        if (steps != null) {
            startSteps(steps, onLog)
            return
        }
        val command = DotCommandPlanner.plan(goal)
        if (command == null) {
            fail("Anweisung nicht erkannt. Wähle ein Werkzeug oder nutze shell: <Befehl>.", onLog)
            return
        }
        if (DotCommandPlanner.isInteractive(command) || command == "exit") {
            val session = sessionBridge.currentSession()
            if (session == null || !session.isRunning) {
                fail("Keine aktive Terminal-Sitzung.", onLog)
                return
            }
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
        startSteps(listOf(DotStep("Shell-Auftrag", command)), onLog)
    }

    fun startSteps(steps: List<DotStep>, onLog: (String) -> Unit) {
        if (currentJob?.isActive == true) return
        require(steps.isNotEmpty() && steps.size <= 24)
        val session = sessionBridge.currentSession()
        if (session == null || !session.isRunning) {
            fail("Keine aktive Terminal-Sitzung.", onLog)
            return
        }
        stopRequested = false
        _state.value = AgentLoopState(LoopPhase.RUNNING, 0, steps.size, "Workflow vorbereitet")
        onLog("[PLAN] ${steps.size} Schritte geplant: " + steps.joinToString(" → ") { it.title })
        currentJob = scope.launch {
            try {
                for ((index, step) in steps.withIndex()) {
                    if (stopRequested) break
                    if (!session.isRunning) {
                        fail("Terminal-Sitzung beendet.", onLog)
                        return@launch
                    }
                    val number = index + 1
                    _state.value = AgentLoopState(LoopPhase.RUNNING, number, steps.size, step.title)
                    onLog("[STEP $number/${steps.size}] " + step.title)
                    onLog("[CMD] " + redactor.redact(step.command))
                    val id = UUID.randomUUID().toString().replace("-", "").take(12)
                    val receipt = DotShellReceipt(id)
                    session.write(receipt.wrap(step.command) + "\n")
                    var output = ""
                    val result = withTimeoutOrNull(30 * 60 * 1000L) {
                        var found: Int? = null
                        var lastPreview = ""
                        var lastLog = 0L
                        while (isActive && found == null) {
                            val transcript = session.emulator?.screen?.transcriptText.orEmpty()
                            val end = receipt.completion(transcript)
                            val start = transcript.lastIndexOf(receipt.begin)
                            if (start >= 0) {
                                val from = start + receipt.begin.length
                                val to = end?.range?.first ?: transcript.length
                                if (to >= from) output = transcript.substring(from, to).trim().takeLast(3000)
                            }
                            found = end?.groupValues?.get(1)?.toIntOrNull()
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (found == null && output.isNotBlank() && output != lastPreview && now - lastLog >= 3000) {
                                lastPreview = output
                                lastLog = now
                                onLog("[LIVE] " + redactor.redact(output.takeLast(800)))
                            }
                            if (found == null) {
                                if (!session.isRunning) break
                                delay(500)
                            }
                        }
                        found
                    }
                    if (output.isNotBlank()) onLog("[OUT] " + redactor.redact(output))
                    if (result != 0) {
                        val reason = if (result == null)
                            "Kein bestätigter Exit-Code. Prozess kann noch laufen; Shell prüfen."
                        else "Exit-Code $result."
                        fail("Schritt $number fehlgeschlagen: $reason Weitere Schritte nicht ausgeführt.", onLog)
                        return@launch
                    }
                    onLog("[OK $number/${steps.size}] Exit-Code 0")
                }
                if (stopRequested) {
                    _state.value = _state.value.copy(phase = LoopPhase.IDLE, lastSummary = "Workflow nach aktuellem Schritt gestoppt")
                    onLog("[STOP] Keine weiteren Schritte ausgeführt.")
                } else {
                    _state.value = AgentLoopState(LoopPhase.COMPLETED, steps.size, steps.size, "Alle Schritte erfolgreich")
                    onLog("[DONE] Alle ${steps.size} Schritte mit Exit-Code 0 bestätigt.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Terminalfehler: " + redactor.redact(e.message.orEmpty()), onLog)
            }
        }
    }

    private fun fail(message: String, onLog: (String) -> Unit) {
        _state.value = _state.value.copy(phase = LoopPhase.ERROR, lastSummary = message)
        onLog("[ERR] $message")
    }

    fun stop(onLog: (String) -> Unit) {
        if (currentJob?.isActive != true) return
        stopRequested = true
        onLog("[STOPPING] Stopp angefordert. Der aktuelle Befehl wird nicht unterbrochen; danach keine weiteren Schritte.")
    }

    fun close() {
        scope.cancel()
    }
}
