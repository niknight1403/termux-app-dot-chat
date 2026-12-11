package com.nexusforge.ide

import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GitHubPatchShellTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun exactPatchIsStagedOnlyOnAnIsolatedBranch() {
        assumeTrue(System.getProperty("os.name")?.startsWith("Linux") == true)
        val home = folder.newFolder()
        val repo = File(home, "dot-projects/owner/repo").apply { mkdirs() }
        fun shell(command: String): Pair<Int, String> {
            val p = ProcessBuilder("bash", "-c", command).directory(repo).redirectErrorStream(true).apply {
                environment()["HOME"] = home.absolutePath
                environment()["GIT_CONFIG_NOSYSTEM"] = "1"
            }.start()
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                error("Timed out: shell fixture")
            }
            return p.exitValue() to p.inputStream.bufferedReader().use { it.readText().trim() }
        }
        fun ok(command: String): String = shell(command).let { (code, out) ->
            assertEquals(out, 0, code); out
        }
        val project = GitHubProject("owner/repo", false, "main", "Kotlin", "", "")
        val file = File(repo, "main.kt").apply { writeText("old\n") }
        ok("git init -b main && git add main.kt && git -c user.name=DOT -c user.email=dot@example.invalid commit -m baseline")
        val sha = ok("git rev-parse HEAD")
        val patch = "diff --git a/main.kt b/main.kt\n--- a/main.kt\n+++ b/main.kt\n@@ -1 +1 @@\n-old\n+new\n"
        val payload = Base64.getEncoder().encodeToString(patch.toByteArray())
        fun command(commit: String, apply: Boolean) =
            GitHubWorkspace.checkedPatchCommand(project, commit, payload, apply).removePrefix("shell: ")
        assertEquals(42, shell(command("1".repeat(40), true)).first)
        ok(command(sha, false))
        assertEquals("main", ok("git branch --show-current"))
        assertEquals("old\n", file.readText())
        file.writeText("local\n")
        assertEquals(43, shell(command(sha, true)).first)
        assertEquals("local\n", file.readText())
        file.writeText("old\n")
        ok("git branch unrelated && git switch unrelated")
        assertEquals(41, shell(command(sha, true)).first)
        ok("git switch main")
        assertTrue(ok(command(sha, true)).contains("+new"))
        assertTrue(ok("git branch --show-current").startsWith("dot/review-"))
        assertEquals(sha, ok("git rev-parse main"))
        assertEquals("new\n", file.readText())
        assertEquals("M  main.kt", ok("git status --porcelain"))
        val tests = File(repo, "tests").apply { mkdir() }
        val runTests = GitHubWorkspace.pythonTestsCommand(project.fullName).removePrefix("shell: ")
        assertEquals(45, shell(runTests).first)
        val test = File(tests, "test_repair.py")
        test.writeText("from pathlib import Path\nimport unittest\nclass Repair(unittest.TestCase):\n    def test_patch(self): self.assertEqual(Path('main.kt').read_text().strip(), 'new')\n")
        assertTrue(ok(runTests).contains("Ran 1 test"))
        test.writeText(test.readText().replace("'new'", "'different'"))
        assertEquals(1, shell(runTests).first)
    }
}
