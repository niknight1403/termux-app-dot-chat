package com.nexusforge.ide

object PatchGuard {
    fun safePath(path: String): Boolean =
        path.length in 1..220 && path.matches(Regex("[A-Za-z0-9_./-]+")) &&
            path.split('/').all { it.isNotEmpty() && it != "." && it != ".." && !it.startsWith(".git") } &&
            GitHubWorkspace.reviewable(path)

    fun validate(review: SourceReview, raw: String): String {
        val patch = raw.trimEnd('\n', '\r') + "\n"
        require(patch.length <= 4500 && patch.startsWith("diff --git ") &&
            patch.none { it.isISOControl() && it != '\n' && it != '\t' }) { "Kein gültiger kleiner Text-Patch." }
        require(SecretRedactor.redact(patch) == patch && !patch.contains("[REDACTED")) { "Patch enthält möglicherweise sensible oder redigierte Daten." }
        val allowed = review.files.filter { !it.truncated && safePath(it.path) }.map { it.path }.toSet()
        val seen = mutableSetOf<String>()
        val lines = patch.lines()
        var i = 0
        while (i < lines.lastIndex) {
            val header = Regex("diff --git a/([^ ]+) b/([^ ]+)").matchEntire(lines[i++])
                ?: error("Ungültiger Diff-Header.")
            val path = header.groupValues[1]
            require(path == header.groupValues[2] && path in allowed && seen.add(path)) { "Nicht freigegebener oder doppelter Dateipfad." }
            if (i < lines.lastIndex && lines[i].matches(Regex("index [0-9a-f]+\\.\\.[0-9a-f]+( 100(644|755))?"))) i++
            require(i + 1 < lines.lastIndex && lines[i++] == "--- a/$path" && lines[i++] == "+++ b/$path") { "Nur Änderungen vorhandener Dateien sind erlaubt." }
            var hunks = 0
            while (i < lines.lastIndex && !lines[i].startsWith("diff --git ")) {
                val h = Regex("@@ -[0-9]+(?:,([0-9]+))? \\+[0-9]+(?:,([0-9]+))? @@.*").matchEntire(lines[i++])
                    ?: error("Ungültiger Hunk.")
                var old = h.groupValues[1].ifEmpty { "1" }.toInt()
                var new = h.groupValues[2].ifEmpty { "1" }.toInt()
                require(old in 0..4500 && new in 0..4500)
                while (old > 0 || new > 0) {
                    require(i < lines.lastIndex) { "Unvollständiger Hunk." }
                    when (lines[i++].firstOrNull()) {
                        ' ' -> { old--; new-- }
                        '-' -> old--
                        '+' -> new--
                        else -> error("Ungültige Hunk-Zeile.")
                    }
                    require(old >= 0 && new >= 0)
                    if (i < lines.lastIndex && lines[i] == "\\ No newline at end of file") i++
                }
                hunks++
            }
            require(hunks > 0)
        }
        require(seen.isNotEmpty())
        return patch
    }
}
