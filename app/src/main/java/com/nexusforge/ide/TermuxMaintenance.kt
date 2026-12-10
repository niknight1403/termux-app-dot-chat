package com.nexusforge.ide

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Update only the app's own Termux prefix, independently of the active terminal. */
object TermuxMaintenance {
    private val running = AtomicBoolean(false)
    private val day = TimeUnit.DAYS.toMillis(1)
    fun preferences(context: Context) = context.getSharedPreferences("dot_package_maintenance", Context.MODE_PRIVATE)

    fun check(context: Context, notify: (String) -> Unit) {
        val prefs = preferences(context)
        val prefix = File(context.filesDir, "usr")
        val apt = File(prefix, "bin/apt-get")
        if (!prefs.getBoolean("enabled", false) || !apt.canExecute() || !running.compareAndSet(false, true)) return
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("success", 0) in 0 until 7 * day ||
            now - prefs.getLong("attempt", 0) in 0 until day) {
            running.set(false)
            return
        }
        prefs.edit().putLong("attempt", now).apply()
        Thread {
            try {
                for (operation in listOf("update", "upgrade", "autoclean")) {
                    if (!prefs.getBoolean("enabled", false)) return@Thread
                    val args = listOf(apt.path, "-y", "--no-remove", "-o", "Dpkg::Options::=--force-confold",
                        "-o", "Acquire::Retries=1", "-o", "APT::Update::Error-Mode=any", operation)
                    val builder = ProcessBuilder(args).redirectErrorStream(true)
                    builder.environment().apply {
                        put("PREFIX", prefix.path)
                        put("HOME", File(context.filesDir, "home").path)
                        put("PATH", File(prefix, "bin").path + ":/system/bin")
                        put("TMPDIR", File(prefix, "tmp").path)
                        put("DEBIAN_FRONTEND", "noninteractive")
                    }
                    val process = builder.start()
                    process.outputStream.close()
                    var last = ""
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { if (it.isNotBlank()) last = it.takeLast(250) }
                    }
                    val code = process.waitFor()
                    check(code == 0) { "$operation · Exit-Code $code · " + SecretRedactor.redact(last) }
                }
                prefs.edit().putLong("success", System.currentTimeMillis()).apply()
                notify("Termux-Pakete aktualisiert und veraltete Paketarchive bereinigt.")
            } catch (e: Exception) {
                notify("Termux-Pflege abgebrochen: " + SecretRedactor.redact(e.message.orEmpty()))
            } finally {
                running.set(false)
            }
        }.apply { name = "dot-package-maintenance"; start() }
    }
}
