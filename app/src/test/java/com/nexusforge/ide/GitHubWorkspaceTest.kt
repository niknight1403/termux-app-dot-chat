package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class GitHubWorkspaceTest {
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
        val dev = DotToolCatalog.resolve("Installiere Entwickler-Toolkit")!!
        assertEquals(4, dev.size)
        assertTrue(dev.first().command.contains("apt update"))
        assertTrue(dev.last().command.contains("git --version"))
        val all = DotToolCatalog.resolve("Installiere alle Werkzeuge")!!
        assertEquals(6, all.size)
        assertEquals(all, DotToolCatalog.resolve("Installiere alle Packs"))
        assertEquals(all, DotToolCatalog.resolve("Installiere alle Tools"))
        assertTrue(DotToolCatalog.tools.first { it.id == "all_packs" }.writes)
        val install = all[2].command
        for (pkg in listOf("python-pip", "nodejs", "ffmpeg", "imagemagick", "dnsutils", "openjdk-17", "rust", "golang", "sqlite", "nano", "vim", "rsync", "shellcheck", "tmux", "proot-distro")) {
            assertTrue("Missing package: " + pkg, install.contains(pkg))
        }
        assertTrue(all[3].command.contains("proot-distro login ubuntu"))
        assertTrue(all.last().command.contains("apt-get check"))
        assertTrue(all.last().command.contains("command -v"))
        assertTrue(all.none { it.command.contains("npm ci") || it.command.contains("git push") })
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
}
