package com.nexusforge.ide

import java.util.Locale

enum class ProjectOperation { LIST, OPEN, ANALYZE, CLONE, STATUS, UPDATE }

data class DotProjectIntent(val operation: ProjectOperation, val name: String? = null) {
    companion object {
        private const val FILLER = "(?:(?:bitte|jetzt|nun) +){0,3}"
        private const val PROJECT = "(?:(?:mein(?:e|en)?|das|dieses|den) +)?" +
            "(?:github[ -]+)?(?:reposit(?:ory|ery|orium)(?:[ -]+projekt)?|projekt)"
        private val listRequest = Regex(
            "${FILLER}(?:zeige|lade|liste) +$FILLER(?:mir +)?$FILLER(?:alle +|meine +)?" +
                "(?:github[ -]+)?(?:projekte|repositories)",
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
        private val shortName = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}")

        fun parse(input: String): DotProjectIntent? {
            if (input.length > 512 || input.any { it.isISOControl() }) return null
            val text = DotNaturalChat.normalize(input)
            if (text.isEmpty()) return null
            if (listRequest.matches(text)) return DotProjectIntent(ProjectOperation.LIST)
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
