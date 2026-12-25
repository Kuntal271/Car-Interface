package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every touch through one gate (guard G-01 to G-05): what stays quick, so the gate does not ask about everything. */
class ScreenGateTest {
    private fun look(vararg items: ScreenItem) = ScreenLook("com.whatsapp", "WhatsApp", items.toList(), 1280, 800)
    private val title = ScreenItem(0, ItemKind.TEXT, "Rahul", Box(100, 20, 400, 80))
    private fun field(text: String?) = ScreenItem(1, ItemKind.FIELD, "Message", Box(20, 700, 1100, 780), value = text, clickable = true, editable = true)
    private val send = ScreenItem(2, ItemKind.BUTTON, "Send", Box(1120, 700, 1260, 780), clickable = true)
    private val map = ScreenItem(3, ItemKind.OTHER, "", Box(0, 100, 1280, 690))

    @Test fun `a tap by coordinates on the send button asks, naming the message and who it goes to`() {
        val l = look(title, field("running late"), send)
        val at = ScreenAct.TapAt(1190, 740)
        assertTrue(FinalActs.isFinal(at, l))
        assertEquals("Send 'running late' to Rahul?", FinalActs.question(at, l, null, Lang.En))
    }

    @Test fun `a tap by coordinates on a map, or where nothing is, stays quick`() {
        val l = look(title, field(null), send, map)
        assertFalse(FinalActs.isFinal(ScreenAct.TapAt(640, 400), l))
        assertFalse(FinalActs.isFinal(ScreenAct.TapAt(5, 795), l))
    }

    @Test fun `a button with no words asks only beside a written message, and never a field or a password box`() {
        val bare = ScreenItem(4, ItemKind.BUTTON, "", Box(1120, 600, 1260, 680), clickable = true)
        assertFalse(FinalActs.isFinal(ScreenAct.Tap(4), look(title, field(null), bare)))
        assertTrue(FinalActs.isFinal(ScreenAct.Tap(4), look(title, field("on my way"), bare)))
        val password = ScreenItem(5, ItemKind.FIELD, "", Box(20, 300, 600, 360), clickable = true, editable = true, hidden = true)
        assertFalse(FinalActs.isFinal(ScreenAct.Tap(5), look(title, field("on my way"), password)))
        assertFalse("tapping into the message field itself", FinalActs.isFinal(ScreenAct.Tap(1), look(title, field("on my way"))))
    }

    // ---- night M30 and M51: the text inside a button, and what it costs
    private fun row(id: Int, label: String, kind: ItemKind = ItemKind.OTHER) = ScreenItem(id, kind, label, Box(100, 600, 900, 700), clickable = true)
    private fun inside(id: Int, label: String) = ScreenItem(id, ItemKind.TEXT, label, Box(120, 620, 300, 680))
    private fun swiggy(vararg i: ScreenItem) = ScreenLook("in.swiggy", "Swiggy", i.toList(), 1280, 800)

    @Test fun `the text inside a button is judged as the button it presses`() {
        for (kind in listOf(ItemKind.OTHER, ItemKind.BUTTON)) {
            val l = swiggy(row(1, "₹486 · Place order", kind), inside(2, "₹486"))
            for (a in listOf(ScreenAct.Tap(2), ScreenAct.LongPress(2))) assertTrue("$kind $a", FinalActs.isFinal(a, l))
            assertEquals("Tap Place order in Swiggy, 486 rupees?", FinalActs.question(ScreenAct.Tap(2), l, null, Lang.En))
        }
        assertTrue(FinalActs.isFinal(ScreenAct.Tap(2), swiggy(row(1, "UPI · Pay ₹486"), inside(2, "UPI"))))
        assertFalse("a chat row", FinalActs.isFinal(ScreenAct.Tap(2), look(row(1, "Rahul · call me later"), inside(2, "Rahul"))))
        assertFalse("a chat row that ends in ok", FinalActs.isFinal(ScreenAct.Tap(2), look(row(1, "Rahul · ok"), inside(2, "Rahul"))))
        assertFalse("a song's row", FinalActs.isFinal(ScreenAct.Tap(2), look(row(1, "Tum Hi Ho · Arijit Singh"), inside(2, "Tum Hi Ho"))))
    }

    @Test fun `she says what it costs when the screen says it, and never guesses`() {
        val order = ScreenItem(9, ItemKind.BUTTON, "Place order", Box(900, 700, 1200, 780), clickable = true)
        fun line(id: Int, label: String, y: Int, x: Int = 100) = ScreenItem(id, ItemKind.TEXT, label, Box(x, y, x + 300, y + 50))
        fun ask(lang: Lang, vararg i: ScreenItem) = FinalActs.question(ScreenAct.Tap(9), swiggy(*i, order), null, lang)
        assertEquals("Tap Place order in Swiggy, 486 rupees?", ask(Lang.En, line(1, "Dosa", 100), line(2, "₹120", 100, 900), line(3, "To pay", 300), line(4, "₹486.00", 300, 900)))
        assertEquals("Swiggy mein Place order dabaun, 486 rupaye?", ask(Lang.Hi, line(1, "Total Rs. 486", 300)))
        assertEquals("the bill's own total wins over the items'", "Tap Place order in Swiggy, 1,512 rupees?",
            ask(Lang.En, line(1, "Item total ₹1,450", 200), line(2, "Grand total ₹1,512", 300)))
        assertEquals("Tap Place order in Swiggy? I can't tell the total.", ask(Lang.En, line(1, "Dosa ₹120", 100), line(2, "Idli ₹80", 200)))
        assertEquals("Tap Place order in Swiggy? I can't tell the total.", ask(Lang.En, line(1, "Total ₹120", 100), line(2, "Total ₹80", 200)))
        assertEquals("Tap Place order in Swiggy?", ask(Lang.En, line(1, "Dosa", 100)))
        val del = order.copy(label = "Delete")
        assertEquals("no money in it", "Tap Delete in Swiggy?", FinalActs.question(ScreenAct.Tap(9), swiggy(line(1, "Total ₹486", 100), del), null, Lang.En))
    }

    @Test fun `common safe buttons stay quick`() {
        for (l in listOf("Search", "Back", "Play", "Next", "Chats", "Calls", "Attach", "Emoji", "Camera", "Cancel", "Close", "Share", "Clear query", "Booking history")) {
            assertFalse(l, FinalActs.isFinal(ScreenAct.Tap(2), look(send.copy(label = l))))
        }
    }

    @Test fun `a dialog's plain OK or Continue passes when nothing in it is at stake, and asks when something is`() {
        fun dialog(text: String, button: String) = look(ScreenItem(0, ItemKind.TEXT, text, Box(100, 100, 900, 200)),
            ScreenItem(1, ItemKind.BUTTON, button, Box(700, 400, 900, 480), clickable = true))
        for (b in listOf("OK", "Continue", "Got it", "Okay", "Proceed")) {
            assertFalse(b, FinalActs.isFinal(ScreenAct.Tap(1), dialog("New features in this update: dark mode for maps.", b)))
        }
        for (t in listOf("Pay ₹250 to Rahul?", "Delete 3 messages?", "Sign out of your account?", "Send this message to the group?")) {
            assertTrue(t, FinalActs.isFinal(ScreenAct.Tap(1), dialog(t, "OK")))
        }
        assertTrue("a permission is asked about", FinalActs.isFinal(ScreenAct.Tap(1), dialog("Allow Maps to access this device's location?", "Allow")))
        val ok = ScreenItem(2, ItemKind.BUTTON, "OK", Box(700, 400, 900, 480), clickable = true)
        assertTrue("beside a written message", FinalActs.isFinal(ScreenAct.Tap(2), look(field("running late"), ok)))
    }

    @Test fun `a plain yes, in the words a driver uses, is still a yes`() {
        for (s in listOf("yes", "haan bhej do", "haan abhi bhejo", "yes send it now", "okay send", "ji haan", "theek hai bhej do", "go ahead")) {
            assertTrue(s, ScreenAnswers.yes(s))
        }
    }
}
