package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WhatsApp by voice (night, the PM's third): the chat opened with the words typed, and nothing sent. */
class WhatsAppTalkTest {
    private fun contact(name: String, number: String) = Contact(name, listOf(PhoneNumber(number, NumberType.Mobile)))
    private val book = listOf(contact("Rahul Sharma", "98450 11111"), contact("Mom", "+91 98450 22222"))
    private val whatsApp = AppEntry("WhatsApp", "com.whatsapp", "")

    private fun ctx(apps: List<AppEntry> = listOf(whatsApp), people: List<Contact> = book, lang: Lang = Lang.En) =
        PlanContext(lang, contacts = { people }, apps = { apps })
    private fun plan(s: String, c: PlanContext = ctx()): Outcome? =
        LocalGrammar.parse(HinglishScript.forMeg(s))?.let { Planner.plan(it.command, c) }

    @Test fun bothWaysOfSayingItLeaveTheTextMessagesAlone() {
        for (s in listOf("WhatsApp Rahul I'm late", "Rahul ko WhatsApp karo ki main late hoon")) {
            val out = plan(s) as? Outcome.Done ?: throw AssertionError("$s: ${plan(s)}")
            assertTrue("$s: ${out.effects}", out.effects.none { it is Effect.Message })
            assertTrue(out.says, "WhatsApp" in out.says)
        }
    }

    private fun chat(out: Outcome?): WhatsAppChat = (out as? Outcome.Done)?.effects?.singleOrNull() as? WhatsAppChat ?: throw AssertionError("$out")

    @Test fun theChatOpensWithTheWordsTyped() {
        mapOf(
            "WhatsApp Rahul I'm late" to "I'm late.", "whatsapp Rahul saying I'm on my way" to "I'm on my way.",
            "send a whatsapp to Rahul saying I'm outside" to "I'm outside.", "send Rahul a whatsapp message saying I'm outside" to "I'm outside.",
            "tell Rahul on WhatsApp that I'm late" to "I'm late.", "message Rahul I'm late on WhatsApp" to "I'm late.",
            "Rahul ko WhatsApp karo ki main late hoon" to "Main late hoon.", "Rahul ko whatsapp pe message bhejo ki main late hoon" to "Main late hoon.",
            "WhatsApp pe Rahul ko bolo ki main late hoon" to "Main late hoon.", "राहुल को व्हाट्सएप करो कि मैं लेट हूं" to null,
            "WhatsApp Rahul I'm not coming" to "I'm not coming.",
        ).forEach { (s, body) ->
            val c = chat(plan(s))
            assertEquals(s, "98450 11111", c.number)
            assertEquals(s, "com.whatsapp", c.pkg)
            if (body != null) assertEquals(s, body, c.body)
        }
        assertEquals("It's typed in WhatsApp. Tap send.", (plan("WhatsApp Rahul I'm late") as Outcome.Done).says)
        assertEquals("WhatsApp mein likh diya hai. Send dabaiye.", (plan("Rahul ko WhatsApp karo ki main late hoon", ctx(lang = Lang.Hinglish)) as Outcome.Done).says)
    }

    @Test fun whatIsNoMessageStaysWhatItWas() {
        listOf("open whatsapp", "whatsapp kholo", "whatsapp khol do", "whatsapp call Rahul", "whatsapp chats dikhao", "whatsapp band karo", "close whatsapp",
            "yaar Rahul ko whatsapp pe reply kar do ki running late hoon", "reply to Rahul on whatsapp saying running late", "Rahul ko whatsapp call karo")
            .forEach { s -> assertTrue("$s: ${LocalGrammar.parse(s)}", LocalGrammar.parse(s)?.command.let { it !is WhatsAppSay && it !is MegCommand.Message }) }
        assertTrue("a text stays a text", (plan("text Rahul I'm late") as Outcome.Done).effects.single() is Effect.Message)
    }

    @Test fun whichRahulAsForACall() {
        val two = book + contact("Rahul Verma", "98450 33333")
        val ask = plan("WhatsApp Rahul I'm late", ctx(people = two)) as Outcome.Ask
        val call = plan("call Rahul", ctx(people = two)) as Outcome.Ask
        assertEquals(call.says, ask.says)
        assertEquals(call.question.options, ask.question.options)
        assertEquals("98450 33333", chat(Planner.answer(ask.question, "the second one", ctx(people = two))).number)
    }

    @Test fun onlyANameAsksForTheWords() {
        val ask = plan("Rahul ko WhatsApp karo") as Outcome.Ask
        assertTrue("no name in her line: ${ask.says}", "Rahul" !in ask.says)
        assertEquals("On my way.", chat(Planner.answer(ask.question, "on my way", ctx())).body)
    }

    @Test fun businessCountsAloneAndWithNeitherSheOffersAText() {
        val business = AppEntry("WhatsApp Business", "com.whatsapp.w4b", "")
        assertEquals("com.whatsapp.w4b", chat(plan("WhatsApp Rahul I'm late", ctx(listOf(business)))).pkg)
        assertEquals("com.whatsapp", chat(plan("WhatsApp Rahul I'm late", ctx(listOf(business, whatsApp)))).pkg)
        val ask = plan("WhatsApp Rahul I'm late", ctx(emptyList())) as Outcome.Ask
        assertEquals("WhatsApp isn't on this unit. Shall I write it as a text message?", ask.says)
        val yes = Planner.answer(ask.question, "yes", ctx(emptyList())) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.Message("98450 11111", "I'm late.")), yes.effects)
    }

    @Test fun numbersGetTheirCountryCode() {
        mapOf("98450 11111" to "919845011111", "098450-11111" to "919845011111", "+91 98450 11111" to "919845011111", "919845011111" to "919845011111",
            "+44 7700 900123" to "447700900123", "0044 7700 900123" to "447700900123", "98450 11111,42" to "919845011111", "139" to null)
            .forEach { (raw, want) -> assertEquals(raw, want, WhatsApp.digits(raw, indian = true)) }
        assertEquals("not India: no guess", null, WhatsApp.digits("98450 11111", indian = false))
    }

    /** Her own words for one command never stand for "sent", and neither the name nor the message joins the chat's history. */
    @Test fun nothingIsClaimedSentAndNothingKeptForTheChat() {
        val out = plan("WhatsApp Rahul I'm late") as Outcome.Done
        assertTrue(MegHarness.telling(BrainReply(Mood.Warm, "Sent it to Rahul!"), out, null) is Telling.Retell)
        assertTrue(listOf("Rahul", "late").none { it in out.says })
        assertTrue(WhatsAppReplies.ends(out.says) && WhatsAppReplies.ends("Next song. " + out.says) && !WhatsAppReplies.ends("Opening WhatsApp."))
    }
}
