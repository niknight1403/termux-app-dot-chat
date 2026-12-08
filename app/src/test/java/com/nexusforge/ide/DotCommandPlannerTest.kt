package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class DotCommandPlannerTest {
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
}
