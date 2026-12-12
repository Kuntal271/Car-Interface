package dev.kuntal.cockpit.voice

import android.media.AudioManager
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.data.KeyPress
import dev.kuntal.cockpit.voice.core.CallGate
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.ContactMatch
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.SpeakQueue
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.WakeRetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import kotlin.random.Random

/** Hostile transcripts, contact books and numbers for Meg's pure core: no crash, no wrong command, no slow path. */
class MegHostileTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    // ---- grammar: garbage in, nothing (or the right thing) out ------------------------------------------------------------

    @Test fun garbageTranscriptsParseToNothingAndNeverThrow() {
        for (s in listOf("", " ", "\n\t", "x".repeat(10_000), "😀😀", "?!?!", "...", "hey meg", "hey meg hey meg", "मेग", "हे मेग", "please", "meg",
            "\u0000\u200b\u202e", "ক খ", "volume", "call", "play the", "stop at", "on the way")) {
            assertNull(s.take(20), cmd(s))
        }
    }

    @Test fun randomTranscriptsNeverThrow() {
        val alphabet = "abcdefghijklmnopqrstuvwxyz      0123456789?!.,'-%#&/|आवाज़गानाबदलो😀éß"
        val words = listOf("hey", "meg", "volume", "call", "play", "navigate", "to", "raste", "mein", "ko", "karo", "na", "please", "yaar", "stop", "the", "band", "gaana", "ek", "do")
        val rnd = Random(7)
        repeat(20_000) {
            val s = if (it % 2 == 0) String(CharArray(rnd.nextInt(0, 60)) { alphabet[rnd.nextInt(alphabet.length)] })
                else List(rnd.nextInt(0, 8)) { words[rnd.nextInt(words.size)] }.joinToString(" ")
            LocalGrammar.parse(s)?.let { p -> Planner.plan(p.command, PlanContext(p.lang)) }
            LocalGrammar.parseAnswer(s)
        }
    }

    @Test fun tenThousandParsesAreFast() {
        val lines = listOf("volume 12", "aarav ko call karo", "raste mein petrol pump", "play arijit singh", "something nobody says", "x".repeat(2_000))
        repeat(2_000) { LocalGrammar.parse(lines[it % lines.size]) }                 // warm up
        val t = System.nanoTime()
        repeat(10_000) { LocalGrammar.parse(lines[it % lines.size]) }
        val ms = (System.nanoTime() - t) / 1_000_000
        assertTrue("10k parses took $ms ms", ms < 5_000)
    }

    @Test fun volumeNumbers() {
        assertEquals(MegCommand.Volume(level = 25), cmd("volume twenty five"))     // was null: \w+ took one word only
        assertEquals(MegCommand.Volume(level = 25), cmd("volume twenty-five"))
        assertEquals(MegCommand.Volume(level = 20), cmd("volume twenty"))
        assertEquals(MegCommand.Volume(level = 10), cmd("volume das"))
        val loud = Planner.plan(cmd("volume 999")!!, PlanContext(Lang.En)) as Outcome.Done
        assertEquals(listOf(Effect.SetVolume(30)), loud.effects)                      // clamped to the unit's 0..30
        assertEquals("Volume 30.", loud.says)
    }

    @Test fun everyTrailingFillerGoesWhateverTheOrder() {
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("next song please na"))      // was null: one pass stripped "na" only
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("next song yaar"))
        assertEquals(MegCommand.Volume(step = -2), cmd("volume kam karo yaar"))
        assertEquals(MegCommand.Volume(level = 10), cmd("volume ten please na"))
        assertEquals(null, cmd("play songs please na"))                               // was PlayMusic("songs please")
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("hey meg hey meg next song meg"))
    }

    @Test fun aCutOffDestinationIsNotAPlaceCalledTo() {
        assertNull(cmd("navigate to"))                                                 // was Navigate("to")
        assertNull(cmd("🚗 navigate to 🏠"))
        assertNull(cmd("navigate the"))
        assertNull(cmd("play the"))                                                    // was PlayMusic("the")
        assertEquals(MegCommand.Navigate("café coffee day koramangala"), cmd("Hey, Meg! Navigate to Café Coffee Day, Koramangala."))
    }

    @Test fun hinglishBandKaroIsNeverTheWrongStop() {
        assertEquals(MegCommand.Media(MediaOp.Pause), cmd("gaana band karo"))
        assertEquals(MegCommand.StopNavigation, cmd("navigation band karo"))
        assertEquals(MegCommand.Mute(true), cmd("awaaz band karo"))
        assertNull(cmd("band karo"))                                                   // ambiguous: not guessed
    }

    @Test fun answersWithWale() {
        assertEquals(MegCommand.Pick(0), LocalGrammar.parseAnswer("pehle wale"))
        assertEquals(MegCommand.Pick(1), LocalGrammar.parseAnswer("दूसरा वाला"))
        assertEquals(MegCommand.Pick(1), LocalGrammar.parseAnswer("the second one"))
        assertNull(LocalGrammar.parseAnswer("fourth"))
    }

    @Test fun wakePhraseOnHostileText() {
        assertFalse(WakePhrase.heard(""))
        assertFalse(WakePhrase.heard("message mega meg"))
        assertTrue(WakePhrase.heard("x".repeat(10_000) + " hey meg"))
        assertFalse(WakePhrase.heard("they megan"))                                    // "they" is not "hey"
    }

    // ---- contacts ----------------------------------------------------------------------------------------------------------

    private fun c(name: String, vararg n: Pair<String, NumberType>) = Contact(name, n.map { PhoneNumber(it.first, it.second) })

    @Test fun contactBooksOfZeroAndFiveThousand() {
        assertEquals(emptyList<Contact>(), ContactMatch.match("aarav", emptyList()))
        val book = (1..5_000).map { c("Person$it Surname${it % 97}", "98$it" to NumberType.Mobile) } + c("Aarav Mehta", "1" to NumberType.Mobile)
        val long = "a".repeat(100_000)
        val many = (1..3_000).joinToString(" ") { "word$it" }
        // Best of three runs, so a loaded machine's pause does not fail it (one run once took 2.2 s under load). The hostile inputs are
        // big enough that the old slow paths take far longer than the bound: the edit-distance table per contact was ~10 s at 10k
        // letters, and the vowel comparison copied the whole query per contact (100k letters x 5k contacts).
        val ms = (1..3).minOf {
            val t = System.nanoTime()
            assertEquals("Aarav Mehta", ContactMatch.match("aarav", book).single().name)
            assertEquals(emptyList<Contact>(), ContactMatch.match(long, book))
            assertEquals(emptyList<Contact>(), ContactMatch.match(many, book))
            (System.nanoTime() - t) / 1_000_000
        }
        assertTrue("took $ms ms", ms < 2_000)
    }

    @Test fun emptyNamesMissingNumbersAndDuplicates() {
        val book = listOf(c("", "1" to NumberType.Mobile), c("   ", "2" to NumberType.Mobile), c("Rahul"), c("Rahul", "3" to NumberType.Mobile),
            c("rahul", "+3" to NumberType.Work), c("RAHUL", "4" to NumberType.Work))
        // The same entry synced twice (same number) is one; a second Rahul with another number is a second person.
        assertEquals(listOf("3", "4"), ContactMatch.match("rahul", book).map { it.numbers.single().number })
        assertEquals(emptyList<Contact>(), ContactMatch.match("", book))
        assertEquals(emptyList<Contact>(), ContactMatch.match("ji", book))
    }

    @Test fun devanagariNamesKeepTheirVowelSigns() {
        val book = listOf(c("राहुल शर्मा", "1" to NumberType.Mobile), c("रहीम", "2" to NumberType.Mobile))
        assertEquals(listOf("राहुल शर्मा"), ContactMatch.match("राहुल", book).map { it.name })
        // Split at every vowel sign, "राम" became र + म, both "words" of "राहुल शर्मा" (र ह ल शर म): Ram's call went to Rahul.
        assertEquals(emptyList<Contact>(), ContactMatch.match("राम", book))
        assertEquals(emptyList<Contact>(), ContactMatch.match("सीता", listOf(c("सुनीता", "3" to NumberType.Mobile))))
    }

    // ---- planner: questions and odd answers --------------------------------------------------------------------------------

    private val aaravM = c("Aarav Mehta", "+91 98450 12345" to NumberType.Mobile, "080-4123 4567" to NumberType.Work)
    private val aaravS = c("Aarav Shah", "+91 99000 11111" to NumberType.Mobile)
    private fun ctx(nav: NavSession? = null) = PlanContext(Lang.Hinglish, { listOf(aaravM, aaravS) }, nav)

    @Test fun pickOutOfRangeAsksAgain() {
        val q = Question.PickContact(listOf(aaravM, aaravS))
        assertTrue(Planner.answer(q, "third", ctx()) is Outcome.Ask)
        assertTrue(Planner.answer(Question.PickNumber(aaravM), "third", ctx()) is Outcome.Ask)
        assertTrue(Planner.answer(q, "", ctx()) is Outcome.Ask)
    }

    @Test fun aSurnameWithWalaPicksThatContact() {
        val out = Planner.answer(Question.PickContact(listOf(aaravM, aaravS)), "Shah wala", ctx()) as Outcome.Done
        assertEquals(Effect.Call("+91 99000 11111"), out.effects.single())
    }

    @Test fun aNewCommandInsteadOfAnAnswerIsCarriedOut() {
        val out = Planner.answer(Question.PickNumber(aaravM), "next song", ctx()) as Outcome.Done     // was: "Mobile or office?" again, forever
        assertEquals(listOf(Effect.Media(MediaOp.Next)), out.effects)
        val call = Planner.answer(Question.PickContact(listOf(aaravM, aaravS)), "Aarav Shah ko call karo", ctx()) as Outcome.Done
        assertEquals(Effect.Call("+91 99000 11111"), call.effects.single())
        // Answers that look like commands stay answers.
        assertEquals(Effect.Call("080-4123 4567"), (Planner.answer(Question.PickNumber(aaravM), "office wala", ctx()) as Outcome.Done).effects.single())
        assertTrue(Planner.answer(Question.PickNumber(aaravM), "something else entirely", ctx()) is Outcome.Ask)
    }

    @Test fun stopNavigationGoesBackHomeAndSaysOnlyThat() {
        for (nav in listOf(NavSession("phoenix", "Phoenix"), null)) {                  // a trip started in Maps by hand is invisible to Meg
            val out = Planner.plan(MegCommand.StopNavigation, ctx(nav).copy(lang = Lang.En)) as Outcome.Done
            assertEquals(listOf(Effect.OpenScreen("home")), out.effects)                 // VOICE.md 4.7: "returns to Home"
            assertTrue(out.clearNav)
            // Was "Navigation stopped." while Maps kept navigating: a launcher has no way to end Maps' navigation.
            assertEquals("Back to the home screen. End navigation in Maps.", out.says)
        }
    }

    @Test fun twoContactsWithOneNameAreTwoPeople() {
        val r1 = Contact("Rahul", listOf(PhoneNumber("+91 98450 11111", NumberType.Mobile)), id = 1)
        val r2 = Contact("Rahul", listOf(PhoneNumber("+91 98450 22222", NumberType.Mobile)), id = 2)
        val dup = Contact("Rahul", listOf(PhoneNumber("+91 98450 22222", NumberType.Mobile)), id = 2)
        assertEquals(listOf(r1, r2), ContactMatch.match("rahul", listOf(r1, r2, dup)))
        val ask = Planner.plan(MegCommand.Call("rahul"), PlanContext(Lang.En, { listOf(r1, r2) })) as Outcome.Ask
        assertEquals("I found 2 people called Rahul. Which one?", ask.says)
        // The cards tell them apart by number, not "Mobile" twice.
        assertEquals(listOf("Mobile · +91 98450 11111", "Mobile · +91 98450 22222"), ask.question.options.map { it.detail })
        assertEquals(Effect.Call("+91 98450 22222"), (Planner.answer(ask.question, "second", PlanContext(Lang.En)) as Outcome.Done).effects.single())
        assertEquals(listOf("Mobile", "Mobile"), Question.PickContact(listOf(aaravM, aaravS)).options.map { it.detail })
    }

    @Test fun stopsAreCappedAtWhatMapsTakes() {
        var nav: NavSession? = NavSession("phoenix", "Phoenix")
        repeat(NavSession.MAX_STOPS) { i ->
            val out = Planner.plan(MegCommand.AddStop("stop$i"), PlanContext(Lang.En, nav = nav)) as Outcome.Done
            nav = out.nav
        }
        assertEquals(9, nav!!.stops.size)
        val over = Planner.plan(MegCommand.AddStop("one more"), PlanContext(Lang.En, nav = nav))
        assertEquals(Outcome.Say("This trip already has 9 stops, the most Maps takes. I didn't add another."), over)
    }

    @Test fun aSpokenNumberIsDialled() {
        val out = Planner.plan(cmd("call 98450 12345")!!, ctx().copy(lang = Lang.En)) as Outcome.Done   // was "couldn't find 98450 12345"
        assertEquals(listOf(Effect.Call("9845012345")), out.effects)
        assertEquals("Calling +91 98450 12345.", out.says)
        assertEquals(listOf(Effect.Call("112")), (Planner.plan(MegCommand.Call("112"), ctx()) as Outcome.Done).effects)
    }

    // ---- hand-off URLs -----------------------------------------------------------------------------------------------------

    @Test fun hostileDestinationsAndStopsRoundTrip() {
        val dest = "a & b # c ? d % e / f + g ग 😀"
        val stops = listOf("x=y&z", "50% off", "ATM #2")
        val url = TaskSpecs.mapsDirections(dest, stops)
        val params = url.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        assertEquals(dest, params["destination"])
        assertEquals(stops.joinToString("|"), params["waypoints"])
        assertEquals(setOf("api", "destination", "waypoints", "travelmode", "dir_action"), params.keys)
        assertFalse(TaskSpecs.googleNavigation(dest).contains('#'))
        assertTrue(TaskSpecs.mapsDirections("x".repeat(10_000), List(50) { "stop$it" }).length > 10_000)   // no crash; Maps caps waypoints itself
    }

    @Test fun telUris() {
        assertEquals("tel:+919845012345", TaskSpecs.tel("+91 98450 12345"))
        assertEquals("tel:08041234567", TaskSpecs.tel("080-4123 4567"))
        assertEquals("tel:9876543210", TaskSpecs.tel("9876543210 ext. 123"))           // was tel:9876543210123, a different number
        assertEquals("tel:9876543210", TaskSpecs.tel("9876543210,123"))
        assertEquals("tel:9876543210", TaskSpecs.tel("9876543210;ext=12"))
        assertEquals("tel:+15550109999", TaskSpecs.tel("+1 (555) 010-9999 x42"))
        assertEquals("tel:*99%23", TaskSpecs.tel("*99#"))                               // was tel:99
        assertEquals("tel:9876", TaskSpecs.tel("98+76"))
        assertEquals("tel:+9198", TaskSpecs.tel("+91+98"))                              // was tel:+91+98
    }

    // ---- steering key --------------------------------------------------------------------------------------------------------

    @Test fun aHeldPickupKeyWakesMegOnce() {
        val hold = { seq: Long -> KeyPress(KeyPress.PICKUP, KeyPress.HOLD, seq) }
        var last: KeyPress? = null
        val wakes = listOf(hold(1), hold(2), hold(3), KeyPress(KeyPress.PICKUP, 0, 4), hold(5), KeyPress(0x10, KeyPress.HOLD, 6), hold(7))
            .count { k -> k.wakesMeg(last).also { last = k } }
        assertEquals(3, wakes)                                                         // was 5: every repeated hold frame restarted her mic
        assertFalse(KeyPress(KeyPress.PICKUP, 1, 1).wakesMeg(null))
    }

    // ---- grammar quirks found in the second stress test (MEG-23) -------------------------------------------------------------

    @Test fun playTheNextSongIsNotASearch() {
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("play the next song"))           // was PlayMusic("the next")
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("play next song"))
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("agla gaana lagao"))             // was PlayMusic("agla")
        assertEquals(MegCommand.Media(MediaOp.Prev), cmd("play the previous song"))
        assertEquals(MegCommand.Media(MediaOp.Pause), cmd("stop the song"))               // was null
        assertEquals(MegCommand.Media(MediaOp.Pause), cmd("gaana band"))
        assertNull(cmd("play that"))                                                      // was PlayMusic("that")
        assertEquals(MegCommand.Control(dev.kuntal.cockpit.voice.core.MediaCtl.Restart), cmd("play again"))      // start the song over
        assertNull(cmd("play on youtube music"))                                          // was PlayMusic("on youtube music")
        assertEquals(MegCommand.PlayMusic("kesariya"), cmd("play kesariya"))
    }

    @Test fun aCommandSaidOnTheWayIsThatCommand() {
        assertEquals(MegCommand.Call("aarav"), cmd("call aarav on the way"))             // was AddStop("call aarav")
        assertNull(cmd("play songs on the way"))                                          // was AddStop("play songs")
        assertEquals(MegCommand.AddStop("petrol pump"), cmd("petrol pump on the way"))
    }

    @Test fun homeIsAPlaceToDriveTo() {
        assertEquals(MegCommand.Navigate("home"), cmd("navigate home"))                   // was null: "home" is also a screen
        assertEquals(MegCommand.Navigate("home"), cmd("navigate to home"))
        assertEquals(MegCommand.Navigate("home"), cmd("ghar chalo"))
        assertEquals(MegCommand.Navigate("home"), cmd("ghar le chalo"))
        assertEquals(MegCommand.OpenScreen("home"), cmd("go home"))                       // the launcher's Home stays a screen
        assertNull(cmd("navigate to settings"))
        assertNull(cmd("navigate to it"))                                                 // was Navigate("it")
    }

    @Test fun moreWaysToEndNavigationAndSetVolume() {
        assertEquals(MegCommand.StopNavigation, cmd("stop navigating"))
        assertEquals(MegCommand.StopNavigation, cmd("end the trip"))
        assertEquals(MegCommand.Volume(step = 2), cmd("turn the volume up"))
        assertEquals(MegCommand.Volume(step = -2), cmd("turn the volume down"))
        assertEquals(MegCommand.Volume(step = -2), cmd("volume ko kam karo"))
        assertEquals(MegCommand.Volume(level = 10), cmd("volume ko 10 karo"))
    }

    @Test fun pronounsAreNotContacts() {
        for (s in listOf("call him", "call her", "call back", "call them")) assertNull(s, cmd(s))   // were Call("him") ...
        assertEquals(MegCommand.Call("mom"), cmd("call mom"))
    }

    // ---- the rules around a turn (voice/core/TurnRules.kt) ---------------------------------------------------------------------

    @Test fun wakeWordRetriesWithBackoff() {
        assertEquals(listOf(2_000L, 5_000L, 15_000L, 60_000L, 60_000L, 60_000L), (0..5).map { WakeRetry.delayMs(it) })
        assertEquals(60_000L, WakeRetry.delayMs(Int.MAX_VALUE))
        assertEquals(2_000L, WakeRetry.delayMs(-1))
    }

    @Test fun aCallKeepsMegAsleep() {
        assertFalse(CallGate.inCall(AudioManager.MODE_NORMAL, TelephonyManager.CALL_STATE_IDLE))
        assertTrue(CallGate.inCall(AudioManager.MODE_IN_CALL, TelephonyManager.CALL_STATE_IDLE))           // Bluetooth hands-free call
        assertTrue(CallGate.inCall(AudioManager.MODE_IN_COMMUNICATION, TelephonyManager.CALL_STATE_IDLE)) // WhatsApp call
        assertTrue(CallGate.inCall(AudioManager.MODE_RINGTONE, TelephonyManager.CALL_STATE_IDLE))
        assertTrue(CallGate.inCall(AudioManager.MODE_NORMAL, TelephonyManager.CALL_STATE_OFFHOOK))
        assertTrue(CallGate.inCall(AudioManager.MODE_NORMAL, TelephonyManager.CALL_STATE_RINGING))
        assertFalse(CallGate.inCall(AudioManager.MODE_INVALID, TelephonyManager.CALL_STATE_IDLE))
    }

    @Test fun speechAskedForBeforeTheVoiceIsReadyWaits() {
        val spoken = mutableListOf<String>()
        val finished = mutableListOf<String>()
        val q = SpeakQueue<String> { finished += it }
        q.request("one") { spoken += it }
        q.request("two") { spoken += it }                         // only the latest waits; the older turn is over
        assertEquals(listOf("one"), finished)
        q.started(true) { spoken += it }
        assertEquals(listOf("two"), spoken)                       // was dropped: TTS not ready yet
        q.request("three") { spoken += it }
        assertEquals(listOf("two", "three"), spoken)

        val failed = SpeakQueue<String> { finished += it }
        failed.request("four") { spoken += it }
        failed.started(false) { spoken += it }
        failed.request("five") { spoken += it }
        assertEquals(listOf("one", "four", "five"), finished)     // no voice: finished unspoken, so the turn still ends
        val stopped = SpeakQueue<String> { finished += it }
        stopped.request("six") { spoken += it }
        stopped.drop()
        stopped.started(true) { spoken += it }
        assertEquals(listOf("two", "three"), spoken)              // a stop while starting: never spoken later
        assertEquals("six", finished.last())
    }

    @Test fun aCancelDuringTheContactLookupDoesNotBringTheTurnBack() {
        val background = ArrayDeque<Runnable>()
        val main = ArrayDeque<Runnable>()
        val off = OffMain({ background += it }) { main += it }
        var turn = 1
        val delivered = mutableListOf<String>()
        val t = turn
        off.run({ "rahul" }, stillWanted = { t == turn }) { delivered += it.getOrThrow() }
        background.removeFirst().run()                            // the phone book is read...
        turn++                                                    // ...the driver cancels before the result reaches the main thread
        main.removeFirst().run()
        assertEquals(emptyList<String>(), delivered)

        val t2 = turn
        off.run({ error("no contacts") }, stillWanted = { t2 == turn }) { delivered += it.exceptionOrNull()!!.message!! }
        background.removeFirst().run(); main.removeFirst().run()
        assertEquals(listOf("no contacts"), delivered)            // a failure reaches the turn instead of killing the thread
    }
}
