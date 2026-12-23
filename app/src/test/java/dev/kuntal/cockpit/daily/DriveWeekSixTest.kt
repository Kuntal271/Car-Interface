package dev.kuntal.cockpit.daily

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import dev.kuntal.cockpit.StartVolumeOnce
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Settings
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

/**
 * The week, round six: Home saved where the car stands, the odometer's number pad with Meg and with a typing mistake, the demo's
 * invented odometer, and an old install that updates (docs/teams/findings/drive.md). On the head unit here, on the S24's window in
 * [DriveWeekSixPhoneTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class DriveWeekSixTest : DriveWeekRig() {
    private val fuel get() = FileFuelLog(File(app.filesDir, "fuel.tsv"))
    private val home get() = maps.nav.saved.value.home

    @Before fun clean() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
        cleanRecords(); StartVolumeOnce.done = true
        app.getSharedPreferences("opennav", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun over() { StartVolumeOnce.done = false; maps.nav.stop() }

    private fun said(d: HomeDriver, words: String): String {
        Meg.get(app).inject(words)
        d.waitReal(4_000) { Meg.get(app).ui.value is MegUi.Speaking }
        return (Meg.get(app).ui.value as? MegUi.Speaking)?.says.orEmpty().also { Meg.get(app).cancel(); d.settle(300) }
    }

    // ---- Home, where the car stands -------------------------------------------------------------------------------------------------

    private fun setHome(d: HomeDriver, button: String) {
        d.tap("Where to?"); d.settle(500)
        d.tap(button); d.settle(300)
        assertTrue("${d.texts()}", d.has("Here"))
        d.tap("Here"); d.settle(500)
    }

    @Test fun homeInTheGarageThenOutsideThenMoved() {
        lite(); gpsOn()
        val d = drive("Split")
        fix(0f); d.settle(1_000)
        setHome(d, "Set home")
        assertEquals("saved where the car stands: ${d.texts()}", SplitHost.CAR.lat, home?.at?.lat ?: 0.0, 1e-6)
        d.settle(2_000)
        fix(0f, 12.9300, 77.6200); d.settle(1_000)
        d.tap("Edit"); d.settle(300); d.tap("Here"); d.settle(500)
        assertEquals("the new house: ${d.texts()}", 12.9300, home?.at?.lat ?: 0.0, 1e-6)
    }

    /** The driver allowed only "approximate" when Android asked: no fix is ever close enough, however long they wait. */
    @Test fun withApproximateLocationHereSaysWhatWouldHelp() {
        lite()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        gps.setLocationEnabled(true)
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { gps.setProviderEnabled(it, true) }
        val d = drive("Split")
        var i = 0
        fun rough() = gps.simulateLocation(Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = SplitHost.CAR.lat + i++ * 1e-5; longitude = SplitHost.CAR.lon; accuracy = 2_000f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        rough(); d.settle(1_000)
        setHome(d, "Set home")
        d.waitReal(14_000) { rough(); d.settle(1_100); d.texts().any { "Only within" in it || "No position" in it || "precise" in it } }
        assertEquals("nothing saved", null, home)
        val t = d.texts()
        assertFalse("waiting does not help, and it says to: $t", t.any { "wait a moment" in it })
        assertTrue("$t", t.any { "precise" in it.lowercase() })
    }

    @Test fun savingHomeDuringNavigationLeavesTheDriveAlone() {
        lite(); gpsOn()
        val d = drive("Split")
        startGuiding(); fix(0f); d.settle(1_000)
        var saved = false
        maps.nav.saveHere(dev.kuntal.cockpit.data.SavedKind.Home, replace = true) { saved = it is dev.kuntal.cockpit.data.SaveHere.Saved }
        d.settle(500)
        assertTrue(saved)
        assertTrue("${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertFalse("Home is not where the drive goes", (maps.nav.state.value as NavState.Guiding).route.to == home)
    }

    // ---- the odometer ----------------------------------------------------------------------------------------------------------------

    private fun HomeDriver.openPad() = tapAt(814f + 78 + 85, 512f + 28)
    private fun HomeDriver.type(s: String) = s.forEach { k ->
        val i = when (k) { '<' -> 9; '0' -> 10; '=' -> 11; else -> "123456789".indexOf(k) }
        tapAt(816f + (i % 3) * 104 + 48, 384f + (i / 3) * 72 + 32)
    }
    private fun fuelPage(): HomeDriver = drive("Trips").also { d ->
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
    }

    /** 58,290 typed for 53,290: 5,450 km on 30 L is no car. Kept in silence, it also makes every right reading after it "too low". */
    @Test fun aReadingNoTankCouldDriveIsAskedAbout() {
        lite()
        val d = fuelPage()
        d.openPad(); d.type("52840="); d.tap("Save fill-up"); d.settle(1_000)
        d.openPad(); d.type("<<<<<58290="); d.tap("Save fill-up"); d.settle(1_000)
        assertEquals("saved without a word: ${d.texts()}", listOf<Int?>(52_840), fuel.all().map { it.odoKm })
    }

    /** She is called with the pad open, answers, and goes: the figure typed so far is still there. */
    @Test fun megCalledWithThePadOpenLeavesTheFigure() {
        lite()
        val d = fuelPage()
        d.openPad(); d.type("5284")
        assertTrue(d.has("5,284"))
        val says = said(d, "what time is it")
        assertTrue("she answered: \"$says\"", says.isNotEmpty())
        assertTrue("${d.texts()}", d.has("5,284"))
        d.type("0="); d.tap("Save fill-up"); d.settle(1_000)
        assertEquals(listOf<Int?>(52_840), fuel.all().map { it.odoKm })
    }

    /** The demo's Canbox is invented (48,2xx km). The driver's own fill-up, said without an odometer, must not carry it. */
    @Test fun theDemosOdometerIsNotWrittenIntoTheDriversFillUps() {
        settings { it.copy(demoData = true) }
        val d = drive("Home"); d.settle(2_000)
        val says = said(d, "filled 30 litres for 3200")
        assertTrue("\"$says\"", d.waitReal(3_000) { fuel.all().isNotEmpty() })
        assertEquals("an invented reading in the driver's own log", listOf<Int?>(null), fuel.all().map { it.odoKm })
    }

    // ---- an old install --------------------------------------------------------------------------------------------------------------

    @Test fun anOldInstallMovesToBestOnceAndAChoiceAfterThatStays() {
        val old = Settings(hearing = Hearing.Phone).toMap() + ("schema" to "3")
        val now = Settings.fromMap(old, carData = false)
        assertEquals(Hearing.Best, now.hearing)
        val chosen = Settings.fromMap(now.copy(hearing = Hearing.Phone).toMap(), carData = false)
        assertEquals(Hearing.Phone, chosen.hearing)
        assertEquals("a copy from the old version changes nothing chosen here", Hearing.Phone, CopyMerge.settings(chosen, old).hearing)
    }
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class DriveWeekSixPhoneTest : DriveWeekSixTest()
