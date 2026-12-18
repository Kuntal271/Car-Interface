package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.FocusPort
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.Later
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.OtherApp
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.data.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The driver's everyday audio, end to end on the JVM: the real turn-prompt chain (NavState -> NavPrompts -> NavVoice) and Meg's
 * sentences, both through one [AudioArbiter], with the music's focus counted. Meg's speaker is stood in for by [Meg], which speaks
 * a reply sentence by sentence through the arbiter the way MegSpeaker and TurnVoice do; the prompts' speaker routes through it the
 * way TtsNavSpeaker does. Device-only: the real ducking by YouTube Music and the timing on real speakers.
 */
class AudioDailyTest {
    private class Focus : FocusPort {
        var requests = 0; var abandons = 0
        override fun request(voice: Voice): Boolean { requests++; return true }
        override fun abandon() { abandons++ }
    }

    private class Clock : Later {
        private var jobs = mutableListOf<() -> Unit>()
        override fun post(ms: Long, run: () -> Unit): () -> Unit { jobs += run; return { jobs.remove(run) } }
        fun linger() { val j = jobs.toList(); jobs.clear(); j.forEach { it() } }
    }

    private val heard = mutableListOf<String>()
    private val focus = Focus()
    private val clock = Clock()
    private val arbiter = AudioArbiter(focus, clock)

    /** Meg's reply: each sentence asked for when the one before ended, as TurnVoice does; [stop] is "Meg, stop" / the turn closing. */
    private inner class Meg(private val sentences: List<String>) {
        private var i = 0
        private var cur: AudioArbiter.Part? = null
        var finished = false
        fun start() = next()
        private fun next() {
            val s = sentences.getOrNull(i++) ?: run { finished = true; return }
            val p = AudioArbiter.Part(Voice.Meg, play = { heard += "Meg: $s" }, cut = { heard += "Meg cut" }, gone = { cur = null; next() })
            cur = p
            arbiter.say(p)
        }
        /** The sound of the sentence that plays ended. */
        fun ended() { val p = cur ?: return; cur = null; arbiter.done(p); next() }
        fun stop() { i = sentences.size; cur = null; arbiter.drop(Voice.Meg); finished = true }
    }

    /** The prompts' speaker as TtsNavSpeaker routes it. */
    private inner class Prompts : NavSpeaker {
        var cur: AudioArbiter.Part? = null
        override fun say(text: String) = say(text, false) { true }
        override fun say(text: String, urgent: Boolean, fresh: () -> Boolean) {
            val p = AudioArbiter.Part(Voice.Nav, urgent, fresh, play = { heard += "Nav: $text" }, cut = { heard += "Nav cut" })
            cur = p
            arbiter.say(p)
        }
        fun ended() { cur?.let { cur = null; arbiter.done(it) } }
        override fun stop() { arbiter.drop(Voice.Nav) }
        override fun shutdown() = stop()
    }

    private val to = Destination("Toit", "Indiranagar", LatLon(0.0, 0.1))
    private val route = Route(
        points = List(1000) { LatLon(0.0, it * 0.00009) },
        steps = listOf(Step(0, Turn.Depart, "Head along Indiranagar Double Road"), Step(200, Turn.Left, "Turn left onto MG Road"),
            Step(600, Turn.Right, "Turn right onto Old Airport Road"), Step(999, Turn.Arrive, "Your destination is on the left")),
        distanceM = 10_000.0, durationS = 23 * 60.0, to = to,
    )
    private fun at(along: Double): NavState {
        val seg = route.along.indexOfLast { it <= along }.coerceIn(0, route.points.size - 2)
        val next = route.steps.firstOrNull { it.pointIndex > seg } ?: route.steps.last()
        val left = route.lengthM - along
        return NavState.Guiding(route, RouteProgress(seg, along, 0.0, next, route.along[next.pointIndex] - along, left, left * route.secondsPerMetre))
    }
    private fun before(step: Int, m: Double) = at(route.along[step] - m)

    private val prompts = Prompts()
    private val nav = NavVoice(null, prompts, speedMps = { 12.0 }, miles = { false })

    private fun drivingAndGuided() { nav.on(at(0.0)); prompts.ended(); heard.clear() }

    @Test fun `music playing, Hey Meg joke sunao with a turn due in 300 m - one duck, the joke's sentence ends, the prompt, then the music back once`() {
        drivingAndGuided()
        val joke = Meg(listOf("Ek baar ek driver ne GPS se poocha.", "GPS ne kaha, recalculating.")).also { it.start() }
        nav.on(before(200, 300.0))                           // the 300 m prompt comes mid-sentence
        joke.ended()                                         // her first sentence ends: the prompt goes first
        prompts.ended()
        joke.ended()
        clock.linger()
        assertEquals(
            listOf("Meg: Ek baar ek driver ne GPS se poocha.", "Nav: In 300 metres, turn left onto MG Road", "Meg: GPS ne kaha, recalculating."),
            heard,
        )
        assertTrue(joke.finished)
        assertEquals("the music ducked once for the whole exchange (the guidance start included)", 1, focus.requests)
        assertEquals("and came back once", 1, focus.abandons)
        assertFalse(arbiter.holds)
    }

    @Test fun `a turn now while Meg talks cuts in, and she says that sentence again after it`() {
        drivingAndGuided()
        val talk = Meg(listOf("Here is a long answer about the weather.")).also { it.start() }
        nav.on(before(200, 30.0))                            // the car is at the turn: the "now" band
        assertEquals(listOf("Meg: Here is a long answer about the weather.", "Meg cut", "Nav: Turn left onto MG Road"), heard)
        prompts.ended()
        assertEquals("Meg: Here is a long answer about the weather.", heard.last())
        talk.ended()
        assertTrue(talk.finished)
    }

    @Test fun `a prompt for a turn she talked past is never said late`() {
        drivingAndGuided()
        val talk = Meg(listOf("A very long story.")).also { it.start() }
        nav.on(before(200, 300.0))                           // waits for her sentence
        nav.on(at(route.along[200] + 50.0))                  // the car is past the turn, on the next step, and nothing new to say yet
        talk.ended()
        assertEquals(listOf("Meg: A very long story."), heard)
    }

    @Test fun `a phone call while Meg talks stops her, and nothing more is said over it`() {
        drivingAndGuided()
        val talk = Meg(listOf("First sentence.", "Second sentence."))
        arbiter.onLost = { talk.stop() }                     // what MegTurnLife does: the turn closes
        talk.start()
        arbiter.other(OtherApp.Lost)
        assertEquals(listOf("Meg: First sentence.", "Meg cut"), heard)
        assertTrue(talk.finished)
        assertFalse(arbiter.holds)
    }

    @Test fun `Google Maps speaking while Meg talks makes her quieter, and back after`() {
        val ducks = mutableListOf<Boolean>()
        arbiter.onDuck = { ducks += it }
        val talk = Meg(listOf("An answer.")).also { it.start() }
        arbiter.other(OtherApp.Duck)
        arbiter.other(OtherApp.Gain)
        talk.ended()
        assertEquals(listOf(true, false), ducks)
        assertEquals(listOf("Meg: An answer."), heard)
    }

    @Test fun `muting the turn voice mid-prompt stops it and Meg goes on`() {
        drivingAndGuided()
        nav.on(before(200, 300.0))
        val talk = Meg(listOf("Okay.")).also { it.start() }
        nav.toggle()                                         // the driver mutes the guidance while it talks
        assertEquals("Meg: Okay.", heard.last())
        talk.ended()
        clock.linger()
        assertFalse(arbiter.holds)
    }
}
