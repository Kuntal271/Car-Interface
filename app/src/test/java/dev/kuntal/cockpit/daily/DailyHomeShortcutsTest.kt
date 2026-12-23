package dev.kuntal.cockpit.daily

import android.Manifest
import android.provider.ContactsContract
import android.telecom.TelecomManager
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.settings.FakeContacts
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.testing.FreshMeg
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * PM item 21, the call shortcut: one tap on "Call Aarav" on Home rings him through the same hand-off as Meg's call, with no question
 * first; when it cannot ring it says why; a contact deleted since shows "Missing" and its tap picks another. The contact is kept as
 * its id on this unit, read from the phone book when shown.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyHomeShortcutsTest : DailyBase() {
    @Before fun book() {
        listOf("cached" to null, "watching" to false).forEach { (f, v) ->
            ContactsReader::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ContactsReader, v)
        }
        FakeContacts.rows = FakeContacts.load()
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        allow(calls = true)
        FreshMeg.reset()                 // she keeps the Application of the test before, whose calls and contacts these are not
    }

    @After fun nothingLeftOpen() = dev.kuntal.cockpit.voice.android.OpenedApps.backInFront()     // process-wide: the next test starts clean

    private fun allow(calls: Boolean) {
        val s = shadowOf(app)
        s.grantPermissions(Manifest.permission.READ_CONTACTS)
        if (calls) s.grantPermissions(Manifest.permission.CALL_PHONE) else s.denyPermissions(Manifest.permission.CALL_PHONE)
    }

    private fun shortcut(id: String) = settings { it.copy(home = HomeLayout().withLink(0, id)) }
    private val dialled get() = shadowOf(app.getSystemService(TelecomManager::class.java)).allOutgoingCalls.map { it.address.schemeSpecificPart.filter(Char::isDigit) }

    @Test fun callAaravRingsHimWithNoQuestion() {
        shortcut(HomeLayout.CALL + "11")
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Call Aarav") })
        d.tap("Call Aarav")
        d.waitFor { dialled.isNotEmpty() }                       // the number is looked up on the io thread
        assertEquals("rung at once", listOf("919876543210"), dialled)
        assertTrue("and says so: ${d.texts()}", d.waitFor { d.texts().any { "Calling Aarav Mehta" in it } })
    }

    @Test fun withoutTheCallPermissionTheDialerOpensAndItSaysToTapCall() {
        allow(calls = false)
        shortcut(HomeLayout.CALL + "11")
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Call Aarav") })
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        d.tap("Call Aarav")
        // The number is looked up on the io thread, so the dialer opens a moment after the tap.
        val opened = mutableListOf<android.content.Intent>()
        val dialer = d.waitFor {
            opened += generateSequence { shadowOf(app).nextStartedActivity }
            opened.any { it.action == android.content.Intent.ACTION_DIAL }
        }
        assertTrue("the dialer with the number: $opened", dialer)
        assertTrue("nothing rung by itself", dialled.isEmpty())
        assertTrue("why: ${d.texts()}", d.waitFor { d.texts().any { "Tap Call" in it } })
    }

    @Test fun aContactDeletedSinceShowsMissingAndItsTapPicksAnother() {
        shortcut(HomeLayout.CALL + "999")
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Missing") })
        d.tap("Missing")
        assertTrue("Settings > Home: ${d.texts()}", d.waitFor { d.has("Big tiles") })
        assertTrue("nothing rung", dialled.isEmpty())
    }
}
