package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A reply spoken in parts on one voice ([SayChain]): order, one at a time, prefetch, the last part, stop and reset. */
class SayChainTest {
    /** A fake voice: records what it was asked to say; the test finishes each part by calling its onDone. */
    private class Voice {
        val said = ArrayList<String>()
        val dones = ArrayList<() -> Unit>()
        val ahead = ArrayList<String>()
        val chain = SayChain<String>({ p, onDone -> said += p; dones += onDone }, { ahead += it })
        fun finish(i: Int = dones.lastIndex) = dones[i]()
    }

    @Test
    fun `parts are said in order one at a time`() {
        val v = Voice()
        v.chain.part("One.")
        v.chain.part("Two.")
        v.chain.part("Three.")
        assertEquals(listOf("One."), v.said)
        v.finish()
        assertEquals(listOf("One.", "Two."), v.said)
        v.finish()
        assertEquals(listOf("One.", "Two.", "Three."), v.said)
        v.finish()
        assertEquals(3, v.said.size)
        assertTrue(v.chain.open)
    }

    @Test
    fun `a part that waits its turn is fetched ahead`() {
        val v = Voice()
        v.chain.part("One.")
        assertEquals(emptyList<String>(), v.ahead)          // said at once, nothing to fetch ahead
        v.chain.part("Two.")
        v.chain.part("Three.")
        assertEquals(listOf("Two.", "Three."), v.ahead)
    }

    @Test
    fun `last speaks after the others and then calls onDone once`() {
        val v = Voice()
        var done = 0
        v.chain.part("One.")
        v.chain.part("Two.")
        v.chain.last("Rest.") { done++ }
        assertEquals(listOf("Two.", "Rest."), v.ahead)
        assertEquals(0, done)
        v.finish(); v.finish()
        assertEquals(listOf("One.", "Two.", "Rest."), v.said)
        assertEquals(0, done)
        v.finish()
        assertEquals(1, done)
        assertFalse(v.chain.open)                           // finished: the chain is ready for the next turn
        v.finish()                                          // a repeated onDone of the last part changes nothing
        assertEquals(1, done)
    }

    @Test
    fun `last with nothing speaking says it at once`() {
        val v = Voice()
        var done = 0
        v.chain.last("Only.") { done++ }
        assertEquals(listOf("Only."), v.said)
        assertEquals(0, done)
        v.finish()
        assertEquals(1, done)
    }

    @Test
    fun `last null with nothing speaking calls onDone at once`() {
        val v = Voice()
        var done = 0
        v.chain.last(null) { done++ }
        assertEquals(1, done)
        assertTrue(v.said.isEmpty())
    }

    @Test
    fun `last null while a part is being said waits for it`() {
        val v = Voice()
        var done = 0
        v.chain.part("One.")
        v.chain.last(null) { done++ }
        assertEquals(0, done)
        v.finish()
        assertEquals(1, done)
        assertEquals(listOf("One."), v.said)
    }

    @Test
    fun `stop drops waiting parts and makes a pending last finish at once`() {
        val v = Voice()
        var done = 0
        v.chain.part("One.")
        v.chain.part("Two.")
        v.chain.last("Rest.") { done++ }
        v.chain.stop()
        assertEquals(1, done)
        v.finish()                                          // the voice reports the part it was saying: ignored
        assertEquals(listOf("One."), v.said)
        assertEquals(1, done)
    }

    @Test
    fun `a last after stop finishes at once`() {
        val v = Voice()
        var done = 0
        v.chain.part("One.")
        v.chain.part("Two.")
        v.chain.stop()
        v.chain.part("Three.")                              // stopped: no more parts this turn
        v.finish()
        assertEquals(listOf("One."), v.said)
        v.chain.last("Rest.") { done++ }
        assertEquals(1, done)
        assertEquals(listOf("One."), v.said)
    }

    @Test
    fun `reset then a fresh part works for a new turn`() {
        val v = Voice()
        v.chain.part("Old one.")
        v.chain.part("Old two.")
        v.chain.stop()
        v.chain.reset()
        assertFalse(v.chain.open)
        v.chain.part("New.")
        assertEquals(listOf("Old one.", "New."), v.said)
        assertTrue(v.chain.open)
        var done = 0
        v.chain.last(null) { done++ }
        assertEquals(0, done)
        v.finish()
        assertEquals(1, done)
    }

    @Test
    fun `a late onDone from before reset is ignored`() {
        val v = Voice()
        v.chain.part("Old one.")
        v.chain.part("Old two.")
        val stale = v.dones[0]
        v.chain.reset()
        v.chain.part("New one.")
        v.chain.part("New two.")
        stale()                                             // the old part ends now: must not advance the new turn
        assertEquals(listOf("Old one.", "New one."), v.said)
        v.finish()
        assertEquals(listOf("Old one.", "New one.", "New two."), v.said)
    }

    @Test
    fun `a late onDone from before stop is ignored`() {
        val v = Voice()
        var done = 0
        v.chain.part("Old.")
        val stale = v.dones[0]
        v.chain.stop()
        v.chain.reset()
        v.chain.part("New one.")
        v.chain.last("New two.") { done++ }
        stale()
        assertEquals(listOf("Old.", "New one."), v.said)
        assertEquals(0, done)
        v.finish(); v.finish()
        assertEquals(listOf("Old.", "New one.", "New two."), v.said)
        assertEquals(1, done)
    }

    @Test
    fun `a stale onDone after a turn finished does not touch the next`() {
        val v = Voice()
        var done = 0
        v.chain.last("Turn one.") { done++ }
        val first = v.dones[0]
        first()
        assertEquals(1, done)
        v.chain.part("Turn two.")
        first()                                             // called twice by a sloppy voice
        assertEquals(listOf("Turn one.", "Turn two."), v.said)
        assertEquals(1, done)
    }
}
