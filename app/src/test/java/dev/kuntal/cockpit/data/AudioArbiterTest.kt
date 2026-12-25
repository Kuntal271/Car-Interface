package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cockpit's two voices and the music sharing the speakers ([AudioArbiter]). A fake focus port counts the music's ducks; a fake
 * clock runs the release linger. Every voice part here records what happened to it, in order, in one log.
 */
class AudioArbiterTest {
    private class Focus(var grant: Boolean = true) : FocusPort {
        var requests = 0; var abandons = 0
        override fun request(voice: Voice): Boolean { requests++; return grant }
        override fun abandon() { abandons++ }
    }

    private class Clock : Later {
        private var t = 0L
        private val jobs = mutableListOf<Pair<Long, () -> Unit>>()
        override fun post(ms: Long, run: () -> Unit): () -> Unit {
            val job = (t + ms) to run
            jobs += job
            return { jobs.remove(job) }
        }
        fun advance(ms: Long) {
            t += ms
            while (true) { val due = jobs.filter { it.first <= t }.minByOrNull { it.first } ?: break; jobs.remove(due); due.second() }
        }
    }

    private val log = mutableListOf<String>()
    private val focus = Focus()
    private val clock = Clock()
    private val a = AudioArbiter(focus, clock)

    private fun part(name: String, voice: Voice = Voice.Meg, urgent: Boolean = false, fresh: () -> Boolean = { true }) = AudioArbiter.Part(
        voice, urgent, fresh,
        play = { log += "play $name" }, cut = { log += "cut $name" }, gone = { log += "gone $name" },
    )

    /** Meg's streamed reply as TurnVoice says it: each sentence after the last one ended. */
    private fun sentences(vararg s: String): List<AudioArbiter.Part> = s.map { part(it) }

    @Test fun `music playing, a joke while a 300 m prompt is due - the music ducks once, the prompt waits for the sentence, then comes back once`() {
        val (s1, s2) = sentences("joke 1", "joke 2")
        a.say(s1)
        val prompt = part("in 300 m turn left", Voice.Nav)
        a.say(prompt)                                      // due while she is mid-sentence
        assertEquals(listOf("play joke 1"), log)
        a.done(s1)                                         // her sentence ends: the prompt goes before her next one
        assertEquals("play in 300 m turn left", log.last())
        a.say(s2)                                          // TurnVoice asks for the next sentence at once: it waits for the prompt
        a.done(prompt)
        assertEquals("play joke 2", log.last())
        a.done(s2)
        clock.advance(AudioArbiter.LINGER_MS)
        assertEquals("the music ducked once", 1, focus.requests)
        assertEquals("and came back once", 1, focus.abandons)
    }

    @Test fun `the gap between two streamed sentences does not bring the music back up`() {
        val (s1, s2) = sentences("one", "two")
        a.say(s1); a.done(s1)
        clock.advance(AudioArbiter.LINGER_MS / 2)          // the next sentence's audio is being fetched
        a.say(s2); a.done(s2)
        clock.advance(AudioArbiter.LINGER_MS)
        assertEquals(1, focus.requests); assertEquals(1, focus.abandons)
        assertFalse(a.holds)
    }

    @Test fun `a turn now while Meg talks cuts in, then she says her sentence again from its start`() {
        val s1 = part("long answer")
        a.say(s1)
        val now = part("turn right now", Voice.Nav, urgent = true)
        a.say(now)
        assertEquals(listOf("play long answer", "cut long answer", "play turn right now"), log)
        a.done(s1)                                         // a late end of the cut sentence changes nothing
        assertEquals(Voice.Nav, a.playing)
        a.done(now)
        assertEquals("play long answer", log.last())
        assertEquals(1, focus.requests)
    }

    @Test fun `a prompt whose turn went by while it waited is dropped, never said late`() {
        var turnAhead = true
        val s1 = part("story")
        a.say(s1)
        a.say(part("in 300 m turn left", Voice.Nav, fresh = { turnAhead }))
        turnAhead = false                                  // she talked through the turn
        a.done(s1)
        assertEquals(listOf("play story", "gone in 300 m turn left"), log)
    }

    @Test fun `a newer prompt replaces one still waiting, and cuts one playing`() {
        val s1 = part("answer")
        a.say(s1)
        a.say(part("in 500 m turn left", Voice.Nav))
        a.say(part("in 150 m turn left", Voice.Nav))
        assertEquals("gone in 500 m turn left", log.last())
        a.done(s1)
        assertEquals("play in 150 m turn left", log.last())
        a.say(part("turn left now", Voice.Nav, urgent = true))
        assertEquals(listOf("cut in 150 m turn left", "play turn left now"), log.takeLast(2))
    }

    @Test fun `Google Maps speaking makes her quieter, and back when it ends`() {
        val ducks = mutableListOf<Boolean>()
        a.onDuck = { ducks += it }
        a.say(part("answer"))
        a.other(OtherApp.Duck)
        assertTrue(a.ducked)
        a.other(OtherApp.Gain)
        assertEquals(listOf(true, false), ducks)
        assertEquals("she was never stopped", listOf("play answer"), log)
    }

    @Test fun `another assistant pauses her, and she goes on with that sentence when it is done`() {
        a.say(part("answer"))
        a.other(OtherApp.Pause)
        a.say(part("next", Voice.Meg))
        assertEquals(listOf("play answer", "cut answer"), log)
        a.other(OtherApp.Gain)
        assertEquals("play answer", log.last())
    }

    /** It silenced her, and every turn prompt, until the app was started again. */
    @Test fun `an interruption just after she stopped talking does not silence the next words`() {
        val s1 = part("answer")
        a.say(s1); a.done(s1)
        a.other(OtherApp.Pause)                            // in the moment the focus is still held
        clock.advance(AudioArbiter.LINGER_MS)
        assertFalse(a.holds)
        val next = part("next answer")
        a.say(next)
        assertEquals("play next answer", log.last())
        a.done(next)
        a.say(part("turn left now", Voice.Nav, urgent = true))
        assertEquals("play turn left now", log.last())
    }

    @Test fun `an interruption after the focus was given back blocks nothing`() {
        a.other(OtherApp.Pause); a.other(OtherApp.Duck)
        assertFalse(a.ducked)
        a.say(part("answer"))
        assertEquals(listOf("play answer"), log)
    }

    @Test fun `the music stays down from her question through the answer`() {
        val q = part("Coffee or chai?")
        a.say(q); a.done(q)
        a.listen(true)
        clock.advance(20_000)
        assertTrue("down while the driver answers", a.holds)
        a.listen(false)
        val reply = part("Coffee it is")
        a.say(reply); a.done(reply)
        clock.advance(AudioArbiter.LINGER_MS)
        assertFalse(a.holds)
        assertEquals("one request, one return", 1 to 1, focus.requests to focus.abandons)
    }

    @Test fun `a listen that is stopped gives the music back`() {
        a.listen(true); a.listen(false); a.listen(false)
        clock.advance(AudioArbiter.LINGER_MS)
        assertEquals(1 to 1, focus.requests to focus.abandons)
    }

    @Test fun `a prompt does not talk into her open microphone unless the turn is now`() {
        a.listen(true)
        a.say(part("in 300 m turn left", Voice.Nav))
        assertTrue("it waits", log.isEmpty())
        val now = part("turn left now", Voice.Nav, urgent = true)
        a.say(now)
        assertEquals(listOf("gone in 300 m turn left", "play turn left now"), log)
        a.done(now)
        a.say(part("in 500 m turn right", Voice.Nav))
        a.listen(false)
        a.say(part("Playing jazz"))
        assertEquals("before her reply", "play in 500 m turn right", log.last())
    }

    @Test fun `a prompt gone stale while she listened is not said`() {
        var ahead = true
        a.listen(true)
        a.say(part("in 300 m turn left", Voice.Nav, fresh = { ahead }))
        ahead = false
        a.listen(false)
        assertEquals(listOf("gone in 300 m turn left"), log)
        clock.advance(AudioArbiter.LINGER_MS)
        assertFalse(a.holds)
    }

    @Test fun `a phone call stops her, closes the turn, and nothing more is said over the call`() {
        var closed = false
        val s1 = part("half a sentence")
        a.onLost = { closed = true; a.drop(Voice.Meg) }   // what the app does: the turn closes, her speaker stops
        a.say(s1)
        a.say(part("in 300 m turn left", Voice.Nav))
        a.other(OtherApp.Lost)
        assertTrue(closed)
        assertEquals(listOf("play half a sentence", "cut half a sentence", "gone in 300 m turn left", "gone half a sentence"), log)
        assertNull(a.playing); assertFalse(a.holds)
        assertEquals("the system took the focus: nothing to give back", 0, focus.abandons)
    }

    @Test fun `after a loss with no turn to close, her remaining sentences finish unsaid until her speaker is stopped`() {
        a.say(part("one"))
        a.other(OtherApp.Lost)                             // nobody closes the turn
        a.say(part("two"))
        assertEquals("gone two", log.last())
        a.drop(Voice.Meg)                                  // the next turn starts with her speaker stopped
        a.say(part("new turn"))
        assertEquals("play new turn", log.last())
    }

    /** Music started while a prompt spoke: her next words, a coolant warning, were counted as heard without a sound. */
    @Test fun `a loss while only a prompt spoke does not cost her next words`() {
        a.say(part("in 300 m turn left", Voice.Nav))
        a.other(OtherApp.Lost)
        a.say(part("stop now, the coolant is hot"))
        assertEquals("play stop now, the coolant is hot", log.last())
    }

    @Test fun `a loss in the moment after a prompt or her own reply does not cost her next words`() {
        listOf(Voice.Nav, Voice.Meg).forEach { v ->
            val p = part("before", v)
            a.say(p); a.done(p)
            assertTrue("the focus is still held", a.holds)
            a.other(OtherApp.Lost)
            val next = part("after $v")
            a.say(next)
            assertEquals("play after $v", log.last())
            a.done(next)
        }
    }

    /** A voice note takes the sound mid-answer and the driver wakes her again: she waited, silent, for the note to end. */
    @Test fun `after a pause she was stopped in, the next words ask for the focus afresh`() {
        a.say(part("answer"))
        a.other(OtherApp.Pause)
        a.drop(Voice.Meg)                                  // the wake: her speaker is stopped
        a.say(part("new answer"))
        assertEquals("play new answer", log.last())
        assertEquals(2, focus.requests)
    }

    @Test fun `woken again while she listened through a pause, the music goes down for the answer again`() {
        a.listen(true)
        a.other(OtherApp.Pause)
        a.drop(Voice.Meg)
        a.listen(true)
        assertTrue(a.holds)
        assertEquals(2, focus.requests)
        a.listen(false)
        a.say(part("new answer"))
        assertEquals("play new answer", log.last())
    }

    @Test fun `a prompt after a pause and a stop plays, and one that waited through it plays then`() {
        a.say(part("answer"))
        a.other(OtherApp.Pause)
        a.say(part("in 300 m turn left", Voice.Nav))
        assertEquals("cut answer", log.last())
        a.drop(Voice.Meg)
        assertEquals("play in 300 m turn left", log.last())
        a.say(part("turn left now", Voice.Nav, urgent = true))
        assertEquals("play turn left now", log.last())
    }

    @Test fun `muting the prompts in a pause does not make her talk over the other app`() {
        a.say(part("answer"))
        a.other(OtherApp.Pause)
        a.drop(Voice.Nav)
        assertEquals("cut answer", log.last())
        a.other(OtherApp.Gain)
        assertEquals("play answer", log.last())
    }

    @Test fun `stop drops Meg at once and leaves a prompt alone`() {
        a.say(part("answer"))
        a.say(part("in 300 m turn left", Voice.Nav))
        a.drop(Voice.Meg)                                  // "Meg, stop": her speaker already stopped the sound
        assertEquals("play in 300 m turn left", log.last())
        assertEquals(Voice.Nav, a.playing)
    }

    @Test fun `focus refused during a call still lets a voice play, and it is asked again next time`() {
        focus.grant = false
        val s1 = part("answer")
        a.say(s1); a.done(s1)
        clock.advance(AudioArbiter.LINGER_MS)
        assertEquals(0, focus.abandons)
        a.say(part("again"))
        assertEquals(2, focus.requests)
    }

    @Test fun `a storm of voices and focus changes never leaves focus held or a part stuck`() {
        val r = kotlin.random.Random(7)
        val live = mutableListOf<AudioArbiter.Part>()
        a.onLost = { a.drop(Voice.Meg) }
        repeat(2_000) {
            when (r.nextInt(8)) {
                0, 1 -> part("m$it").also { live += it; a.say(it) }
                2 -> part("n$it", Voice.Nav, urgent = r.nextBoolean(), fresh = { r.nextBoolean() }).also { live += it; a.say(it) }
                3 -> live.randomOrNull(r)?.let { a.done(it) }
                4 -> a.other(OtherApp.entries[r.nextInt(OtherApp.entries.size)])
                5 -> a.drop(Voice.entries[r.nextInt(2)])
                6 -> a.listen(r.nextBoolean())
                else -> clock.advance(r.nextLong(1_000))
            }
        }
        // No Gain to help it along: another app that is done gives one only while the focus is held.
        a.listen(false)
        if (a.holds) a.other(OtherApp.Gain)
        a.drop(Voice.Meg); a.drop(Voice.Nav)
        clock.advance(AudioArbiter.LINGER_MS)
        assertNull(a.playing)
        listOf(part("fresh words"), part("fresh prompt", Voice.Nav)).forEach {
            a.say(it)
            assertTrue(log.last(), log.last().startsWith("play fresh"))
            a.done(it)
        }
        clock.advance(AudioArbiter.LINGER_MS)
        assertFalse("focus is given back when both are quiet", a.holds)
    }
}
