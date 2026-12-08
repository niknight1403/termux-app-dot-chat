package com.nexusforge.ide

import java.util.Locale

data class DotStep(val title: String, val command: String)
data class DotTool(val id: String, val title: String, val request: String, val steps: List<DotStep>, val writes: Boolean = false)

object DotToolCatalog {
    private fun step(title: String, command: String) = DotStep(title, command)
    private fun env(termux: String, linux: String): String =
        "if [ -x /usr/bin/apt-get ] && [ -r /etc/os-release ]; then $linux; " +
            "elif [ -x /data/data/com.termux/files/usr/bin/apt ] && [ \"$(id -u)\" != 0 ]; then $termux; " +
            "else printf '%s\\n' 'Unbekannte Umgebung' >&2; false; fi"
    private fun packages(termux: String, linux: String) =
        step("Werkzeuge installieren", env("apt install -y $termux", "/usr/bin/apt-get install -y $linux"))
    private val refresh = step("Paketlisten aktualisieren", env("apt update", "/usr/bin/apt-get update"))
    private val upgrade = step("Bibliotheken und Pakete aktualisieren", env("apt full-upgrade -y", "/usr/bin/apt-get upgrade -y"))
    private fun install(id: String, title: String, request: String, termux: String, linux: String, verify: String) =
        DotTool(id, title, request, listOf(refresh, upgrade, packages(termux, linux), step("Installation verifizieren", verify)), true)

    val tools = listOf(
        DotTool("system", "Systemdiagnose", "Prüfe das System", listOf(
            step("Umgebung erkennen", "uname -a; id; if [ -r /etc/os-release ]; then cat /etc/os-release; else printf '%s\\n' 'Termux / Android'; fi"),
            step("Speicher prüfen", "df -h"),
            step("Werkzeugbestand prüfen", "for tool in git gh curl python python3 node npm clang make cmake ssh jq rg ffmpeg; do if command -v \"\$tool\" >/dev/null 2>&1; then printf '%s: verfügbar\\n' \"\$tool\"; else printf '%s: fehlt\\n' \"\$tool\"; fi; done")
        )),
        DotTool("update", "Pakete aktualisieren", "Aktualisiere Pakete", listOf(refresh, upgrade), true),
        DotTool("curl_repair", "curl reparieren", "Repariere curl", listOf(refresh, upgrade,
            step("curl und Bibliotheken reparieren", env("apt install -y --reinstall curl libcurl", "/usr/bin/apt-get install -y --reinstall curl")),
            step("curl prüfen", "curl --version")), true),
        install("dev", "Entwickler-Toolkit", "Installiere alle Werkzeuge", "git gh curl wget python nodejs clang make cmake pkg-config openssh zip unzip jq ripgrep proot-distro", "git gh curl wget python3 python3-pip nodejs npm clang make cmake pkg-config openssh-client zip unzip jq ripgrep", "git --version && curl --version && node --version && command -v gh && command -v make"),
        install("python", "Python-Entwicklung", "Installiere Python", "python python-pip", "python3 python3-pip python3-venv", "python3 --version && python3 -m pip --version"),
        install("node", "Node.js-Entwicklung", "Installiere Node.js", "nodejs", "nodejs npm", "node --version && npm --version"),
        install("git", "Git und GitHub CLI", "Installiere GitHub CLI", "git gh", "git gh", "git --version && gh --version"),
        install("native", "C/C++ Toolchain", "Installiere C++ Werkzeuge", "clang make cmake pkg-config", "clang make cmake pkg-config", "clang --version && cmake --version && make --version"),
        install("media", "Medienwerkzeuge", "Installiere Medienwerkzeuge", "ffmpeg imagemagick", "ffmpeg imagemagick", "ffmpeg -version && command -v convert"),
        install("network", "Netzwerkwerkzeuge", "Installiere Netzwerkwerkzeuge", "curl wget openssh dnsutils", "curl wget openssh-client dnsutils", "curl --version && ssh -V && command -v dig"),
        install("search", "Dateisuche und JSON", "Installiere Suchwerkzeuge", "ripgrep jq findutils", "ripgrep jq findutils", "rg --version && jq --version"),
        install("java", "Java Development Kit", "Installiere Java", "openjdk-17", "openjdk-17-jdk", "java -version && javac -version"),
        install("rust", "Rust und Cargo", "Installiere Rust", "rust", "rustc cargo", "rustc --version && cargo --version"),
        install("go", "Go Toolchain", "Installiere Go", "golang", "golang-go", "go version"),
        install("database", "SQLite-Datenbank", "Installiere SQLite", "sqlite", "sqlite3", "sqlite3 --version"),
        install("editors", "Terminal-Editoren", "Installiere Editoren", "nano vim", "nano vim", "nano --version && vim --version"),
        install("archive", "Archive und Dateiverwaltung", "Installiere Archivwerkzeuge", "zip unzip tar rsync file tree", "zip unzip tar rsync file tree", "tar --version && command -v rsync && command -v tree"),
        install("shell_tools", "Shell-Entwicklung", "Installiere Shell Werkzeuge", "bash shellcheck tmux", "bash shellcheck tmux", "bash --version && shellcheck --version && tmux -V"),
        DotTool("package_health", "Paketdiagnose", "Prüfe die Paketverwaltung", listOf(step("Paketstatus prüfen", "dpkg --audit"), step("Abhängigkeiten prüfen", env("apt-get check", "/usr/bin/apt-get check")))),
        DotTool("environment", "Laufzeitumgebung", "Zeige die Umgebung", listOf(step("Kernel und Benutzer", "uname -a && id"), step("Arbeitsordner und Shell", "pwd; printf '%s\\n' \"\$SHELL\""), step("Distribution", "if [ -r /etc/os-release ]; then cat /etc/os-release; else printf '%s\\n' Termux; fi"))),
        DotTool("files", "Dateien anzeigen", "Zeige Dateien", listOf(step("Verzeichnis anzeigen", "ls -la"))),
        DotTool("disk", "Speicher prüfen", "Prüfe Speicher", listOf(step("Dateisysteme", "df -h"), step("Home-Verzeichnis", "du -sh \"\$HOME\""))),
        DotTool("processes", "Prozesse anzeigen", "Zeige Prozesse", listOf(step("Prozessliste", "ps -A"))),
        DotTool("packages", "Installierte Pakete", "Zeige installierte Pakete", listOf(step("Paketbestand", "dpkg-query -W"))),
        DotTool("versions", "Entwicklerversionen", "Zeige Werkzeugversionen", listOf(step("Versionen prüfen", "for tool in git gh curl python3 node npm clang cmake; do if command -v \"\$tool\" >/dev/null 2>&1; then \"\$tool\" --version 2>&1 | head -n 1; fi; done"))),
        DotTool("ubuntu", "Ubuntu installieren", "Installiere Ubuntu", listOf(step("Ubuntu einrichten", DotCommandPlanner.plan("Installiere Ubuntu")!!)), true)
    )

    fun resolve(input: String): List<DotStep>? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.any { it.isISOControl() }) return null
        if (raw.startsWith("shell:", true)) return null
        val parts = raw.split(Regex("(?i)\\s+(?:und danach|danach|anschließend|anschliessend)\\s+"))
        if (parts.size > 6) return null
        val result = mutableListOf<DotStep>()
        for (part in parts) {
            val text = part.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?')
            val exact = tools.firstOrNull { it.request.lowercase(Locale.ROOT) == text }
            val alias = when (text) {
                "installiere alles an werkzeugen", "installiere alle benötigten tools", "installiere alles nötige", "installiere tools", "richte die entwicklungsumgebung ein", "installiere entwicklungsumgebung", "installiere die werkzeuge" -> "dev"
                "systemdiagnose", "analysiere mein system", "prüfe termux", "prüfe die umgebung" -> "system"
                "aktualisiere alle pakete", "update pakete" -> "update"
                "repariere den curl fehler", "repariere den curl-fehler" -> "curl_repair"
                "installiere node", "installiere nodejs" -> "node"
                "installiere golang" -> "go"
                "installiere jdk", "installiere java jdk" -> "java"
                "installiere datenbankwerkzeuge" -> "database"
                "installiere git", "installiere gh" -> "git"
                "zeige systeminformationen" -> "system"
                "speicher prüfen", "prüfe den speicher" -> "disk"
                "zeige mir die dateien" -> "files"
                else -> null
            }
            val tool = exact ?: tools.firstOrNull { it.id == alias }
            if (tool != null) result.addAll(tool.steps)
            else if (parts.size == 1) return null
            else {
                val command = DotCommandPlanner.plan(part) ?: return null
                if (DotCommandPlanner.isInteractive(command) || command == "exit") return null
                result.add(step("Auftrag: " + part.take(80), command))
            }
        }
        return result.takeIf { it.isNotEmpty() && it.size <= 24 }
    }

    fun byIds(ids: List<String>): List<DotStep> {
        require(ids.isNotEmpty() && ids.size <= 5 && ids.distinct().size == ids.size)
        return ids.flatMap { id -> tools.firstOrNull { it.id == id }?.steps ?: error("Unbekanntes Werkzeug: $id") }
            .also { require(it.size <= 24) }
    }
}
