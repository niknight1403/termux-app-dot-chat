package com.nexusforge.ide

import java.util.Locale

data class DotStep(val title: String, val command: String)
data class DotTool(val id: String, val title: String, val request: String, val steps: List<DotStep>, val writes: Boolean = false)

enum class DotToolCategory(val title: String, private vararg val toolIds: String) {
    SYSTEM("System & Pakete", "system", "update", "curl_repair", "package_health", "environment",
        "disk", "processes", "packages", "versions", "memory"),
    FILES("Dateien & Suche", "files", "directory", "large_files", "project_files", "search", "archive", "editors"),
    DEVELOPMENT("Entwicklung & Git", "dev", "git", "git_status", "git_history", "git_diff", "python",
        "python_check", "python_venv", "node", "node_check", "node_build", "node_install",
        "native", "java", "rust", "go", "shell_tools", "shell_check"),
    SERVICES("Dienste & Medien", "media", "network", "network_check", "database", "docker_check", "llm_check"),
    LINUX("Linux", "ubuntu"),
    OTHER("Weitere Werkzeuge");

    companion object {
        fun forTool(id: String): DotToolCategory = values().firstOrNull { id in it.toolIds } ?: OTHER
    }
}

object DotToolCatalog {
    private fun step(title: String, command: String) = DotStep(title, command)
    private fun env(termux: String, linux: String): String =
        "if [ -x /usr/bin/apt-get ] && [ -r /etc/os-release ]; then $linux; " +
            "elif [ -x /data/data/com.termux/files/usr/bin/apt ] && [ \"$(id -u)\" != 0 ]; then $termux; " +
            "else printf '%s\\n' 'Unbekannte Umgebung' >&2; false; fi"
    // Keep locally edited configuration without blocking on dpkg's conffile prompt.
    private const val KEEP_CONFIG = "-o Dpkg::Options::=--force-confold"
    private fun unattended(command: String): String = "DEBIAN_FRONTEND=noninteractive $command"
    private fun packages(termux: String, linux: String) =
        step("Werkzeuge installieren", env(unattended("apt install -y $KEEP_CONFIG $termux"), unattended("/usr/bin/apt-get install -y $KEEP_CONFIG $linux")))
    private val refresh = step("Paketlisten aktualisieren", env("apt update", "/usr/bin/apt-get update"))
    private val upgrade = step("Bibliotheken und Pakete aktualisieren", env(unattended("apt full-upgrade -y $KEEP_CONFIG"), unattended("/usr/bin/apt-get upgrade -y $KEEP_CONFIG")))
    private fun install(id: String, title: String, request: String, termux: String, linux: String, verify: String) =
        DotTool(id, title, request, listOf(refresh, upgrade, packages(termux, linux), step("Installation verifizieren", verify)), true)

    // Install each distinct package once. Project commands are deliberately not part of this pack.
    private val allToolPacks = DotTool(
        "all_packs", "Alle Werkzeug-Packs installieren", "Installiere alle Werkzeuge",
        listOf(
            step("Paketlisten aktualisieren", env(
                "apt -o Acquire::Retries=3 update",
                "/usr/bin/apt-get -o Acquire::Retries=3 update")),
            step("Systempakete aktualisieren", env(
                "DEBIAN_FRONTEND=noninteractive apt -y -o Acquire::Retries=3 full-upgrade",
                "DEBIAN_FRONTEND=noninteractive /usr/bin/apt-get -y -o Acquire::Retries=3 upgrade")),
            step("Alle Entwickler-, Medien-, Netzwerk- und System-Packs installieren", env(
                "DEBIAN_FRONTEND=noninteractive apt -y -o Acquire::Retries=3 install git gh curl wget python python-pip nodejs clang make cmake pkg-config openssh zip unzip jq ripgrep proot-distro ffmpeg imagemagick dnsutils findutils openjdk-17 rust golang sqlite nano vim tar rsync file tree bash shellcheck tmux",
                "DEBIAN_FRONTEND=noninteractive /usr/bin/apt-get -y -o Acquire::Retries=3 install git gh curl wget python3 python3-pip python3-venv nodejs npm clang make cmake pkg-config openssh-client zip unzip jq ripgrep ffmpeg imagemagick dnsutils findutils openjdk-17-jdk rustc cargo golang-go sqlite3 nano vim tar rsync file tree bash shellcheck tmux")),
            step("Ubuntu installieren oder bestehende Installation prüfen", env(
                "if proot-distro login ubuntu -- /bin/true >/dev/null 2>&1; then printf '%s\\n' 'Ubuntu bereits vorhanden'; else proot-distro install ubuntu && proot-distro login ubuntu -- /bin/true; fi",
                "printf '%s\\n' 'Linux-Sitzung aktiv: Ubuntu-Installation nur in nativer Termux-Sitzung möglich'")),
            step("curl bei Bedarf reparieren", env(
                "curl --version || (DEBIAN_FRONTEND=noninteractive apt install -y --reinstall curl libcurl && curl --version)",
                "curl --version || (DEBIAN_FRONTEND=noninteractive /usr/bin/apt-get install -y --reinstall curl && curl --version)")),
            step("Werkzeuge und Paketverwaltung verifizieren",
                "missing=0; for tool in git gh curl wget python3 node npm clang make cmake pkg-config ssh zip unzip jq rg ffmpeg convert dig find java javac rustc cargo go sqlite3 nano vim tar rsync file tree bash shellcheck tmux; do if command -v \"\$tool\" >/dev/null 2>&1; then printf '%s: OK\\n' \"\$tool\"; else printf '%s: FEHLT\\n' \"\$tool\" >&2; missing=1; fi; done; test \"\$missing\" = 0 && python3 -m pip --version && node --version && java -version && apt-get check && audit=\"$(dpkg --audit)\" && if [ -n \"\$audit\" ]; then printf '%s\\n' \"\$audit\" >&2; false; else true; fi")
        ), true
    )

    val tools = listOf(
        allToolPacks,
        DotTool("system", "Systemdiagnose", "Prüfe das System", listOf(
            step("Umgebung erkennen", "uname -a; id; if [ -r /etc/os-release ]; then cat /etc/os-release; else printf '%s\\n' 'Termux / Android'; fi"),
            step("Speicher prüfen", "df -h"),
            step("Werkzeugbestand prüfen", "for tool in git gh curl python python3 node npm clang make cmake ssh jq rg ffmpeg; do if command -v \"\$tool\" >/dev/null 2>&1; then printf '%s: verfügbar\\n' \"\$tool\"; else printf '%s: fehlt\\n' \"\$tool\"; fi; done")
        )),
        DotTool("update", "Pakete aktualisieren", "Aktualisiere Pakete", listOf(refresh, upgrade), true),
        DotTool("curl_repair", "curl reparieren", "Repariere curl", listOf(refresh, upgrade,
            step("curl und Bibliotheken reparieren", env(unattended("apt install -y $KEEP_CONFIG --reinstall curl libcurl"), unattended("/usr/bin/apt-get install -y $KEEP_CONFIG --reinstall curl"))),
            step("curl prüfen", "curl --version")), true),
        install("dev", "Entwickler-Toolkit", "Installiere Entwickler-Toolkit", "git gh curl wget python nodejs clang make cmake pkg-config openssh zip unzip jq ripgrep proot-distro", "git gh curl wget python3 python3-pip nodejs npm clang make cmake pkg-config openssh-client zip unzip jq ripgrep", "git --version && curl --version && node --version && command -v gh && command -v make"),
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
        DotTool("memory", "Arbeitsspeicher prüfen", "Prüfe Arbeitsspeicher", listOf(step("RAM anzeigen", "if command -v free >/dev/null 2>&1; then free -h; else head -n 5 /proc/meminfo; fi"))),
        DotTool("directory", "Arbeitsordner anzeigen", "Wo bin ich", listOf(step("Arbeitsordner", "pwd"))),
        DotTool("git_status", "Git-Status und Branch", "Prüfe Git Status", listOf(step("Repository prüfen", "git status --short --branch"))),
        DotTool("git_history", "Git-Verlauf", "Zeige Git Verlauf", listOf(step("Letzte Commits", "git log -10 --oneline"))),
        DotTool("git_diff", "Git-Änderungen", "Zeige Git Änderungen", listOf(step("Änderungen", "git diff --stat && git diff --cached --stat"))),
        DotTool("node_check", "Node-Projekt prüfen", "Teste Node Projekt", listOf(step("Projekt und Runtime prüfen", "test -f package.json && node --version && npm --version"), step("Tests ausführen", "npm test")), true),
        DotTool("node_build", "Node-Projekt bauen", "Baue Node Projekt", listOf(step("Projekt prüfen", "test -f package.json"), step("Build", "npm run build")), true),
        DotTool("node_install", "Node-Abhängigkeiten installieren", "Installiere Node Abhängigkeiten", listOf(step("Lockfile prüfen", "test -f package.json && test -f package-lock.json"), step("Reproduzierbare Installation", "npm ci")), true),
        DotTool("python_check", "Python-Projekt prüfen", "Teste Python Projekt", listOf(step("Python prüfen", "python3 --version"), step("Unit-Tests", "python3 -m unittest discover -v")), true),
        DotTool("python_venv", "Python-Umgebung erstellen", "Erstelle Python Umgebung", listOf(step("Virtuelle Umgebung anlegen", "python3 -m venv .venv"), step("Interpreter prüfen", ".venv/bin/python --version")), true),
        DotTool("docker_check", "Docker-Verfügbarkeit", "Prüfe Docker", listOf(step("Docker und Compose prüfen", "command -v docker && docker --version && docker compose version"), step("Daemon erreichbar", "docker info --format '{{.ServerVersion}}'"))),
        DotTool("llm_check", "LiteLLM lokal prüfen", "Prüfe LiteLLM", listOf(step("Lokaler Proxy", "curl --fail --silent --show-error --max-time 10 http://127.0.0.1:4000/health/liveliness"))),
        DotTool("shell_check", "Shell-Skript prüfen", "Prüfe Shell Skript", listOf(step("Shellcheck prüfen", "shellcheck --version"))),
        DotTool("network_check", "Netzwerkverbindung prüfen", "Prüfe Internet", listOf(step("HTTPS-Verbindung zu GitHub", "curl --head --fail --silent --show-error --max-time 15 https://github.com/"))),
        DotTool("large_files", "Große Dateien im Arbeitsordner", "Finde große Dateien", listOf(step("Dateien über 100 MB", "find . -type f -size +100M -print"))),
        DotTool("project_files", "Projektdateien finden", "Finde Projektdateien", listOf(step("Projektmanifeste", "find . -maxdepth 4 -type f \\( -name package.json -o -name pyproject.toml -o -name build.gradle -o -name build.gradle.kts \\) -not -path '*/node_modules/*' -not -path '*/.git/*'"))),
        DotTool("ubuntu", "Ubuntu installieren", "Installiere Ubuntu", listOf(step("Ubuntu einrichten", DotCommandPlanner.plan("Installiere Ubuntu")!!)), true)
    )

    fun resolve(input: String): List<DotStep>? {
        val original = input.trim()
        val raw = DotNaturalChat.normalize(original)
        if (original.any { it.isISOControl() } || raw.isEmpty()) return null
        if (raw.startsWith("shell:", true)) return null
        val parts = raw.split(Regex("(?i)\\s+(?:und danach|danach|anschließend|anschliessend)\\s+"))
        if (parts.size > 6) return null
        val result = mutableListOf<DotStep>()
        for (part in parts) {
            val text = DotNaturalChat.normalize(part).lowercase(Locale.ROOT).trimEnd('.', '!', '?')
            val exact = tools.firstOrNull { it.request.lowercase(Locale.ROOT) == text }
            val alias = when (text) {
                "installiere alles an werkzeugen", "installiere alle benötigten tools", "installiere alles nötige", "installiere tools", "richte die entwicklungsumgebung ein", "installiere entwicklungsumgebung", "installiere die werkzeuge", "installiere autonom alle packs tools werkzeuge features", "installiere alle packs", "installiere alle werkzeuggruppen", "installiere alle tools", "installiere alles" -> "all_packs"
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
            val tool = exact ?: tools.firstOrNull { it.id == (alias ?: DotNaturalChat.toolId(text)) }
            if (tool != null) result.addAll(tool.steps)
            else if (DotNaturalChat.command(part) != null) result.add(step("Chat-Befehl", DotNaturalChat.command(part)!!))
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
