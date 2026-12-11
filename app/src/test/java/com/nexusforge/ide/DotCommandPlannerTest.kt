package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class DotCommandPlannerTest {
    @Test fun toolSectionsCoverTheCatalogAndHaveAFallback() {
        val categories = DotToolCatalog.tools.groupBy { DotToolCategory.forTool(it.id) }
        assertFalse(categories.containsKey(DotToolCategory.OTHER))
        assertEquals(DotToolCatalog.tools.size, categories.values.sumOf { it.size })
        assertEquals(DotToolCategory.FILES, DotToolCategory.forTool("files"))
        assertEquals(DotToolCategory.DEVELOPMENT, DotToolCategory.forTool("git_status"))
        assertEquals(DotToolCategory.OTHER, DotToolCategory.forTool("future_tool"))
    }

    @Test fun toolRequestBecomesPackageInstallation() {
        val command = DotCommandPlanner.plan("installiere alles an Werkzeugen")
        assertNotNull(command)
        assertTrue(command!!.contains("apt update && apt full-upgrade -y && pkg install -y"))
        assertTrue(command.contains("/usr/bin/apt-get install -y"))
        assertTrue(command.contains("/etc/os-release"))
        assertTrue(command.contains("openssh-client"))
        assertTrue(command.contains("proot-distro"))
    }
    @Test fun ubuntuInstallationIsExplicit() {
        val command = DotCommandPlanner.plan("Installiere Ubuntu")!!
        assertTrue(command.contains("pkg install -y proot-distro && proot-distro install ubuntu"))
        assertTrue(command.contains("Ubuntu ist bereits aktiv"))
    }
    @Test fun directCommandIsPreserved() {
        assertEquals("proot-distro login ubuntu", DotCommandPlanner.plan("proot-distro login ubuntu"))
        assertEquals("pwd", DotCommandPlanner.plan("shell: pwd"))
    }
    @Test fun environmentSpecificUpdatesAndInteractiveLogin() {
        val update = DotCommandPlanner.plan("Aktualisiere Pakete")!!
        assertTrue(update.contains("apt full-upgrade -y"))
        assertTrue(update.contains("/usr/bin/apt-get upgrade -y"))
        assertTrue(DotCommandPlanner.isInteractive(DotCommandPlanner.plan("Starte Ubuntu")!!))
        assertFalse(DotCommandPlanner.isInteractive(update))
        assertEquals("exit", DotCommandPlanner.plan("exit"))
    }
    @Test fun unknownAndNegatedRequestsAreRejected() {
        assertNull(DotCommandPlanner.plan("mach irgendetwas"))
        assertNull(DotCommandPlanner.plan("installiere keine Werkzeuge"))
        assertNull(DotCommandPlanner.plan("shell: pwd\nls"))
    }
    @Test fun conversationalRequestsTranslateToRealSteps() {
        assertEquals("pwd", DotToolCatalog.resolve("Kannst du mir zeigen den aktuellen Pfad?")?.single()?.command ?: DotToolCatalog.resolve("Kannst du mir den aktuellen Pfad zeigen?")?.single()?.command)
        assertEquals("ls -la", DotToolCatalog.resolve("Bitte zeig mir die Dateien!")!!.single().command)
        assertEquals("git status --short --branch", DotToolCatalog.resolve("Wie ist der Git Status?")!!.single().command)
        assertEquals("cd -- '/root/villaforge' && pwd", DotToolCatalog.resolve("Wechsle in den Ordner /root/villaforge")!!.single().command)
        assertEquals("ls -la -- 'my project'", DotToolCatalog.resolve("Zeige Dateien im Ordner my project")!!.single().command)
        val steps = DotToolCatalog.resolve("Finde meine Projektdateien und danach teste das Node Projekt")!!
        assertEquals(3, steps.size)
        assertTrue(steps.first().command.startsWith("find ."))
        assertEquals("npm test", steps.last().command)
    }
    @Test fun unsupportedProseAndUnsafePathsAreNotExecuted() {
        assertNull(DotToolCatalog.resolve("Installiere keine Werkzeuge"))
        assertNull(DotToolCatalog.resolve("Wechsle in den Ordner /tmp; id"))
        assertNull(DotToolCatalog.resolve("Erstelle einen Ordner $(id)"))
        assertNull(DotToolCatalog.resolve("Wechsle in den Ordner ../other"))
        assertNull(DotToolCatalog.resolve("Zeige Dateien und danach irgendwas unbekanntes"))
        assertNull(DotToolCatalog.resolve("shell: pwd"))
        assertTrue(DotToolCatalog.tools.size >= 40)
        assertEquals(DotToolCatalog.tools.size, DotToolCatalog.tools.map { it.id }.distinct().size)
    }
}
