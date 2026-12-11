package com.nexusforge.ide

import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.ByteArrayOutputStream

data class GitHubProject(val fullName: String, val privateRepo: Boolean, val defaultBranch: String, val language: String, val updatedAt: String, val description: String)

object GitHubWorkspace {
    fun normalize(input: String): String? {
        val value = input.trim().removePrefix("https://github.com/").trimEnd('/').removeSuffix(".git")
        return value.takeIf {
            it.matches(Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}")) &&
                it.substringAfter('/') !in setOf(".", "..")
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun get(path: String, token: String): String {
        if (token == GitHubCliRead.MODE) return GitHubCliRead.get(path)
        val connection = URL("https://api.github.com" + path).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15000
        connection.readTimeout = 25000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "Quantum-Nexus-Android")
        if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer " + token)
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException(when(status) {
                401 -> "GitHub-Anmeldung fehlgeschlagen (401)."
                403, 429 -> "GitHub-Zugriff oder API-Limit (HTTP $status)."
                404 -> "Repository oder Ressource nicht gefunden; bei privaten Projekten Berechtigungen prüfen."
                else -> "GitHub HTTP $status"
            })
            return connection.inputStream.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= 8 * 1024 * 1024) { "GitHub-Antwort zu groß." }
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
        } catch (_: java.net.ConnectException) {
            error("Verbindung zu api.github.com:443 fehlgeschlagen. Internet oder VPN/Proxy prüfen und erneut versuchen.")
        } catch (_: java.net.SocketTimeoutException) {
            error("GitHub hat nicht rechtzeitig geantwortet. Verbindung prüfen und erneut versuchen.")
        } catch (_: java.net.UnknownHostException) {
            error("api.github.com konnte nicht aufgelöst werden. Internet und DNS prüfen.")
        } finally { connection.disconnect() }
    }

    private fun project(json: JSONObject): GitHubProject {
        val name = normalize(json.getString("full_name")) ?: error("Ungültiger Repository-Name")
        return GitHubProject(name, json.optBoolean("private"), json.optString("default_branch", "main"), json.optString("language", "Unbekannt"), json.optString("updated_at"), json.optString("description", ""))
    }

    fun list(token: String): List<GitHubProject> {
        require(token.isNotBlank()) { "Für die eigene Projektliste wird ein GitHub-Token benötigt." }
        val result = mutableListOf<GitHubProject>()
        for (page in 1..5) {
            val array = JSONArray(get("/user/repos?per_page=100&sort=updated&direction=desc&affiliation=owner,collaborator,organization_member&page=$page", token))
            for (i in 0 until array.length()) result.add(project(array.getJSONObject(i)))
            if (array.length() < 100) break
        }
        return result.distinctBy { it.fullName }
    }

    fun load(name: String, token: String): GitHubProject {
        val valid = normalize(name) ?: error("Repository als owner/name oder GitHub-URL eingeben.")
        return project(JSONObject(get("/repos/$valid", token)))
    }

    fun history(p: GitHubProject, token: String): String {
        val name = normalize(p.fullName) ?: error("Ungültiges Repository")
        val branch = p.defaultBranch.takeIf { it.isNotBlank() } ?: error("Kein Standardbranch vorhanden.")
        val commits = JSONArray(get("/repos/$name/commits?sha=${encode(branch)}&per_page=10", token))
        if (commits.length() == 0) return "GitHub-Verlauf: $name\nBranch: $branch\nKeine Commits gefunden."
        return buildString {
            appendLine("GitHub-Verlauf: $name")
            appendLine("Branch: $branch")
            for (i in 0 until minOf(commits.length(), 10)) {
                val entry = commits.getJSONObject(i)
                val sha = entry.getString("sha")
                check(sha.matches(Regex("[0-9a-f]{40}"))) { "GitHub lieferte eine ungültige Commit-ID." }
                val subject = entry.getJSONObject("commit").optString("message").lineSequence().firstOrNull().orEmpty()
                appendLine(sha.take(10) + " " + SecretRedactor.redact(subject).take(180))
            }
        }.trimEnd()
    }

    fun analyze(p: GitHubProject, token: String): String {
        val root = "/repos/" + p.fullName
        val commit = JSONObject(get(root + "/commits/" + encode(p.defaultBranch), token))
        val commitSha = commit.getString("sha")
        val treeSha = commit.getJSONObject("commit").getJSONObject("tree").getString("sha")
        val tree = JSONObject(get(root + "/git/trees/" + treeSha + "?recursive=1", token))
        val items = tree.getJSONArray("tree")
        val paths = (0 until items.length()).map { items.getJSONObject(it) }.filter { it.optString("type") == "blob" }.map { it.getString("path") }
        val report = mutableListOf(
            p.fullName, "Branch: " + p.defaultBranch, "HEAD: " + commitSha.take(12),
            "Sprache: " + p.language, "Dateien im Ergebnis: " + paths.size,
            "Letzte Repository-Aktualisierung: " + p.updatedAt,
            if (tree.optBoolean("truncated")) "Achtung: Dateibaum unvollständig." else "Dateibaum vollständig laut GitHub."
        )
        report.add("\nProjektstruktur")
        report.add(paths.take(45).joinToString("\n").ifBlank { "Keine Dateien gefunden." })
        report.add("\nRegelbasierte Optimierungsvorschläge (keine KI-Codeprüfung)")
        report.addAll(suggestions(paths, tree.optBoolean("truncated")))
        return report.joinToString("\n")
    }

    /** Inspect GitHub metadata without reading blobs, running CI, or editing the project. */
    fun projectCockpit(p: GitHubProject, token: String, integrationsOnly: Boolean = false): String {
        val name = normalize(p.fullName) ?: error("Ungültiges Repository")
        val branch = p.defaultBranch.takeIf { it.isNotBlank() } ?: error("Kein Standardbranch vorhanden.")
        val root = "/repos/$name"
        val commit = JSONObject(get("$root/commits/${encode(branch)}", token))
        val shaPattern = Regex("[0-9a-f]{40}")
        val sha = commit.getString("sha").takeIf(shaPattern::matches) ?: error("Ungültige Commit-ID.")
        val treeSha = commit.getJSONObject("commit").getJSONObject("tree").getString("sha")
            .takeIf(shaPattern::matches) ?: error("Ungültige Dateibaum-ID.")
        val tree = JSONObject(get("$root/git/trees/$treeSha?recursive=1", token))
        val entries = tree.getJSONArray("tree")
        val maxPaths = 25_000
        val paths = (0 until minOf(entries.length(), maxPaths)).mapNotNull { i ->
            entries.optJSONObject(i)?.takeIf { it.optString("type") == "blob" }?.optString("path")
        }
        val limited = entries.length() > maxPaths || tree.optBoolean("truncated")
        val runs = if (integrationsOnly) emptyList() else try {
            val response = JSONObject(get("$root/actions/runs?branch=${encode(branch)}&head_sha=$sha&per_page=20", token))
            val items = response.getJSONArray("workflow_runs")
            (0 until minOf(20, items.length())).mapNotNull { i ->
                val row = items.optJSONObject(i) ?: return@mapNotNull null
                ProjectCockpit.Run(row.optLong("workflow_id"), row.optLong("id"), row.optString("name"),
                    row.optString("head_sha"), row.optString("status"), row.optString("conclusion"))
            }
        } catch (_: Exception) {
            null
        }
        return ProjectCockpit.render(p.copy(fullName = name), sha, paths, limited, runs, integrationsOnly)
    }

    /** Read actual CI results without running code from the repository. */
    fun diagnose(p: GitHubProject, token: String): String {
        val name = normalize(p.fullName) ?: error("Ungültiges Repository")
        val structure = analyze(p, token)
        val ci = try {
            val response = JSONObject(get("/repos/$name/actions/runs?branch=${encode(p.defaultBranch)}&per_page=5", token))
            val runs = response.getJSONArray("workflow_runs")
            if (runs.length() == 0) "Keine GitHub-Actions-Läufe auf diesem Branch gefunden."
            else (0 until minOf(runs.length(), 5)).joinToString("\n") { i ->
                val run = runs.getJSONObject(i)
                val runName = SecretRedactor.redact(run.optString("name")).lineSequence().firstOrNull().orEmpty().take(80)
                val state = run.optString("conclusion").takeIf { it.isNotBlank() && it != "null" } ?: run.optString("status")
                "• $runName: $state · Lauf ${run.getLong("id")}"
            }
        } catch (_: Exception) {
            "CI-Status nicht bestätigt. Netzwerk und bei privaten Repos ggf. „Actions: Read“ prüfen."
        }
        return "Projekt-Diagnose: $name\n\nGitHub-Actions (letzte Läufe)\n$ci\n\n$structure"
    }

    fun suggestions(paths: List<String>, truncated: Boolean = false): List<String> {
        val result = mutableListOf<String>()
        val lower = paths.map { it.lowercase(java.util.Locale.ROOT) }
        fun has(vararg names: String) = lower.any { p -> names.any { p == it || p.endsWith("/" + it) } }
        if (truncated) result.add("• Dateibaum vervollständigen, bevor fehlende Dateien bewertet werden.")
        else {
            if (!lower.any { it.startsWith("readme") }) result.add("• README mit Installation, Start und Tests ergänzen.")
            if (!lower.any { it.startsWith(".github/workflows/") }) result.add("• CI für Build, Tests und Sicherheitsprüfung einrichten.")
            if (!lower.any { it.contains("/test/") || it.contains("/tests/") || it.startsWith("tests/") || it.startsWith("test/") || it.endsWith(".test.ts") || it.endsWith("_test.py") }) result.add("• Automatisierte Tests ergänzen; Teststruktur nicht erkannt.")
            if (!has(".gitignore")) result.add("• .gitignore für lokale Daten und Zugangsdaten prüfen.")
            if (has("package.json") && !has("package-lock.json", "pnpm-lock.yaml", "yarn.lock", "bun.lock", "bun.lockb")) result.add("• Node-Abhängigkeiten mit Lockfile reproduzierbar machen.")
        }
        if (has("package.json")) result.add("• Node-Projekt erkannt: npm audit und vorhandene Tests in isolierter Umgebung prüfen.")
        if (has("pyproject.toml", "requirements.txt")) result.add("• Python-Projekt erkannt: Abhängigkeiten und vorhandene Tests überprüfen.")
        if (has("build.gradle", "build.gradle.kts")) result.add("• Gradle-Projekt erkannt: Wrapper, Lint, Unit-Tests und Build prüfen.")
        if (result.isEmpty()) result.add("• Keine offensichtliche strukturelle Lücke erkannt; Code- und Laufzeittests bleiben erforderlich.")
        return result
    }

    private fun destination(name: String): String = "\$HOME/dot-projects/" + (normalize(name) ?: error("Ungültiger Repository-Name"))

    fun localProjects(): List<String> {
        val root = java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR.canonicalFile, "dot-projects")
        if (!root.isDirectory || root.canonicalFile != root.absoluteFile) return emptyList()
        return root.listFiles().orEmpty().asSequence().take(200)
            .filter { it.isDirectory && it.canonicalFile == it.absoluteFile }
            .flatMap { owner -> owner.listFiles().orEmpty().asSequence().take(200).map { owner to it } }
            .filter { (_, repo) -> repo.isDirectory && repo.canonicalFile == repo.absoluteFile && java.io.File(repo, ".git").exists() }
            .mapNotNull { (owner, repo) -> normalize(owner.name + "/" + repo.name) }
            .take(200).sorted().toList()
    }

    private fun workspaceGuard(name: String): String {
        val dest = destination(name)
        val parent = "\$HOME/dot-projects/" + name.substringBefore('/')
        return "if [ -z \"\$HOME\" ] || [ -L \"\$HOME/dot-projects\" ] || [ -L \"$parent\" ] || [ -L \"$dest\" ]; then " +
            "printf '%s\\n' 'Workspace-Pfad nicht zulässig; nichts geändert.' >&2; false; else true; fi"
    }

    fun openLocalCommand(name: String): String {
        val dir = destination(name)
        return "shell: " + workspaceGuard(name) + " && test -e \"$dir/.git\" && git -C \"$dir\" status --short --branch"
    }

    fun createWorkspaceCommand(input: String, publish: Boolean): String {
        val name = if (publish) normalize(input) else normalize("dot-local/" + input.trim())
        requireNotNull(name) { if (publish) "GitHub-Namen als owner/repository eingeben." else "Nur einen gültigen Projektnamen ohne Schrägstrich eingeben." }
        val dest = destination(name)
        val parent = "\$HOME/dot-projects/" + name.substringBefore('/')
        val operation = if (publish) {
            "command -v gh >/dev/null && gh auth status --hostname github.com && gh repo create '$name' --private && " +
                "GIT_TERMINAL_PROMPT=0 gh repo clone '$name' \"$dest\" -- -c core.hooksPath=/dev/null"
        } else "git init --initial-branch=main -- \"$dest\""
        return "shell: " + workspaceGuard(name) + " && " +
            "if [ -e \"$dest\" ]; then printf '%s\\n' 'Name lokal bereits belegt; nichts überschrieben.' >&2; false; " +
            "else mkdir -p \"$parent\" && $operation; fi && git -C \"$dest\" rev-parse --git-dir && " +
            "printf '%s\\n' 'Lokaler Workspace bereit: $name'"
    }

    fun npmOfflinePrepareCommand(name: String): String {
        val dir = destination(name)
        val audit = "const l=JSON.parse(require('fs').readFileSync('package-lock.json','utf8'));" +
            "if(![2,3].includes(l.lockfileVersion)||!l.packages)process.exit(1);" +
            "for(const [p,v] of Object.entries(l.packages)){if(!p)continue;" +
            "if(v.link||!v.integrity||!v.resolved||!v.resolved.startsWith('https://registry.npmjs.org/'))process.exit(1);}"
        return "shell: " + workspaceGuard(name) + " && cd \"$dir\" && test -e .git && " +
            "if ! command -v npm >/dev/null; then printf '%s\\n' 'Node.js und npm fehlen.' >&2; false; " +
            "elif [ ! -f package-lock.json ] || [ -L package-lock.json ] || [ ! -f package.json ] || [ -L package.json ]; then printf '%s\\n' 'Kein npm-Projekt mit normaler package-lock.json.' >&2; false; " +
            "elif [ -e .npmrc ] || [ -L .npmrc ] || [ -e node_modules ] || [ -L node_modules ]; then " +
            "printf '%s\\n' 'Bestehende node_modules oder eigene .npmrc: keine automatische Änderung.' >&2; false; " +
            "elif ! NODE_OPTIONS= node -e " + shellQuote(audit) + "; then " +
            "printf '%s\\n' 'Lockdatei enthält nicht unterstützte Paketquellen oder Workspaces.' >&2; false; " +
            "else NODE_OPTIONS= npm ci --ignore-scripts --no-audit --no-fund --registry=https://registry.npmjs.org " +
            "--userconfig=/dev/null --globalconfig=/dev/null --cache \"\$HOME/.cache/dot-workspace/npm\" && " +
            "printf '%s\\n' 'npm-Abhängigkeiten installiert und zwischengespeichert; Builds und native Skripte wurden nicht ausgeführt.'; fi"
    }

    fun cloneCommand(p: GitHubProject): String {
        val name = normalize(p.fullName) ?: error("Ungültiger Repository-Name")
        val dest = destination(name)
        val parent = "\$HOME/dot-projects/" + name.substringBefore('/')
        val url = "https://github.com/$name.git"
        val clone = if (p.privateRepo)
            "(command -v gh >/dev/null && gh auth status --hostname github.com || " +
                "{ printf '%s\\n' 'Privater Klon: zuerst gh auth login in der Shell ausführen.' >&2; false; }) && " +
                "GIT_TERMINAL_PROMPT=0 gh repo clone '$name' \"$dest\" -- -c core.hooksPath=/dev/null"
        else "GIT_TERMINAL_PROMPT=0 git -c core.hooksPath=/dev/null clone -- '$url' \"$dest\""
        return "shell: " + workspaceGuard(name) + " && " +
            "if [ -e \"$dest\" ]; then " +
            "if [ -e \"$dest/.git\" ]; then " +
            "origin=\$(git -C \"$dest\" config --local --get remote.origin.url) && " +
            "case \"\$origin\" in '$url'|'https://github.com/$name'|'git@github.com:$name.git'|'git@github.com:$name') true ;; " +
            "*) printf '%s\\n' 'Vorhandenes Verzeichnis gehört zu einem anderen Remote; nichts geändert.' >&2; false ;; esac; " +
            "else printf '%s\\n' 'Workspace-Verzeichnis ist bereits belegt; nichts überschrieben.' >&2; false; fi; " +
            "else mkdir -p \"$parent\" && $clone; fi && git -C \"$dest\" rev-parse --git-dir && " +
            "printf '%s\\n' 'Lokaler Klon bereit: $name'"
    }
    fun statusCommand(name: String): String {
        val dest = destination(name)
        return requireLocalClone(dest, "git -C \"$dest\" status --short --branch && git -C \"$dest\" --no-pager log -5 --oneline")
    }
    private fun requireLocalClone(dest: String, command: String) =
        "shell: if [ ! -e \"$dest/.git\" ]; then " +
            "printf '%s\\n' 'Projekt ist noch nicht lokal geklont. Im GitHub-Tab: Projekt lokal klonen.' >&2; false; " +
            "else $command; fi"

    fun fetchCommand(name: String): String {
        val dest = destination(name)
        return requireLocalClone(dest, "git -C \"$dest\" fetch --prune && git -C \"$dest\" status --short --branch")
    }
    fun updateCommand(name: String): String {
        val dest = destination(name)
        return "shell: changes=\$(git -C \"$dest\" status --porcelain) && " +
            "if [ -z \"\$changes\" ]; then git -C \"$dest\" pull --ff-only; else printf '%s\\n' 'Lokale Änderungen vorhanden; Update abgebrochen.' >&2; false; fi"
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun branchCommand(p: GitHubProject): String {
        val dest = destination(p.fullName)
        val base = shellQuote(p.defaultBranch)
        return "shell: changes=\$(git -C \"$dest\" status --porcelain) && " +
            "if [ -n \"\$changes\" ]; then printf '%s\\n' 'Arbeitsbaum nicht sauber; Branch-Erstellung abgebrochen.' >&2; false; " +
            "else git -C \"$dest\" fetch origin $base && git -C \"$dest\" switch --no-track -c dot/review-\$(date +%Y%m%d-%H%M%S) FETCH_HEAD; fi"
    }

    fun diffCommand(name: String): String {
        val dest = destination(name)
        return "shell: git -C \"$dest\" status --short && git -C \"$dest\" diff --stat && git -C \"$dest\" diff --cached --stat && git -C \"$dest\" diff --check && git -C \"$dest\" diff --cached --check"
    }

    fun fullDiffCommand(name: String): String {
        val dest = destination(name)
        return "shell: git -C \"$dest\" --no-pager diff && git -C \"$dest\" --no-pager diff --cached"
    }

    private fun branchGuard(dest: String): String =
        "branch=\$(git -C \"$dest\" symbolic-ref --quiet --short HEAD) && case \"\$branch\" in dot/review-*) "

    fun commitCommand(name: String): String {
        val dest = destination(name)
        return "shell: " + branchGuard(dest) +
            "git -C \"$dest\" diff --cached --check && git -C \"$dest\" commit -m 'DOT: geprüfte Änderungen'; " +
            ";; *) printf '%s\\n' 'Nur auf einem DOT-Arbeitsbranch zulässig.' >&2; false ;; esac"
    }

    fun draftPullRequestCommand(p: GitHubProject): String {
        val name = normalize(p.fullName) ?: error("Ungültiges Repository")
        val dest = destination(name)
        val base = shellQuote(p.defaultBranch)
        return "shell: " + branchGuard(dest) +
            "changes=\$(git -C \"$dest\" status --porcelain) && [ -z \"\$changes\" ] && " +
            "gh auth status && git -C \"$dest\" -c push.followTags=false push 'https://github.com/$name.git' \"HEAD:refs/heads/\$branch\" && " +
            "gh pr create --repo '$name' --base $base --head \"\$branch\" --draft --title 'DOT: Verbesserungsvorschlag' --body 'Entwurf: Änderungen und Testergebnisse vor Merge prüfen.'; " +
            ";; *) printf '%s\\n' 'Nur DOT-Arbeitsbranches dürfen veröffentlicht werden.' >&2; false ;; esac"
    }

    fun patchCommand(p: GitHubProject, review: SourceReview, patch: String, apply: Boolean): String {
        require(p.fullName == review.project && review.commit.matches(Regex("[0-9a-f]{40}"))) { "Patch gehört nicht zum gewählten Projekt." }
        val checked = PatchGuard.validate(review, patch)
        val encoded = android.util.Base64.encodeToString(checked.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        return checkedPatchCommand(p, review.commit, encoded, apply)
    }

    internal fun checkedPatchCommand(p: GitHubProject, sha: String, encoded: String, apply: Boolean): String {
        require(sha.matches(Regex("[0-9a-f]{40}")))
        require(encoded.length in 1..8000 && encoded.matches(Regex("[A-Za-z0-9+/]+={0,2}"))) { "Ungültiger Patch für Terminalübergabe." }
        val dest = destination(p.fullName)
        val base = shellQuote(p.defaultBranch)
        val pipe = "printf '%s' '$encoded' | base64 -d | git -C \"$dest\" apply"
        val check = "$pipe --check --index --whitespace=error -"
        val operate = if (apply) {
            "if [ \"\$branch\" = $base ]; then " +
                "git -C \"$dest\" -c core.hooksPath=/dev/null switch --no-track -c dot/review-\$(date +%Y%m%d-%H%M%S) || exit 44; fi; " +
                "$pipe --index --whitespace=error - && git -C \"$dest\" diff --cached --check && " +
                "git -C \"$dest\" --no-pager diff --cached --no-ext-diff --no-textconv"
        } else "printf '%s\\n' 'Patch passt zum lokalen Prüfstand; keine Dateien geändert.'"
        return "shell: " + workspaceGuard(p.fullName) + " && ( " +
            "test -d \"$dest/.git\" && test ! -L \"$dest/.git\" || { printf '%s\\n' 'Kein regulärer DOT-Klon.' >&2; exit 40; }; " +
            "branch=\$(git -C \"$dest\" symbolic-ref --quiet --short HEAD) || exit 41; " +
            "case \"\$branch\" in $base|dot/review-*) ;; *) printf '%s\\n' 'Nur auf dem Basis- oder einem DOT-Arbeitsbranch zulässig.' >&2; exit 41;; esac; " +
            "head=\$(git -C \"$dest\" rev-parse HEAD) && [ \"\$head\" = '$sha' ] || " +
            "{ printf '%s\\n' 'Lokaler Commit passt nicht zur geprüften Stichprobe.' >&2; exit 42; }; " +
            "changes=\$(git -C \"$dest\" status --porcelain) && [ -z \"\$changes\" ] || " +
            "{ printf '%s\\n' 'Arbeitsbaum oder Index nicht sauber; nichts geändert.' >&2; exit 43; }; " +
            "$check && { $operate; } )"
    }

    fun pythonTestsCommand(name: String): String {
        val dest = destination(name)
        val runner = "import os, sys, unittest; sys.path.insert(0, os.getcwd()); " +
            "suite = unittest.defaultTestLoader.discover('tests'); " +
            "sys.exit(45) if suite.countTestCases() == 0 else None; " +
            "result = unittest.TextTestRunner(verbosity=2).run(suite); sys.exit(45 if result.wasSuccessful() and result.testsRun <= len(result.skipped) else (0 if result.wasSuccessful() else 1))"
        return "shell: " + workspaceGuard(name) + " && ( " +
            "cd \"$dest\" && test -d .git && test ! -L .git && test -d tests && test ! -L tests || " +
            "{ printf '%s\\n' 'Lokaler Git-Klon mit regulärem tests-Ordner erforderlich.' >&2; exit 40; }; " +
            "branch=\$(git symbolic-ref --quiet --short HEAD) || exit 41; " +
            "case \"\$branch\" in dot/review-*) ;; *) printf '%s\\n' 'Nur auf einem DOT-Arbeitsbranch zulässig.' >&2; exit 41;; esac; " +
            "git diff --no-ext-diff --check && git diff --cached --no-ext-diff --check || exit 43; " +
            "command -v python3 >/dev/null 2>&1 || { printf '%s\\n' 'Python 3 fehlt.' >&2; exit 46; }; " +
            "python3 -I -B -c " + shellQuote(runner) + "; code=\$?; " +
            "if [ \"\$code\" = 45 ]; then printf '%s\\n' 'Keine Python-Tests gefunden; keine Abnahme.' >&2; fi; exit \"\$code\" )"
    }

    // Read a bounded set of real source files, pinned to the same immutable commit.
    fun sourceReview(p: GitHubProject, token: String): SourceReview {
        val root = "/repos/" + (normalize(p.fullName) ?: error("Ungültiges Repository"))
        val commit = JSONObject(get(root + "/commits/" + encode(p.defaultBranch), token))
        val sha = commit.getString("sha")
        val treeSha = commit.getJSONObject("commit").getJSONObject("tree").getString("sha")
        val tree = JSONObject(get(root + "/git/trees/" + treeSha + "?recursive=1", token))
        val items = tree.getJSONArray("tree")
        val candidates = (0 until items.length()).map { items.getJSONObject(it) }
            .filter { it.optString("type") == "blob" && it.optLong("size", Long.MAX_VALUE) in 1..24000 && reviewable(it.getString("path")) }
            .sortedWith(compareBy<JSONObject> { reviewPriority(it.getString("path")) }.thenBy { it.getString("path") })
        val files = mutableListOf<ReviewFile>()
        var remaining = 28000
        for (item in candidates.take(20)) {
            if (files.size >= 8 || remaining < 1000) break
            val blob = JSONObject(get(root + "/git/blobs/" + item.getString("sha"), token))
            if (blob.optString("encoding") != "base64") continue
            val text = String(android.util.Base64.decode(blob.getString("content"), android.util.Base64.DEFAULT), Charsets.UTF_8)
            if (text.indexOf('\u0000') >= 0) continue
            val clean = SecretRedactor.redact(text).take(minOf(6000, remaining))
            files.add(ReviewFile(item.getString("path"), clean, clean != text))
            remaining -= clean.length
        }
        check(files.isNotEmpty()) { "Keine geeigneten Quelltextdateien im begrenzten Review gefunden." }
        return SourceReview(p.fullName, sha, candidates.size, tree.optBoolean("truncated"), files)
    }

    fun reviewable(path: String): Boolean {
        val parts = path.lowercase(java.util.Locale.ROOT).split('/')
        if (parts.any { it.startsWith(".env") || it.contains("secret") || it.contains("credential") || it.contains("private") || it in setOf(".git", "node_modules", "vendor", "build", "dist", "fixtures", "certs", "keys") }) return false
        val name = parts.last()
        return name in setOf("package.json", "pyproject.toml", "requirements.txt", "build.gradle", "build.gradle.kts", "dockerfile", "docker-compose.yml", "compose.yml", "readme.md", "go.mod", "cargo.toml") ||
            name.substringAfterLast('.', "") in setOf("kt", "java", "py", "js", "ts", "tsx", "jsx", "go", "rs", "rb", "php", "cs", "swift")
    }

    private fun reviewPriority(path: String): Int {
        val name = path.substringAfterLast('/').lowercase(java.util.Locale.ROOT)
        return when {
            name in setOf("package.json", "pyproject.toml", "build.gradle", "build.gradle.kts", "requirements.txt", "dockerfile") -> 0
            name in setOf("main.py", "app.py", "index.ts", "index.js", "server.ts", "server.js", "main.kt") -> 1
            name == "readme.md" -> 2
            else -> 3
        }
    }
}

data class ReviewFile(val path: String, val text: String, val truncated: Boolean)
data class SourceReview(val project: String, val commit: String, val candidates: Int, val treeTruncated: Boolean, val files: List<ReviewFile>) {
    fun preview(): String = buildString {
        appendLine(project + " @ " + commit.take(12))
        appendLine("Stichprobe: " + files.size + " von " + candidates + " geeigneten Dateien. Kein vollständiges Audit.")
        if (treeTruncated) appendLine("GitHub-Dateibaum unvollständig.")
        for (file in files) {
            appendLine("\n--- " + file.path + (if (file.truncated) " (gekürzt / redigiert)" else "") + " ---")
            appendLine(file.text)
        }
    }
}
