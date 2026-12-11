package com.nexusforge.ide

import java.util.Locale

/** Advisory evidence only: no files, CI jobs or integrations are changed. */
internal object ProjectCockpit {
    data class Run(val workflowId: Long, val id: Long, val name: String, val head: String, val status: String, val conclusion: String)

    private fun clean(value: String, max: Int): String =
        SecretRedactor.redact(value.take(max * 4)).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(max)

    private fun state(run: Run): String {
        if (run.status != "completed") return when (run.status) {
            "in_progress" -> "läuft"
            "queued", "requested", "pending", "waiting" -> "wartet"
            else -> "Zustand unbekannt"
        }
        return when (run.conclusion) {
            "success" -> "bestanden"
            "failure", "startup_failure" -> "fehlgeschlagen"
            "cancelled" -> "abgebrochen"
            "timed_out" -> "Zeitlimit"
            "skipped" -> "übersprungen"
            "neutral" -> "neutral"
            "action_required" -> "Aktion erforderlich"
            "stale" -> "veraltet"
            else -> "Ergebnis unbekannt"
        }
    }

    fun render(
        project: GitHubProject,
        sha: String,
        paths: List<String>,
        treeLimited: Boolean,
        runs: List<Run>?,
        integrationsOnly: Boolean
    ): String {
        val filenames = paths.map { it.lowercase(Locale.ROOT) }
        fun has(vararg names: String) = filenames.any { path ->
            names.any { path == it || path.endsWith("/" + it) }
        }
        val hasNode = has("package.json")
        val nodeLock = has("package-lock.json", "pnpm-lock.yaml", "yarn.lock", "bun.lock", "bun.lockb")
        val hasPython = has("pyproject.toml", "requirements.txt", "setup.py")
        val hasGradle = has("build.gradle", "build.gradle.kts")
        val hasGradlew = has("gradlew")
        val hasGo = has("go.mod")
        val hasRust = has("cargo.toml")
        val hasActions = filenames.any { it.startsWith(".github/workflows/") && (it.endsWith(".yaml") || it.endsWith(".yml")) }
        val hasTestPaths = filenames.any {
            it.startsWith("test/") || it.startsWith("tests/") || it.contains("/test/") || it.contains("/tests/") ||
                it.contains("/androidtest/") || it.endsWith("_test.go") || it.endsWith("_test.py") ||
                it.substringAfterLast('/').startsWith("test_") || it.contains(".test.") || it.contains(".spec.")
        }
        val stack = listOfNotNull(
            if (hasNode) "Node (package.json" + (if (nodeLock) ", Lockdatei vorhanden)" else ")") else null,
            if (hasPython) "Python (Paketmanifest)" else null,
            if (hasGradle) "Gradle" + (if (hasGradlew) " (Wrapper vorhanden)" else "") else null,
            if (hasGo) "Go (go.mod)" else null,
            if (hasRust) "Rust (Cargo.toml)" else null
        )

        val exact = runs.orEmpty().filter { it.head == sha && it.id > 0 }
            .sortedByDescending { it.id }
            .distinctBy { if (it.workflowId > 0) it.workflowId else -it.id }
        val failed = exact.firstOrNull {
            it.status == "completed" && it.conclusion in setOf("failure", "startup_failure", "timed_out", "action_required")
        }
        val pending = exact.firstOrNull { it.status in setOf("in_progress", "queued", "requested", "pending", "waiting") }
        val next = mutableListOf<String>()
        when {
            failed != null -> next += "Lauf ${failed.id} öffnen und zuerst den fehlgeschlagenen Schritt isoliert reproduzieren (Grund: aktueller Commit nicht durch diesen Lauf bestätigt)."
            pending != null -> next += "Lauf ${pending.id} abwarten und dann das Ergebnis lesen (Grund: aktuelle Prüfung noch nicht fertig)."
            exact.isEmpty() -> next += "CI-Zugriff und Lauf für genau diesen Commit prüfen (Grund: kein bestätigter CI-Nachweis)."
            exact.any { it.status != "completed" || it.conclusion != "success" } ->
                next += "Nicht bestätigte Workflow-Ergebnisse prüfen, bevor der Commit freigegeben wird (Grund: mindestens ein Status ist nicht erfolgreich abgeschlossen)."
            else -> next += "Vor einer Freigabe den wichtigsten Projektablauf lokal prüfen (Grund: erfolgreiche sichtbare Actions-Läufe sind kein vollständiger Funktionstest)."
        }
        if (treeLimited) next += "Struktur im lokalen Klon vervollständigen (Grund: begrenzter GitHub-Dateibaum)."
        else if (!hasTestPaths) next += "Einen Test für den wichtigsten Nutzerablauf ergänzen (Grund: keine Testpfade erkannt; vorhandene Skripte wurden nicht gelesen)."
        else next += "Vorhandene Tests im vertrauenswürdigen lokalen Arbeitsbranch ausführen (Grund: Testpfade erkannt, aber nicht ausgeführt)."
        next += "Diff und Prüfergebnisse ansehen; erst danach über Push oder Merge entscheiden."

        val integrations = mutableListOf<String>()
        if (hasActions) integrations += "GitHub Actions wiederverwenden: vorhandene Workflow-Dateien prüfen, statt einen zweiten CI-Dienst anzubinden."
        else if (!treeLimited) integrations += "GitHub Actions für die vorhandenen Projektprüfungen erwägen: im vollständigen Dateibaum wurden keine Workflow-Dateien gefunden."
        if (hasNode && !nodeLock && !treeLimited) integrations += "Zum Node-Paketmanager passende Lockdatei festlegen: package.json erkannt, keine bekannte Lockdatei gefunden."
        if (hasGradle) integrations += if (hasGradlew)
            "Gradle-Wrapper für Build und Tests wiederverwenden; einen Geräte-/Emulator-Check erst nach Bestätigung eines Android-Moduls ergänzen."
        else if (!treeLimited) "Gradle-Wrapper für reproduzierbare Builds erwägen: Gradle-Dateien erkannt, kein Wrapper gefunden."
        else "Vor einer Gradle-Integration die Wrapper-Konfiguration im vollständigen lokalen Klon prüfen."
        if (hasPython) integrations += "Vorhandenen Python-Test-Runner prüfen und in CI übernehmen; Paketmanifest erkannt, Inhalt nicht gelesen."
        if (hasGo) integrations += "Vorhandene Go-Tests in CI einbinden, wenn der lokale Testablauf bestätigt ist."
        if (hasRust) integrations += "Vorhandene Cargo-Checks in CI übernehmen, nachdem die lokale Toolchain bestätigt ist."
        if (integrations.isEmpty()) integrations += "Noch keine verlässliche Integrationswahl. Zuerst Paket- und Workflow-Konfiguration prüfen."

        return buildString {
            appendLine((if (integrationsOnly) "Integrationsvorschläge: " else "Projektstand: ") + project.fullName)
            appendLine("GitHub-Standardbranch: ${clean(project.defaultBranch, 100)} · Commit: $sha")
            appendLine(if (integrationsOnly) "Basis: GitHub-Branch und Dateipfade. Keine CI-Ergebnisse, kein Code und keine Tests geprüft."
                else "Basis: GitHub-Branch, Dateipfade und sichtbare CI-Metadaten. Kein lokaler Arbeitsbaum, kein Code und keine Tests geprüft.")
            if (treeLimited) appendLine("Dateibaum begrenzt; fehlende Integrationen daraus nicht ableitbar.")
            if (!integrationsOnly) {
                appendLine("Erkannte Prüfwerkzeuge: " + stack.joinToString(" · ").ifBlank { "keine anhand der Dateipfade bestätigt" })
                appendLine("Testpfade: " + if (hasTestPaths) "erkannt (nicht ausgeführt)" else "nicht erkannt (kein Nachweis, dass Tests fehlen)")
                appendLine("GitHub Actions für genau diesen Commit:")
                if (runs == null) appendLine("• Nicht bestätigt: Netzwerk oder Leseberechtigung für Actions prüfen.")
                else if (exact.isEmpty()) appendLine("• Keine sichtbaren Läufe für diesen Commit. CI nicht bestätigt.")
                else exact.take(5).forEach {
                    appendLine("• ${clean(it.name, 65).ifBlank { "Workflow" }}: ${state(it)} · Lauf ${it.id}")
                }
                appendLine("Nächste Schritte (nach Priorität)")
                next.forEachIndexed { index, value -> appendLine("${index + 1}. $value") }
            }
            appendLine("Integrationsvorschläge (nicht ausgeführt)")
            integrations.take(5).forEach { appendLine("• $it") }
            append("Keine Dateien geändert, keine Integration eingerichtet.")
        }
    }
}
