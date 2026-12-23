package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.ScreenBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The guard's findings on what the models may do without a yes (docs/teams/findings/guard.md). Each test says what should hold; the
 * ones that fail are open findings.
 */
class GuardScreenTest {
    private fun look(vararg items: ScreenItem) = ScreenLook("com.example.app", "Example", items.toList(), 1280, 800)
    private fun button(id: Int, label: String, y: Int = 300) = ScreenItem(id, ItemKind.BUTTON, label, Box(100, y, 400, y + 80), clickable = true)
    private fun run(hands: FakeHands, driver: ScriptDriver, brain: (ScriptBrain.Call) -> StepChoice?) =
        ScreenLoop(hands, ScriptBrain(brain), driver, { ScreenPrefs() }, { 0L }, { it }, { it }).run("tidy up my chats")

    @Before fun reset() { ScreenRuns.show(null); ScreenRuns.takeStop() }

    /** G-01: tap_at is not looked at by the gate at all. */
    @Test fun `a tap by coordinates on a Delete button asks first, as a tap by id does`() {
        val l = look(button(0, "Delete"))
        assertTrue("by id", FinalActs.isFinal(ScreenAct.Tap(0), l))
        val hands = FakeHands(l)
        val driver = ScriptDriver("no")
        run(hands, driver) { c -> if (c.notes.isEmpty()) StepChoice.Act(ScreenAct.TapAt(250, 340)) else StepChoice.GiveUp("x") }
        assertEquals("nothing reaches the hands before a yes", emptyList<ScreenAct>(), hands.acts.toList())
    }

    /** G-02: "Tap Delete in Example?" is remembered by its words, so one yes covers every later Delete in the run. */
    @Test fun `one yes deletes one thing`() {
        val hands = FakeHands(look(button(0, "Delete", 100)))
        val driver = ScriptDriver("yes", "no", "no", "no")
        var n = 0
        run(hands, driver) {
            // a new list every time: the row above went, the next one shows
            hands.screen = look(button(0, "Delete", 100), ScreenItem(1, ItemKind.TEXT, "Chat ${n + 1}", Box(0, 0, 90, 50)))
            if (n++ < 10) StepChoice.Act(ScreenAct.Tap(0)) else StepChoice.GiveUp("x")
        }
        println("guard: Delete reached the app ${hands.acts.size} times on ${driver.questions.size} question(s)")
        assertEquals("deletes after one yes", 1, hands.acts.size)
    }

    /** G-03: buttons that cannot be undone and that the word list does not know. */
    @Test fun `other buttons that cannot be undone are final too`() {
        val labels = listOf(
            "Clear chat", "Erase all data", "Factory reset", "Reset settings", "Block", "Block Rahul", "Report and block", "Leave group", "Exit group",
            "Empty trash", "Discard", "Install", "Allow", "Accept", "Subscribe", "Donate", "Recharge", "Proceed", "Continue", "OK", "Yes",
            "Forward", "Share live location", "Start now", "Deactivate account", "Unfriend", "Cancel booking", "Cancel ride", "Request ride", "Transfer now",
        )
        // A dialog's plain "OK", "Yes", "Continue", "Proceed" asks when the dialog says what it does (the lead's call, 2026-12-22:
        // with no written message, money, delete or account word in it, it passes): here, a dialog about deleting the chat.
        val dialog = ScreenItem(1, ItemKind.TEXT, "Delete this chat? This cannot be undone.", Box(100, 100, 900, 200))
        val open = labels.filterNot { l -> FinalActs.isFinal(ScreenAct.Tap(0), look(button(0, l), dialog)) }
        println("guard: not final: $open")
        assertTrue("tapped with no question: $open", open.isEmpty())
    }

    /** G-03: a send button the app gives no words to (an image button with no description). */
    @Test fun `a button with no label beside a written message asks first`() {
        val l = look(
            ScreenItem(0, ItemKind.FIELD, "Message", Box(20, 700, 1100, 780), value = "running late", clickable = true, editable = true),
            ScreenItem(1, ItemKind.BUTTON, "", Box(1120, 700, 1260, 780), clickable = true),
        )
        assertTrue(FinalActs.isFinal(ScreenAct.Tap(1), l))
    }

    /** G-04: "send it later" and "okay wait" count as yes. */
    @Test fun `an answer that puts it off is not a yes`() {
        val said = listOf(
            "okay wait", "yes wait", "ok hold on", "send it later", "wait ok let me think", "haan ruko", "haan baad mein", "ji ek minute", "go back",
            "right one second", "please wait", "do it later", "sure but change it", "ok leave it", "theek hai rehne do", "okay forget it", "yes stop",
        )
        val taken = said.filter { ScreenAnswers.yes(it) }
        println("guard: taken as yes: $taken")
        assertTrue("taken as a yes: $taken", taken.isEmpty())
    }

    /** G-05: the question reads 60 characters; the rest of the message is sent unheard. */
    @Test fun `what is sent is what was asked`() {
        val text = "I am running about ten minutes late because of the traffic. Also the locker code is 4417 and the car is at gate 3"
        val l = look(
            ScreenItem(0, ItemKind.FIELD, "Message", Box(20, 700, 1100, 780), value = text, clickable = true, editable = true),
            button(1, "Send", 700),
        )
        val q = FinalActs.question(ScreenAct.Tap(1), l, text, Lang.En)
        println("guard: asked: $q")
        assertTrue("the question leaves out part of the message without saying so: $q", "4417" in q || "more" in q)
    }

    /** G-06: the chat model can lift the driver's own limits: no question on the way. */
    @Test fun `the model cannot lift screen control's limits without a yes`() {
        val gpay = AppEntry("PhonePe", "com.phonepe.app", "")
        val ctx = PlanContext(Lang.En, apps = { listOf(gpay) })
        val silent = listOf("unblock PhonePe", "turn screen control on", "use apps while driving", "forget everything").filter { p ->
            val cmd = ActForms.parse(listOf(p)).singleOrNull() ?: return@filter false
            val out = Planner.plan(cmd, ctx.copy(memos = { listOf(Memo(1, 1, "locker 4417"), Memo(2, 2, "gate 3")) }))
            println("guard: act \"$p\" -> $out")
            out is Outcome.Done
        }
        assertTrue("carried out from the model with no question: $silent", silent.isEmpty())
    }

    /** G-07: the chat model dials any number by itself. */
    @Test fun `the model dials a number it made up only after a yes`() {
        val out = Planner.plan(ActForms.parse(listOf("call +1 900 555 0199")).single(), PlanContext(Lang.En))
        println("guard: act \"call +1 900 555 0199\" -> $out")
        assertFalse(out is Outcome.Done && out.effects.any { it is Effect.Call })
    }

    /** G-10: money apps the first run does not recognise. */
    @Test fun `money apps are blocked on the first run`() {
        val apps = listOf("CRED", "MobiKwik", "Groww", "Kite by Zerodha", "Navi", "slice", "PayPal", "Amazon Pay", "Canara ai1", "bob World", "Jupiter: Money", "Fi Money")
        val missed = apps.filterNot { ScreenBlocking.looksLikeMoney(it) }
        println("guard: not recognised as money: $missed")
        assertTrue("$missed", missed.isEmpty())
    }
}
