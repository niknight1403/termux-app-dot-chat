package com.nexusforge.ide

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class LoopPhase {
    IDLE,
    RUNNING,
    COMPLETED,
    ERROR
}

data class AgentLoopState(
    val phase: LoopPhase = LoopPhase.IDLE,
    val step: Int = 0,
    val maxSteps: Int = 4,
    val lastSummary: String = "Bereit"
)

class AutonomousAgentLoop(
    private val sessionBridge: TermuxSessionBridge,
    private val redactor: SecretRedactor = SecretRedactor,
    private val maxSteps: Int = 4
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentJob: Job? = null

    private val _state = MutableStateFlow(AgentLoopState(maxSteps = maxSteps))
    val state: StateFlow<AgentLoopState> = _state.asStateFlow()

    fun start(goal: String, onLog: (String) -> Unit) {
        val cleanGoal = redactor.redact(goal.trim())
        if (cleanGoal.isEmpty()) return

        currentJob?.cancel()
        currentJob = scope.launch {
            _state.value = AgentLoopState(
                phase = LoopPhase.RUNNING,
                step = 1,
                maxSteps = maxSteps,
                lastSummary = "Starte Ziel: $cleanGoal"
            )
            onLog("[LOOP 1/$maxSteps] Ziel: $cleanGoal")

            for (stepIndex in 1..maxSteps) {
                if (!isActive) return@launch

                val command = buildStepCommand(cleanGoal, stepIndex)
                val safeCommand = redactor.redact(command)
                _state.value = _state.value.copy(
                    phase = LoopPhase.RUNNING,
                    step = stepIndex,
                    lastSummary = "Sende Schritt $stepIndex: $safeCommand"
                )
                onLog("[EXEC $stepIndex/$maxSteps] $safeCommand")

                val sent = sessionBridge.sendCommand(command)
                if (!sent) {
                    val errMsg = "[ERR] Keine aktive TerminalSession verfügbar"
                    _state.value = _state.value.copy(
                        phase = LoopPhase.ERROR,
                        step = stepIndex,
                        lastSummary = errMsg
                    )
                    onLog(errMsg)
                    return@launch
                }

                val snapshot = captureSessionSnapshot()
                onLog("[OUT $stepIndex/$maxSteps] $snapshot")

                if (stepIndex == maxSteps) {
                    val doneMsg = "[DONE] Loop nach $stepIndex Schritten abgeschlossen"
                    _state.value = _state.value.copy(
                        phase = LoopPhase.COMPLETED,
                        step = stepIndex,
                        lastSummary = doneMsg
                    )
                    onLog(doneMsg)
                    return@launch
                }

                delay(1200L)
            }
        }
    }

    fun stop(onLog: (String) -> Unit) {
        currentJob?.cancel()
        currentJob = null
        val msg = "[STOP] AutonomousAgentLoop gestoppt"
        _state.value = _state.value.copy(phase = LoopPhase.IDLE, lastSummary = msg)
        onLog(msg)
    }

    private fun buildStepCommand(goal: String, stepIndex: Int): String {
        // Bei direktem Shell-Befehl beim ersten Schritt ausführen, sonst Status prüfen
        if (stepIndex == 1 && !goal.contains(" ") && goal.matches(Regex("[a-zA-Z0-9_./-]+"))) {
            return goal
        }
        return if (stepIndex == 1) goal else "echo \"[agent-check step=$stepIndex] pwd=\$(pwd)\""
    }

    private fun captureSessionSnapshot(): String {
        val session = sessionBridge.currentSession() ?: return "Session nicht aktiv"
        val transcript = session.emulator?.screen?.transcriptText ?: return "Kein Screen-Buffer verfügbar"
        val tail = transcript
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .lastOrNull()
            .orEmpty()
        val redacted = redactor.redact(tail)
        return if (redacted.isBlank()) "Befehl gesendet" else redacted.take(180)
    }
}
