package dev.kuntal.cockpit.daily

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings.Global
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.LouderOnce
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.FileParkedStore
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.Parking
import dev.kuntal.cockpit.data.ParkedSpot
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.screens.SplitHost
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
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
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * The week, round three: only what is new since round two. Ready to drive and Home's setup line, the copy from the old phone, where
 * the car was left, the period totals, and louder with speed through a call and a restart (docs/teams/findings/drive.md).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekThreeTest : DriveWeekRig() {
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private var level: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(v) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
    private val parked get() = FileParkedStore(File(app.filesDir, Parking.FILE))

    @Before fun clean() {
        freshMeg(); cleanRecords(); StartVolumeOnce.done = true
        File(app.filesDir, "meg-notes.tsv").delete(); parked.clear()
    }
    @After fun over() { audio.mode = AudioManager.MODE_NORMAL; StartVolumeOnce.done = false }

    private fun freshMeg() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
    }

    private fun settingsPage(name: String): HomeDriver = drive("Settings").also { it.tap(name); it.settle(500) }

    // ---- Ready to drive ------------------------------------------------------------------------------------------------------

    /** Android's own location switch is off for the whole unit: the map says so, and so must the page that promises "OK". */
    @Test fun readyDoesNotCallLocationOkWhileItIsSwitchedOff() {
        lite(); gpsOn(); gps.setLocationEnabled(false)
        val d = settingsPage("Ready to drive")
        assertFalse("location is off for the whole unit: ${d.texts()}", d.has("OK: the map follows the car"))
    }

    /** The microphone refused twice at start-ups: Android no longer asks. The page's Allow must lead somewhere on the first tap. */
    @Test fun readyAllowLeadsSomewhereAfterTheStartsOwnQuestionWasRefusedForGood() {
        lite(); gpsOn()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val d = drive("Settings")
        d.tap("Ready to drive"); d.settle(500)
        // night round S25: the start no longer asks; the page's own first question is the one refused (Android won't ask again)
        val first = d.find("Microphone")!!
        d.seen().filter { it.text == "Allow" }.minBy { kotlin.math.abs(it.cy - first.cy) }.let { d.tapAt(it.cx, it.cy) }
        val ask = checkNotNull(shadowOf(d.m.activity).lastRequestedPermission) { "Allow asks for the microphone" }
        answerNo(d, ask.requestCode, ask.requestedPermissions)
        d.m.pauseResume(); d.settle(500)
        while (shadowOf(app).nextStartedActivity != null) Unit
        val button = listOf("Allow", "App settings").first { d.has(it) }
        val row = d.find("Microphone")!!
        val b = d.seen().filter { it.text == button }.minBy { kotlin.math.abs(it.cy - row.cy) }
        d.tapAt(b.cx, b.cy)
        // Android answers no at once, with no dialog
        shadowOf(d.m.activity).lastRequestedPermission?.takeIf { it !== ask }?.let { answerNo(d, it.requestCode, it.requestedPermissions) }
        d.settle(500)
        val page = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        assertTrue("\"$button\" did nothing the driver can see", page)
    }

    private fun answerNo(d: HomeDriver, code: Int, perms: Array<String>) =
        d.m.activity.onRequestPermissionsResult(code, perms, IntArray(perms.size) { PackageManager.PERMISSION_DENIED })

    @Test fun homesSetupLineOpensReadyAndGoesOnceBothAreAllowedInLite() { lite(); firstDay() }

    @Test fun homesSetupLineOpensReadyAndGoesOnceBothAreAllowedInTheFullApp() = firstDay()

    private fun firstDay() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        val line = d.texts().first { "to set up" in it }
        val said = line.takeWhile(Char::isDigit).toInt()
        d.tap(line); d.settle(500)
        assertTrue("${d.texts()}", d.has("Microphone") && d.has("Internet"))
        val page = d.texts().first { "missing" in it }.takeWhile(Char::isDigit).toInt()
        assertEquals("Home and the page count the same", page, said)
        gpsOn(); shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        d.m.pauseResume(); d.tap("Home", inDock = true); d.settle(500)
        assertTrue("${d.texts()}", d.texts().none { "to set up" in it })
    }

    // ---- the copy from the old phone -------------------------------------------------------------------------------------------

    /** A head unit without Android's file picker, as Trips' export already knows them. */
    @Test fun aUnitWithNoFilePickerSaysSoInsteadOfStopping() {
        val d = settingsPage("About")
        shadowOf(app).checkActivities(true)
        val fell = listOf("Save", "Open").filter { b ->
            val before = d.m.failures.size
            // an error in a tap goes to the process's handler, which the harness keeps: on a unit it ends the launcher
            d.m.act(b) { d.tap(b); d.settle(500) }
            d.m.failures.size > before
        }
        assertEquals("the launcher stops: ${d.m.failures.map { it.error?.cause ?: it.error }}", emptyList<String>(), fell)
    }

    /** Forty notes on the old phone, each on its own subject (she keeps one note per subject), brought in with [taps] on Add. */
    private fun bringNotes(taps: Int): HomeDriver {
        lite()
        val copy = File(app.cacheDir, "cockpit-copy.txt")
        copy.writeText(CopyFormat.write("the old phone", mapOf("notes" to (1..40).map { "$it\t${1_790_000_000_000L + it * 60_000L}\tshelf$it holds box$it" })))
        val d = settingsPage("About")
        d.tap("Open")
        val pick = checkNotNull(shadowOf(d.m.activity).nextStartedActivityForResult) { "the file picker" }
        shadowOf(d.m.activity).receiveResult(pick.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(copy)))
        assertTrue("${d.texts()}", d.waitReal(5_000) { d.has("This copy holds 40 notes") })
        val add = d.find("Add")!!
        repeat(taps) { d.m.tapDesign(add.cx, add.cy, TAP_MS) }
        assertTrue("${d.texts()}", d.waitReal(5_000) { d.texts().any { it.startsWith("Added ") } })
        d.waitReal(1_000) { false }
        return d
    }

    @Test fun aCopyBringsEveryNote() {
        val d = bringNotes(taps = 1)
        assertEquals(40, Meg.get(app).memos.all().size)
        assertTrue("${d.texts()}", d.has("Added 40 notes"))
    }

    /** Only the notes: the count the page then shows depends on how the two taps race (drive.md, round 3, "Seen"). */
    @Test fun aSecondTapOnAddLosesAndDoublesNothing() {
        bringNotes(taps = 2)
        assertEquals("each note once", 40, Meg.get(app).memos.all().size)
    }

    /** The unit's own note is from today; the phone still has last month's on the same subject. */
    @Test fun anOlderNoteFromThePhoneDoesNotReplaceTheUnitsNewerOne() {
        val today = System.currentTimeMillis()
        Meg.get(app).memos.add("my locker code is 57", today)
        val old = "1\t${today - 30L * 24 * 3_600_000}\tmy locker code is 42"
        val read = CopyFormat.read(1L) { CopyFormat.write("the old phone", mapOf("notes" to listOf(old))) }
        CockpitCopyIo.bringIn(app, read as CopyFormat.Read.Ok)
        val notes = Meg.get(app).memos.all().map { it.text }
        assertTrue("today's code is gone: $notes", "my locker code is 57" in notes)
    }

    /** The map keeps five recent places: what a copy says it added must be there to tap. */
    @Test fun placesSaidToBeAddedAreOnTheMap() {
        val prefs = app.getSharedPreferences("opennav", Context.MODE_PRIVATE)
        fun place(n: String) = listOf(n, "Bengaluru", "12.97", "77.59").joinToString("\t")
        prefs.edit().putString("nav.recents", (1..5).joinToString("\n") { place("Mine $it") }).commit()
        val read = CopyFormat.read(1L) { CopyFormat.write("the old phone", mapOf("places" to (1..5).map { place("Theirs $it") })) }
        val said = CockpitCopyIo.bringIn(app, read as CopyFormat.Read.Ok).places
        gpsOn(); val d = drive("Split"); fix(0f); d.settle(1_000); d.tap("Where to?")
        val there = maps.nav.recents.value.count { it.name.startsWith("Theirs") }
        assertEquals("said to be added, against what the map has: ${maps.nav.recents.value.map { it.name }}", there, said)
    }

    // ---- where did I park --------------------------------------------------------------------------------------------------------

    @Test fun whereDidIParkIsAnsweredAndForgotten() {
        lite(); gpsOn()
        parked.put(ParkedSpot(LatLon(SplitHost.CAR.lat + 0.003, SplitHost.CAR.lon), System.currentTimeMillis() - 40 * 60_000L))
        val d = drive("Split")
        fix(0f); d.settle(1_000)
        assertTrue(said(d, "where did I park"), said(d, "where did I park").let { "40 minutes ago" in it && "330 metres" in it })
        said(d, "forget where I parked")
        assertEquals(null, parked.get())
        assertFalse(said(d, "where did I park"), "You parked" in said(d, "where did I park"))
    }

    private fun said(d: HomeDriver, words: String): String {
        Meg.get(app).inject(words)
        d.waitReal(2_000) { Meg.get(app).ui.value is MegUi.Speaking }
        return (Meg.get(app).ui.value as? MegUi.Speaking)?.says.orEmpty().also { Meg.get(app).cancel(); d.settle(300) }
    }

    // ---- the week's totals, with a drive over midnight ------------------------------------------------------------------------------

    @Test fun aDriveOverMidnightIsOneDriveInTheWeek() {
        lite()
        val start = LocalDate.now().minusDays(2).atTime(23, 50).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        FileTripStore(File(app.filesDir, "trips.tsv")).add(
            TripRecord(start, start, start + 30 * 60_000L, 18.0, 36.0, 61.0, null, null, List(360) { TripPoint(36.0, null) }, emptyList()),
        )
        val d = drive("Trips"); d.settle(1_000)
        d.tap("Week"); d.settle(500)
        val t = d.texts()
        assertTrue("$t", t.any { "1 drive" in it && "30 min" in it })
        assertTrue("$t", t.any { "23:50" in it && "00:20" in it })
    }

    // ---- louder with speed --------------------------------------------------------------------------------------------------------

    private fun loud(d: HomeDriver, kmh: Float, until: () -> Boolean) = d.waitReal(20_000) { fix(kmh); d.settle(1_100); until() }

    @Test fun louderOnTheHighwayHeldInACallBackAtTheTollAndAfterARestart() {
        lite(); gpsOn(); level = 6
        settings { it.copy(speedVolume = SpeedVolume.High) }
        val d = drive("Home")
        assertTrue("raised at 100 km/h: $level", loud(d, 100f) { level == 9 })
        audio.mode = AudioManager.MODE_IN_CALL
        repeat(4) { fix(0f); d.waitReal(1_100) { false }; d.settle(1_600) }
        assertEquals("nothing moves in a call", 9, level)
        audio.mode = AudioManager.MODE_NORMAL
        assertTrue("back to the driver's at a standstill: $level", loud(d, 0f) { level == 6 })
        assertTrue("raised again: $level", loud(d, 100f) { level == 9 })
        LouderOnce::class.java.getDeclaredField("rule").apply { isAccessible = true }.set(LouderOnce, null)       // the process was killed
        val again = drive("Home")
        assertTrue("the restart kept the driver's own level: $level", loud(again, 0f) { level == 6 })
    }

    @Test fun louderDoesItWithoutAVolumeCardOverTheMap() {
        lite(); gpsOn(); level = 6
        settings { it.copy(speedVolume = SpeedVolume.High) }
        val d = drive("Split")
        fix(0f); d.settle(1_200)
        val cards = mutableListOf<Int>()
        loud(d, 100f) { if (d.has("Volume")) cards += level; level == 9 }
        assertEquals("raised", 9, level)
        assertEquals("a card over the turn at each step nobody asked for, at levels", emptyList<Int>(), cards)
    }

    /** Android ends Cockpit behind Maps on the highway; HOME starts it again. It is not the start of the unit (BOOT_COUNT is the same). */
    @Test fun theStartUpVolumeDoesNotTurnTheMusicDownMidDrive() {
        lite()
        Global.putInt(app.contentResolver, Global.BOOT_COUNT, 7)
        settings { it.copy(startVolume = 8) }
        StartVolumeOnce.done = false; level = 12
        drive("Home").settle(1_000)
        assertEquals("lowered at the unit's start", 4, level)
        level = 12                                                             // the driver turns it up for the road
        StartVolumeOnce.done = false                                           // a new process
        drive("Home").settle(1_000)
        assertEquals("the same drive", 12, level)
    }

    private companion object { const val TAP_MS = 40L }
}
