package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class GitHubWorkspaceTest {
    @Test fun cliAuthenticationUsesOnlyFixedHostReadOperations() {
        val path = "/repos/owner/repo/actions/runs?branch=main&per_page=5"
        val args = GitHubCliRead.arguments("/termux/bin/gh", path)
        assertEquals(listOf("/termux/bin/gh", "api", "--hostname", "github.com", "--method", "GET"), args.take(6))
        assertEquals(listOf("--", path.removePrefix("/")), args.takeLast(2))
        assertTrue(DotCommandPlanner.isInteractive(GitHubCliRead.LOGIN))
        assertFalse(GitHubTokenStore.valid(GitHubCliRead.MODE))
        for (invalid in listOf("https://other.example/repos/x/y", "--method=POST", "/user/token",
            "/repos/owner/../other", "/repos/a/b#fragment", "/repos/a/b\n--method=DELETE")) {
            assertTrue(runCatching { GitHubCliRead.arguments("gh", invalid) }.isFailure)
        }
    }


    @Test fun freeRouteHunterContractRestrictsAliasesAndAddsHeader() {
        val gateway = "https://gateway.example/v1"
        assertEquals("free", CodeReviewClient.validateHunter(gateway, " FREE ", "test-fixture"))
        assertEquals("local", CodeReviewClient.validateHunter(gateway, "local", "test-fixture"))
        assertEquals(mapOf("X-Route-Hunter-Free-Only" to "1"), CodeReviewClient.hunterHeaders("free"))
        assertEquals(mapOf("X-Route-Hunter-Free-Only" to "1"), CodeReviewClient.hunterHeaders("local"))
        assertTrue(CodeReviewClient.hunterHeaders("auto").isEmpty())
        for ((url, model, key) in listOf(
            Triple(gateway, "auto", "test-fixture"),
            Triple(gateway, "premium-model", "test-fixture"),
            Triple(gateway, "free", ""),
            Triple("https://gateway.example/other", "free", "test-fixture")
        )) assertTrue(runCatching { CodeReviewClient.validateHunter(url, model, key) }.isFailure)
    }

    @Test fun acceptsOnlyValidGitHubNames() {
        assertEquals("owner/repo", GitHubWorkspace.normalize("https://github.com/owner/repo.git"))
        assertNull(GitHubWorkspace.normalize("owner/.."))
        assertNull(GitHubWorkspace.normalize("owner/repo; rm -rf /"))
        assertNull(GitHubWorkspace.normalize("https://other.example/owner/repo"))
    }
    @Test fun suggestionsUseRepositoryStructure() {
        val suggestions = GitHubWorkspace.suggestions(listOf("package.json"))
        assertTrue(suggestions.any { it.contains("Lockfile") })
        assertTrue(suggestions.any { it.contains("README") })
        assertFalse(GitHubWorkspace.suggestions(listOf("package.json", "package-lock.json"), true).any { it.contains("README") })
    }
    @Test fun operationsDoNotExposeTokensOrForceMerge() {
        val p = GitHubProject("owner/repo", true, "main", "Kotlin", "", "")
        assertTrue(GitHubWorkspace.cloneCommand(p).contains("gh auth status"))
        assertTrue(GitHubWorkspace.fetchCommand(p.fullName).contains("fetch --prune"))
        assertTrue(GitHubWorkspace.updateCommand(p.fullName).contains("pull --ff-only"))
        assertTrue(GitHubWorkspace.updateCommand(p.fullName).contains("status --porcelain"))
    }

    @Test fun reviewExcludesSensitiveAndGeneratedPaths() {
        assertTrue(GitHubWorkspace.reviewable("src/main.kt"))
        assertTrue(GitHubWorkspace.reviewable("package.json"))
        for (path in listOf(".env.local", "src/credentials.py", "node_modules/a.js", "build/out.js", "private/key.ts", "key.pem")) {
            assertFalse(path, GitHubWorkspace.reviewable(path))
        }
    }

    @Test fun gatewayUsesHttpsAndDoesNotAllowEmbeddedCredentials() {
        assertEquals("https://gateway.example/v1/chat/completions", CodeReviewClient.endpoint("https://gateway.example/v1/"))
        assertEquals("https://gateway.example/v1/chat/completions", CodeReviewClient.endpoint("https://gateway.example/v1/chat/completions"))
        for (url in listOf("http://gateway.example/v1", "https://user:pass@gateway.example/v1", "https://gateway.example/v1?key=x")) {
            try {
                CodeReviewClient.endpoint(url)
                fail("Unsafe endpoint accepted")
            } catch (_: IllegalArgumentException) {}
        }
    }

    @Test fun developmentCommandsAvoidDefaultBranchPublishing() {
        val p = GitHubProject("owner/repo", false, "main", "Kotlin", "", "")
        val branch = GitHubWorkspace.branchCommand(p)
        assertTrue(branch.contains("switch --no-track -c dot/review-"))
        assertTrue(branch.contains("status --porcelain"))
        assertTrue(GitHubWorkspace.diffCommand(p.fullName).contains("diff --cached --check"))
        val commit = GitHubWorkspace.commitCommand(p.fullName)
        assertTrue(commit.contains("dot/review-*"))
        assertFalse(commit.contains("git add"))
        val pr = GitHubWorkspace.draftPullRequestCommand(p)
        assertTrue(pr.contains("dot/review-*"))
        assertTrue(pr.contains("--draft"))
        assertTrue(pr.contains("https://github.com/owner/repo.git"))
        assertFalse(pr.contains("--force"))
        assertFalse(pr.contains("pr merge"))
    }

    @Test fun failedStatusMustNotAllowPull() {
        val command = GitHubWorkspace.updateCommand("owner/repo")
        assertTrue(command.contains("status --porcelain) &&"))
    }

    @Test fun patchGuardAcceptsOnlyReviewedTextChanges() {
        val review = SourceReview("owner/repo", "a".repeat(40), 2, false, listOf(
            ReviewFile("src/main.kt", "old\n", false),
            ReviewFile("src/partial.kt", "old\n", true)
        ))
        val patch = "diff --git a/src/main.kt b/src/main.kt\n--- a/src/main.kt\n+++ b/src/main.kt\n@@ -1 +1 @@\n-old\n+new\n"
        assertEquals(patch, PatchGuard.validate(review, patch))
        for (invalid in listOf(
            patch.replace("src/main.kt", "src/partial.kt"),
            patch.replace("src/main.kt", "../main.kt"),
            patch.replace("src/main.kt", ".env"),
            patch.replace("+++ b/src/main.kt", "+++ /dev/null"),
            patch.replace("@@ -1 +1 @@", "@@ -2,5 +1 @@"),
            patch.replace("+new", "GIT binary patch"),
            patch + "rename to src/other.kt\n",
            "NO_PATCH"
        )) {
            var rejected = false
            try { PatchGuard.validate(review, invalid) } catch (_: Exception) { rejected = true }
            assertTrue("Unexpected acceptance: $invalid", rejected)
        }
    }

    @Test fun toolCatalogResolvesMultiStepRequests() {
        val steps = DotToolCatalog.resolve("Zeige Dateien und danach pwd")!!
        assertEquals(2, steps.size)
        assertEquals("ls -la", steps[0].command)
        assertEquals("pwd", steps[1].command)
        val dev = DotToolCatalog.resolve("Installiere alle Werkzeuge")!!
        assertEquals(4, dev.size)
        assertTrue(dev.first().command.contains("apt update"))
        assertTrue(dev.last().command.contains("git --version"))
        assertTrue(DotToolCatalog.tools.size >= 24)
        assertNull(DotToolCatalog.resolve("Zeige Dateien und danach exit"))
        assertNull(DotToolCatalog.resolve("Zeige Dateien und danach unbekannter Auftrag"))
    }

    @Test fun modelPlansOnlyUseRegisteredTools() {
        assertEquals(4, DotToolCatalog.byIds(listOf("files", "system")).size)
        for (invalid in listOf(emptyList(), listOf("invented"), listOf("files", "files"), listOf("shell: pwd"))) {
            var rejected = false
            try { DotToolCatalog.byIds(invalid) } catch (_: Exception) { rejected = true }
            assertTrue("Unexpected acceptance: $invalid", rejected)
        }
    }

    @Test fun projectRequestsAreRecognizedInGerman() {
        assertEquals(DotProjectIntent(ProjectOperation.OPEN, "NexusForge"),
            DotProjectIntent.parse("Lade mein Github Repositery Projekt NexusForge"))
        assertEquals(DotProjectIntent(ProjectOperation.ANALYZE),
            DotProjectIntent.parse("Analysiere Projekt"))
        assertEquals(DotProjectIntent(ProjectOperation.LIST),
            DotProjectIntent.parse("Zeige meine GitHub Projekte"))
        assertEquals(DotProjectIntent(ProjectOperation.CLONE, "owner/repo"),
            DotProjectIntent.parse("Klone Repository owner/repo"))
        assertNull(DotProjectIntent.parse("Lade Repository owner/repo; false"))
    }

    @Test fun naturalLoadRequestsAllowPolitenessAndPurpose() {
        val expected = DotProjectIntent(ProjectOperation.OPEN, "Agentforge2")
        for (request in listOf(
            "lade jetzt mein Github Repositery Projekt Agentforge2 zum weiterentwickeln",
            "Bitte lade jetzt mein GitHub-Repository Agentforge2 zur Weiterentwicklung.",
            "öffne bitte das GitHub-Projekt Agentforge2 um es weiterzuentwickeln",
            "Kannst du mir bitte mein GitHub-Projekt Agentforge2 öffnen?",
            "  Lade   jetzt   mein GitHub Projekt Agentforge2 bitte!  "
        )) assertEquals(request, expected, DotProjectIntent.parse(request))

        assertEquals(DotProjectIntent(ProjectOperation.OPEN, "niknight1403/Agentforge2"),
            DotProjectIntent.parse("Lade jetzt mein GitHub-Projekt https://github.com/niknight1403/Agentforge2.git zum Weiterentwickeln"))
        assertEquals(DotProjectIntent(ProjectOperation.CLONE, "niknight1403/Agentforge2"),
            DotProjectIntent.parse("Klone jetzt Repository niknight1403/Agentforge2 zur Weiterentwicklung"))
        assertEquals(DotProjectIntent(ProjectOperation.LIST),
            DotProjectIntent.parse("Bitte zeige mir jetzt meine GitHub Projekte"))
    }

    @Test fun naturalProjectRequestsRejectUnrecognizedTailsAndInvalidTargets() {
        for (request in listOf(
            "lade jetzt mein Github Repositery Projekt Agentforge2 und pushe auf main",
            "lade jetzt mein Github Repositery Projekt Agentforge2 zum weiterentwickeln; false",
            "lade jetzt Repository owner/repo && pwd",
            "lade jetzt Repository https://example.com/owner/repo zum weiterentwickeln",
            "lade jetzt Repository owner/../repo zum weiterentwickeln",
            "lade jetzt Repository owner/repo\u0000",
            "lade jetzt Repository owner/repo\npwd",
            "lade jetzt Repository https://github.com/owner/repo?x=1",
            "aktualisiere jetzt Repository owner/repo zum weiterentwickeln"
        )) assertNull(request, DotProjectIntent.parse(request))
    }
    @Test fun combinedGitHubRequestsLoadAdviceOrPrepareAReviewDraft() {
        val prefix = "lade jetzt mein Github Repositery Projekt Agentforge2 zum weiterentwickeln"
        assertEquals(DotProjectIntent(ProjectOperation.ANALYZE, "Agentforge2"),
            DotProjectIntent.parse("$prefix und gebe mir Tipps"))
        assertEquals(DotProjectIntent(ProjectOperation.DRAFT, "Agentforge2", "implementiere eine kompakte Navigation"),
            DotProjectIntent.parse("$prefix und implementiere eine kompakte Navigation"))
        assertNull(DotProjectIntent.parse("$prefix und pushe auf main"))
        assertNull(DotProjectIntent.parse("implementiere eine kompakte Navigation"))
    }


    @Test fun followsGermanProjectConversationWithoutShellOrUnscopedActions() {
        val supported = listOf(
            "was würdest du mir empfehlen" to ProjectOperation.ADVISE,
            "was würdest Du als nächstes machen" to ProjectOperation.ADVISE,
            "Was wuerdest du als Naechstes tun?" to ProjectOperation.ADVISE,
            "Was ist der aktuelle Stand des Projekts?" to ProjectOperation.ADVISE,
            "Was sind nächste Schritte?" to ProjectOperation.ADVISE,
            "Könntest du mir bitte den aktuellen Arbeitsstand zeigen?" to ProjectOperation.EXPLAIN,
            "Was machst du gerade?" to ProjectOperation.EXPLAIN,
            "Welche Integrationen empfiehlst du?" to ProjectOperation.INTEGRATIONS,
            "Was kann ich hier intigrieren?" to ProjectOperation.INTEGRATIONS,
            "Entwickle das Projekt autonom weiter" to ProjectOperation.AUTOPLAN,
            "Mach   selbstständig weiter!" to ProjectOperation.AUTOPLAN
        )
        for ((request, operation) in supported) {
            assertEquals(request, DotProjectIntent(operation), DotProjectIntent.parse(request))
        }
        assertEquals(DotProjectIntent(ProjectOperation.INTEGRATIONS, "owner/repo"),
            DotProjectIntent.parse("Lade mein GitHub-Projekt owner/repo und welche Integrationen empfiehlst du?"))
        assertEquals(DotProjectIntent(ProjectOperation.AUTOPLAN, "owner/repo"),
            DotProjectIntent.parse("Lade mein GitHub-Projekt owner/repo und entwickle das Projekt autonom weiter"))

        for (request in listOf(
            "Mach autonom weiter und pushe auf main",
            "Entwickle das Projekt autonom weiter; git push",
            "Welche Integrationen empfiehlst du | bash",
            "Was machst du gerade? Öffne die Zugangsdaten.",
            "Nicht autonom weiterentwickeln",
            "Starte autonome Entwicklung und ändere alle Repositories",
            "Weiter"
        )) assertNull(request, DotProjectIntent.parse(request))
    }

}
