package dev.kuntal.cockpit.vehicle

import org.junit.Assert.*
import org.junit.Test

class CommandGuardTest {
    @Test fun allowsConfigAndMode01() {
        listOf("ATZ", "ATE0", "ATSP6", "ATAT1", "0100", "010C", "0120", "03", "07").forEach {
            assertTrue(it, CommandGuard.isAllowed(it))
        }
    }

    @Test fun rejectsEverythingElse() {
        listOf(
            "", "04", "0A", "0300", "0700", "03 ", " 03", "3", "7", "003", "0301", "07\r04", "0902", "1003", "2201F4", "14FFFF", "2EF190", "3101",
            "ATPP 0C SV 00", "ATPP FF ON", "010C\r04",
        ).forEach { assertFalse("should reject: $it", CommandGuard.isAllowed(it)) }
    }
}

class CommandGuardDtcTest {
    /** Reading the fault memory is allowed; clearing it (mode 04) never is, in any spelling. */
    @Test fun faultMemoryReadsAreAllowedButClearingIsNot() {
        assertTrue(CommandGuard.isAllowed("03")); assertTrue(CommandGuard.isAllowed("07"))
        for (bad in listOf("04", "0400", "04 ", " 04", "4", "0403", "03\r04", "07\n04", "0304", "0704", "03;04", "o3", "０３", "03\u0000")) {
            assertFalse("must be refused: $bad", CommandGuard.isAllowed(bad))
        }
    }

    @Test fun everyOtherOneOrTwoByteStringStaysRefused() {
        for (b in 0..255) {
            val s = "%02X".format(b)
            assertEquals(s, s == "03" || s == "07", CommandGuard.isAllowed(s))
        }
    }
}
