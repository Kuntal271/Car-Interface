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
