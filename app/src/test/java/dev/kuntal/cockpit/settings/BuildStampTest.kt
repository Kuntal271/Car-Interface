package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.data.BuildStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night round S20: a build number that only goes up, above every build before it (the owner's v46 was version 1). */
class BuildStampTest {
    @Test fun theNumberOnlyGoesUpAndIsAboveEveryEarlierBuild() {
        val xmas = 1_766_620_800L                                   // 25 Dec 2025, 00:00 UTC
        assertTrue(BuildStamp.code(xmas) > BuildStamp.FIRST)
        assertTrue("a later commit, a higher number", BuildStamp.code(xmas + 60) > BuildStamp.code(xmas))
        assertTrue("fits Android's version code for centuries", BuildStamp.code(xmas * 2) > 0)
        assertEquals("an unknown time is still above version 1", 2, BuildStamp.code(0))
    }

    @Test fun aboutSaysTheBuildInWords() {
        assertEquals("Build 29444160, f6803b7", BuildStamp.line("29444160 f6803b7"))
        assertEquals("a debug build has no number of its own", "", BuildStamp.line(""))
    }
}
