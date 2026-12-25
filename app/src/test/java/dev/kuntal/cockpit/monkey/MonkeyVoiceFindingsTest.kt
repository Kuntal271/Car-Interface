package dev.kuntal.cockpit.monkey

import androidx.lifecycle.ViewModelProvider
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** The monkey's breaks in what Meg does to the cockpit itself (docs/teams/findings/monkey.md, round 2). Red until fixed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MonkeyVoiceFindingsTest : DailyBase() {
    private fun HomeDriver.say(words: String) = Meg.get(m.activity).inject(words)
    private val meg get() = Meg.get(app).ui.value

    /** What she said last, once she has worked it out. */
    private fun HomeDriver.answer(): String {
        waitFor { meg is MegUi.Speaking || meg is MegUi.Asking }
        return (meg as? MegUi.Speaking)?.says ?: (meg as? MegUi.Asking)?.says ?: "$meg"
    }

    private fun drove(end: Long, km: Double) = TripRecord(end, end - 600_000, end, km, 40.0, 80.0, null, null, emptyList(), emptyList())

    /** She asks about the last trip; the drive that ends before the yes must not be the one that goes. */
    @Test fun yesDeletesTheTripSheAskedAboutNotTheOneSavedMeanwhile() {
        settings { it.copy(demoData = false) }
        val trips = CockpitCore.get(app).trips
        val now = System.currentTimeMillis()
        trips.add(drove(now - 2 * DAY, 11.1)); trips.add(drove(now - DAY, 22.2))
        val d = drive("Home")
        d.say("delete my last trip")
        assertTrue("she asks first: $meg", d.waitFor { meg is MegUi.Asking })
        trips.add(drove(now, 33.3))
        d.say("yes")
        d.waitFor { trips.all().size < 3 }
        assertTrue("the drive just recorded went instead: ${trips.all().map { it.distanceKm }}", trips.all().any { it.distanceKm == 33.3 })
    }

    @Test fun yesDeletesTheFillSheAskedAboutNotTheOneLoggedMeanwhile() {
        settings { it.copy(demoData = false) }
        val fuel = CockpitCore.get(app).fuel
        val now = System.currentTimeMillis()
        fuel.add(FuelFill(now - DAY, now - DAY, 20.0, 2_100))
        val d = drive("Home")
        d.say("delete the last fill up")
        assertTrue("she asks first: $meg", d.waitFor { meg is MegUi.Asking })
        fuel.add(FuelFill(now, now, 30.0, 3_200))
        d.say("yes")
        d.waitFor { fuel.all().size < 2 }
        assertTrue("the new fill went instead: ${fuel.all()}", fuel.all().any { it.litres == 30.0 })
    }

    /** The rear view, with the demo car in reverse. */
    private fun reversing(): HomeDriver {
        val d = drive("Parking")
        val vm = ViewModelProvider(d.m.activity)[CockpitViewModel::class.java]
        var waited = 0
        while (vm.canbox.value?.reverse != true && waited++ < REVERSE_STEPS) d.settle(500)
        assertEquals("the car is in reverse", true, vm.canbox.value?.reverse)
        assertEquals("Parking", DebugHooks.shown)
        return d
    }

    private fun keepsTheRearView(words: String) {
        val d = reversing()
        d.say(words)
        val said = d.answer()
        d.settle()
        assertEquals("\"$words\" (she said \"$said\") took the rear view away in reverse", "Parking", DebugHooks.shown)
    }

    /** BACK, HOME and the Exit button all keep the rear view while the car reverses. */
    @Test fun goBackKeepsTheRearViewInReverse() = keepsTheRearView("go back")
    @Test fun closeEverythingKeepsTheRearViewInReverse() = keepsTheRearView("close everything")
    @Test fun turnOffTheScreenKeepsTheRearViewInReverse() = keepsTheRearView("turn off the screen")
    @Test fun openAScreenKeepsTheRearViewInReverse() = keepsTheRearView("open settings")

    @Test fun aSharedPlacesGoKeepsTheRearViewInReverse() {
        val d = reversing()
        val i = android.content.Intent(d.m.activity, dev.kuntal.cockpit.MainActivity::class.java).putExtra("screen", "Split")
        android.app.Activity::class.java.getDeclaredMethod("onNewIntent", android.content.Intent::class.java).apply { isAccessible = true }.invoke(d.m.activity, i)
        d.settle()
        assertEquals("Parking", DebugHooks.shown)
    }

    /** On the standby clock she says "Here's the panel" and shows none; it is over the screen after the next wake. */
    @Test fun openQuickPanelOnTheStandbyClockShowsThePanel() {
        val d = drive("Home")
        d.say("turn off the screen")
        assertTrue("asleep: ${d.answer()}", d.waitFor { DebugHooks.shown == "Standby" })
        d.say("open quick panel")
        val said = d.answer()
        assertTrue("she said \"$said\", on screen: ${DebugHooks.shown} ${d.texts()}", d.waitFor { d.quickOpen() })
    }

    private companion object {
        const val DAY = 86_400_000L
        const val REVERSE_STEPS = 220
    }
}
