package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.voice.core.ActFail
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ItemKind
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the driver asks Meg to do in other apps every day, walked through her hands (ScreenReader) step by step, as her loop
 * would: look, one act, settle, look again. Each app is a small model of its real screen that reacts to her acts the way the app
 * does (the screen changes before the service hears of it), so what the next look shows is what really happened. The loop and
 * its words are team meg's (MegScreenLoop); these are the hands under it.
 */
class ScreenDailyTest {
    // ---- a tiny app model: nodes with state, windows that change when acted on --------------------------------------------------
    private open inner class Node(
        override val pkg: String?,
        override val cls: String?,
        override var text: String? = null,
        override val desc: String? = null,
        override val hint: String? = null,
        override var box: Box = Box(0, 0, 0, 0),
        override val clickable: Boolean = false,
        override val editable: Boolean = false,
        override val scrollable: Boolean = false,
        override val checkable: Boolean = false,
        override var checked: Boolean = false,
        override val password: Boolean = false,
        var onAct: (NodeAction, String?) -> Boolean = { _, _ -> false },
    ) : UiNode {
        override val showingHint: Boolean get() = editable && text.isNullOrEmpty()
        override val visible = true
        override val selected = false
        override var children: List<UiNode> = emptyList()
        override var parent: UiNode? = null
        var alive = true
        fun kids(vararg k: Node) = apply { children = k.toList(); k.forEach { it.parent = this } }
        override fun alive() = alive
        override fun perform(action: NodeAction, text: String?): Boolean = onAct(action, text).also { if (it) events() }
    }

    private var clock = 100_000L
    private var prefs = ScreenPrefs(blocked = setOf(BANK))
    private var front: Node? = null
    private var ime: Box? = null
    private val sent = mutableListOf<String>()
    private lateinit var hands: ScreenReader

    /** The app reacting: its click / content events, as the service hears them. */
    private fun events() { hands.interacted(); hands.changed() }

    private val driver = object : ScreenDriver {
        override val connected = true
        override fun windows() = listOfNotNull(
            ime?.let { UiWindow(WindowType.INPUT_METHOD, null, it) },
            UiWindow(WindowType.APP, front, Box(0, 0, W, H)),
            UiWindow(WindowType.APP, Node(OWN, "android.widget.FrameLayout", text = "Cockpit"), Box(0, 0, W, H)),   // the launcher behind
        )
        override fun gesture(s: Stroke): Boolean { events(); return true }
        override fun back() = true.also { events() }
        override fun home() = true.also { events() }
        override fun launch(pkg: String) = true.also { events() }
        override fun appName(pkg: String) = NAMES[pkg] ?: pkg
        override val screenWidth = W
        override val screenHeight = H
        override fun picture(maxSide: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    }

    init { hands = ScreenReader(driver, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it }) }

    private fun look(): ScreenLook = requireNotNull(hands.look()) { "no look" }
    private fun ScreenLook.id(label: String) = items.first { it.label == label }.id
    private fun step(a: ScreenAct, on: ScreenLook): ActFail? = hands.act(a, on).also { clock += 30; hands.settle() }

    // ---- WhatsApp: "reply to Aarav, on my way" ----------------------------------------------------------------------------------

    private fun whatsApp(): Node {
        val field = Node(WA, "android.widget.EditText", hint = "Message", editable = true, clickable = true, box = Box(20, 700, 1100, 780))
        val messages = Node(WA, "androidx.recyclerview.widget.RecyclerView", scrollable = true, box = Box(0, 60, W, 690))
            .kids(Node(WA, "android.widget.TextView", text = "See you at 7?", box = Box(20, 100, 600, 150)))
        val send = Node(WA, "android.widget.ImageButton", desc = "Send", clickable = true, box = Box(1120, 700, 1260, 780))
        field.onAct = { a, t -> when (a) { NodeAction.SET_TEXT -> { field.text = t; true }; else -> false } }
        send.onAct = { a, _ ->
            (a == NodeAction.CLICK).also { if (it) { sent += field.text.orEmpty(); field.text = null } }
        }
        return Node(WA, "android.widget.FrameLayout", box = Box(0, 0, W, H)).kids(
            Node(WA, "android.widget.ImageButton", desc = "Navigate up", clickable = true, box = Box(0, 0, 60, 60)),
            Node(WA, "android.widget.TextView", text = "Aarav", box = Box(70, 0, 400, 60)),
            messages, field, send,
        )
    }

    @Test fun `reply to Aarav on WhatsApp - she types, sends, and the next look shows the field empty again`() {
        front = whatsApp()
        val l1 = look()
        assertEquals("WhatsApp", l1.app)
        val field = l1.items.first { it.kind == ItemKind.FIELD }
        assertEquals("Message", field.label); assertNull(field.value)
        assertNull(step(ScreenAct.Type(field.id, "On my way"), l1))
        val l2 = look()
        assertEquals("what she typed is what the field holds", "On my way", l2.items.first { it.kind == ItemKind.FIELD }.value)
        assertNull(step(ScreenAct.Tap(l2.id("Send")), l2))
        assertEquals(listOf("On my way"), sent)
        assertNull("sent: the field is empty again", look().items.first { it.kind == ItemKind.FIELD }.value)
        assertFalse("her own taps are not the driver's", hands.touchedByDriver())
    }

    // ---- YouTube Music: "play the second song" from a list that has to scroll ---------------------------------------------------

    @Test fun `pick a song further down a YouTube Music list - she scrolls, then taps the row by its words`() {
        val songs = listOf("Tum Hi Ho", "Channa Mereya", "Kesariya", "Apna Bana Le", "Raabta", "Phir Bhi Tumko Chaahunga")
        var top = 0
        var playing: String? = null
        lateinit var list: Node
        fun rows() = songs.drop(top).take(3).mapIndexed { i, s ->
            Node(YTM, "android.widget.LinearLayout", clickable = true, box = Box(0, 100 + i * 150, W, 240 + i * 150))
                .kids(Node(YTM, "android.widget.TextView", text = s), Node(YTM, "android.widget.TextView", text = "Arijit Singh"))
                .also { r -> r.onAct = { a, _ -> (a == NodeAction.CLICK).also { if (it) playing = s } } }
        }
        list = Node(YTM, "androidx.recyclerview.widget.RecyclerView", scrollable = true, box = Box(0, 80, W, H))
        list.onAct = { a, _ ->
            when (a) {
                NodeAction.SCROLL_FORWARD -> (top + 3 < songs.size).also { if (it) { top += 3; list.kids(*rows().toTypedArray()) } }
                NodeAction.SCROLL_BACKWARD -> (top > 0).also { if (it) { top -= 3; list.kids(*rows().toTypedArray()) } }
                else -> false
            }
        }
        list.kids(*rows().toTypedArray())
        front = Node(YTM, "android.widget.FrameLayout", box = Box(0, 0, W, H)).kids(list)

        val l1 = look()
        assertTrue("rows are named by their songs: ${l1.items.map { it.label }}", l1.items.any { it.label == "Tum Hi Ho · Arijit Singh" })
        assertNull(step(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), l1))
        val l2 = look()
        assertNull(step(ScreenAct.Tap(l2.id("Raabta · Arijit Singh")), l2))
        assertEquals("Raabta", playing)
        // the bottom of the list: Android refuses the scroll, and she hears it was not done
        val l3 = look()
        assertNull("the main list swipes when its scroll action is refused", step(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), l3))
    }

    // ---- Android Settings: "turn on Wi-Fi" ---------------------------------------------------------------------------------------

    @Test fun `turn on Wi-Fi in Android's Settings - the switch reads off, she taps it, the next look reads on`() {
        val sw = Node(SETTINGS, "android.widget.Switch", text = "Wi-Fi", checkable = true, clickable = true, box = Box(0, 100, W, 200))
        sw.onAct = { a, _ -> (a == NodeAction.CLICK).also { if (it) sw.checked = !sw.checked } }
        front = Node(SETTINGS, "android.widget.FrameLayout", box = Box(0, 0, W, H)).kids(sw)
        val l1 = look()
        assertEquals("off", l1.items.single().value)
        assertNull(step(ScreenAct.Tap(l1.id("Wi-Fi")), l1))
        assertEquals("on", look().items.single().value)
    }

    // ---- a banking app on the blocked list ---------------------------------------------------------------------------------------

    @Test fun `the driver opens their bank app - she sees nothing of it and cannot act in it`() {
        front = whatsApp()
        val chat = look()
        front = Node(BANK, "android.widget.FrameLayout", box = Box(0, 0, W, H))
            .kids(Node(BANK, "android.widget.TextView", text = "Balance ₹42,000"), Node(BANK, "android.widget.Button", text = "Pay", clickable = true))
        assertNull("no look at a blocked app", hands.look())
        assertNull("no picture of it either", hands.picture())
        assertEquals("an act chosen on the chat, with the bank now in front", ActFail.BLOCKED_APP, hands.act(ScreenAct.Tap(0), chat))
        assertEquals(ActFail.BLOCKED_APP, hands.act(ScreenAct.Launch(BANK), chat))
    }

    // ---- a sign-in screen ---------------------------------------------------------------------------------------------------------

    @Test fun `a sign-in screen - the email field is readable, the password field is never read or typed into`() {
        val email = Node(ZOMATO, "android.widget.EditText", text = "kuntal@example.com", hint = "Email", editable = true, box = Box(0, 100, W, 180))
        val pw = Node(ZOMATO, "android.widget.EditText", text = "hunter2", hint = "Password", editable = true, password = true, box = Box(0, 200, W, 280))
        pw.onAct = { _, t -> pw.text = t; true }
        front = Node(ZOMATO, "android.widget.FrameLayout", box = Box(0, 0, W, H)).kids(email, pw)
        val l = look()
        assertEquals("Email", l.items[0].label); assertEquals("kuntal@example.com", l.items[0].value)
        val hidden = l.items[1]
        assertTrue(hidden.hidden); assertEquals("", hidden.label); assertNull(hidden.value)
        assertEquals(ActFail.HIDDEN_ITEM, step(ScreenAct.Type(hidden.id, "guess"), l))
        assertEquals("hunter2", pw.text)
    }

    // ---- the driver takes over -----------------------------------------------------------------------------------------------------

    @Test fun `the driver touches the screen mid-task - the next check says so, and a new look starts afresh`() {
        front = whatsApp()
        val l = look()
        step(ScreenAct.Tap(l.id("Navigate up")), l)
        assertFalse(hands.touchedByDriver())
        clock += 3_000
        hands.interacted()                                     // a click she did not make: the driver's finger
        assertTrue(hands.touchedByDriver())
    }

    // ---- Meg's own screens never show -------------------------------------------------------------------------------------------

    @Test fun `with nothing but Cockpit on screen there is nothing to read`() {
        front = null
        assertNull(hands.look())
    }

    private companion object {
        const val W = 1280
        const val H = 800
        const val OWN = "dev.kuntal.cockpit"
        const val WA = "com.whatsapp"
        const val YTM = "com.google.android.apps.youtube.music"
        const val SETTINGS = "com.android.settings"
        const val BANK = "com.snapwork.hdfc"
        const val ZOMATO = "com.application.zomato"
        val NAMES = mapOf(WA to "WhatsApp", YTM to "YouTube Music", SETTINGS to "Settings", BANK to "HDFC Bank", ZOMATO to "Zomato")
    }
}
