package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Forget everything" and the parked spot (night M45). */
class ForgetAllTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))
    private fun plan(s: String, ctx: PlanContext = PlanContext(Lang.En)) = cmd(s)?.let { Planner.plan(it.command, ctx.copy(lang = it.lang)) }

    @Test fun forgetEverythingForgetsTheParkedSpotToo() {
        val spot = ParkedFacts(12.9, 77.5, 0L, 300)
        val notes = listOf(Memo(1, 0, "the locker code is 4512"))
        fun out(memos: List<Memo>, at: ParkedFacts?) = plan("forget everything", PlanContext(Lang.En, memos = { memos }, parked = { at })) as Outcome.Done
        out(notes, spot).let { assertTrue(it.says, ForgetParked in it.effects && Effect.Forget(setOf(1L)) in it.effects && "parked" in it.says) }
        out(emptyList(), spot).let { assertTrue(it.says, ForgetParked in it.effects && "parked" in it.says && "not remembering" !in it.says) }
        out(notes, null).let { assertTrue(it.says, ForgetParked !in it.effects && "parked" !in it.says) }
    }
}
