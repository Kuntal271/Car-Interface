package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backlog 13, checked by the PM: the S24's copy brought into the head unit, which already reads its own adapter. */
class CopyFromPhoneTest {
    private val unit = Settings(source = SourceKind.ObdBluetooth, btAddress = "AA:BB:CC:DD:EE:FF", demoData = false).sanitized()

    @Test fun `the demo's copy leaves the unit on its own adapter, with no demo data`() {
        val got = CopyMerge.settings(unit, Settings(source = SourceKind.Simulator, demoData = true).toMap())
        assertEquals(SourceKind.ObdBluetooth, got.source)
        assertEquals("AA:BB:CC:DD:EE:FF", got.btAddress)
        assertFalse(got.demoData)
    }

    @Test fun `Lite's copy leaves the unit on its own adapter`() {
        val got = CopyMerge.settings(unit, Settings(carData = false).sanitized().toMap())
        assertEquals(SourceKind.ObdBluetooth, got.source)
    }

    @Test fun `an app blocked on the unit stays blocked`() {
        val mine = unit.copy(screenBlocked = setOf("com.bank.unit"))
        val got = CopyMerge.settings(mine, unit.copy(screenBlocked = setOf("com.bank.phone")).toMap())
        assertTrue(got.screenBlocked.toString(), "com.bank.unit" in got.screenBlocked)
    }
}
