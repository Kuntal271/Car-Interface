package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.CarReplies
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.ContactMatch
import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.ReplyGate
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.ServiceReplies
import dev.kuntal.cockpit.voice.core.SpokenForm
import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Seeded fuzzing of the whole voice path (grammar -> planner -> reply): whatever is heard, nothing throws, and nothing she would say
 * holds NaN, Infinity, a negative amount or a number no car could have.
 */
class VoiceFuzzTest {
    private val contacts = listOf(
        Contact("Aarav Mehta", listOf(PhoneNumber("+91 98450 12345", NumberType.Mobile), PhoneNumber("080 2222 3333", NumberType.Work))),
        Contact("Rahul", listOf(PhoneNumber("98450 00001", NumberType.Mobile))),
        Contact("Rahul", listOf(PhoneNumber("98450 00002", NumberType.Mobile))),
        Contact("राहुल शर्मा", listOf(PhoneNumber("98450 00003", NumberType.Home))),
        Contact("", listOf(PhoneNumber("1", NumberType.Other))),
    )

    private fun ctx(lang: Lang) = PlanContext(
        lang, contacts = { contacts },
        car = { CarFacts(coolantC = 90.0, batteryV = 14.1, running = true, fuelPct = 40.0, rangeKm = 300.0, faults = listOf("P0420")) },
        fuel = { FuelFacts(3, 14.2, 7.1, 6_400, 60.0) },
        service = { listOf(ServiceLine(ServiceItems.OIL, DueState.Soon, 300, 40)) },
    )

    /** Numbers she works out herself (not echoed from what was heard): never negative, never absurd. */
    private val badNumber = Regex("NaN|Infinity|-\\d|\\d{8,}|\\d,\\d{3},\\d{3},\\d{3}")

    private fun said(o: Outcome): String = when (o) {
        is Outcome.Done -> o.says
        is Outcome.Ask -> o.says + " " + o.hint + " " + o.question.options.joinToString { it.title + it.detail }
        is Outcome.Say -> o.says
        is Outcome.Pass -> o.fallback
        Outcome.Close -> ""
    }

    private fun check(text: String) {
        val p = try { LocalGrammar.parse(text) } catch (e: Exception) { fail("parse threw on '${text.take(60)}': $e"); null }
        LocalGrammar.parseAnswer(text)
        WakePhrase.heard(text); WakePhrase.inResult(text); SpokenForm.of(text)
        ContactMatch.match(text, contacts)
        ReplyGate.replies(true, false, text, p?.command)
        val c = p?.command ?: return
        sane(c, text)
        val o = Planner.plan(c, ctx(p.lang))
        val s = said(o)
        val echoes = c is MegCommand.Navigate || c is MegCommand.AddStop || c is MegCommand.FindNearby || c is MegCommand.Call ||
            c is MegCommand.PlayMusic || c is MegCommand.PlayOnYouTube
        assertTrue("'${text.take(80)}' -> $c says '$s'", echoes || !badNumber.containsMatchIn(s))
        if (o is Outcome.Ask) Planner.answer(o.question, text, ctx(p.lang))
    }

    private fun sane(c: MegCommand, text: String) {
        val m = "'${text.take(80)}' -> $c"
        when (c) {
            is MegCommand.LogFuel -> {
                assertTrue(m, c.litres.isFinite() && c.litres >= 1.0 && c.litres <= 200.0)
                c.rupees?.let { assertTrue(m, it in 10..100_000) }
                c.odoKm?.let { assertTrue(m, it in 100..2_000_000) }
            }
            is MegCommand.Control -> (c.ctl as? MediaCtl.SeekBy)?.let { assertTrue(m, it.sec != 0 && Math.abs(it.sec) <= 3_600) }
            is MegCommand.Volume -> c.level?.let { assertTrue(m, it >= 0) }
            is MegCommand.Pick -> assertTrue(m, c.index in 0..2)
            else -> Unit
        }
    }

    @Test fun hostileTranscriptsNeverThrowOrSayNonsense() {
        val fixed = listOf(
            "", " ", "\t\n", "x".repeat(10_000), "call " + "a ".repeat(5_000), "😀🚗💨", "؟؟؟", "שלום עולם", "गाना बदलो", "\u200B\u200C\u200D\u2060",
            "filled 1e309 litres", "filled -5 litres for 0", "filled 0.0000001 litres", "filled 0.01 litres for 500", "set volume to 99999999999999999999",
            "volume 1,000,000", "filled 30 litres for 3,200 at 9,99,99,99,999 km", "filled 30 litres at 99999999999 km", "filled 1e2 litres",
            "filled 30 litres for 1e5", "filled 3e1 litres", "filled 0x1e litres", "filled 30d litres", "filled 30f litres for 3000",
            "forward 2000000000 minutes", "back 999999999 minutes", "forward 0 seconds", "back 99999 seconds", "forward 40000000 minutes",
            "volume ...,,,..", "1.2.3.4.5 litres petrol", "petrol petrol petrol petrol", "call call call call", "hey meg hey meg hey meg",
            "..........", ",,,,,,,", "!!!", "play " + "na ".repeat(3000), "navigate to " + "x".repeat(10_000),
            "aarav ko call karo", "call rahul", "call 98450 12345", "call +++", "call 1 2 3", "filled thirty litres petrol",
        )
        fixed.forEach(::check)
    }

    @Test fun randomWordSoupNeverThrowsOrSaysNonsense() {
        val words = listOf(
            "hey", "meg", "filled", "litres", "l", "petrol", "for", "rs", "rupees", "km", "at", "ka", "volume", "to", "set", "forward", "back",
            "seconds", "minutes", "call", "play", "navigate", "raste", "mein", "karo", "oil", "change", "done", "insurance", "renewed", "what", "s",
            "due", "mileage", "how", "car", "the", "na", "please", "1", "0", "-5", "30", "3,200", "1,20,000", "99999999999", "1e309", "0.0000001",
            "32.5", "4.", ".5", "NaN", "Infinity", "thirty", "ek", "do", "bees", "😀", "\u200B", "गाना", "पेट्रोल", "लीटर",
        )
        val rnd = Random(20261213)
        repeat(6_000) { check(List(rnd.nextInt(0, 12)) { words[rnd.nextInt(words.size)] }.joinToString(if (rnd.nextInt(10) == 0) "  " else " ")) }
    }

    @Test fun randomCharactersNeverThrow() {
        val rnd = Random(99)
        repeat(4_000) { check(String(CharArray(rnd.nextInt(0, 80)) { rnd.nextInt(0, 0x3000).toChar() })) }
    }

    @Test fun carRepliesNeverSayNanInfinityOrNegativeFuel() {
        val odd = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0, -1e300, 1e300, 0.0, 250.0)
        for (lang in Lang.entries) for (v in odd) {
            val r = CarReplies(lang)
            for (f in listOf(CarFacts(coolantC = v), CarFacts(batteryV = v), CarFacts(fuelPct = v), CarFacts(fuelPct = 50.0, rangeKm = v),
                CarFacts(batteryV = v, running = true))) {
                val s = r.health(f)
                val cold = f.coolantC != null && f.coolantC!! in -40.0..0.0          // a winter morning: "-1 degrees" is true
                assertTrue("$f -> $s", !(if (cold) Regex("NaN|Infinity|\\d{8,}") else badNumber).containsMatchIn(s))
            }
            val s = r.fuelReport(FuelFacts(3, v, v, 100, v))
            assertTrue("$v -> $s", !badNumber.containsMatchIn(s))
        }
    }

    @Test fun serviceRepliesNeverOverflowOrSayNonsense() {
        val odd = listOf(Int.MIN_VALUE, Int.MIN_VALUE + 1, -1, 0, 1, Int.MAX_VALUE, null)
        for (lang in Lang.entries) for (km in odd) for (days in odd) for (st in DueState.entries) {
            val l = ServiceLine(ServiceItems.OIL, st, km, days)
            val r = ServiceReplies(lang)
            val s = r.report(listOf(l)) + r.reminder(listOf(l)) + r.phrase(l)
            assertTrue("$l -> $s", !Regex("-\\d").containsMatchIn(s))
        }
    }

    @Test fun indianDigitGroupingIsOneNumber() {
        assertEquals(MegCommand.LogFuel(30.0, 3_200, 120_000), LocalGrammar.parse("filled 30 litres for 3,200 at 1,20,000 km")?.command)
        assertEquals(MegCommand.LogFuel(40.0, 100_000), LocalGrammar.parse("filled 40 litres for 1,00,000")?.command)
    }

    @Test fun aSpeechTypoIsNotScientificNotation() {
        assertNull(LocalGrammar.parse("filled 3e1 litres")?.command as? MegCommand.LogFuel)
        assertNull(LocalGrammar.parse("filled 30d litres")?.command as? MegCommand.LogFuel)
    }

    @Test fun aHugeSeekIsNotABackwardsSeek() {
        // 40,000,000 minutes overflowed Int to a negative number of seconds: "forward" seeked back.
        val c = LocalGrammar.parse("forward 40000000 minutes")?.command
        assertTrue("$c", (c as? MegCommand.Control)?.ctl !is MediaCtl.SeekBy)
        assertEquals(MegCommand.Control(MediaCtl.SeekBy(-120)), LocalGrammar.parse("back 2 minutes")?.command)
        assertEquals(MegCommand.Control(MediaCtl.SeekBy(3_600)), LocalGrammar.parse("forward 60 minutes")?.command)
    }

    @Test fun anAbsurdFillIsNotLogged() {
        assertNull(LocalGrammar.parse("filled 0.0000001 litres")?.command as? MegCommand.LogFuel)
        assertEquals(MegCommand.LogFuel(30.0, null, null), LocalGrammar.parse("filled 30 litres at 99999999999 km")?.command)
        assertEquals(MegCommand.LogFuel(1.5, null, null), LocalGrammar.parse("filled 1.5 litres")?.command)
    }

    @Test fun nanReadingsDoNotCrashTheCarCheck() {
        val s = CarReplies(Lang.En).health(CarFacts(coolantC = Double.NaN, batteryV = 11.0, fuelPct = -5.0, rangeKm = Double.NaN))
        assertEquals("Heads up: the battery is low, 11.0 volts.", s)
    }

    @Test fun pickNumberAnswersAreSafeForAnyText() {
        val q = Question.PickNumber(contacts[0])
        val rnd = Random(5)
        repeat(2_000) { Planner.answer(q, String(CharArray(rnd.nextInt(0, 30)) { "abc12 मोबाइलofiehw".random(rnd) }), ctx(Lang.En)) }
    }
}
