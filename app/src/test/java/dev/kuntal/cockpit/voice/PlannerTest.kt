package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.ContactMatch
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.TaskSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTest {
    private val aarav = Contact("Aarav Mehta", listOf(PhoneNumber("+91 98450 12345", NumberType.Mobile), PhoneNumber("080-4123 4567", NumberType.Work)))
    private val aaravS = Contact("Aarav Shah", listOf(PhoneNumber("+91 99000 11111", NumberType.Mobile)))
    private val mummy = Contact("Mummy", listOf(PhoneNumber("+91 98860 00000", NumberType.Mobile), PhoneNumber("+91 98860 00001", NumberType.Mobile)))
    private val book = listOf(aarav, aaravS, mummy, Contact("Rahul", emptyList()))
    private fun ctx(lang: Lang = Lang.Hinglish, nav: NavSession? = null) = PlanContext(lang, { book }, nav)

    @Test fun setDestinationOpensMapsNavigatingFromHere() {
        val out = Planner.plan(MegCommand.Navigate("phoenix marketcity"), ctx(Lang.En)) as Outcome.Done
        val open = out.effects.single() as Effect.OpenUrl
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=phoenix+marketcity&travelmode=driving&dir_action=navigate", open.url)
        assertEquals(TaskSpecs.GOOGLE_MAPS, open.pkg)
        assertEquals("google.navigation:q=phoenix+marketcity&mode=d", open.fallback)
        assertEquals("Starting navigation to Phoenix Marketcity.", out.says)
        assertEquals("phoenix marketcity", out.nav?.destination)
    }

    /** "Set the destination" with no place: "Where to?", and the answer is taken as the place (Question.Destination). */
    @Test fun aDestinationWithNoPlaceIsAskedFor() {
        val out = Planner.plan(MegCommand.AskDestination, ctx(Lang.En)) as Outcome.Ask
        assertEquals("Where to?", out.says)
        assertEquals(Question.Destination, out.question)
        assertTrue(out.before.isEmpty())
    }

    @Test fun aStopReplansTheTripMegStarted() {
        val trip = NavSession("phoenix marketcity", "Phoenix Marketcity")
        val out = Planner.plan(MegCommand.AddStop("petrol pump"), ctx(nav = trip)) as Outcome.Done
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=phoenix+marketcity&waypoints=petrol+pump&travelmode=driving&dir_action=navigate",
            (out.effects.single() as Effect.OpenUrl).url,
        )
        assertEquals(listOf("petrol pump"), out.nav?.stops)
        assertTrue(Planner.plan(MegCommand.AddStop("atm"), ctx()) is Outcome.Say)        // no trip running: she says so
    }

    @Test fun callingOneContactWithTwoKindsOfNumberAsksWhich() {
        val ask = Planner.plan(MegCommand.Call("aarav mehta"), ctx()) as Outcome.Ask
        assertEquals("Mobile ya office?", ask.says)
        val done = Planner.answer(ask.question, "office", ctx()) as Outcome.Done
        assertEquals(Effect.Call("080-4123 4567"), done.effects.single())
        val byOrdinal = Planner.answer(ask.question, "pehla", ctx()) as Outcome.Done
        assertEquals(Effect.Call("+91 98450 12345"), byOrdinal.effects.single())
    }

    @Test fun twoPeopleWithTheSameNameAreAChoice() {
        val ask = Planner.plan(MegCommand.Call("aarav"), ctx()) as Outcome.Ask
        val q = ask.question as Question.PickContact
        assertEquals(listOf("Aarav Mehta", "Aarav Shah"), q.options.map { it.title })
        val done = Planner.answer(q, "Shah", ctx()) as Outcome.Done
        assertEquals(Effect.Call("+91 99000 11111"), done.effects.single())
        assertTrue(Planner.answer(q, "nahi", ctx()) is Outcome.Say)
    }

    @Test fun sameTypeNumbersDialTheFirstAndUnknownNamesAreSaid() {
        val out = Planner.plan(MegCommand.Call("mummy"), ctx()) as Outcome.Done
        assertEquals(Effect.Call("+91 98860 00000"), out.effects.single())
        assertEquals("Mummy ko mobile pe call kar rahi hoon.", out.says)
        assertTrue(Planner.plan(MegCommand.Call("rahul"), ctx()) is Outcome.Say)        // no number stored
    }

    @Test fun musicGoesToYoutubeMusic() {
        val out = Planner.plan(MegCommand.PlayMusic("arijit"), ctx()) as Outcome.Done
        assertEquals(Effect.PlayFromSearch("arijit", TaskSpecs.YOUTUBE_MUSIC), out.effects.single())
        assertEquals("YouTube Music pe Arijit dhoond rahi hoon.", out.says)
    }

    @Test fun volumeAboveTheScaleIsPercentAndNeverPastTheTop() {
        assertEquals(Effect.SetVolume(30), (Planner.plan(MegCommand.Volume(level = 999), ctx()) as Outcome.Done).effects.single())
        assertEquals(Effect.SetVolume(13), (Planner.plan(MegCommand.Volume(level = 45), ctx()) as Outcome.Done).effects.single())
    }

    @Test fun contactMatchingToleratesOneLetter() {
        assertEquals(listOf(aarav), ContactMatch.match("arav mehta", book))
        assertEquals(listOf(aarav), ContactMatch.match("mehta", book))
        assertEquals(emptyList<Contact>(), ContactMatch.match("priya", book))
    }

    @Test fun telNumbersKeepOnlyDigitsAndALeadingPlus() {
        assertEquals("tel:+919845012345", TaskSpecs.tel("+91 98450-12345"))
        assertEquals("tel:08041234567", TaskSpecs.tel("080 4123 4567"))
    }

    @Test fun volumeMaxIsTheTopOfTheUnitsOwnScale() {
        val out = Planner.plan(MegCommand.Volume(level = MegCommand.Volume.MAX), PlanContext(Lang.En, volumeMax = 15)) as Outcome.Done
        assertEquals(listOf(Effect.SetVolume(15)), out.effects)
        assertEquals("Volume 15.", out.says)
    }

    @Test fun muteAndUnmuteUseTheRealMute() {
        val on = Planner.plan(MegCommand.Mute(true), ctx(Lang.En)) as Outcome.Done
        assertEquals(listOf(Effect.Mute(true)), on.effects)
        assertEquals("Muted.", on.says)
        val off = Planner.plan(MegCommand.Mute(false), ctx(Lang.En)) as Outcome.Done
        assertEquals(listOf(Effect.Mute(false)), off.effects)
        assertEquals("Sound's back on.", off.says)
    }

    @Test fun findNearbyWithNoTripSearchesMapsAroundTheCar() {
        val out = Planner.plan(MegCommand.FindNearby("petrol pump"), ctx(Lang.En)) as Outcome.Done
        val open = out.effects.single() as Effect.OpenUrl
        assertEquals("https://www.google.com/maps/search/?api=1&query=petrol+pump", open.url)
        assertEquals(TaskSpecs.GOOGLE_MAPS, open.pkg)
        assertEquals("geo:0,0?q=petrol+pump", open.fallback)
        assertEquals("Looking for petrol pump near you in Maps.", out.says)
        assertEquals(null, out.nav)                                            // not a trip: nothing to add stops to
    }

    @Test fun findNearbyOnATripIsAStopOnTheWay() {
        val trip = NavSession("phoenix marketcity", "Phoenix Marketcity")
        val out = Planner.plan(MegCommand.FindNearby("petrol pump"), ctx(Lang.En, nav = trip)) as Outcome.Done
        assertEquals(listOf("petrol pump"), out.nav?.stops)
        assertTrue(out.says.startsWith("Added a stop for petrol pump"))
    }
}
