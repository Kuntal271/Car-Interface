package dev.kuntal.cockpit.settings

import android.Manifest
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.ReadyFix
import dev.kuntal.cockpit.data.ReadyItem
import dev.kuntal.cockpit.data.ReadyRows
import dev.kuntal.cockpit.data.ReadyState
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.shell.InstalledApps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Settings > Ready to drive (backlog 20) in the real app: the first page, each row OK or what it costs, the one button that fixes it,
 * read again on return, approximate location not OK, refused for good opening Cockpit's own settings page, and nothing asked by
 * itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ReadyPageTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        InstalledApps::class.java.getDeclaredField("lastQuery").apply { isAccessible = true }.set(InstalledApps, emptyList<Any>())
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
    }

    @After fun end() { m?.finish() }

    private fun open(page: String? = "Ready", keepAsked: Boolean = false): MonkeyHarness {
        ComposeMain.unstick()
        FreshViewModels.reset()
        val extras = buildMap<String, Any> { put("noboot", true); if (page != null) put("page", page) }
        return MonkeyHarness(0).also {
            m = it; it.start("Settings", extras)
            // the start-up's own question was answered with a plain no, which Android would ask again (Robolectric has no rationale)
            if (!keepAsked) { app.getSharedPreferences("ready", 0).edit().clear().commit(); it.leave(); it.comeBack() }   // read again
            it.idle(MonkeyHarness.SETTLE_MS)
        }
    }

    private val text get() = screenText(m!!.activity.window.decorView).joinToString(" | ")

    /** The help line under [title]: the text node just below it. */
    private fun line(title: String): String {
        val nodes = textNodes(m!!.activity.window.decorView)
        val t = nodes.first { it.first == title }.second.boundsInRoot
        return nodes.filter { it.second.boundsInRoot.top > t.top + 4 && Math.abs(it.second.boundsInRoot.left - t.left) < 4 }
            .minBy { it.second.boundsInRoot.top }.first
    }

    /** Taps [label] on the same line as the row titled [row]. */
    private fun tap(label: String, row: String) {
        val nodes = textNodes(m!!.activity.window.decorView)
        val y = nodes.first { it.first == row }.second.boundsInRoot.center.y
        val node = nodes.filter { it.first == label }.minByOrNull { Math.abs(it.second.boundsInRoot.center.y - y - ROW_TO_BTN) }
            ?: error("no \"$label\" on the page: $text")
        val c = node.second.boundsInRoot.center
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
    }

    // ---- the words and the button of each state -------------------------------------------------------------------------------

    @Test fun eachStateSaysWhatItCostsAndOffersOneFix() {
        val approx = ReadyRows.row(ReadyItem.Location, ReadyState.Approximate)
        assertFalse("approximate is not OK", approx.ok)
        assertTrue(approx.line, "approximate" in approx.line.lowercase() && "can't follow" in approx.line)
        assertEquals(ReadyFix.Ask, approx.fix)
        val none = ReadyRows.row(ReadyItem.Music, ReadyState.NotInBuild)
        assertNull("a row this build cannot have has no button", none.button)
        assertTrue(none.line, "Not in this build" in none.line)
        assertEquals(ReadyFix.AppPage, ReadyRows.row(ReadyItem.Mic, ReadyState.Refused).fix)
        assertEquals(ReadyFix.Ask, ReadyRows.row(ReadyItem.Mic, ReadyState.Missing).fix)
        assertNull(ReadyRows.row(ReadyItem.WakeModel, ReadyState.Working).button)
        for (item in ReadyItem.entries) {
            val ok = ReadyRows.row(item, ReadyState.Ok)
            assertTrue(ok.line, ok.line.startsWith("OK"))
            assertNull(ok.button)
            val missing = ReadyRows.row(item, ReadyState.Missing)
            assertTrue("$item says what does not work", missing.line.isNotBlank() && !missing.line.startsWith("OK"))
            assertNotNull("$item has one button", missing.button)
        }
        assertFalse("never asked: not refused", ReadyRows.refusedForGood(asked = false, rationale = false))
        assertFalse("asked, Android would explain again: not refused", ReadyRows.refusedForGood(asked = true, rationale = true))
        assertTrue(ReadyRows.refusedForGood(asked = true, rationale = false))
        val rows = ReadyRows.all(ReadyItem.entries.associateWith { ReadyState.Ok } + (ReadyItem.Music to ReadyState.NotInBuild))
        assertEquals("a row this build cannot have is not counted as missing", "Everything Cockpit needs is allowed", ReadyRows.summary(rows))
    }

    // ---- in the app ------------------------------------------------------------------------------------------------------------

    @Test fun itIsTheFirstPageInTheListAndTheListIsStillEasyToHit() {
        assertEquals(SettingsPage.Ready, SettingsPage.pages(car = true).first())
        assertEquals(SettingsPage.Ready, SettingsPage.pages(car = false).first())
        assertTrue("every page's row is at least a finger high", dev.kuntal.cockpit.ui.screens.SettingsPage.listed(car = true).size.let { n ->
            dev.kuntal.cockpit.ui.screens.settingsListPitch(n) >= MIN_ROW })
        open(page = null)
        // the first row of the list, tapped where the driver would: the page opens with every row
        val nodes = textNodes(m!!.activity.window.decorView)
        val c = nodes.first { it.first == "Ready to drive" }.second.boundsInRoot.center
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
        for (item in ReadyItem.entries) assertTrue("${item.title} listed: $text", item.title in text)
    }

    @Test fun nothingIsAskedByItselfAndAllowAsksAndTheRowIsReadAgainOnReturn() {
        open()
        val before = shadowOf(m!!.activity).lastRequestedPermission
        m!!.idle(MonkeyHarness.SETTLE_MS)
        assertSame("opening the page asks for nothing", before, shadowOf(m!!.activity).lastRequestedPermission)
        assertTrue(line("Microphone"), line("Microphone").startsWith("Meg can't hear you"))
        tap("Allow", row = "Microphone")
        val asked = shadowOf(m!!.activity).lastRequestedPermission
        assertTrue("Allow asks Android for the microphone", asked !== before && Manifest.permission.RECORD_AUDIO in asked.requestedPermissions)
        // the driver allows it in Android's dialog and comes back: the row reads OK without a tap
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        m!!.leave(); m!!.comeBack(); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals("OK: Meg hears you", line("Microphone"))
    }

    /** Night round S6: allowing the microphone from the page starts Meg on return; the dialog only pauses the screen, it never stops it. */
    @Test fun allowingTheMicrophoneHereStartsMegAtOnce() {
        open()
        tap("Allow", row = "Microphone")
        while (shadowOf(app).nextStartedService != null) Unit
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        m!!.pauseResume()                                                    // Android's dialog: a pause, not a stop
        m!!.idle(MonkeyHarness.SETTLE_MS)
        val started = generateSequence { shadowOf(app).nextStartedService }.toList()
        assertTrue("Meg's service started: $started", started.any { it.component?.className?.endsWith("MegService") == true })
        assertEquals("OK: Meg hears you", line("Microphone"))
    }

    @Test fun approximateLocationIsNotOkAndSaysWhy() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        open()
        assertTrue(line("Location (precise)"), line("Location (precise)").startsWith("Only approximate"))
        assertTrue(text, "Make precise" in text)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        m!!.leave(); m!!.comeBack(); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertEquals("OK: the map follows the car", line("Location (precise)"))
    }

    /** Android asks for notifications once, by itself, and never again: here a No is seen, and undone. */
    @Test fun refusedNotificationsAreARowThatOpensTheirPage() {
        val nm = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        nm.setNotificationsEnabled(false)
        open()
        assertTrue(line("Notifications"), line("Notifications").startsWith("Car warnings and reminders can't show"))
        while (shadowOf(app).nextStartedActivity != null) Unit
        tap("Allow", row = "Notifications")
        val page: Intent? = shadowOf(app).nextStartedActivity
        assertEquals(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS, page?.action)
        assertEquals(app.packageName, page?.getStringExtra(AndroidSettings.EXTRA_APP_PACKAGE))
        nm.setNotificationsEnabled(true)
        m!!.leave(); m!!.comeBack(); m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue(line("Notifications"), line("Notifications").startsWith("OK"))
        val low = textNodes(m!!.activity.window.decorView).maxOf { it.second.boundsInRoot.bottom }
        assertTrue("every row fits: $low", low <= m!!.activity.window.decorView.height)
    }

    @Test fun refusedForGoodOpensCockpitsOwnSettingsPage() {
        // asked before, and Android would not explain it again (Robolectric's rationale is false): the dialog won't come back
        ReadyAccess.markAsked(app, listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE))
        open(keepAsked = true)
        assertTrue(text, "Allow" in text)
        val before = shadowOf(m!!.activity).lastRequestedPermission
        while (shadowOf(app).nextStartedActivity != null) Unit
        tap("Allow", row = "Contacts and calls")
        val started: Intent? = shadowOf(app).nextStartedActivity
        assertEquals(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, started?.action)
        assertEquals("package:" + app.packageName, started?.dataString)
        assertSame("no dialog that Android would refuse", before, shadowOf(m!!.activity).lastRequestedPermission)
    }

    private companion object {
        const val MIN_ROW = 56
        const val ROW_TO_BTN = 12f          // a row's title sits a little above the middle of its button
    }
}
