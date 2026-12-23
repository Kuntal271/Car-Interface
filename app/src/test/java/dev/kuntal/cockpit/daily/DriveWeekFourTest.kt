package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import dev.kuntal.cockpit.CarWatch
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.FakeOfflineDevice
import dev.kuntal.cockpit.data.FakeOfflineStore
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.OfflineArea
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegReminders
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * The week, round four: reminders, stops, kept areas and learned times on one day, through the real MainActivity
 * (docs/teams/findings/drive.md). On the head unit here, on the S24's window in [DriveWeekFourPhoneTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class DriveWeekFourTest : DriveWeekRig() {
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val book get() = ReminderBook.get(app)
    private val wall get() = System.currentTimeMillis()

    @Before fun clean() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
        cleanRecords(); StartVolumeOnce.done = true
        book.remove(book.all().map { it.id })
    }
    @After fun over() {
        audio.mode = AudioManager.MODE_NORMAL; StartVolumeOnce.done = false
        book.remove(book.all().map { it.id })
        OfflineHub.set(null); OfflineHub.open = { null }
    }

    /** What reached the driver now: Meg's words, or the notification when no screen hosts her. */
    private fun told(): List<String> {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return shadowOf(nm).allNotifications.map { it.extras.getCharSequence("android.text").toString() } +
            listOfNotNull((Meg.current()?.ui?.value as? MegUi.Speaking)?.says)
    }

    /** Drives on for [s] seconds, [step] metres a second north from [m0] metres on the last leg; all that was said meanwhile. */
    private fun HomeDriver.go(s: Int, kmh: Float, at: (Int) -> LatLon): Set<String> = buildSet {
        repeat(s) { i -> at(i).let { fix(kmh, it.lat, it.lon) }; settle(1_000); addAll(told()) }
    }

    /** On MG Road, creeping up to the left turn onto 100 Feet Road (77.6186): from about 110 m before it to about 40 m. */
    private fun toTheTurn(i: Int) = LatLon(12.9756, 77.6176 + i * 0.00002)
    /** On MG Road, a kilometre before that turn. */
    private fun farFromIt(i: Int) = LatLon(12.9756, 77.6080 + i * 0.00002)

    private fun started(d: HomeDriver) { startGuiding(); d.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS) }

    @Test fun aReminderWaitsForTheTurnOnOurMap() = reminderAtTheTurn(full = true)
    @Test fun aReminderWaitsForTheTurnOnOurMapInLite() = reminderAtTheTurn(full = false)
    private fun reminderAtTheTurn(full: Boolean) {
        if (!full) lite()
        gpsOn()
        val d = drive("Split")
        started(d)
        d.go(3, 14f) { toTheTurn(it) }
        val p = (maps.nav.state.value as NavState.Guiding).progress
        assertTrue("the turn is near: $p", p != null && p.toNextM < 150.0)
        book.add(wall - 1_000, "call Rahul", Lang.En)
        val said = d.go((MegReminders.TICK_MS / 1_000).toInt() + 1, 14f) { toTheTurn(3 + it) }
        assertEquals("said over the turn", emptyList<String>(), said.filter { "call Rahul" in it })
    }

    /** The control: far from the turn it is said, so the test above hears what there is to hear. */
    @Test fun aReminderFarFromTheTurnIsSaid() {
        gpsOn()
        val d = drive("Split")
        started(d)
        d.go(3, 14f) { farFromIt(it) }
        book.add(wall - 1_000, "call Rahul", Lang.En)
        val said = d.go((MegReminders.TICK_MS / 1_000).toInt() + 1, 14f) { farFromIt(3 + it) }
        assertTrue("$said", said.any { "call Rahul" in it })
    }

    /** "Over your speed" waits for Google Maps' turns; our own map's turns are as near. */
    @Test fun overTheSpeedWaitsForTheTurnOnOurMap() = speed(expect = false) { toTheTurn(it) }
    @Test fun overTheSpeedFarFromTheTurnIsSaid() = speed(expect = true) { farFromIt(it) }
    /** The directions are muted: a test has no speech engine to finish one, and a driver who muted them has the same turns. */
    private fun speed(expect: Boolean, at: (Int) -> LatLon) {
        if (!maps.voiceMuted.value) maps.toggleVoice()
        settings { Settings.fromMap(mapOf("speedReminder" to "60"), carData = false) }
        gpsOn()
        val d = drive("Split")
        started(d)
        d.go(3, 50f, at)
        val said = d.go(30, 70f) { at(3 + it) }
        assertEquals("$said", expect, said.any { it.startsWith("You're over") })
    }

    @Test fun aReminderDueInACallWaitsForItsEnd() {
        lite(); gpsOn()
        val d = drive("Home")
        d.settle(MainActivity.MEG_START_DELAY_MS + CarWatch.FIRST_ALERT_AFTER_MS)
        audio.mode = AudioManager.MODE_IN_CALL
        book.add(wall - 1_000, "call Rahul", Lang.En)
        assertFalse(d.go(35, 40f) { farFromIt(it) }.any { "call Rahul" in it })
        audio.mode = AudioManager.MODE_NORMAL
        assertTrue(d.go(20, 40f) { farFromIt(40 + it) }.any { "call Rahul" in it })
    }

    /** The unit stood for a day: Meg's notes page still shows the reminder, and says what became of it. */
    @Test fun theNotesPageSaysAReminderWasMissed() {
        book.add(wall - 20 * 3_600_000L, "call Rahul", Lang.En)
        book.mark(book.all().single().id, missed = true)
        val t = notesPage().texts()
        assertTrue("$t", t.any { "call Rahul" in it })
        assertFalse("promised, and never said: $t", t.any { "when it next starts" in it })
    }

    @Test fun theNotesPageSaysWhichDay() {
        book.add(wall + 40 * 3_600_000L, "pick up the cake", Lang.En)
        val row = notesPage().texts().single { "said while Cockpit is open" in it }
        assertTrue("a time without its day: $row", Regex("tomorrow|days|Mon|Tue|Wed|Thu|Fri|Sat|Sun|Dec|Jan").containsMatchIn(row))
    }

    /** Guard's review: the notes' "Forget all" is named for the notes, and the reminders have their own two-tap "Cancel all". */
    @Test fun remindersHaveTheirOwnCancelAll() {
        book.add(wall + 3_600_000L, "pick up the cake", Lang.En)
        book.add(wall + 7_200_000L, "call Rahul", Lang.En)
        val d = notesPage()
        assertTrue("${d.texts()}", d.has("Cancel all reminders"))
        d.tap("Cancel all reminders"); d.settle(300)
        assertEquals(2, book.all().size)                         // one tap arms it
        d.tap("Tap to confirm"); d.settle(300)
        assertTrue("${book.all()}", book.all().isEmpty())
    }

    private fun notesPage() = page("notes")
    private fun page(key: String) = drive("Settings").also { it.m.start("Settings", mapOf("page" to key)); it.settle(1_000) }

    private fun area(id: Long, name: String, s: AreaState) = OfflineArea(id, name, wall, 9L shl 20, 40, 100, s, false)

    private fun mapsPage(vararg a: OfflineArea): HomeDriver {
        OfflineHub.set(OfflineKeeper(FakeOfflineStore(a.toList()), FakeOfflineDevice()) { wall }.also { it.start() })
        return page("maps")
    }

    /** Six areas kept: the oldest takes its room on the unit, and there is no way to it. */
    @Test fun everyKeptAreaCanBeSeenAndDeleted() {
        val t = mapsPage(*Array(6) { area(it + 1L, "Area $it", AreaState.Done) }).texts()
        val shown = t.filter { Regex("Area \\d").matches(it) }
        assertTrue("$t", shown.size == 6 || t.any { "more" in it.lowercase() })
    }

    /** Stopped for want of room; the driver frees some and comes back. */
    @Test fun anAreaStoppedByAFullStorageCanGoOn() {
        val a = area(1, "Area of 23 Dec, 14:05", AreaState.Paused)
        val store = FakeOfflineStore(listOf(a))
        OfflineHub.set(OfflineKeeper(store, FakeOfflineDevice()) { wall }.also { it.start() })
        store.progress(a.copy(state = AreaState.FullDisk))
        val d = page("maps")
        assertTrue("${d.texts()}", d.texts().any { "storage is full" in it })
        assertTrue("only Delete is left: ${d.texts()}", d.has("Resume"))
    }

    /** Engine off with a reminder, a petrol stop and a download pending; on again an hour later. */
    @Test fun theEngineOffAndOnKeepsTheReminderTheStopAndTheDownload() = offAndOn(full = true)
    @Test fun theEngineOffAndOnKeepsThemInLite() = offAndOn(full = false)
    private fun offAndOn(full: Boolean) {
        if (!full) lite()
        gpsOn()
        val pump = Destination("HP Petrol", "MG Road", LatLon(12.9756, 77.6126))
        val prefs = app.getSharedPreferences("opennav", Context.MODE_PRIVATE)
        fun line(p: Destination) = listOf(p.name, p.detail, p.at.lat, p.at.lon).joinToString("\t")
        prefs.edit().putString("nav.to", line(dev.kuntal.cockpit.ui.screens.SplitHost.TO)).putLong("nav.to.at", wall - 3_600_000L)
            .putString("nav.stops", line(pump)).commit()
        val store = FakeOfflineStore(listOf(area(1, "Area of 23 Dec, 14:05", AreaState.Paused)))
        OfflineHub.set(OfflineKeeper(store, FakeOfflineDevice()) { wall }.also { it.start() })
        book.add(wall - 30 * 60_000L, "call Rahul", Lang.En)
        ReminderBook.forgetForWeek()
        val d = drive("Split")
        val said = d.go(25, 0f) { farFromIt(it) }
        assertTrue("the reminder, with its time: $said", said.any { "call Rahul" in it && it.startsWith("At ") })
        assertEquals("the stop", listOf("HP Petrol"), maps.nav.stops.list.value.map { it.name })
        assertEquals("the download", listOf("resume 1"), store.did)
    }

    private fun ReminderBook.Companion.forgetForWeek() =
        ReminderBook::class.java.getDeclaredField("one").apply { isAccessible = true }.set(null, null)
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class DriveWeekFourPhoneTest : DriveWeekFourTest()
