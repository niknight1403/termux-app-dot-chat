package com.nexusforge.ide

import java.util.Locale

/** Conservative offline translation: never treat unrecognized prose as shell code. */
object DotNaturalChat {
    fun normalize(input: String): String {
        var text = input.trim().trimEnd('.', '!', '?')
        repeat(3) {
            text = text.replace(Regex("(?i)^(?:bitte\\s+|kannst du(?: mir)?\\s+|könntest du(?: mir)?\\s+|ich möchte,? dass du\\s+)"), "")
                .replace(Regex("(?i)\\s+bitte$"), "").trim()
        }
        return text
    }

    private val aliases = mapOf(
        "system" to listOf("prüfe mein system","wie ist der systemstatus","überprüfe mein termux","checke mein system"),
        "files" to listOf("welche dateien sind hier","was ist in diesem ordner","liste die dateien auf","zeige mir alle dateien","zeig mir die dateien","die dateien anzeigen","alle dateien anzeigen"),
        "directory" to listOf("in welchem ordner bin ich","zeige den aktuellen pfad","welches verzeichnis ist aktiv","zeige mir meinen aktuellen ordner","den aktuellen pfad zeigen","zeigen den aktuellen pfad"),
        "disk" to listOf("wie viel speicher ist frei","wie viel speicherplatz habe ich","zeige freien speicherplatz"),
        "memory" to listOf("wie viel ram habe ich","zeige ram","wie viel arbeitsspeicher ist frei"),
        "processes" to listOf("welche prozesse laufen","was läuft gerade","liste laufende prozesse auf"),
        "versions" to listOf("welche werkzeuge sind installiert","zeige mir die versionen","prüfe die versionen"),
        "packages" to listOf("welche pakete sind installiert","liste installierte pakete auf"),
        "git_status" to listOf("wie ist der git status","auf welchem branch bin ich","zeige git status","prüfe git-status"),
        "git_history" to listOf("zeige die letzten commits","zeige mir den git verlauf","was wurde zuletzt committed"),
        "git_diff" to listOf("welche änderungen gibt es","zeige die git änderungen","zeige den git diff"),
        "node_check" to listOf("führe die npm tests aus","teste das node projekt","starte npm test","führe npm test aus"),
        "node_build" to listOf("baue das node projekt","starte den npm build","führe npm run build aus"),
        "node_install" to listOf("installiere die node abhängigkeiten","installiere npm abhängigkeiten","installiere die npm abhängigkeiten"),
        "python_check" to listOf("führe die python tests aus","teste das python projekt"),
        "python_venv" to listOf("erstelle eine virtuelle python umgebung","erstelle eine python venv"),
        "docker_check" to listOf("ist docker installiert","funktioniert docker","prüfe docker compose","läuft docker"),
        "llm_check" to listOf("läuft litellm","prüfe das litellm gateway","teste das lokale llm gateway"),
        "network_check" to listOf("funktioniert das internet","prüfe die internetverbindung","teste die verbindung zu github"),
        "project_files" to listOf("finde die package.json","suche nach projektdateien","wo ist meine package.json","finde meine projektdateien"),
        "large_files" to listOf("welche dateien sind größer als 100 mb","suche große dateien")
    )

    fun toolId(text: String): String? {
        val normalized = normalize(text).lowercase(Locale.ROOT)
        return aliases.entries.firstOrNull { normalized in it.value }?.key
    }

    // Only simple literal paths, no globbing, shell metacharacters, traversal or options.
    private val pathPattern = Regex("(?:/|~/)?[A-Za-z0-9_][A-Za-z0-9_. /-]{0,150}")
    private fun safePath(value: String): String? {
        val p = value.trim().removeSurrounding("\"")
        if (!pathPattern.matches(p) || p.split('/').any { it == ".." || it == "." || it.startsWith("-") }) return null
        return if (p.startsWith("~/")) "\"\$HOME\"/" + "'" + p.removePrefix("~/") + "'" else "'" + p + "'"
    }

    fun command(input: String): String? {
        if (input.any { it.isISOControl() }) return null
        val text = normalize(input)
        val match = Regex("(?i)(?:wechsle (?:in den |zum |in )?(?:ordner |verzeichnis )?|gehe (?:in den |in )?(?:ordner |verzeichnis )?)(.+)").matchEntire(text)
        if (match != null) return safePath(match.groupValues[1])?.let { "cd -- $it && pwd" }
        val listing = Regex("(?i)(?:zeige (?:mir )?(?:die )?dateien (?:in|im) (?:ordner |verzeichnis )?|liste (?:den )?ordner )(.+)").matchEntire(text)
        if (listing != null) return safePath(listing.groupValues[1])?.let { "ls -la -- $it" }
        val make = Regex("(?i)erstelle (?:einen |den )?ordner (.+)").matchEntire(text)
        if (make != null) return safePath(make.groupValues[1])?.let { "mkdir -p -- $it" }
        return null
    }
}
