package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screen control's confirmation gate ([FinalActs]): which acts need a yes first, and what she asks. */
class FinalActsTest {
    private fun button(label: String) = ScreenLook(
        "com.example.app", "Example",
        listOf(ScreenItem(1, ItemKind.BUTTON, label, Box(100, 300, 400, 380), clickable = true)), 1280, 800,
    )

    private fun tapFinal(label: String) = FinalActs.isFinal(ScreenAct.Tap(1), button(label))

    @Test
    fun `buttons that cannot be undone are final`() {
        for (l in listOf("Send", "Delete", "Pay ₹250", "Buy now", "Uninstall", "Sign out", "bhejo", "Log out", "Place order", "Call",
            "Voice call", "Post", "Remove", "Confirm", "भेजें", "Delete chat", "SEND")) {
            assertTrue(l, tapFinal(l))
        }
    }

    @Test
    fun `buttons that only look like it are not final`() {
        for (l in listOf("Facebook", "Sender info", "Search", "Rahul", "Calls", "Message", "Voice message", "Navigate up", "Payments history",
            "Ordered list", "Settings", "")) {
            assertFalse(l, tapFinal(l))
        }
    }

    @Test
    fun `typing with submit is final in a message field, not in a search field`() {
        val chat = ScreenFixtures.look("whatsapp_chat_rahul")
        val search = ScreenFixtures.look("ytmusic_search")
        assertTrue(FinalActs.isFinal(ScreenAct.Type(chat.field(), "running late", submit = true), chat))
        assertFalse(FinalActs.isFinal(ScreenAct.Type(chat.field(), "running late", submit = false), chat))
        assertFalse(FinalActs.isFinal(ScreenAct.Type(search.field(), "tum hi ho", submit = true), search))
        val results = ScreenFixtures.look("ytmusic_results")
        assertFalse(FinalActs.isFinal(ScreenAct.Type(results.field(), "kesariya", submit = true), results))
    }

    @Test
    fun `scrolls, back, launches and missing ids are never final`() {
        val l = button("Delete")
        // a long press is judged as a tap on the same item (guard G-01): on Delete it asks
        assertTrue(FinalActs.isFinal(ScreenAct.LongPress(1), l))
        assertFalse(FinalActs.isFinal(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), l))
        assertFalse(FinalActs.isFinal(ScreenAct.Back, l))
        assertFalse(FinalActs.isFinal(ScreenAct.Launch("com.whatsapp"), l))
        assertFalse(FinalActs.isFinal(ScreenAct.Tap(42), l))
    }

    @Test
    fun `the question names the text and who it goes to`() {
        val typed = ScreenFixtures.look("whatsapp_chat_rahul_typed")
        val send = ScreenAct.Tap(typed.id("Send"))
        assertEquals("Send 'running late' to Rahul?", FinalActs.question(send, typed, "running late", Lang.En))
        assertEquals("Send 'running late' to Rahul?", FinalActs.question(send, typed, null, Lang.En))
        assertEquals("Rahul ko 'running late' bhej doon?", FinalActs.question(send, typed, "running late", Lang.Hinglish))
        assertEquals("Rahul", FinalActs.recipient(typed))
    }

    @Test
    fun `a message is read out whole, and past what she can read she says how much more there is`() {
        val chat = ScreenFixtures.look("whatsapp_chat_rahul")
        val long = "I am stuck in traffic near Silk Board and will reach the office in about forty five minutes, sorry"
        val q = FinalActs.question(ScreenAct.Type(chat.field(), long, submit = true), chat, null, Lang.En)
        assertEquals("Send '$long' to Rahul?", q)
        // guard G-05: never a yes to words she did not say
        val longer = "$long. Also the locker code is 4417 and the car is at gate 3, the blue one next to the pillar, see you soon there"
        val q2 = FinalActs.question(ScreenAct.Type(chat.field(), longer, submit = true), chat, null, Lang.En)
        assertTrue(q2, q2.startsWith("Send 'I am stuck in traffic"))
        assertTrue(q2, Regex("\\.\\.\\.' and \\d+ more words to Rahul\\?$").containsMatchIn(q2))
        val q3 = FinalActs.question(ScreenAct.Type(chat.field(), longer, submit = true), chat, null, Lang.Hi)
        assertTrue(q3, Regex("aur \\d+ shabd bhej doon\\?$").containsMatchIn(q3))
    }

    @Test
    fun `other final taps ask to tap the button in the app`() {
        val bank = ScreenFixtures.look("bank_home")
        assertEquals("Tap Log out in Bank?", FinalActs.question(ScreenAct.Tap(bank.id("Log out")), bank, null, Lang.En))
        assertEquals("Bank mein Log out dabaun?", FinalActs.question(ScreenAct.Tap(bank.id("Log out")), bank, null, Lang.Hinglish))
    }

    @Test
    fun `word gives the final word or null`() {
        assertEquals("pay", FinalActs.word("Pay ₹250"))
        assertEquals("sign out", FinalActs.word("Sign out of all devices"))
        assertNull(FinalActs.word("Facebook"))
    }
}
