package com.nexusforge.ide

enum class ProjectOperation { LIST, OPEN, ANALYZE, CLONE, STATUS, UPDATE, WORKSPACE, ADVISE, DEVELOP }
data class DotProjectIntent(val operation: ProjectOperation, val name: String? = null, val task: String? = null) {
    companion object {
        fun parse(input: String): DotProjectIntent? {
            val text = DotNaturalChat.normalize(input)
            if (text.isEmpty() || text.any { it.isISOControl() }) return null
            val options = setOf(RegexOption.IGNORE_CASE)
            val parts = text.split(Regex("""(?:,?\s+und\s+|,\s*)""", options), limit = 2)
            if (parts.size == 2) {
                val project = parse(parts.first())
                if (project?.operation == ProjectOperation.OPEN) {
                    val followUp = parse(parts.last())
                    if (followUp?.operation in setOf(ProjectOperation.ADVISE, ProjectOperation.DEVELOP))
                        return followUp?.copy(name = project.name)
                }
            }
            if (Regex("""(?:(?:gib|gebe|zeige) mir )?(?:tipps?|tips|vorschläge|empfehlungen)\b.*""", options).matches(text))
                return DotProjectIntent(ProjectOperation.ADVISE)
            if (Regex("""(?:bitte )?(?:programmiere|implementiere|entwickle|erstelle|ergänze|füge|repariere|ändere|baue|integriere|verbessere)\s+.+""", options).matches(text))
                return DotProjectIntent(ProjectOperation.DEVELOP, task = text)
            if (Regex("(?:zeige|lade|liste)(?: mir)? (?:alle |meine )?(?:github[ -])?(?:projekte|repositories)", options).matches(text))
                return DotProjectIntent(ProjectOperation.LIST)
            val match = Regex("(lade|öffne|oeffne|analysiere|klone|aktualisiere|prüfe|pruefe) (?:jetzt |nun )?(?:mein(?:e|en)? |das |dieses |den )?(?:(?:github[ -])?(?:reposit(?:ory|ery|orium)|projekt)(?:[ -]projekt)?)(?: (.+))?", options).matchEntire(text)
                ?: return null
            val op = when (match.groupValues[1].lowercase(java.util.Locale.ROOT)) {
                "lade", "öffne", "oeffne" -> ProjectOperation.OPEN
                "analysiere" -> ProjectOperation.ANALYZE
                "klone" -> ProjectOperation.CLONE
                "aktualisiere" -> ProjectOperation.UPDATE
                else -> ProjectOperation.STATUS
            }
            val argument = match.groupValues[2].trim()
            val suffix = Regex("""\s+(?:zum\s+weiterentwickeln|zur\s+weiterentwicklung)$""", options)
            val workspace = op == ProjectOperation.OPEN && suffix.containsMatchIn(argument)
            val name = (if (workspace) argument.replace(suffix, "") else argument).takeIf { it.isNotBlank() }
            if (name != null && GitHubWorkspace.normalize(name) == null &&
                !name.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}"))) return null
            return DotProjectIntent(if (workspace) ProjectOperation.WORKSPACE else op, name)
        }
    }
}
