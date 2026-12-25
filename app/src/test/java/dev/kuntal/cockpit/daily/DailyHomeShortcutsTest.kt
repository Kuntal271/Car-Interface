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

    @Test fun withoutTheCallPermissionAndroidAsksOverCockpitAndNoDialerOpens() {
        allow(calls = false)
        shortcut(HomeLayout.CALL + "11")
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Call Aarav") })
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        d.tap("Call Aarav")
        // The number is looked up on the io thread, so the question comes a moment after the tap.
        assertTrue("asked", d.waitFor { Manifest.permission.CALL_PHONE in shadowOf(d.m.activity).lastRequestedPermission?.requestedPermissions.orEmpty() })
        val opened = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue("no dialer over the screen: $opened", opened.none { it.action == android.content.Intent.ACTION_DIAL })
        assertTrue("nothing rung by itself", dialled.isEmpty())
    }

    /** The phone book synced again: what Android's Bluetooth sync does, the contacts deleted and put back under new ids. */
    private fun resync(d: HomeDriver, rows: List<List<String>>) {
        FakeContacts.rows = rows
        app.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
        d.settle()
    }
    private fun row(id: Int, name: String, number: String, key: String? = null) = listOfNotNull("$id", name, number, "2", key)

    @Test fun aContactGivenANewIdIsStillTheOneRung() {
        shortcut(HomeLayout.CALL + "11")
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Call Aarav") })
        resync(d, listOf(row(12, "Amma", "+91 98450 11111")))
        assertTrue("away with the phone: ${d.texts()}", d.waitReal(5_000) { d.has("Missing") })
        resync(d, listOf(row(12, "Amma", "+91 98450 11111"), row(91, "Aarav Mehta", "+91 98765 43210")))
        assertTrue("back with it: ${d.texts()}", d.waitReal(5_000) { d.has("Call Aarav") })
        d.tap("Call Aarav")
        assertTrue("${d.texts()}", d.waitReal(5_000) { dialled.isNotEmpty() })
        assertEquals(listOf("919876543210"), dialled)
        assertEquals("the settings hold the id alone: they travel in a copy", "call:11", stored.home.links[0])
    }

    @Test fun twoPeopleOfThatNameAreNotGuessedBetweenButTheLastingKeyTellsThemApart() {
        val find = { dev.kuntal.cockpit.HomeContacts.find(app, 11)?.id }
        FakeContacts.rows = listOf(row(11, "Aarav Mehta", "1111", "k-1"))
        assertEquals(11L, find())
        ContactsReader.forget()
        FakeContacts.rows = listOf(row(90, "Aarav Mehta", "2222"), row(91, "Aarav Mehta", "1111"))
        assertEquals("either could be meant", null, find())
        ContactsReader.forget()
        FakeContacts.rows = listOf(row(90, "Aarav Mehta", "2222", "k-2"), row(91, "Aarav M.", "1111", "k-1"))
        assertEquals(91L, find())
    }

    /** Who the shortcut for id 11 rings once the phone book holds [rows]. */
    private fun found(vararg rows: List<String>): Long? {
        FakeContacts.rows = rows.toList()
        ContactsReader.forget()
        return dev.kuntal.cockpit.HomeContacts.find(app, 11)?.id
    }

    @Test fun theOtherPersonOfThatNameIsNeverRungInstead() {
        val other = row(12, "Aarav Mehta", "2222", "k-2")
        assertEquals(11L, found(row(11, "Aarav Mehta", "1111", "k-1"), other))
        assertEquals("the one meant was deleted", null, found(other))
        assertEquals("back under a new id, known by the key", 91L, found(row(91, "Aarav Mehta", "1111", "k-1"), other))
    }

    @Test fun aHalfSyncedBookDoesNotTurnTheShortcutToTheOtherPerson() {
        val (one, other) = row(91, "Aarav Mehta", "1111", "k-8") to row(92, "Aarav Mehta", "2222", "k-9")
        assertEquals(11L, found(row(11, "Aarav Mehta", "1111", "k-1"), row(12, "Aarav Mehta", "2222", "k-2")))
        assertEquals("the first of the two is in", 11L, found(row(11, "Aarav Mehta", "1111", "k-1")))
        assertEquals("only the other one is in yet", null, found(other))
        assertEquals("both are", null, found(one, other))
        assertEquals("and halfway again", null, found(other))
    }

    @Test fun aNameMatchIsNotNotedAsThePersonForGood() {
        assertEquals(11L, found(row(11, "Aarav Mehta", "1111", "k-1")))
        val stranger = row(92, "Aarav Mehta", "2222", "k-9")
        assertEquals("the only one of that name", 92L, found(stranger))
        assertEquals("two now: neither is guessed", null, found(row(91, "Aarav Mehta", "1111", "k-8"), stranger))
        assertEquals("the key first noted still counts", 93L, found(row(93, "Aarav Mehta", "1111", "k-1"), stranger))
    }

    @Test fun onePersonSavedTwiceWithTheSameNumberIsStillFoundByTheName() {
        assertEquals(11L, found(row(11, "Aarav Mehta", "1111", "k-1"), row(12, "Aarav Mehta", "11 11", "k-2")))
        assertEquals(91L, found(row(91, "Aarav Mehta", "1111", "k-8")))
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
