package com.nexusforge.ide

import org.junit.Assert.*
import org.junit.Test

class DotCommandPlannerTest {
    @Test fun toolRequestBecomesPackageInstallation() {
        val command = DotCommandPlanner.plan("installiere alles an Werkzeugen")
        assertNotNull(command)
        assertTrue(command!!.startsWith("pkg update -y && pkg install -y"))
        assertTrue(command.contains("proot-distro"))
    }
    @Test fun ubuntuInstallationIsExplicit() {
        assertEquals("pkg install -y proot-distro && proot-distro install ubuntu", DotCommandPlanner.plan("Installiere Ubuntu"))
    }
    @Test fun directCommandIsPreserved() {
        assertEquals("proot-distro login ubuntu", DotCommandPlanner.plan("proot-distro login ubuntu"))
        assertEquals("pwd", DotCommandPlanner.plan("shell: pwd"))
    }
    @Test fun unknownAndNegatedRequestsAreRejected() {
        assertNull(DotCommandPlanner.plan("mach irgendetwas"))
        assertNull(DotCommandPlanner.plan("installiere keine Werkzeuge"))
        assertNull(DotCommandPlanner.plan("shell: pwd\nls"))
    }
}
