package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.ChatTurn
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegBrain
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
        val s = MegBrain.system(facts)
        assertTrue(s.startsWith("You are Meg"))
        listOf("Monday, 7:40 PM", "Navigating to Indiranagar", "Fuel 38%, about 210 km", "Coolant 91°C", "Battery 14.2 V", "No fault codes",
            "level 3").forEach { assertTrue(it, it in s) }
        assertFalse("Devanagari", s.any { it in 'ऀ'..'ॿ' })
    }

    @Test fun theChatSoFarComesBeforeWhatWasJustSaid() {
        val history = (1..10).map { ChatTurn("q$it", "a$it") }
        val m = MegBrain.messages(facts, history, "and now?")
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
        assertEquals("sk-or-v1-0123456789abcdef0123", MegBrain.cleanKey(" sk-or-v1-0123456789abcdef0123\n"))
        assertNull(MegBrain.cleanKey("sk_0123456789abcdef0123456789"))
        assertNull(MegBrain.cleanKey(null))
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
        phrases.forEach { assertTrue(it, LocalGrammar.parse(it, dev.kuntal.cockpit.voice.core.Lang.En) != null) }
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
}
