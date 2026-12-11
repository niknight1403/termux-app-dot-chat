package com.nexusforge.ide

/** Fixed local operations, never commands supplied by the model or the project. */
internal object DotLocalDevelopment {
    private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
    private fun script(value: String) = value.trimIndent().lineSequence().joinToString(" ") { it.trim() }

    fun localSummary(project: GitHubProject): String {
        val missing = "Lokal: kein regulärer DOT-Klon gefunden. GitHub-Stand ist davon getrennt."
        return runCatching {
            val name = requireNotNull(GitHubWorkspace.normalize(project.fullName))
            val home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR.canonicalFile
            val git = java.io.File(home, "dot-projects/$name/.git")
            if (!git.isDirectory || git.canonicalFile != git.absoluteFile) return missing
            fun readSmall(relative: String): String? {
                val file = java.io.File(git, relative)
                if (file.canonicalFile != file.absoluteFile || !file.isFile || file.length() !in 1..384) return null
                return file.inputStream().use { input ->
                    val bytes = ByteArray(385)
                    val read = input.read(bytes)
                    if (read !in 1..384 || input.read() != -1) null else String(bytes, 0, read, Charsets.UTF_8).trim()
                }
            }
            val head = readSmall("HEAD") ?: return "Lokal: HEAD nicht lesbar; kein lokaler Status bestätigt."
            val branch = head.removePrefix("ref: refs/heads/")
            val sha = Regex("[0-9a-f]{40}")
            if (sha.matches(branch)) "Lokal: losgelöster HEAD " + branch.take(12) + ". Arbeitsbaum nicht geprüft."
            else if (head.startsWith("ref: refs/heads/") &&
                branch.matches(Regex("[A-Za-z0-9][A-Za-z0-9._/-]{0,180}")) &&
                branch.split('/').none { it.isBlank() || it == "." || it == ".." }) {
                val localSha = readSmall("refs/heads/$branch")?.takeIf(sha::matches)?.take(12)
                "Lokal: Branch $branch" + (localSha?.let { ", Commit $it" } ?: ", Commit nicht bestätigt") +
                    ". Arbeitsbaum nicht geprüft."
            } else "Lokal: HEAD-Format nicht bestätigt."
        }.getOrDefault("Lokal: Lesestatus nicht bestätigt.")
    }

    fun steps(project: GitHubProject, normalizeReadme: Boolean): List<DotStep> {
        val name = requireNotNull(GitHubWorkspace.normalize(project.fullName)) { "Ungültiger Projektname." }
        val root = "\$HOME/dot-projects"
        val owner = "$root/" + name.substringBefore('/')
        val repo = "$root/$name"
        val base = quote(project.defaultBranch)
        val guard = script("""
            for path in "$root" "$owner" "$repo" "$repo/.git"; do
              [ -d "${'$'}path" ] && [ ! -L "${'$'}path" ] ||
                { printf '%s\n' 'Kein regulärer lokaler DOT-Klon. Öffne das Repository im GitHub-Tab.' >&2; exit 40; };
            done;
            cd "$repo" || exit 40;
            dotgit() { GIT_OPTIONAL_LOCKS=0 git --no-pager -c core.fsmonitor=false -c core.hooksPath=/dev/null -c submodule.recurse=false "${'$'}@"; };
            filterrc=0; dotgit config --get-regexp '^filter[.].*[.](clean|smudge|process)$' >/dev/null 2>&1 || filterrc=${'$'}?;
            [ "${'$'}filterrc" -eq 1 ] || { printf '%s\n' 'Git-Filter konfiguriert oder Konfiguration unlesbar. Lokaler DOT-Schritt gestoppt.' >&2; exit 40; };
            remote=$(dotgit config --local --get remote.origin.url) || exit 40;
            case "${'$'}remote" in
              'https://github.com/$name.git'|'https://github.com/$name'|'git@github.com:$name.git'|'git@github.com:$name') :;;
              *) printf '%s\n' 'Lokaler Klon gehört nicht zum gewählten Repository.' >&2; exit 40;;
            esac;
        """)
        fun local(title: String, command: String) = DotStep(title, "( $guard " + script(command) + " )")
        val plan = mutableListOf(
            local("Lokalen Branch, Commit und Änderungen erfassen", """
                printf '%s\n' 'Geprüft: lokaler Git-Stand, keine Remote-Abfrage.';
                dotgit status --short --branch && dotgit log -1 --format='%h %s';
            """),
            local("Arbeitsbaum und Index auf Diff-Fehler prüfen", """
                dotgit diff --no-ext-diff --no-textconv --check &&
                  dotgit diff --cached --no-ext-diff --no-textconv --check &&
                  printf '%s\n' 'Diff-Prüfung bestanden. Keine Projekt- oder Buildtests ausgeführt.';
            """)
        )
        if (normalizeReadme) plan.add(local("Sicheren Dokumentationsschritt prüfen und ggf. umsetzen", """
            changes=$(dotgit status --porcelain --untracked-files=all) || exit 41;
            [ -z "${'$'}changes" ] || { printf '%s\n' 'Arbeitsbaum nicht sauber; keine Dateien geändert.' >&2; exit 41; };
            branch=$(dotgit symbolic-ref --quiet --short HEAD) || exit 41;
            case "${'$'}branch" in $base|dot/review-*) :;;
              *) printf '%s\n' 'Nur der Basisbranch oder ein DOT-Arbeitsbranch ist erlaubt.' >&2; exit 41;; esac;
            if [ ! -f README.md ] || [ -L README.md ] || ! dotgit ls-files --error-unmatch -- README.md >/dev/null 2>&1; then
              printf '%s\n' 'Kein reguläres, versioniertes README.md. Nichts geändert.'; exit 0;
            fi;
            bytes=$(wc -c < README.md) || exit 42;
            if [ "${'$'}bytes" -eq 0 ] || [ "${'$'}bytes" -gt 262144 ]; then
              printf '%s\n' 'README leer oder zu groß. Nichts geändert.'; exit 0;
            fi;
            if ! LC_ALL=C grep -Iq . README.md; then
              printf '%s\n' 'README nicht als Text bestätigt. Nichts geändert.'; exit 0;
            fi;
            last=$(tail -c 1 README.md | od -An -tu1 | tr -d '[:space:]') || exit 42;
            case "${'$'}last" in
              10) printf '%s\n' 'README-Abschluss bereits korrekt. Nichts geändert.'; exit 0;;
              ''|*[!0-9]*|0) printf '%s\n' 'Dateiformat nicht sicher bestätigt. Nichts geändert.' >&2; exit 42;;
            esac;
            if [ "${'$'}branch" = $base ]; then
              dotgit switch --no-track -c "dot/review-readme-$(date +%Y%m%d-%H%M%S)" || exit 44;
            fi;
            [ -f README.md ] && [ ! -L README.md ] && [ "$(dotgit status --porcelain --untracked-files=all)" = '' ] || exit 41;
            printf '\n' >> README.md || exit 44;
            dotgit diff --no-ext-diff --no-textconv --check -- README.md &&
              dotgit diff --no-ext-diff --no-textconv --stat -- README.md &&
              printf '%s\n' 'README-Abschluss ergänzt. Nur lokal; kein Commit, Push oder Merge.';
        """))
        return plan
    }
}
