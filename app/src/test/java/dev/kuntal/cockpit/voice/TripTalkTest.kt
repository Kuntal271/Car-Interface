package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.TripFacts
import dev.kuntal.cockpit.voice.core.TripQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId

/** "How long left", "kab pahunchenge", "agla turn kahan hai": answered offline from the route the map is guiding, never made up. */
class TripTalkTest {
    private val zone = "Asia/Kolkata"
    private val now = ZonedDateTime.of(2026, 12, 17, 21, 29, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()

    /** Maps' older layout, as captured in Bengaluru (maps_notifications.tsv). */
    private val older = MapsSight.Live(NavGuide.from("1.2\u00a0km", "Kodigehalli Main Rd", "9 min · 3.0\u00a0km · 21:38 ETA")!!)
    /** Maps' 2026 layout: the turn with its distance in the title, only the arrival in the sub text. */
    private val newer = MapsSight.Live(NavGuide.from("260\u00a0m · Turn right onto 100 Feet Rd", null, "Arrive 9:41\u202fpm")!!)

    private fun ask(text: String, sight: MapsSight, inApp: Boolean = false, nav: NavSession? = null): String {
        val p = requireNotNull(LocalGrammar.parse(text)) { "not understood: $text" }
        assertTrue("$text -> ${p.command}", p.command is MegCommand.TripAsk)
        val ctx = PlanContext(p.lang, nav = nav, nowMs = { now }, zone = zone, inAppNav = inApp, maps = { sight })
        return (Planner.plan(p.command, ctx) as Outcome.Say).says
    }

    private fun q(text: String) = (LocalGrammar.parse(text)?.command as? MegCommand.TripAsk)?.what

    @Test fun theWaysDriversAskAreUnderstood() {
        val time = listOf(
            "how long left", "how long", "how much longer", "how much time left", "how much more time", "how long will it take",
            "kitna time lagega", "aur kitna time", "kitna time bacha hai", "kitni der aur", "kitne minute aur lagenge", "Hey Meg, how long left?",
            "umm how long more yaar", "time left",
        )
        time.forEach { assertEquals(it, TripQuestion.TimeLeft, q(it)) }
        listOf("when will we reach", "when we reach", "what's my ETA", "ETA", "eta kya hai", "kab pahunchenge", "hum kab tak pahunchenge",
            "what time will we get there", "kitne baje pahunchenge").forEach { assertEquals(it, TripQuestion.Arrival, q(it)) }
        listOf("how far", "how far left", "how far is it", "kitna door hai", "aur kitna door", "how many km to go", "distance left")
            .forEach { assertEquals(it, TripQuestion.DistanceLeft, q(it)) }
        listOf("what's my next turn", "whats the next turn", "next turn", "where do I turn next", "agla turn kahan hai", "kahan mudna hai", "next turn kab hai")
            .forEach { assertEquals(it, TripQuestion.NextTurn, q(it)) }
    }

    @Test fun nearbyQuestionsStayWithTheirOwnAnswers() {
        assertEquals(MegCommand.CarQuery(dev.kuntal.cockpit.voice.core.CarTopic.Range), LocalGrammar.parse("how far can I go")?.command)
        assertNull(q("navigate to how far"))
        assertNull(q("what time is it"))
        assertNull("not a trip question the model should never see", ActForms.of(MegCommand.TripAsk(TripQuestion.TimeLeft)))
    }

    @Test fun olderLayoutAnswersEverything() {
        assertEquals("About 9 min left. You'll arrive around 21:38.", ask("how long left", older))
        assertEquals("Around 21:38, in about 9 min.", ask("when will we reach", older))
        assertEquals("3.0 km to go, about 9 min.", ask("how far", older))
        assertEquals("In 1.2 km: Kodigehalli Main Rd.", ask("what's my next turn", older))
        assertEquals("Lagbhag 9 min aur. 21:38 tak pahunch jayenge.", ask("kitna time lagega", older))
        assertEquals("3.0 km aur, lagbhag 9 min.", ask("kitna door hai", older))
    }

    @Test fun maps2026LayoutSaysOnlyWhatItShows() {
        assertEquals("You'll arrive around 9:41 PM.", ask("how long left", newer))
        assertEquals("Around 9:41 PM.", ask("when will we reach", newer))
        assertEquals("Lagbhag 9:41 PM tak.", ask("kab pahunchenge", newer))
        assertEquals("Google Maps only shows the arrival: around 9:41 PM.", ask("how far", newer))
        assertEquals("In 260 m, turn right onto 100 Feet Rd.", ask("what's my next turn", newer))
        assertEquals("260 m mein: Turn right onto 100 Feet Rd.", ask("agla turn kahan hai", newer))
    }

    @Test fun anArrivalWorkedOutFromTheMinutesWhenMapsGivesNoClock() {
        val noClock = MapsSight.Live(NavGuide.from("300 m", "Turn right", "18 min • 7 km")!!)
        assertEquals("About 18 min left. You'll arrive around 9:47 PM.", ask("how long left", noClock))
    }

    @Test fun reroutingTheLastStepAndStarting() {
        assertEquals("Google Maps is finding a new route.", ask("next turn", MapsSight.Live(NavGuide.from(null, "Rerouting...", null)!!)))
        assertEquals("Google Maps is just starting the route.", ask("next turn", MapsSight.Live(NavGuide.from("Starting navigation…", null, null)!!)))
        val door = MapsSight.Live(NavGuide.from(null, "Holy Trinity Church", "0 min · 10\u00a0m · 07:07 ETA")!!)
        assertEquals("You're about there.", ask("how long left", door))
    }

    /** Off the route on the cockpit's own map: no old turn, and no word of Google Maps. */
    @Test fun ourOwnMapFindingANewRoute() {
        val own = MapsSight.Live(NavGuide("Rerouting", null, "12 min · 4.5 km"), own = true)
        assertEquals("No turn right now, I'm finding a new route.", ask("what's my next turn", own))
        assertEquals("Abhi koi turn nahi, naya route dhoondh rahi hoon.", ask("kidhar jaana hai", own))
        assertEquals("The cockpit's map is navigating: next, no turn yet, a new route is being worked out; 12 min, 4.5 km left.", TripFacts.line(own))
    }

    @Test fun howMuchIsLeftIsTheTripWhileAMapGuidesElseTheSong() {
        val song = dev.kuntal.cockpit.voice.core.PlayingFacts(
            dev.kuntal.cockpit.voice.core.PlayerStatus.Known, "Tum Hi Ho", "Arijit Singh", "YouTube Music", true, 60, 262,
        )
        fun left(text: String, sight: MapsSight): String {
            val p = requireNotNull(LocalGrammar.parse(text)) { text }
            assertEquals(text, MegCommand.TripAsk(TripQuestion.Left), p.command)
            val ctx = PlanContext(p.lang, nowMs = { now }, zone = zone, maps = { sight }, playing = { song })
            return (Planner.plan(p.command, ctx) as Outcome.Say).says
        }
        assertEquals("About 9 min left. You'll arrive around 21:38.", left("how much is left", older))
        assertEquals("Lagbhag 9 min aur. 21:38 tak pahunch jayenge.", left("aur kitna baaki hai", older))
        val songLeft = left("how much is left", MapsSight.Idle())
        assertTrue("no route: the song's time left, from media: $songLeft", songLeft.endsWith(" left.") && !songLeft.contains("Maps"))
        val ctx = PlanContext(Lang.En, maps = { MapsSight.Idle() })
        assertEquals("Google Maps isn't navigating right now.", (Planner.plan(MegCommand.TripAsk(TripQuestion.Left), ctx) as Outcome.Say).says)
    }

    @Test fun nothingNavigatingAndCannotSeeAreSaidNotGuessed() {
        assertEquals("Google Maps isn't navigating right now.", ask("how long left", MapsSight.Idle()))
        assertEquals("No route is running right now.", ask("how long left", MapsSight.Idle(), inApp = true))
        val sent = NavSession("airport", "Airport")
        val build = ask("how long left", MapsSight.NoListener, nav = sent)
        assertEquals("I can't see Google Maps' route in this build, so I can't tell. I only know I sent you to Airport.", build)
        val access = ask("kitna time lagega", MapsSight.NoAccess)
        assertTrue(access, access.startsWith("Notification access ke bina"))
        for (s in listOf(build, access)) assertFalse("a made-up number: $s", Regex("""\d+ ?min""").containsMatchIn(s))
    }

    @Test fun theChatModelIsToldTheRouteOrThatItCannotSeeIt() {
        assertEquals(
            "Google Maps is navigating: next, Turn right onto 100 Feet Rd in 260 m; arriving 9:41 PM.", TripFacts.line(newer),
        )
        assertEquals(
            "Google Maps is navigating: next, Kodigehalli Main Rd in 1.2 km; 9 min, 3.0 km left, arriving 21:38.", TripFacts.line(older),
        )
        assertTrue(TripFacts.line(MapsSight.NoListener)!!.contains("never guess"))
        assertNull(TripFacts.line(null))
        val facts = MegHarness.facts(BrainFacts(time = "Thursday", maps = TripFacts.line(older)))
        assertTrue(facts, facts.lines().contains(TripFacts.line(older)))
        assertTrue(LocalGrammar.parse("kitna time lagega")!!.lang != Lang.En)
    }
}
