package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DialKeysTest {
    @Test fun aKeyIsAddedTheLastOneTakenOffAndTheNumberEndsAtFifteenDigits() {
        assertEquals("98765 432101", DialKeys.key("98765 43210", '1'))
        assertEquals("98765 4321", DialKeys.key("98765 43210", '<'))
        assertEquals("98765", DialKeys.key("98765 ", '<'))
        assertEquals("", DialKeys.key("", '<'))
        val full = "123456789012345"
        assertEquals(full, DialKeys.key(full, '6'))
    }
}
