package com.nexusforge.ide

import com.termux.shared.termux.TermuxConstants
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Reuse the official GitHub CLI session without exporting its credential.
 * Only fixed-host GET requests are supported. Neither gh stdout errors nor
 * the contents of its credential store are shown in DOT Chat.
 */
internal object GitHubCliRead {
    const val MODE = "@trusted-gh-cli"
    const val LOGIN = "gh auth login --hostname github.com --web --git-protocol https"

    internal fun arguments(binary: String, path: String): List<String> {
        require(path.length in 5..2000 && path.none { it.isISOControl() || it.isWhitespace() || it == '#' })
        val route = path.substringBefore('?')
        require(route == "/user" || route == "/user/repos" || route.startsWith("/repos/") &&
            !route.contains("://") && route.split('/').none { it == "." || it == ".." })
        return listOf(binary, "api", "--hostname", "github.com", "--method", "GET",
            "--header", "Accept: application/vnd.github+json",
            "--header", "X-GitHub-Api-Version: 2022-11-28", "--", path.removePrefix("/"))
    }

    fun get(path: String): String {
        check(android.os.Build.VERSION.SDK_INT >= 26) { "Die GitHub-CLI-Verknüpfung benötigt Android 8 oder neuer." }
        val home = TermuxConstants.TERMUX_HOME_DIR.canonicalFile
        val prefix = TermuxConstants.TERMUX_PREFIX_DIR.canonicalFile
        val gh = File(prefix, "bin/gh")
        check(gh.isFile && gh.canExecute() && gh.canonicalFile == gh.absoluteFile) {
            "GitHub CLI fehlt. Wähle im GitHub-Bereich „GitHub CLI installieren“."
        }
        val builder = ProcessBuilder(arguments(gh.absolutePath, path))
            .directory(home).redirectError(ProcessBuilder.Redirect.to(File("/dev/null")))
        builder.environment().apply {
            clear()
            put("HOME", home.absolutePath)
            put("PREFIX", prefix.absolutePath)
            put("PATH", prefix.absolutePath + "/bin:/system/bin")
            put("TMPDIR", prefix.absolutePath + "/tmp")
            put("GH_HOST", "github.com")
            put("GH_PROMPT_DISABLED", "1")
            put("GH_NO_UPDATE_NOTIFIER", "1")
        }
        val process = try { builder.start() } catch (_: java.io.IOException) {
            error("GitHub CLI konnte nicht gestartet werden. Normale Termux-Umgebung prüfen.")
        }
        try {
            process.outputStream.close()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            val deadline = android.os.SystemClock.elapsedRealtime() + 30_000L
            process.inputStream.use { input ->
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    val available = input.available()
                    if (available > 0) {
                        val count = input.read(buffer, 0, minOf(available, buffer.size))
                        if (count > 0) {
                            check(out.size() + count <= 8 * 1024 * 1024) { "GitHub-Antwort zu groß." }
                            out.write(buffer, 0, count)
                        }
                        continue
                    }
                    val exit = try { process.exitValue() } catch (_: IllegalThreadStateException) { null }
                    if (exit != null && input.available() == 0) {
                        check(exit == 0) { "GitHub-CLI-Zugriff fehlgeschlagen: Anmeldung, Repository-Berechtigung oder Internet prüfen." }
                        check(out.size() > 0) { "Keine Antwort über die GitHub CLI bestätigt." }
                        return out.toString("UTF-8")
                    }
                    Thread.sleep(25)
                }
                error("GitHub CLI hat nicht rechtzeitig geantwortet.")
            }
        } finally { process.destroy() }
    }
}
