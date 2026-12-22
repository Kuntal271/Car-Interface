# Product manager: tests behind the ranking

## A copy from the phone brought into the head unit (backlog 13)

Run on `claude/team-settings` at `115dd00`: 3 tests, 3 fail. Two say `expected:<ObdBluetooth> but was:<Simulator>`; the third finds only the
phone's blocked app, `[com.bank.phone]`. For `app/src/test/java/dev/kuntal/cockpit/data/CopyFromPhoneTest.kt`, green once the fix is in:

```kotlin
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
```
