package com.nexusforge.ide

import com.termux.app.TermuxActivity
import com.termux.terminal.TerminalSession

class TermuxSessionBridge(
    private val activity: TermuxActivity
) {
    fun currentSession(): TerminalSession? = activity.currentSession

    fun sendCommand(command: String): Boolean {
        val session = currentSession() ?: return false
        val payload = if (command.endsWith("\n")) command else "$command\n"
        session.write(payload)
        return true
    }
}
