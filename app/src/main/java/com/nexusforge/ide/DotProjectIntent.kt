package com.nexusforge.ide

enum class ProjectOperation { LIST, OPEN, ANALYZE, CLONE, STATUS, UPDATE }
data class DotProjectIntent(val operation: ProjectOperation, val name: String? = null) {
    companion object {
        fun parse(input: String): DotProjectIntent? {
            val text = input.trim().trimEnd('.', '!', '?')
            if (text.isEmpty() || text.any { it.isISOControl() }) return null
            val options = setOf(RegexOption.IGNORE_CASE)
            if (Regex("(?:zeige|lade|liste)(?: mir)? (?:alle |meine )?(?:github[ -])?(?:projekte|repositories)", options).matches(text))
                return DotProjectIntent(ProjectOperation.LIST)
            val match = Regex("(lade|öffne|oeffne|analysiere|klone|aktualisiere|prüfe|pruefe) (?:mein(?:e|en)? |das |dieses |den )?(?:(?:github[ -])?(?:reposit(?:ory|ery|orium)|projekt)(?:[ -]projekt)?)(?: (.+))?", options).matchEntire(text)
                ?: return null
            val op = when (match.groupValues[1].lowercase(java.util.Locale.ROOT)) {
                "lade", "öffne", "oeffne" -> ProjectOperation.OPEN
                "analysiere" -> ProjectOperation.ANALYZE
                "klone" -> ProjectOperation.CLONE
                "aktualisiere" -> ProjectOperation.UPDATE
                else -> ProjectOperation.STATUS
            }
            val name = match.groupValues[2].trim().takeIf { it.isNotBlank() }
            if (name != null && GitHubWorkspace.normalize(name) == null &&
                !name.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}"))) return null
            return DotProjectIntent(op, name)
        }
    }
}
