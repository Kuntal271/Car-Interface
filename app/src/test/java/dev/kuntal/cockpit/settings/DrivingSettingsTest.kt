package dev.kuntal.cockpit.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.Built
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.DrivingRow
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.DrivingPage
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Settings > Driving and Meg's hearing (backlog 6 and 0): the fields, what a damaged file reads as, and the page that shows only what is built. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrivingSettingsTest {
    private companion object {
        const val CHIPS_FROM = 600f
        const val ROW_HALF = 30f
        const val CHIP_PAD = 26f
        const val GAP = 8f
    }

    @Test fun theDefaultsAreOffTwoHoursOffLeaveItAndTheBestEars() {
        val s = Settings()
        assertEquals(DrivingChoices.OFF, s.speedReminderKmh)
        assertEquals(2, s.breakReminderH)
        assertEquals(SpeedVolume.Off, s.speedVolume)
        assertEquals(DrivingChoices.LEAVE_IT, s.startVolume)
        assertEquals(Hearing.Best, s.hearing)
    }

    @Test fun everyFieldSurvivesARestart() {
        val s = Settings(speedReminderKmh = 100, breakReminderH = 3, speedVolume = SpeedVolume.High, startVolume = 12, hearing = Hearing.Phone)
        assertEquals(s, Settings.fromMap(s.toMap()))
        assertEquals("4", s.toMap()["schema"])
    }

    @Test fun aDamagedValueFallsBackToItsDefault() {
        val junk = mapOf("speedReminder" to "999", "breakReminder" to "5", "speedVolume" to "Loud", "startVolume" to "77", "hearing" to "Cloud")
        val s = Settings.fromMap(junk)
        assertEquals(DrivingChoices.OFF, s.speedReminderKmh)
        assertEquals(2, s.breakReminderH)
        assertEquals(SpeedVolume.Off, s.speedVolume)
        assertEquals(DrivingChoices.LEAVE_IT, s.startVolume)
        assertEquals("a damaged choice never sends audio away", Hearing.Phone, s.hearing)
        for (j in listOf("", "-5", "NaN", "abc", "2147483648")) {
            val t = Settings.fromMap(mapOf("speedReminder" to j, "breakReminder" to j, "startVolume" to j))
            assertEquals(j, Settings(), t)
            assertEquals(j, t, t.sanitized())
        }
    }

    @Test fun anOlderFileReadsAsTheDefaults() {
        val old = Settings().toMap() - listOf("speedReminder", "breakReminder", "speedVolume", "startVolume", "hearing")
        assertEquals(Settings(), Settings.fromMap(old))
    }

    /** Every install before version 4 stored "Phone" without being asked: it moves to the online ears once; a choice made since stays. */
    @Test fun anInstallFromBeforeMovesToTheOnlineEarsOnceAndAChoiceStays() {
        val before = Settings().toMap() + mapOf("hearing" to "Phone", "schema" to "3")
        val moved = Settings.fromMap(before)
        assertEquals(Hearing.Best, moved.hearing)
        // no build wrote "Phone" without a number: such a file is damaged, and a damaged file never sends sound away (the lead, round 5)
        assertEquals("no number: damaged, the phone's ears", Hearing.Phone, Settings.fromMap(before - "schema").hearing)
        assertEquals("an unreadable number: the same", Hearing.Phone, Settings.fromMap(before + ("schema" to "x")).hearing)
        assertEquals("no hearing key: the default", Settings().hearing, Settings.fromMap(before - "hearing").hearing)
        val chosen = moved.copy(hearing = Hearing.Phone)
        assertEquals("the phone, chosen since, survives every restart", Hearing.Phone, Settings.fromMap(chosen.toMap()).hearing)
        assertEquals("a damaged number does not undo it", Hearing.Phone, Settings.fromMap(chosen.toMap() + ("schema" to "x")).hearing)
    }

    @Test fun anOldCopyDoesNotChangeTheEarsChosenHere() {
        val old = Settings().toMap() + mapOf("hearing" to "Phone", "schema" to "3")
        assertEquals(Hearing.Phone, CopyMerge.settings(Settings(hearing = Hearing.Phone), old).hearing)
        assertEquals(Hearing.Best, CopyMerge.settings(Settings(), old).hearing)
        assertEquals("a choice in a newer copy comes along", Hearing.Phone, CopyMerge.settings(Settings(), Settings(hearing = Hearing.Phone).toMap()).hearing)
    }

    @Test fun limitsShowAsRoundMph() {
        val mph = DrivingChoices.speedChoices(SpeedUnit.MPH)
        assertEquals(listOf("Off", "40", "50", "60", "75"), mph.map { DrivingChoices.speedLabel(it, SpeedUnit.MPH) })
        assertEquals(listOf("Off", "60", "80", "100", "120"), DrivingChoices.speedChoices(SpeedUnit.KMH).map { DrivingChoices.speedLabel(it, SpeedUnit.KMH) })
        for (k in mph) assertEquals("an mph choice is a stored value that survives", k, Settings.fromMap(Settings(speedReminderKmh = k).toMap()).speedReminderKmh)
    }

    @Test fun nothingUnbuiltIsListed() {
        // backlog 8 (team media) built louder with speed and start-up volume, backlog 7 (team car) the speed and break reminders
        assertEquals(DrivingRow.entries.toSet(), Built.DRIVING)
        assertTrue(SettingsPage.Driving in SettingsPage.pages(car = true))
        assertTrue("Lite has the same page", SettingsPage.Driving in SettingsPage.pages(car = false))
        assertTrue(Built.HEARING)
    }

    @Test fun thePageWithEveryRowBuiltShowsTheFourRowsAndAChoiceIsStored() {
        ComposeMain.unstick()
        var s = Settings(speedUnit = SpeedUnit.MPH)
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent { DesignCanvas { DrivingPage(s, { change -> s = change(s) }, DrivingRow.entries.toSet()) } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        val text = screenText(a.window.decorView)
        for (t in listOf("Speed reminder", "Break reminder", "Louder with speed", "Start-up volume", "75", "Leave it", "High", "3 h")) {
            assertTrue("$t: $text", t in text)
        }
        val node = textNodes(a.window.decorView).first { it.first == "75" }.second
        val nodes = textNodes(a.window.decorView)
        // each row's help line ends before that row's first chip begins (a chip's pill is 26 px wider than its label on each side)
        for (help in listOf("Said once, above this", "After this long at the wheel", "The music rises with road noise", "Only ever lowers it")) {
            val h = nodes.first { it.first == help }.second
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            h.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val end = h.boundsInRoot.left + results.single().getLineRight(0)
            val chipsLeft = nodes.filter { (t, n) -> t != help && n.boundsInRoot.left > CHIPS_FROM && Math.abs(n.boundsInRoot.center.y - h.boundsInRoot.center.y) < ROW_HALF }
                .minOf { it.second.boundsInRoot.left } - CHIP_PAD
            assertTrue("\"$help\" ends at $end, under its chips at $chipsLeft", end + GAP <= chipsLeft)
        }
        assertTrue(node.boundsInRoot.right <= a.window.decorView.width)
    }
}
