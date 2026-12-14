package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.Screens
import dev.kuntal.cockpit.voice.core.Telling
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.ReplyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meg's chat: the prompt she is given, the facts in it, and what is left of a reply to speak. */
class MegBrainTest {
    private val facts = BrainFacts(
        time = "Monday, 7:40 PM",
        car = CarFacts(coolantC = 91.0, batteryV = 14.2, running = true, fuelPct = 38.0, rangeKm = 210.0, faults = emptyList()),
        nav = NavSession("Indiranagar, Bengaluru", "Indiranagar"),
        memos = listOf(Memo(1, 0, "I parked on level 3")),
    )

    @Test fun herPromptCarriesWhoSheIsAndWhatSheKnows() {
        val s = MegHarness.system(facts)
        assertTrue(s.startsWith("You are Meg"))
        assertTrue(MegHarness.facts(facts) in s)
        listOf("Monday, 7:40 PM", "Navigating to Indiranagar", "Fuel 38%, about 210 km", "Coolant 91°C", "Battery 14.2 V", "No fault codes",
            "level 3").forEach { assertTrue(it, it in s) }
        assertFalse("Devanagari", s.any { it in 'ऀ'..'ॿ' })
    }

    @Test fun theChatSoFarComesBeforeWhatWasJustSaid() {
        val history = (1..10).map { ChatTurn("q$it", "a$it") }
        val m = MegHarness.messages(facts, history, "and now?")
        assertEquals("system", m.first().role)
        assertEquals(1 + MegBrain.MAX_TURNS * 2 + 1, m.size)
        assertEquals("q5", m[1].content)
        assertEquals("and now?", m.last().content)
        assertEquals("user", m.last().role)
    }

    @Test fun aReplyLosesItsTagMarkdownAndEmojiAndKeepsTheMood() {
        val r = MegBrain.reply("[playfully] Traffic *again*? 😅 Let's count the autos squeezing past us!")!!
        assertEquals(Mood.Playful, r.mood)
        assertEquals("Traffic again? Let's count the autos squeezing past us!", r.text)
        assertEquals(Mood.Concerned, MegBrain.reply("[concerned] Four hours is a lot. Let's find a chai stop.")!!.mood)
        assertEquals(Mood.Warm, MegBrain.reply("The moon drifts away about 4 cm a year.")!!.mood)
        assertNull(MegBrain.reply("[warmly]  "))
        assertNull(MegBrain.reply(null))
    }

    @Test fun aLongReplyIsCutAtASentence() {
        val long = "This is a sentence that goes on. ".repeat(20)
        val r = MegBrain.reply(long)!!.text
        assertTrue(r.length <= 260)
        assertTrue(r.endsWith("."))
    }

    @Test fun keysAndTheGate() {
        val said = "I'm so bored stuck in this traffic"
        assertNull(LocalGrammar.parse(said))
        assertFalse(ReplyGate.replies(byVoice = true, answering = false, said, null))
        assertTrue(ReplyGate.replies(byVoice = true, answering = false, said, null, chats = true))
        assertFalse(ReplyGate.replies(byVoice = true, answering = false, "word ".repeat(40), null, chats = true))
    }

    @Test fun everyCommandFormTheBrainIsToldAboutIsOneTheGrammarKnows() {
        // What the model sent back in the bake-off, and each form of the tool's description filled in.
        val phrases = listOf(
            "navigate to Indiranagar", "take me home", "add a stop at Starbucks", "stop navigation", "find restaurants nearby",
            "find food nearby", "play Arijit Singh", "play romantic songs", "play lofi beats on youtube", "pause", "resume", "next song",
            "previous song", "volume 12", "volume up", "volume down", "mute", "unmute", "call mummy", "message Rahul saying running late",
            "remember the locker code is 4417", "forget the locker code", "what do you remember", "open settings", "open maps and music",
            "check the car", "what is my mileage", "when is my next service", "how was my driving", "log 30 litres for 3200 rupees",
        )
        phrases.forEach { assertTrue(it, LocalGrammar.parse(it, Lang.En) != null) }
    }

    @Test fun aTurnIsWordsCommandsOrBothAndNeverStageDirections() {
        val t = MegBrain.turn("[cheerfully] Heading to Indiranagar! *starts the music*", listOf(" navigate to Indiranagar ", "", "play Arijit Singh"))!!
        assertEquals("Heading to Indiranagar!", t.reply!!.text)
        assertEquals(listOf("navigate to Indiranagar", "play Arijit Singh"), t.commands)
        val acts = MegBrain.turn(null, listOf("volume down"))!!
        assertNull(acts.reply)
        assertEquals("(did: volume down)", MegBrain.remembered(acts))
        assertEquals(MegBrain.MAX_COMMANDS, MegBrain.turn(null, List(9) { "next song" })!!.commands.size)
        assertNull(MegBrain.turn("  ", emptyList()))
    }

    @Test fun everyFormTheModelIsShownParsesToItself() {
        ActForms.ALL.forEach { f ->
            val c = LocalGrammar.parse(f.example, Lang.En)?.command
            assertEquals(f.example, f.key, c?.let { ActForms.of(it) })
            assertTrue(f.key, "- ${f.form}" in MegHarness.toolAbout)
        }
        assertEquals(ActForms.ALL.size, ActForms.ALL.map { it.key }.toSet().size)
        // Notes stay out of the phrase: "check the car (fuel, ...)" was copied back whole by the model and parsed as nothing.
        ActForms.ALL.forEach { assertFalse(it.form, '(' in it.form) }
        Screens.SYNONYMS.keys.filter { it != "split" }.forEach { assertTrue(it, it in MegHarness.toolAbout) }
    }

    @Test fun whatTheModelSendsIsParsedAsTheGrammarWouldAndNothingElse() {
        val acts = ActForms.parse(listOf("navigate to the airport and play jazz", "cancel", "yes", "turn on the AC", "volume down"))
        assertEquals(listOf("navigate", "play", "volume_down"), acts.map { ActForms.of(it) })
        assertEquals("home", ActForms.of(LocalGrammar.parse("take me home", Lang.En)!!.command))
        assertTrue(ActForms.parse(listOf("open the sunroof", "")).isEmpty())
    }

    @Test fun sheTellsWhatReallyHappened() {
        val words = BrainReply(Mood.Cheerful, "Heading home!")
        val done = Outcome.Done(listOf(Effect.Media(MediaOp.Next)), "Next song.")
        assertEquals(Telling.Words(words), MegHarness.telling(words, done, null))
        // Something failed, she said nothing, or it was a report: a second round, with the plain line as the fallback.
        assertEquals(Telling.Retell(MegHarness.failed("Maps isn't installed."), "Maps isn't installed."), MegHarness.telling(words, done, "Maps isn't installed."))
        assertEquals(Telling.Retell("Done. Next song.", "Next song."), MegHarness.telling(null, done, null))
        assertEquals(Telling.Retell("Fuel 23%.", "Fuel 23%."), MegHarness.telling(words, Outcome.Say("Fuel 23%."), null))
        // A message is written, not sent: her own "Sent!" would hide the tap on Send.
        val msg = Outcome.Done(listOf(Effect.Message("98450", "on my way")), "Your message to Mom is ready, tap Send.")
        assertTrue(MegHarness.telling(BrainReply(Mood.Warm, "Sent!"), msg, null) is Telling.Retell)
        // Several commands, or one the grammar did not know: her first words may claim what did not happen.
        assertTrue(MegHarness.telling(words, done, null, sent = 2) is Telling.Retell)
        val dropped = MegHarness.telling(words, done, null, sent = 2, dropped = listOf("turn on the AC")) as Telling.Retell
        assertTrue(dropped.happened, "turn on the AC" in dropped.happened && "Next song." in dropped.happened)
        assertEquals("Next song.", dropped.fallback)
        val ask = Outcome.Ask("Which Rahul?", "Say first or second", Question.Confirm(MegCommand.Media(MediaOp.Next), "a", "b"))
        assertEquals(Telling.Asks, MegHarness.telling(words, ask, null))
        assertEquals(Telling.Close, MegHarness.telling(words, Outcome.Close, null))
    }

    @Test fun theSecondRoundCarriesTheCallAndItsResult() {
        val first = MegHarness.messages(facts, emptyList(), "can I make it to Mysore")
        val turn = MegBrain.turn("[warmly] Let me check.", listOf("check the car"))!!
        val m = MegHarness.report(first, turn, "Fuel 23%, about 140 km of range.")
        assertEquals(first, m.dropLast(2))
        assertEquals(listOf("check the car"), m[m.size - 2].act)
        assertEquals("tool", m.last().role)
        assertEquals(m[m.size - 2].callId, m.last().callId)
        assertTrue("140 km" in m.last().content)
        assertTrue("\"turn on the AC\"" in MegHarness.cannotDo(listOf("turn on the AC")))
    }

    @Test fun otherScriptsAndThinkingAloudAreNeverSpoken() {
        assertEquals("Main theek hoon, bas road pe kar rahi hoon.", MegBrain.reply("[warmly] Main theek hoon, bas road pe滚动 kar rahi hoon.")!!.text)
        assertEquals("Haan bilkul.", MegBrain.reply("Haan बिल्कुल bilkul.")!!.text)
        assertEquals("Café au lait, señor.", MegBrain.reply("Café au lait, señor.")!!.text)
        assertNull(MegBrain.reply("[Hinglish? The driver used Hindi words \"haan haan\". Need Hinglish. No act."))
        assertNull(MegBrain.reply("The driver said hi so I should respond warmly."))
        assertEquals(Mood.Playful, MegBrain.reply("[playfully] Driver, you again?")!!.mood)
    }

    @Test fun aReplyThatWaitsForTheDriverIsMarked() {
        val r = MegBrain.reply("[warmly] [asking] Airport or the railway station?")!!
        assertTrue(r.asks)
        assertEquals(Mood.Warm, r.mood)
        assertEquals("Airport or the railway station?", r.text)
        assertTrue(MegBrain.reply("[asking][playfully] So, chai or coffee")!!.asks)
        assertTrue(MegBrain.reply("Want me to find one?")!!.asks)
        assertFalse(MegBrain.reply("[cheerfully] Done, enjoy the ride.")!!.asks)
    }
}
