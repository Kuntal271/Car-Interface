package dev.kuntal.cockpit.monkey

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.view.KeyEvent
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.UiStarts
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
import org.robolectric.shadows.ShadowSettings
import java.io.File

/** The monkey's breaks, each shrunk to the steps a driver would take (docs/teams/findings/monkey.md). Red until the area's builder fixes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MonkeyFindingsTest : DailyBase() {
    @Before fun fresh() {
        app.getSharedPreferences("shell", Context.MODE_PRIVATE).edit().clear().commit()
        ShadowSettings.setCanDrawOverlays(false)
        UiStarts.blocked.value = false
    }

    @After fun clean() { UiStarts.blocked.value = false }

    private fun HomeDriver.back() { m.key(KeyEvent.KEYCODE_BACK); settle() }
    private fun HomeDriver.onHomePage() = has("Big tiles") && has("Original layout")

    /** Edit Home, a look at another page, and Edit Home again: the second one only closed the panel. */
    @Test fun editHomeWorksTheSecondTimeToo() {
        val d = drive("Home")
        d.openQuick(); d.tap("Edit Home")
        assertTrue("the first time: ${d.texts()}", d.waitFor { d.onHomePage() })
        d.tap("About")
        assertTrue("on About", d.waitFor { d.has("Version") })
        d.openQuick(); d.tap("Edit Home")
        assertTrue("the second time Settings stays where it was: ${d.texts()}", d.waitFor { d.onHomePage() })
    }

    /** FINDINGS.md had it for the code before the merges: BACK in the middle of a side-by-side pick. */
    @Test fun backCancelsSideBySidePicking() {
        val d = drive("Apps")
        d.tap("Side by side")
        assertTrue("picking: ${d.texts()}", d.waitFor { d.has("Cancel") })
        d.back()
        assertEquals("BACK puts the pick away and stays on Apps", "Apps", DebugHooks.shown)
        assertFalse("the pick is over", d.has("Cancel"))
    }

    private fun offered(d: HomeDriver) = d.has("Let Meg bring Cockpit to the front")
    private fun offer(d: HomeDriver) {
        UiStarts.blocked.value = true; d.settle()
        assertTrue("the offer is up: ${d.texts()}", d.waitFor { offered(d) })
    }

    /** HOME closes everything and goes Home in one press (CockpitApp.home); the offer card stayed over Home. */
    @Test fun homeKeyPutsTheOfferCardAway() {
        val d = drive("Media")
        offer(d)
        d.m.home(); d.settle()
        assertEquals("Home", DebugHooks.shown)
        assertFalse("HOME left the card over Home: ${d.texts()}", offered(d))
    }

    /** Meg is drawn over the card, so BACK is for her; it answered the card under her "Not now", for good, and left Meg up. */
    @Test fun backWithMegOverTheOfferClosesMegFirst() {
        val d = drive("Home")
        offer(d)
        Meg.get(app).announce("Service", "Oil change is due")
        d.settle()
        assertTrue("she is up over the card", Meg.get(app).ui.value.visible)
        d.back()
        assertFalse("BACK closes Meg, who is on top", Meg.get(app).ui.value.visible)
        assertFalse("the card under her was not answered", FrontAccess.asked(app))
        assertTrue("and still asks", offered(d))
    }

    /** "Not over the splash or the standby clock" (CockpitApp): only the moment it comes up looked at that. */
    @Test fun theOfferCardIsNotOverTheStandbyClock() {
        settings { it.copy(standbyMin = 5, source = dev.kuntal.cockpit.data.SourceKind.ObdTcp, tcpHost = "127.0.0.1", tcpPort = 1) }
        val d = drive("Home")
        offer(d)
        d.settle(IDLE_MS)
        assertTrue("asleep after six idle minutes", d.waitReal(LOOP_MS) { DebugHooks.shown == "Standby" })
        d.settle()
        assertFalse("the card is over the clock: ${d.texts()}", offered(d))
    }

    /** An app on Home's shortcut row, uninstalled behind Cockpit: back on Home it still reads as installed. */
    @Test fun aShortcutWhoseAppWasRemovedSaysSoWhenTheDriverComesBack() {
        val pkg = "in.example.radio"
        val pm = shadowOf(app.packageManager)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val info = ApplicationInfo().apply { packageName = pkg; name = "Example"; nonLocalizedLabel = "Example FM" }
        pm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = info })
        pm.addResolveInfoForIntent(launcher, ResolveInfo().apply {
            nonLocalizedLabel = "Example FM"; activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = info }
        })
        settings { it.copy(home = it.home.withLink(0, HomeLayout.APP + pkg)) }
        val d = drive("Home")
        assertTrue("its name: ${d.texts()}", d.waitFor { d.has("Example FM") })
        d.m.leave()
        pm.removePackage(pkg)
        pm.removeResolveInfosForIntent(launcher, pkg)
        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REMOVED, android.net.Uri.parse("package:$pkg")))
        d.m.comeBack()
        assertTrue("back on Home it still offers the removed app: ${d.texts()}", d.waitFor { d.has("Not installed") })
    }

    private fun core() = CockpitCore.get(app)
    private fun drove(id: Long, km: Double) = TripRecord(id, id, id + 600_000, km, 40.0, 80.0, null, null, emptyList(), emptyList())

    /**
     * Delete on a trip, and before the second tap the drive that just ended is saved (it lands on top of the list). The screen keeps the
     * selection by its place in the list, so Confirm deleted the drive that had only just been recorded, and kept the one asked about.
     */
    @Test fun confirmDeletesTheTripThatWasAskedAboutNotTheOneSavedMeanwhile() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        core().trips.all().forEach { core().trips.delete(it.id) }
        core().trips.add(drove(now - 2 * DAY, 11.1)); core().trips.add(drove(now - DAY, 22.2))
        val d = drive("Trips")
        assertTrue("the newest trip is open: ${d.texts()}", d.waitFor { d.has("Delete") })
        d.tap("Delete")
        assertTrue("armed", d.waitFor { d.has("Confirm") })
        core().trips.add(drove(now - 700_000, 33.3))
        d.settle()
        if (d.has("Confirm")) d.tap("Confirm")
        d.settle()
        assertTrue("the drive just recorded was deleted instead: ${core().trips.all().map { it.distanceKm }}", core().trips.all().any { it.distanceKm == 33.3 })
    }

    /** The same in the fuel log: "Delete last", then "Hey Meg, filled 30 litres", then Confirm. */
    @Test fun confirmInTheFuelLogDoesNotDeleteTheFillMegJustLogged() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        core().fuel.all().forEach { core().fuel.delete(it.id) }
        core().fuel.add(FuelFill(now - DAY, now - DAY, 20.0, 2_100))
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Delete last") })
        d.tap("Delete last")
        core().fuel.add(FuelFill(now, now, 30.0, 3_200))
        d.settle()
        if (d.has("Confirm")) d.tap("Confirm")
        d.settle()
        assertTrue("the new fill is gone: ${core().fuel.all()}", core().fuel.all().any { it.litres == 30.0 })
    }

    /** One line twice in trips.tsv (an editor, a copy from the stick): the list's keys are the ids, and two the same crash the screen. */
    @Test fun aDuplicatedLineInTheTripFileDoesNotCrashTrips() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        val line = FileTripStore.encode(drove(now - DAY, 11.1)) + "\n"
        File(app.filesDir, "trips.tsv").writeText(line + line)
        val d = drive("Trips")
        d.settle(1_000)
        assertTrue("${d.texts()}", d.has("Trip A"))
        assertEquals("one trip, once", 1, core().trips.all().size)
    }

    private companion object {
        const val IDLE_MS = 6 * 60_000L
        const val LOOP_MS = 25_000L
        const val DAY = 86_400_000L
    }
}
