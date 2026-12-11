package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class DotCommandPlannerTest {
    @Test fun ollamaDiagnosticsStayLocalAndDoNotInstallOrDownloadAnything() {
        val preflight = DotToolCatalog.resolve("Prüfe Ollama")!!.single().command
        val probe = DotToolCatalog.resolve("Teste Ollama offline")!!.single().command
        assertEquals(DotToolCategory.SERVICES, DotToolCategory.forTool("ollama_test"))
        assertTrue(preflight.contains("dpkg --audit"))
        assertTrue(preflight.contains("dpkg --print-architecture"))
        assertTrue(preflight.contains("aarch64|x86_64"))
        assertTrue(preflight.contains("apt-cache show ollama"))
        assertTrue(probe.contains("http://127.0.0.1:11434/api/tags"))
        assertTrue(probe.contains("http://127.0.0.1:11434/api/generate"))
        assertTrue(probe.contains("curl -q --noproxy"))
        assertTrue(probe.contains("set -o pipefail"))
        assertFalse(probe.contains("--location"))
        assertFalse(probe.contains("Authorization"))
        assertFalse(preflight.contains("&& pkg install"))
        assertFalse(probe.contains("&& ollama pull"))
    }

    @Test fun startupMaintenanceIsRateLimitedAndKeepsExistingPackages() {
        val hour = 3_600_000L
        val attempt = 50 * hour
        assertTrue(DotToolMaintenance.due(attempt, 0, 0))
        assertFalse(DotToolMaintenance.due(attempt + hour - 1, attempt, 0))
        assertTrue(DotToolMaintenance.due(attempt + hour, attempt, 0))
        assertFalse(DotToolMaintenance.due(attempt + 24 * hour - 1, attempt, attempt + 1))
        assertTrue(DotToolMaintenance.due(attempt + 24 * hour, attempt, attempt + 1))
        val script = DotToolMaintenance.script()
        assertTrue(script.contains("--no-remove --with-new-pkgs -y upgrade"))
        assertTrue(script.contains("--force-confold"))
        assertTrue(script.contains("dpkg-query"))
        assertTrue(script.contains("probe ffmpeg -version"))
        assertTrue(script.contains("magick"))
        assertFalse(script.contains("--allow-unauthenticated"))
        assertEquals(DotToolMaintenance.packages.size, DotToolMaintenance.packages.distinct().size)
        assertTrue(DotToolMaintenance.isManualRequest("Bitte installiere alle Werkzeuge!"))
        assertFalse(DotToolMaintenance.isManualRequest("Installiere keine Werkzeuge"))
        assertFalse(DotToolMaintenance.isManualRequest("Installiere alle Werkzeuge und führe einen Befehl aus"))
    }

    @Test fun firstStartRespectsExplicitChoiceAndStopsAfterSuccessfulProvisioning() {
        val toolset = DotToolMaintenance.TOOLSET_VERSION
        assertEquals(DotToolMaintenance.Mode.FIRST_START, DotToolMaintenance.mode(null, 0))
        assertEquals(DotToolMaintenance.Mode.OFF, DotToolMaintenance.mode(null, toolset))
        assertEquals(DotToolMaintenance.Mode.OFF, DotToolMaintenance.mode(false, 0))
        assertEquals(DotToolMaintenance.Mode.MAINTENANCE, DotToolMaintenance.mode(true, toolset))
        assertTrue("npm" in DotToolMaintenance.packages)
        val script = DotToolMaintenance.script(maintenance = false)
        assertTrue(script.contains("aarch64|x86_64"))
        assertTrue(script.contains("probe ollama --version"))
        assertFalse(script.contains("ollama pull"))
        assertFalse(script.contains("ollama serve"))
        assertFalse(script.contains("proot-distro install"))
    }

    @Test fun receiptAcceptsExactNonceWithTerminalPaddingAndRealExitCode() {
        val receipt = DotShellReceipt("ad4cbbcc41dd")
        assertNull(receipt.completion(receipt.wrap("true")))
        assertNull(receipt.completion("D+E:wrong-session:0"))
        assertNull(receipt.completion("D+E:ad4cbbcc41dd:256"))
        assertNull(receipt.completion("output D+E:ad4cbbcc41dd:0"))
        assertEquals("0", receipt.completion("media output\r\n  D+E:ad4cbbcc41dd:0  \r\n~ $")?.groupValues?.get(1))
        assertEquals("1", receipt.completion("D+B:ad4cbbcc41dd\nD+E:ad4cbbcc41dd:1\n~ $")?.groupValues?.get(1))
    }

    @Test fun registeredMediaInstallPreservesConfigWithoutPrompting() {
        val steps = DotToolCatalog.resolve("Installiere Medienwerkzeuge")!!
        for (command in listOf(steps[1].command, steps[2].command)) {
            assertTrue(command.contains("DEBIAN_FRONTEND=noninteractive apt"))
            assertTrue(command.contains("DEBIAN_FRONTEND=noninteractive /usr/bin/apt-get"))
            assertEquals(2, command.split("Dpkg::Options::=--force-confold").size - 1)
        }
    }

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
