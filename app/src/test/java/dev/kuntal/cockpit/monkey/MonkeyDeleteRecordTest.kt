package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * qa-monkey round 2, finding 12 (claude/team-qa-monkey 209528c): "delete my last trip", a drive is saved before the yes, and the yes
 * deleted the new drive. The question now carries the id of the record she asked about. Same for the fill-up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MonkeyDeleteRecordTest : DailyBase() {
    private fun HomeDriver.say(words: String) = Meg.get(m.activity).inject(words)
    private val meg get() = Meg.get(app).ui.value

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

    /** The record she asked about was deleted by touch meanwhile: the yes deletes nothing else, and she says it is gone. */
    @Test fun yesAfterTheTripWasDeletedByTouchDeletesNothingElse() {
        settings { it.copy(demoData = false) }
        val trips = CockpitCore.get(app).trips
        val now = System.currentTimeMillis()
        trips.add(drove(now - 2 * DAY, 11.1)); trips.add(drove(now - DAY, 22.2))
        val d = drive("Home")
        d.say("delete my last trip")
        assertTrue("she asks first: $meg", d.waitFor { meg is MegUi.Asking })
        trips.delete(trips.all().first { it.distanceKm == 22.2 }.id)
        d.say("yes")
        assertTrue(d.waitFor { (meg as? MegUi.Speaking)?.says?.contains("already gone") == true })
        assertTrue("${trips.all().map { it.distanceKm }}", trips.all().any { it.distanceKm == 11.1 })
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
