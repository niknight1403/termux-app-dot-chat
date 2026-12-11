package com.nexusforge.ide

import java.util.Locale

enum class ProjectOperation { LIST, OPEN, ANALYZE, CLONE, STATUS, UPDATE, DRAFT, HISTORY, AUDIT, REPAIR, LOCAL_STATUS, ADVISE, INTEGRATIONS, AUTOPLAN, EXPLAIN }

data class DotProjectIntent(val operation: ProjectOperation, val name: String? = null, val task: String? = null) {
    companion object {
        private const val FILLER = "(?:(?:bitte|jetzt|nun) +){0,3}"
        private const val PROJECT = "(?:(?:mein(?:e|en)?|das|dieses|den) +)?" +
            "(?:github[ -]+)?(?:reposit(?:ory|ery|orium)(?:[ -]+projekt)?|projekt)"
        private val listRequest = Regex(
            "${FILLER}(?:zeige|lade|liste) +$FILLER(?:mir +)?$FILLER(?:alle +|meine +)?" +
                "(?:github[ -]+)?(?:projekte|repositories)",
            RegexOption.IGNORE_CASE
        )
        private val localStatusRequest = Regex(
            "${FILLER}(?:prüfe|pruefe|zeige) +${FILLER}(?:mir +)?(?:(?:den|meinen) +)?(?:lokalen +)?git[ -]+status",
            RegexOption.IGNORE_CASE
        )
        private val auditRequest = Regex(
            "${FILLER}(?:(?:suche|such|prüfe|pruefe) +(?:bitte +)?(?:nach +|auf +)?(?:fehlern?|bugs?|problemen?)|(?:prüfe|pruefe|untersuche|analysiere) +(?:das |mein |dieses )?projekt +(?:auf|nach) +(?:fehlern?|bugs?|problemen?))",
            RegexOption.IGNORE_CASE
        )
        private val repairRequest = Regex(
            "(?:beheb(?:e)?|reparier(?:e)?|lö(?:s|ß)e|loese|fixe) +(?!keine\\b)(?:(?:bitte|autonom|automatisch|selbstständig|selbststaendig) +){0,3}(?:(?:alle|die|den|dieses|diesen) +)?(?:fehler|bugs|probleme?|sie|es|das|sie alle)(?: +(?:autonom|automatisch|selbstständig|selbststaendig|bitte)){0,3}",
            RegexOption.IGNORE_CASE
        )
        private val historyRequest = Regex(
            "${FILLER}(?:zeige|lade) +${FILLER}(?:mir +)?(?:(?:den|meinen) +)?(?:git(?:hub)?[ -]+)?(?:verlauf|commit[ -]+verlauf|commits)" +
                "(?: +(?:von|für|fuer) +(.+))?",
            RegexOption.IGNORE_CASE
        )
        private val projectRequest = Regex(
            "${FILLER}(lade|öffne|oeffne|analysiere|klone|aktualisiere|prüfe|pruefe) +$FILLER" +
                PROJECT +
                "(?: +(.+))?",
            RegexOption.IGNORE_CASE
        )
        private val politeOpenRequest = Regex(
            "(?:kannst|könntest|koenntest) +du +(?:mir +)?$FILLER" +
                PROJECT +
                " +(.+) +(?:laden|öffnen|oeffnen)",
            RegexOption.IGNORE_CASE
        )
        private val openPurpose = Regex(
            " +(?:zum +weiterentwickeln|zur +weiterentwicklung|um +es +weiterzuentwickeln|bitte)$",
            RegexOption.IGNORE_CASE
        )
        private val followUp = Regex("(?i)(?:,? +und +|, +)")
        private val advice = Regex("(?i)(?:gib|gebe|zeige) +mir +(tipps?|tips|vorschläge|empfehlungen)(?: +[^;|&]+)?")
        // A conversational action is a closed intent, not permission to run arbitrary prose.
        private val adviceRequest = Regex(
            "(?:was w(?:ü|ue)rdest du(?: mir)?(?: f(?:ü|ue)r (?:das|dieses|mein) projekt)? empfehlen|was empfiehlst du(?: mir)?|" +
                "was w(?:ü|ue)rdest du(?: hier| im projekt)? als n(?:ä|ae)chstes (?:machen|tun|angehen)(?: im projekt)?|" +
                "was (?:sind|w(?:ä|ae)ren) (?:die )?n(?:ä|ae)chste(?:n)? schritte(?: (?:f(?:ü|ue)r (?:das|dieses|mein) projekt|im projekt))?|" +
                "was ist der n(?:ä|ae)chste schritt(?: im projekt)?|was soll ich als n(?:ä|ae)chstes tun|" +
                "wie geht es (?:mit (?:dem|meinem) projekt )?weiter|was fehlt noch(?: im projekt)?|" +
                "(?:was|wie) ist der aktuelle (?:projektstand|stand (?:des projekts?|im projekt))|" +
                "(?:zeig(?:e)?|ermittle|erfasse|pr(?:ü|ue)fe) (?:mir )?(?:automatisch )?(?:den )?(?:aktuellen )?" +
                "(?:projektstand|stand (?:des projekts?|im projekt)|n(?:ä|ae)chste schritte|entwicklungsvorschl(?:ä|ae)ge))",
            RegexOption.IGNORE_CASE
        )
        private val integrationsRequest = Regex(
            "(?:welche integrationen (?:empfiehlst du(?: mir)?|sind (?:hier |im projekt )?sinnvoll|passen (?:zu (?:dem|diesem|meinem) projekt|hier))|" +
                "(?:gib|gebe|zeig(?:e)?|nenne) (?:mir )?(?:sinnvolle )?(?:integrationsvorschl(?:ä|ae)ge|" +
                "(?:vorschl(?:ä|ae)ge|empfehlungen) f(?:ü|ue)r integrationen)(?: (?:im projekt|f(?:ü|ue)r (?:das|dieses|mein) projekt))?|" +
                "was (?:kann|sollte) ich (?:hier |im projekt )?(?:integrieren|intigrieren))",
            RegexOption.IGNORE_CASE
        )
        private val autoplanRequest = Regex(
            "(?:(?:mach(?:e)?|arbeite) (?:jetzt )?(?:autonom|selbstst(?:ä|ae)ndig|automatisch) weiter|" +
                "entwickle (?:das|dieses|mein) projekt (?:jetzt )?(?:voll(?:st(?:ä|ae)ndig)? )?" +
                "(?:autonom|selbstst(?:ä|ae)ndig|automatisch) weiter|" +
                "starte (?:die )?(?:autonome|automatische) (?:projektentwicklung|weiterentwicklung|entwicklung)|" +
                "(?:autonome|automatische) (?:projektentwicklung|weiterentwicklung|entwicklung) starten)",
            RegexOption.IGNORE_CASE
        )
        private val explainRequest = Regex(
            "(?:was (?:machst|tust|pr(?:ü|ue)fst) du (?:gerade|jetzt)|woran arbeitest du(?: gerade)?|" +
                "(?:zeig(?:e)?|erkl(?:ä|ae)re) (?:mir )?(?:deinen|den) (?:aktuellen )?" +
                "(?:fortschritt|arbeitsstand|workflow|letzten schritt)|(?:deinen|den) (?:aktuellen )?" +
                "(?:fortschritt|arbeitsstand|workflow|letzten schritt) (?:zeigen|erkl(?:ä|ae)ren)|was hast du (?:gerade |bereits )?(?:gemacht|gepr(?:ü|ue)ft))",
            RegexOption.IGNORE_CASE
        )

        private fun conversationOperation(text: String): ProjectOperation? = when {
            adviceRequest.matches(text) -> ProjectOperation.ADVISE
            integrationsRequest.matches(text) -> ProjectOperation.INTEGRATIONS
            autoplanRequest.matches(text) -> ProjectOperation.AUTOPLAN
            explainRequest.matches(text) -> ProjectOperation.EXPLAIN
            else -> null
        }

        private val draftRequest = Regex("(?i)(?:programmiere|implementiere|ergänze|füge +hinzu|verbessere|repariere) +[^;|&]+")
        private val shortName = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}")

        fun parse(input: String): DotProjectIntent? {
            if (input.length > 512 || input.any { it.isISOControl() }) return null
            val text = DotNaturalChat.normalize(input)
            if (text.isEmpty()) return null
            conversationOperation(text.replace(Regex(" +"), " "))?.let { return DotProjectIntent(it) }
            if (listRequest.matches(text)) return DotProjectIntent(ProjectOperation.LIST)
            historyRequest.matchEntire(text)?.let { match ->
                val candidate = match.groupValues[1]
                if (candidate.isEmpty()) return DotProjectIntent(ProjectOperation.HISTORY)
                val name = candidate.takeIf(shortName::matches) ?: GitHubWorkspace.normalize(candidate) ?: return null
                return DotProjectIntent(ProjectOperation.HISTORY, name)
            }
            if (localStatusRequest.matches(text)) return DotProjectIntent(ProjectOperation.LOCAL_STATUS)
            if (auditRequest.matches(text)) return DotProjectIntent(ProjectOperation.AUDIT)
            if (repairRequest.matches(text)) return DotProjectIntent(ProjectOperation.REPAIR, task = input.trim())
            val parts = text.split(followUp, limit = 2)
            if (parts.size == 2 && auditRequest.matches(parts[0]) && repairRequest.matches(parts[1])) {
                return DotProjectIntent(ProjectOperation.REPAIR, task = input.trim())
            }
            if (parts.size == 2) {
                val repo = parse(parts[0])
                val detail = parts[1].trim()
                if (repo?.operation == ProjectOperation.OPEN && repo.name != null) {
                    if (advice.matches(detail)) return DotProjectIntent(ProjectOperation.ANALYZE, repo.name)
                    val conversational = conversationOperation(detail)
                    if (conversational != null && conversational != ProjectOperation.EXPLAIN) {
                        return DotProjectIntent(conversational, repo.name)
                    }
                    if (draftRequest.matches(detail)) return DotProjectIntent(ProjectOperation.DRAFT, repo.name, detail)
                }
                return null
            }
            val matched = projectRequest.matchEntire(text)
            val politeOpen = if (matched == null) {
                politeOpenRequest.matchEntire(input.trim().trimEnd('.', '!', '?').trimEnd())
            } else null
            val rawName = (matched?.groupValues?.get(2) ?: politeOpen?.groupValues?.get(1) ?: return null).trim()
            val op = when ((matched?.groupValues?.get(1) ?: "lade").lowercase(Locale.ROOT)) {
                "lade", "öffne", "oeffne" -> ProjectOperation.OPEN
                "analysiere" -> ProjectOperation.ANALYZE
                "klone" -> ProjectOperation.CLONE
                "aktualisiere" -> ProjectOperation.UPDATE
                else -> ProjectOperation.STATUS
            }
            if (rawName.isEmpty()) return DotProjectIntent(op)
            // A purpose clause never changes OPEN to CLONE or grants permission to run shell.
            val candidate = if (op == ProjectOperation.OPEN || op == ProjectOperation.CLONE) {
                rawName.replace(openPurpose, "").trimEnd(' ')
            } else rawName
            val name = candidate.takeIf(shortName::matches) ?: GitHubWorkspace.normalize(candidate) ?: return null
            return DotProjectIntent(op, name)
        }
    }
}
