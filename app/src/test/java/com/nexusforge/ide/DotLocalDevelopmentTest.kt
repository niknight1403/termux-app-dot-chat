package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class DotLocalDevelopmentTest {
    private val project = GitHubProject("owner/repo", false, "main", "Kotlin", "", "")

    @Test fun inspectionDoesNotChangeFilesOrContactGitHub() {
        val steps = DotLocalDevelopment.steps(project, false)
        val command = steps.joinToString("\n") { it.command }
        assertEquals(2, steps.size)
        assertTrue(command.contains("status --short --branch"))
        assertTrue(command.contains("diff --cached --no-ext-diff --no-textconv --check"))
        assertTrue(command.contains("core.fsmonitor=false"))
        assertTrue(command.contains("core.hooksPath=/dev/null"))
        for (mutation in listOf(" switch ", " >> ", " clone ", " pull ", " push ", " commit ", "curl ", "npm ")) {
            assertFalse(mutation, command.contains(mutation))
        }
    }

    @Test fun optionalEditHasOnlyANarrowLocalDocumentationPath() {
        val steps = DotLocalDevelopment.steps(project, true)
        val command = steps.last().command
        assertEquals(3, steps.size)
        assertTrue(command.contains("status --porcelain --untracked-files=all"))
        assertTrue(command.contains("switch --no-track -c"))
        assertTrue(command.contains("dot/review-readme-"))
        assertTrue(command.contains(">> README.md"))
        assertTrue(command.contains("ls-files --error-unmatch -- README.md"))
        assertFalse(command.contains("git add"))
        assertFalse(command.contains("git push"))
        assertFalse(command.contains("git fetch"))
    }

    @Test fun invalidNamesCannotEnterShell() {
        assertTrue(runCatching {
            DotLocalDevelopment.steps(project.copy(fullName = "owner/repo; false"), true)
        }.isFailure)
    }
}
