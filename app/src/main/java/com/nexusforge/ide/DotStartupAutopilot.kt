package com.nexusforge.ide

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nexusforge.ide.DotToolMaintenance.Mode
import com.termux.shared.logger.Logger
import com.termux.shared.shell.command.ExecutionCommand
import com.termux.shared.shell.command.runner.app.AppShell
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.shell.TermuxShellManager
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** App-owned background job. Never sends commands to the active chat or terminal session. */
object DotStartupAutopilot {
    private const val PREFS = "dot_tool_maintenance_v1"
    private const val ENABLED = "enabled"
    private const val ATTEMPT = "last_attempt"
    private const val SUCCESS = "last_success"
    private const val TOOLSET = "toolset_version"
    private const val LAST_STATUS = "last_status"
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private val status = MutableStateFlow("Noch nicht gestartet.")
    val state = status.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun mode(context: Context): Mode = prefs(context).let {
        DotToolMaintenance.mode(if (it.contains(ENABLED)) it.getBoolean(ENABLED, false) else null, it.getInt(TOOLSET, 0))
    }
    fun enabled(context: Context): Boolean = mode(context) != Mode.OFF
    fun firstSetup(context: Context): Boolean = mode(context) == Mode.FIRST_START
    fun summary(context: Context): String {
        if (!enabled(context)) {
            if (running.get()) return "Lauf aktiv; automatische Starts aus."
            val settings = prefs(context)
            if (!settings.contains(ENABLED) && settings.getInt(TOOLSET, 0) >= DotToolMaintenance.TOOLSET_VERSION) {
                return settings.getString(LAST_STATUS, "Werkzeugpakete geprüft.").orEmpty()
            }
            val last = state.value.takeUnless { it == "Noch nicht gestartet." || it == "Aus." }
                ?: prefs(context).getString(LAST_STATUS, null)
            return if (last == null) "Aus." else "Aus. Letzte Meldung: $last"
        }
        return if (state.value == "Noch nicht gestartet.") prefs(context).getString(LAST_STATUS, state.value).orEmpty() else state.value
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(ENABLED, enabled).apply()
        if (enabled) onForeground(context, force = true)
        else if (!running.get()) status.value = "Aus."
    }

    @JvmStatic
    @JvmOverloads
    fun onForeground(context: Context, force: Boolean = false) {
        start(context, force, manual = false)
    }

    fun runOnce(context: Context): Boolean = start(context, force = true, manual = true)

    private fun start(context: Context, force: Boolean, manual: Boolean): Boolean {
        val app = context.applicationContext
        if ((!manual && !enabled(app)) || !running.compareAndSet(false, true)) return false
        worker.launch {
            val prefs = prefs(app)
            var attempted = false
            try {
                val mode = mode(app)
                if (!manual && mode == Mode.OFF) return@launch
                val now = System.currentTimeMillis()
                if (!force && !DotToolMaintenance.due(now, prefs.getLong(ATTEMPT, 0), prefs.getLong(SUCCESS, 0))) return@launch
                val network = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val active = network?.let { manager -> manager.activeNetwork?.let(manager::getNetworkCapabilities) }
                if (active == null || !active.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                    !active.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                    status.value = "Wartet auf eine ungetaktete Internetverbindung."
                    return@launch
                }
                val bin = File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH)
                if (listOf("bash", "apt-get", "timeout").any { !File(bin, it).canExecute() }) {
                    status.value = "Termux-Grundinstallation ist noch nicht bereit."
                    return@launch
                }
                if (bin.usableSpace < DotToolMaintenance.MIN_FREE_BYTES) {
                    status.value = "Für die Wartung müssen mindestens 3 GiB frei sein."
                    return@launch
                }
                if (!manual && !enabled(app)) return@launch
                prefs.edit().putLong(ATTEMPT, now).apply()
                attempted = true
                status.value = "Paketprüfung läuft im Hintergrund …"
                val command = ExecutionCommand(
                    TermuxShellManager.getNextShellId(), File(bin, "timeout").absolutePath,
                    arrayOf("-k", "20s", "35m", File(bin, "bash").absolutePath, "--noprofile", "--norc", "-s"),
                    DotToolMaintenance.script(maintenance = manual || mode == Mode.MAINTENANCE), TermuxConstants.TERMUX_HOME_DIR_PATH, "app-shell", false
                )
                command.commandLabel = "DOT-Start-Autopilot"
                command.setShellCommandShellEnvironment = true
                command.backgroundCustomLogLevel = Logger.LOG_LEVEL_OFF
                val result = AppShell.execute(app, command, null, TermuxShellEnvironment(),
                    hashMapOf("BASH_ENV" to "/dev/null", "ENV" to "/dev/null"), true)
                    ?.executionCommand?.resultData
                val code = result?.exitCode
                val output = result?.stdout?.toString().orEmpty().lineSequence().map { it.trim() }.toList()
                status.value = when {
                    code == 0 && "VERIFIED" in output && result?.isStateFailed == false -> {
                        val message = "Werkzeugpakete geprüft. GitHub CLI, Python, npm, Java, Rust, Go und Medienwerkzeuge starten." +
                            if ("ARCH_SKIP:ollama" in output) " Ollama ist für diese Architektur nicht verfügbar." else " Ollama ist installiert; kein Modell wurde geladen."
                        prefs.edit().putLong(SUCCESS, System.currentTimeMillis())
                            .putInt(TOOLSET, DotToolMaintenance.TOOLSET_VERSION)
                            .putString(LAST_STATUS, message).apply()
                        message
                    }
                    code in 21..23 -> {
                        val phase = when (code) {
                            21 -> "Paketquellen nicht erreichbar oder nicht vollständig geladen"
                            22 -> "Aktualisierung der Termux-Grundpakete fehlgeschlagen"
                            else -> "Installation der Werkzeugpakete fehlgeschlagen"
                        }
                        val reason = when (output.firstOrNull { it.startsWith("APT_FAILURE:") }) {
                            "APT_FAILURE:LOCK" -> "Paketverwaltung belegt"
                            "APT_FAILURE:DPKG_PENDING" -> "frühere Paketinstallation wurde unterbrochen"
                            "APT_FAILURE:SPACE" -> "zu wenig Speicher"
                            "APT_FAILURE:DEPENDENCIES" -> "nicht auflösbare Abhängigkeiten"
                            "APT_FAILURE:DOWNLOAD" -> "Download fehlgeschlagen"
                            "APT_FAILURE:DPKG" -> "dpkg konnte ein Paket nicht einrichten"
                            else -> null
                        }
                        phase + if (reason == null) "." else ": $reason."
                    }
                    code == 24 -> {
                        val missing = output.filter { it.startsWith("MISSING:") }.map { it.substringAfter(':') }
                            .filter { it in DotToolMaintenance.packages || it == "ollama" }.distinct()
                        "Einige Pakete fehlen noch" + if (missing.isEmpty()) "." else ": " + missing.joinToString(", ") + "."
                    }
                    code == 25 -> {
                        val failed = output.firstOrNull { it.matches(Regex("PROBE_FAILED:[a-z0-9-]{1,24}")) }
                            ?.substringAfter(':')
                        "Abhängigkeiten oder Werkzeugstart konnten nicht bestätigt werden" +
                            if (failed == null) "." else ": $failed."
                    }
                    code == 124 || code == 137 -> "Zeitlimit erreicht. Paketstatus in Termux prüfen."
                    else -> "Wartung nicht bestätigt (${code?.let { "Exit-Code $it" } ?: "kein Exit-Code"})."
                }
            } catch (_: Exception) {
                status.value = "Wartung konnte nicht abgeschlossen werden."
            } finally {
                if (attempted) prefs.edit().putString(LAST_STATUS, status.value).apply()
                running.set(false)
            }
        }
        return true
    }
}
