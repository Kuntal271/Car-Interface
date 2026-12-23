package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.voice.core.ActFail
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ItemKind
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules of Meg's hands (ScreenReader) on fake trees: what she is shown, what each act does, when she must refuse, when the
 * screen has settled and whose finger a click was. The Android binding is ScreenServiceTest.
 */
class ScreenReaderTest {
    /** A node: its state is what the code reads; [perform] records and, like Android, changes the state before answering. */
    private class N(
        override val pkg: String? = WA,
        override val cls: String? = "android.widget.TextView",
        override var text: String? = null,
        override val desc: String? = null,
        override val hint: String? = null,
        override val showingHint: Boolean = false,
        override val box: Box = Box(0, 0, 100, 50),
        override val visible: Boolean = true,
        override val clickable: Boolean = false,
        override val editable: Boolean = false,
        override val scrollable: Boolean = false,
        override val checkable: Boolean = false,
        override val checked: Boolean = false,
        override val password: Boolean = false,
        override val selected: Boolean = false,
        kids: List<N> = emptyList(),
        val takes: Set<NodeAction> = NodeAction.entries.toSet(),
    ) : UiNode {
        override val children: List<UiNode> = kids
        override var parent: UiNode? = null
        var gone = false
        val did = mutableListOf<Pair<NodeAction, String?>>()
        init { kids.forEach { it.parent = this } }
        override fun alive() = !gone
        override fun perform(action: NodeAction, text: String?): Boolean {
            if (action !in takes) return false
            if (action == NodeAction.SET_TEXT) this.text = text
            did += action to text
            return true
        }
    }

    private inner class Driver : ScreenDriver {
        override var connected = true
        var wins = listOf<UiWindow>()
        val strokes = mutableListOf<Stroke>()
        val globals = mutableListOf<String>()
        var gestureOk = true
        override fun windows() = wins
        override fun gesture(s: Stroke): Boolean { strokes += s; return gestureOk }
        override fun back(): Boolean { globals += "back"; return true }
        override fun home(): Boolean { globals += "home"; return true }
        override fun launch(pkg: String): Boolean { globals += "launch $pkg"; return pkg != "none.app" }
        override fun appName(pkg: String) = if (pkg == WA) "WhatsApp" else pkg
        override val screenWidth = 1280
        override val screenHeight = 800
        override fun picture(maxSide: Int) = byteArrayOf(1, 2, 3)
    }

    private var clock = 0L
    private var prefs = ScreenPrefs()
    private val driver = Driver()
    private val hands = ScreenReader(driver, own = setOf(OWN), prefs = { prefs }, now = { clock }, sleep = { clock += it })

    private fun app(root: N, type: WindowType = WindowType.APP) = UiWindow(type, root, Box(0, 0, 1280, 800))

    // ---- a chat as WhatsApp shows it --------------------------------------------------------------------------------------------
    private val back = N(cls = "android.widget.ImageButton", desc = "Navigate up", clickable = true, box = Box(0, 0, 60, 60))
    private val name = N(text = "Aarav", box = Box(70, 0, 400, 60))
    private val msg = N(text = "See you at 7?", box = Box(20, 100, 600, 150))
    private val field = N(cls = "android.widget.EditText", text = "Message", hint = "Message", showingHint = true, editable = true,
        clickable = true, box = Box(20, 700, 1100, 780))
    private val send = N(cls = "android.widget.ImageButton", desc = "Send", clickable = true, box = Box(1120, 700, 1260, 780))
    private val list = N(cls = "androidx.recyclerview.widget.RecyclerView", scrollable = true, box = Box(0, 60, 1280, 690), kids = listOf(msg))
    private val chat = N(cls = "android.widget.FrameLayout", box = Box(0, 0, 1280, 800), kids = listOf(back, name, list, field, send))

    @Test fun `a chat reads as its items in reading order, each with its kind, label and value`() {
        driver.wins = listOf(app(chat))
        val look = must(hands.look())
        assertEquals("WhatsApp", look.app)
        assertEquals(listOf("Navigate up", "Aarav", "", "See you at 7?", "Message", "Send"), look.items.map { it.label })
        assertEquals(listOf(ItemKind.BUTTON, ItemKind.TEXT, ItemKind.LIST, ItemKind.TEXT, ItemKind.FIELD, ItemKind.BUTTON), look.items.map { it.kind })
        assertEquals((0..5).toList(), look.items.map { it.id })
        val f = look.items[4]
        assertNull("an empty field showing its hint has no value", f.value)
        assertTrue(f.editable)
        assertTrue(look.items[2].scrollable)
    }

    private fun <T> must(v: T?): T { assertNotNull(v); return v!! }

    @Test fun `a password field is hidden, with no label and no value, and nothing is typed or tapped into it`() {
        val pw = N(cls = "android.widget.EditText", text = "hunter2", desc = "Password", editable = true, clickable = true, password = true)
        driver.wins = listOf(app(N(cls = "android.widget.LinearLayout", kids = listOf(pw))))
        val look = must(hands.look())
        val item = look.items.single()
        assertTrue(item.hidden)
        assertEquals("", item.label)
        assertNull(item.value)
        assertEquals(ActFail.HIDDEN_ITEM, hands.act(ScreenAct.Type(item.id, "x"), look))
        assertEquals(ActFail.HIDDEN_ITEM, hands.act(ScreenAct.Tap(item.id), look))
        assertEquals("never typed into", "hunter2", pw.text)
        assertTrue(pw.did.isEmpty())
    }

    @Test fun `a tappable row with no words of its own is named by its children`() {
        val row = N(cls = "android.widget.LinearLayout", clickable = true, kids = listOf(N(text = "Tum Hi Ho"), N(text = "Arijit Singh")))
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = listOf(row))))
        assertEquals("Tum Hi Ho · Arijit Singh", hands.look()!!.items.first().label)
    }

    @Test fun `switches and check boxes say on, off, checked, unchecked`() {
        val wifi = N(cls = "android.widget.Switch", text = "Wi-Fi", checkable = true, checked = true, clickable = true)
        val bt = N(cls = "androidx.appcompat.widget.SwitchCompat", text = "Bluetooth", checkable = true, clickable = true)
        val agree = N(cls = "android.widget.CheckBox", text = "I agree", checkable = true, clickable = true)
        driver.wins = listOf(app(N(cls = "android.widget.LinearLayout", kids = listOf(wifi, bt, agree))))
        assertEquals(listOf("on", "off", "unchecked"), hands.look()!!.items.map { it.value })
    }

    @Test fun `plain layouts and invisible items are left out`() {
        val hiddenBtn = N(cls = "android.widget.Button", text = "Secret", clickable = true, visible = false)
        driver.wins = listOf(app(N(cls = "android.widget.LinearLayout", kids = listOf(N(cls = "android.widget.FrameLayout"), hiddenBtn, N(text = "Hello")))))
        assertEquals(listOf("Hello"), hands.look()!!.items.map { it.label })
    }

    @Test fun `Cockpit's own windows and Meg's overlay are skipped, the app behind is read`() {
        val own = N(pkg = OWN, text = "Meg is listening")
        driver.wins = listOf(app(own), app(N(pkg = OWN, text = "overlay"), WindowType.OVERLAY), app(chat))
        assertEquals(WA, hands.look()!!.pkg)
    }

    @Test fun `Meg's run overlay windows are skipped by their titles, whatever package they report`() {
        val run = UiWindow(WindowType.APP, N(pkg = "android", text = "Step 2 of 12"), Box(0, 0, 1280, 800), title = "Meg run")
        val stop = UiWindow(WindowType.APP, N(pkg = "android", cls = "android.widget.Button", text = "Stop", clickable = true), Box(1100, 700, 1280, 800), title = "Meg stop")
        driver.wins = listOf(stop, run, app(chat))
        val look = hands.look()!!
        assertEquals(WA, look.pkg)
        assertTrue("nothing of the overlay is shown: ${look.items.map { it.label }}", look.items.none { it.label == "Stop" || it.label == "Step 2 of 12" })
        assertNotNull(hands.picture())
        assertNull("an act chosen on the chat is not refused because the overlay is in front", hands.act(ScreenAct.Back, look))
    }

    @Test fun `only Cockpit on screen gives no look at all`() {
        driver.wins = listOf(app(N(pkg = OWN, text = "Home")))
        assertNull(hands.look())
    }

    @Test fun `a blocked app gives no look, no picture, and every act is refused`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        prefs = ScreenPrefs(blocked = setOf(WA))
        assertNull(hands.look())
        assertNull(hands.picture())
        assertEquals(ActFail.BLOCKED_APP, hands.act(ScreenAct.Tap(5), look))
        assertEquals(ActFail.BLOCKED_APP, hands.act(ScreenAct.Back, look))
        assertTrue("nothing was sent", send.did.isEmpty() && driver.globals.isEmpty())
    }

    @Test fun `launching a blocked app is refused even from an allowed one`() {
        driver.wins = listOf(app(chat))
        prefs = ScreenPrefs(blocked = setOf("com.bank.app"))
        val look = hands.look()!!
        assertEquals(ActFail.BLOCKED_APP, hands.act(ScreenAct.Launch("com.bank.app"), look))
        assertNull(hands.act(ScreenAct.Launch("com.spotify.music"), look))
        assertEquals(listOf("launch com.spotify.music"), driver.globals)
    }

    @Test fun `screen control off or the service gone gives OFF and no look`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        prefs = ScreenPrefs(on = false)
        assertNull(hands.look()); assertEquals(ActFail.OFF, hands.act(ScreenAct.Back, look))
        prefs = ScreenPrefs()
        driver.connected = false
        assertFalse(hands.ready); assertNull(hands.look()); assertEquals(ActFail.OFF, hands.act(ScreenAct.Back, look))
    }

    @Test fun `tap clicks the item, a label's tap goes to its clickable row, and a dead node is a gesture at its centre`() {
        val label = N(text = "Settings", box = Box(10, 10, 210, 60))
        val row = N(cls = "android.widget.LinearLayout", clickable = true, kids = listOf(label), box = Box(0, 0, 400, 70))
        val pic = N(cls = "android.widget.ImageView", desc = "Map", box = Box(0, 100, 400, 300))
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = listOf(row, pic))))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.Tap(look.items.first { it.label == "Settings" }.id), look))
        assertEquals(listOf(NodeAction.CLICK to null), row.did)
        assertNull(hands.act(ScreenAct.Tap(look.items.first { it.label == "Map" }.id), look))
        assertEquals(listOf(Stroke(200, 200, 200, 200, 60)), driver.strokes)
    }

    @Test fun `type sets the text and submit presses the keyboard's action`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.Type(4, "On my way", submit = true), look))
        assertEquals(listOf(NodeAction.SET_TEXT to "On my way", NodeAction.IME_ENTER to null), field.did)
        assertEquals("On my way", field.text)
    }

    @Test fun `a field with no IME action submits with the keyboard's own action key`() {
        val plain = N(cls = "android.widget.EditText", editable = true, hint = "Search", takes = setOf(NodeAction.SET_TEXT))
        val ime = UiWindow(WindowType.INPUT_METHOD, N(pkg = "com.google.android.inputmethod.latin"), Box(0, 500, 1280, 800))
        driver.wins = listOf(ime, app(N(cls = "android.widget.FrameLayout", kids = listOf(plain))))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.Type(0, "petrol pump", submit = true), look))
        assertEquals(listOf(Stroke(1220, 740, 1220, 740, 60)), driver.strokes)
    }

    @Test fun `typing into something that is not a field is refused`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        assertEquals(ActFail.REFUSED, hands.act(ScreenAct.Type(1, "hello"), look))
        assertEquals("Aarav", name.text)
    }

    @Test fun `scroll uses the list's scroll action, and a list without one is swiped the right way`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), look))
        assertNull(hands.act(ScreenAct.Scroll(2, ScreenAct.Dir.UP), look))
        assertEquals(listOf(NodeAction.SCROLL_FORWARD to null, NodeAction.SCROLL_BACKWARD to null), list.did)

        val stiff = N(cls = "android.widget.ScrollView", scrollable = true, box = Box(0, 0, 900, 600), takes = emptySet())
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = listOf(stiff))))
        val l2 = hands.look()!!
        assertNull(hands.act(ScreenAct.Scroll(0, ScreenAct.Dir.DOWN), l2))
        val s = driver.strokes.single()
        assertTrue("to scroll down the finger moves up: $s", s.y2 < s.y1 && s.x1 == s.x2)
    }

    @Test fun `scroll with no list on screen swipes the whole screen`() {
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = listOf(N(text = "Hi")))))
        assertNull(hands.act(ScreenAct.Scroll(null, ScreenAct.Dir.RIGHT), hands.look()!!))
        val s = driver.strokes.single()
        assertTrue("$s", s.x2 < s.x1 && s.y1 == 400)
    }

    @Test fun `long press and tap at are gestures, tap at off the screen is refused`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.LongPress(3), look))
        assertNull(hands.act(ScreenAct.TapAt(640, 400), look))
        assertEquals(ActFail.NO_SUCH_ITEM, hands.act(ScreenAct.TapAt(5000, 400), look))
        assertEquals(listOf(Stroke(310, 125, 310, 125, 800), Stroke(640, 400, 640, 400, 60)), driver.strokes)
    }

    @Test fun `back, home and launch are the service's own actions`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        assertNull(hands.act(ScreenAct.Back, look)); assertNull(hands.act(ScreenAct.Home, look))
        assertEquals(ActFail.REFUSED, hands.act(ScreenAct.Launch("none.app"), look))
        assertEquals(listOf("back", "home", "launch none.app"), driver.globals)
    }

    @Test fun `an item gone from the screen, or an id the look never had, is NO_SUCH_ITEM`() {
        driver.wins = listOf(app(chat))
        val look = hands.look()!!
        send.gone = true
        assertEquals(ActFail.NO_SUCH_ITEM, hands.act(ScreenAct.Tap(5), look))
        assertEquals(ActFail.NO_SUCH_ITEM, hands.act(ScreenAct.Tap(99), look))
        assertTrue(send.did.isEmpty())
    }

    @Test fun `an act names the look it came from, so ids of an older look still reach that look's items`() {
        driver.wins = listOf(app(chat))
        val first = hands.look()!!
        val other = N(cls = "android.widget.Button", text = "Other", clickable = true)
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = listOf(other))))
        hands.look()
        assertNull(hands.act(ScreenAct.Tap(5), first))
        assertEquals(1, send.did.size)
        assertTrue(other.did.isEmpty())
    }

    @Test fun `Android refusing an act is REFUSED, never done`() {
        driver.gestureOk = false
        driver.wins = listOf(app(chat))
        assertEquals(ActFail.REFUSED, hands.act(ScreenAct.TapAt(10, 10), hands.look()!!))
    }

    @Test fun `a screen with hundreds of items is capped, on-screen items first, ids in reading order`() {
        val off = (0 until 100).map { N(text = "off $it", box = Box(0, 2000 + it, 10, 2010 + it)) }
        val on = (0 until 100).map { N(text = "on $it", box = Box(0, it, 10, it + 5)) }
        driver.wins = listOf(app(N(cls = "android.widget.FrameLayout", kids = off + on)))
        val look = hands.look()!!
        assertEquals(ScreenItems.MAX_ITEMS, look.items.size)
        assertTrue("every on-screen item kept", (0 until 100).all { i -> look.items.any { it.label == "on $i" } })
        assertEquals("reading order kept", "off 0", look.items.first().label)
        assertEquals((0 until ScreenItems.MAX_ITEMS).toList(), look.items.map { it.id })
    }

    // ---- the picture without Meg's overlay ------------------------------------------------------------------------------------

    @Test fun `the overlay is hidden during the capture, for at least two frames before it, and shown again after`() {
        val seen = mutableListOf<Pair<Boolean, Long>>()
        val d = object : ScreenDriver by driver {
            override fun picture(maxSide: Int): ByteArray { seen += dev.kuntal.cockpit.voice.core.ScreenRuns.hidden.value to clock; return byteArrayOf(1) }
        }
        driver.wins = listOf(app(chat))
        val h = ScreenReader(d, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it })
        clock = 0
        assertNotNull(h.picture())
        assertEquals("hidden while the shot was taken, after the redraw", listOf(true to ScreenReader.HIDE_MS), seen)
        assertFalse("shown again", dev.kuntal.cockpit.voice.core.ScreenRuns.hidden.value)
    }

    @Test fun `the overlay comes back even when the capture fails`() {
        val d = object : ScreenDriver by driver { override fun picture(maxSide: Int): ByteArray = throw IllegalStateException("display gone") }
        driver.wins = listOf(app(chat))
        val h = ScreenReader(d, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it })
        try { h.picture() } catch (_: IllegalStateException) { }
        assertFalse(dev.kuntal.cockpit.voice.core.ScreenRuns.hidden.value)
        val none = object : ScreenDriver by driver { override fun picture(maxSide: Int): ByteArray? = null }
        assertNull(ScreenReader(none, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it }).picture())
        assertFalse("a secure window (no picture) shows it again too", dev.kuntal.cockpit.voice.core.ScreenRuns.hidden.value)
    }

    @Test fun `no picture is even attempted of a blocked app, and the overlay is never hidden for it`() {
        driver.wins = listOf(app(chat))
        prefs = ScreenPrefs(blocked = setOf(WA))
        var hid = false
        val d = object : ScreenDriver by driver { override fun picture(maxSide: Int): ByteArray? { hid = true; return null } }
        assertNull(ScreenReader(d, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it }).picture())
        assertFalse(hid); assertFalse(dev.kuntal.cockpit.voice.core.ScreenRuns.hidden.value)
    }

    // ---- settle and the driver's finger ------------------------------------------------------------------------------------------

    @Test fun `settle waits for 400 ms without a change`() {
        clock = 1_000
        hands.changed()
        assertTrue(hands.settle(2_000))
        assertTrue("waited out the quiet: $clock", clock >= 1_400)
    }

    @Test fun `a screen that has not changed at all is settled after a moment, not after the timeout`() {
        clock = 0
        assertTrue(hands.settle(2_000))
        assertTrue("$clock", clock < 400)
    }

    @Test fun `a screen that never stops changing gives up at the timeout`() {
        val busy = ScreenReader(driver, setOf(OWN), { prefs }, now = { clock }, sleep = { clock += it; hands2?.changed() })
        hands2 = busy
        clock = 0
        assertFalse(busy.settle(2_000))
        assertTrue(clock in 2_000..2_100)
    }
    private var hands2: ScreenReader? = null

    @Test fun `her own click does not count as the driver's touch, a click later does`() {
        driver.wins = listOf(app(chat))
        clock = 10_000
        val look = hands.look()!!
        hands.act(ScreenAct.Tap(5), look)
        clock += 50; hands.interacted()                        // her click's event, a frame later
        assertFalse(hands.touchedByDriver())
        clock += 300; hands.interacted()                       // the list scrolling as the message is sent
        assertFalse(hands.touchedByDriver())
        clock += 2_000; hands.interacted()                     // nothing of hers for 2 s: the driver's finger
        assertTrue(hands.touchedByDriver())
        hands.look()
        assertFalse("a new look starts afresh", hands.touchedByDriver())
    }

    @Test fun `a touch with no act at all is the driver's`() {
        clock = 5_000
        hands.interacted()
        assertTrue(hands.touchedByDriver())
    }

    @Test fun `side by side with an app that is not blocked, the picture and a tap in the other half work as before`() {
        val maps = N(pkg = "com.google.android.apps.maps", text = "18 min", box = Box(0, 0, 640, 800))
        val other = N(pkg = WA, text = "See you at 7?", box = Box(640, 0, 1280, 800))
        driver.wins = listOf(UiWindow(WindowType.APP, maps, Box(0, 0, 640, 800)), UiWindow(WindowType.APP, other, Box(640, 0, 1280, 800)))
        prefs = ScreenPrefs(blocked = setOf("com.phonepe.app"))
        val look = must(hands.look())
        assertNotNull(hands.picture())
        assertNull(hands.act(ScreenAct.TapAt(900, 400), look))
        // the same layout with a blocked app on the right: no picture, no tap there, a tap on the map still goes (guard G-09)
        prefs = ScreenPrefs(blocked = setOf(WA))
        assertNull(hands.picture())
        assertEquals(ActFail.BLOCKED_APP, hands.act(ScreenAct.TapAt(900, 400), look))
        assertNull(hands.act(ScreenAct.TapAt(300, 400), look))
    }

    private companion object {
        const val WA = "com.whatsapp"
        const val OWN = "dev.kuntal.cockpit"
    }
}
