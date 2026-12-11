package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class ProjectCockpitTest {
    private val repo = GitHubProject("own/example", false, "main", "Kotlin", "2026-01-01", "")
    private val head = "a".repeat(40)
    private val other = "b".repeat(40)
    private fun run(workflow: Long, id: Long, head: String, conclusion: String, status: String = "completed") =
        ProjectCockpit.Run(workflow, id, "Build", head, status, conclusion)

    @Test fun exactHeadAndNewestWorkflowTakePrecedence() {
        val report = ProjectCockpit.render(repo, head, listOf("app/build.gradle.kts", "gradlew", "app/src/test/BuildTest.kt"),
            false, listOf(run(1, 7, other, "success"), run(1, 5, head, "success"), run(1, 6, head, "failure")), false)
        assertTrue(report.contains("GitHub-Standardbranch: main · Commit: $head"))
        assertTrue(report.contains("fehlgeschlagen · Lauf 6"))
        assertTrue(report.contains("1. Lauf 6 öffnen"))
        assertFalse(report.contains("Lauf 5"))
        assertFalse(report.contains("Lauf 7"))
        assertTrue(report.contains("Gradle (Wrapper vorhanden)"))
        assertTrue(report.contains("Testpfade: erkannt (nicht ausgeführt)"))
    }

    @Test fun skippedAndAnotherCommitAreNotGreen() {
        val absent = ProjectCockpit.render(repo, head, emptyList(), false, listOf(run(1, 7, other, "success")), false)
        assertTrue(absent.contains("CI nicht bestätigt"))
        val skipped = ProjectCockpit.render(repo, head, emptyList(), false, listOf(run(1, 7, head, "skipped")), false)
        assertTrue(skipped.contains("übersprungen"))
        assertTrue(skipped.contains("Nicht bestätigte Workflow-Ergebnisse prüfen"))
        assertFalse(skipped.contains("bestanden"))
        val error = ProjectCockpit.render(repo, head, emptyList(), false, null, false)
        assertTrue(error.contains("Leseberechtigung für Actions prüfen"))
    }

    @Test fun limitedTreeNeverTreatsAbsenceAsConfirmedIntegrationGap() {
        val report = ProjectCockpit.render(repo, head, listOf("package.json"), true, emptyList(), true)
        assertTrue(report.startsWith("Integrationsvorschläge: own/example"))
        assertTrue(report.contains("Dateibaum begrenzt"))
        assertFalse(report.contains("Lockdatei festlegen"))
        assertFalse(report.contains("keine Workflow-Dateien gefunden"))
        assertTrue(report.contains("keine Integration eingerichtet"))
    }

    @Test fun integrationAdviceReusesExistingWorkflowAndUsesObservedStack() {
        val report = ProjectCockpit.render(repo, head, listOf("api/pyproject.toml", "package.json", ".github/workflows/test.yml"), false, emptyList(), true)
        assertTrue(report.contains("GitHub Actions wiederverwenden"))
        assertTrue(report.contains("Python-Test-Runner"))
        assertTrue(report.contains("Lockdatei festlegen"))
        assertFalse(report.contains("Nächste Schritte (nach Priorität)"))
    }
}
