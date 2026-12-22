package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.voice.core.ActFail
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ItemKind
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenHands
import dev.kuntal.cockpit.voice.core.ScreenItem
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import dev.kuntal.cockpit.voice.core.ScreenRuns
import java.util.IdentityHashMap

/*
 * Meg's hands on other apps (ADR-0016), without Android: what the accessibility service shows her and does for her, decided over
 * two small interfaces ([UiNode]: one item of a window's tree; [ScreenDriver]: the service's windows, gestures and global actions),
 * so every rule here is a plain JVM test. ScreenService.kt binds them to AccessibilityNodeInfo and the AccessibilityService.
 */

/** One item of a window's tree, as the accessibility service sees it. */
interface UiNode {
    val pkg: String?
    val cls: String?
    val text: String?
    val desc: String?
    /** A field's hint ("Search", "Type a message"): what names an empty field. */
    val hint: String?
    /** An empty field whose text is its hint (Android reports the hint as the text then). */
    val showingHint: Boolean
    /** Bounds on the screen, in pixels. */
    val box: Box
    val visible: Boolean
    val clickable: Boolean
    val editable: Boolean
    val scrollable: Boolean
    val checkable: Boolean
    val checked: Boolean
    val password: Boolean
    val selected: Boolean
    val children: List<UiNode>
    val parent: UiNode?
    /** Still on screen (the app may have replaced it since the look). */
    fun alive(): Boolean
    fun perform(action: NodeAction, text: String? = null): Boolean
}

enum class NodeAction { CLICK, SET_TEXT, IME_ENTER, SCROLL_FORWARD, SCROLL_BACKWARD }

/** One window on screen, front-most first in [ScreenDriver.windows]. [title]: the window's title, when Android gives one. */
data class UiWindow(val type: WindowType, val root: UiNode?, val box: Box, val title: String? = null)

enum class WindowType { APP, SYSTEM, INPUT_METHOD, OVERLAY, OTHER }

/** A gesture made with one finger: a tap, a long press or a swipe from (x1, y1) to (x2, y2) over [ms]. */
data class Stroke(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val ms: Long)

/** What the service can do besides acting on nodes. */
interface ScreenDriver {
    val connected: Boolean
    fun windows(): List<UiWindow>
    /** Blocks until the gesture ended; false when Android cancelled or refused it. */
    fun gesture(s: Stroke): Boolean
    fun back(): Boolean
    fun home(): Boolean
    /** Brings an installed app to the front by its launcher intent; false when it has none. */
    fun launch(pkg: String): Boolean
    /** The app's name as the launcher shows it. */
    fun appName(pkg: String): String
    val screenWidth: Int
    val screenHeight: Int
    /** A JPEG of the screen at most [maxSide] pixels on its longer side; null when Android gives none (secure window, old Android). */
    fun picture(maxSide: Int): ByteArray?
}

/**
 * [ScreenHands] over a [ScreenDriver]. [own] are the packages never shown to her (Cockpit itself, whose overlay is Meg's own);
 * [prefs] is read on every call (Settings can change it mid-run); [now] / [sleep] are the clock, so the waiting rules are tested
 * without waiting.
 */
class ScreenReader(
    private val driver: ScreenDriver,
    private val own: Set<String>,
    private val prefs: () -> ScreenPrefs,
    private val now: () -> Long,
    private val sleep: (Long) -> Unit,
) : ScreenHands {
    private val nodes = LookNodes()
    private val hand = ScreenActs(driver)
    // "Long ago", but not Long.MIN_VALUE: now minus that overflowed to a negative age, so a first touch was not the driver's and
    // a first settle waited out its whole timeout.
    @Volatile private var lastChangeMs = LONG_AGO
    @Volatile private var lastOwnActMs = LONG_AGO
    @Volatile private var touched = false

    override val ready: Boolean get() = driver.connected

    // ---- what the service hears (from onAccessibilityEvent) --------------------------------------------------------------------

    /** A window appeared or its content changed. */
    fun changed() { lastChangeMs = now() }

    /**
     * Something was clicked or scrolled. Android does not say who did it, so: nothing she did in the last [OWN_ACT_MS] means the
     * driver's finger. Her own click arrives within a frame or two of her act and a scroll's animation within a few hundred ms.
     * An app that scrolls by itself (a carousel turning) also reads as a touch: she stops, which is the safe side.
     */
    fun interacted() {
        lastChangeMs = now()
        if (now() - lastOwnActMs > OWN_ACT_MS) touched = true
    }

    /** True from a touch she did not cause until her next [look] or [act]. */
    override fun touchedByDriver(): Boolean = touched

    // ---- look, act, picture ------------------------------------------------------------------------------------------------

    /** The front app's root when she may read it: connected, switched on, not blocked. */
    private fun readable(): UiNode? {
        val p = prefs()
        val root = if (ready && p.on) driver.front(own) else null
        return root?.takeIf { it.pkg !in p.blocked }
    }

    override fun look(): ScreenLook? {
        val root = readable() ?: return null
        val pkg = root.pkg ?: return null
        touched = false
        val w = driver.screenWidth; val h = driver.screenHeight
        val (items, list) = ScreenItems.read(root, w, h)
        return ScreenLook(pkg, driver.appName(pkg), items, w, h).also { nodes.keep(it, list) }
    }

    override fun act(act: ScreenAct, on: ScreenLook): ActFail? {
        refusal(act, on)?.let { return it }
        lastOwnActMs = now()
        val fail = when (act) {
            ScreenAct.Back -> ok(driver.back())
            ScreenAct.Home -> ok(driver.home())
            is ScreenAct.Launch -> ok(driver.launch(act.pkg))
            is ScreenAct.TapAt -> hand.tapAt(act.x, act.y)
            is ScreenAct.Scroll -> hand.scroll(act, act.id?.let { id -> nodes.item(on, id) ?: return ActFail.NO_SUCH_ITEM } ?: nodes.mainScrollable(on))
            is ScreenAct.Tap -> onItem(on, act.id, hand::tap)
            is ScreenAct.LongPress -> onItem(on, act.id, hand::longPress)
            is ScreenAct.Type -> onItem(on, act.id) { n -> hand.type(n, act) }
        }
        lastOwnActMs = now()
        touched = false
        return fail
    }

    /** Checked here as well as in the loop: switched off, or the look's app, the app in front now or an app to launch is blocked. */
    private fun refusal(act: ScreenAct, on: ScreenLook): ActFail? {
        val p = prefs()
        if (!ready || !p.on) return ActFail.OFF
        val apps = listOfNotNull(on.pkg, driver.front(own)?.pkg, (act as? ScreenAct.Launch)?.pkg)
        // a tap by coordinates inside a blocked app shown beside the one in front (guard G-09)
        val beside = act is ScreenAct.TapAt && ScreenSides.inside(act.x, act.y, ScreenSides.blocked(driver.windows(), p.blocked))
        return if (beside || apps.any { it in p.blocked }) ActFail.BLOCKED_APP else null
    }

    /** The item [id] of [look], not a password field and still on screen, handed to [act]. */
    private inline fun onItem(look: ScreenLook, id: Int, act: (UiNode) -> ActFail?): ActFail? {
        if (look.items.getOrNull(id)?.hidden == true) return ActFail.HIDDEN_ITEM
        val n = nodes.node(look, id) ?: return ActFail.NO_SUCH_ITEM
        return when {
            n.password -> ActFail.HIDDEN_ITEM
            !n.alive() -> ActFail.NO_SUCH_ITEM
            else -> act(n)
        }
    }

    /**
     * A screenshot without Meg's run overlay in it: Android captures what the display shows, so the overlay is asked to draw nothing
     * ([ScreenRuns.hide]), given [HIDE_MS] (about two frames) to redraw empty, and always shown again, whatever the capture did.
     */
    override fun picture(maxSide: Int): ByteArray? {
        readable() ?: return null
        // the whole display is captured: never while a blocked app shows in any part of it (guard G-09)
        if (ScreenSides.blocked(driver.windows(), prefs().blocked).isNotEmpty()) return null
        ScreenRuns.hide(true)
        try {
            sleep(HIDE_MS)
            return driver.picture(maxSide)
        } finally {
            ScreenRuns.hide(false)
        }
    }

    /** Settled: no window or content change for [QUIET_MS]. A screen that never stops (a video) gives up at [timeoutMs]. */
    override fun settle(timeoutMs: Long): Boolean {
        val start = now()
        while (true) {
            val t = now()
            if (t - lastChangeMs >= QUIET_MS && t - start >= MIN_SETTLE_MS) return true
            if (t - start >= timeoutMs) return false
            sleep(POLL_MS)
        }
    }

    companion object {
        /** The titles of Meg's own overlay windows during a run (team home's): never read, never acted in. */
        val OVERLAY_TITLES = setOf("Meg run", "Meg stop", "Meg panel")
        const val OWN_ACT_MS = 800L
        /** Two frames at 60 Hz, and a little: the overlay redraws empty before the capture. */
        const val HIDE_MS = 120L
        private const val LONG_AGO = Long.MIN_VALUE / 2
        const val QUIET_MS = 400L
        /** Even a screen that was already still gets a moment after an act: the app may not have reacted yet. */
        const val MIN_SETTLE_MS = 100L
        const val POLL_MS = 50L

        private fun ok(done: Boolean): ActFail? = if (done) null else ActFail.REFUSED
    }
}

/**
 * The app in front: the first application window that is not Cockpit's own (the launcher behind Maps) and not Meg's run overlay
 * ("Meg run", "Meg stop": home's windows over the app she works, known by their titles whatever package Android reports for them).
 */
private fun ScreenDriver.front(own: Set<String>): UiNode? = windows().firstOrNull { w ->
    w.type == WindowType.APP && w.title !in ScreenReader.OVERLAY_TITLES && w.root?.pkg.let { p -> p != null && p !in own }
}?.root

/** Something can be done to it. */
private val UiNode.actionable: Boolean get() = clickable || editable || scrollable || checkable

/** The node behind each item id, per look: an act names the look it was chosen from, and that look's ids only. */
private class LookNodes {
    private val nodes = IdentityHashMap<ScreenLook, List<UiNode>>()
    private val order = ArrayDeque<ScreenLook>()

    fun keep(look: ScreenLook, list: List<UiNode>) = synchronized(this) {
        nodes[look] = list; order.addLast(look)
        while (order.size > KEPT_LOOKS) nodes.remove(order.removeFirst())
    }

    fun node(look: ScreenLook, id: Int): UiNode? = synchronized(this) { nodes[look]?.getOrNull(id) }

    /** The item's node when it is still on screen. */
    fun item(look: ScreenLook, id: Int): UiNode? = node(look, id)?.takeIf { it.alive() }

    /** The biggest scrolling area of the look: the list a "scroll down" means. */
    fun mainScrollable(look: ScreenLook): UiNode? = look.items.filter { it.scrollable }
        .maxByOrNull { (it.box.right - it.box.left).toLong() * (it.box.bottom - it.box.top) }?.let { item(look, it.id) }

    private companion object { const val KEPT_LOOKS = 3 }
}

/** What she does with her hands, once [ScreenReader] has allowed it. */
private class ScreenActs(private val driver: ScreenDriver) {
    /** The node's own click, else its nearest clickable parent's (a label inside a row), else a tap at its centre. */
    fun tap(n: UiNode): ActFail? {
        val target = generateSequence(n) { it.parent }.firstOrNull { it.clickable }
        if (target != null && target.perform(NodeAction.CLICK)) return null
        return stroke(Strokes.press(n.box, TAP_MS))
    }

    fun longPress(n: UiNode): ActFail? = stroke(Strokes.press(n.box, LONG_PRESS_MS))

    fun tapAt(x: Int, y: Int): ActFail? =
        if (x in 0 until driver.screenWidth && y in 0 until driver.screenHeight) stroke(Stroke(x, y, x, y, TAP_MS)) else ActFail.NO_SUCH_ITEM

    fun type(n: UiNode, act: ScreenAct.Type): ActFail? {
        if (!n.editable || !n.perform(NodeAction.SET_TEXT, act.text)) return ActFail.REFUSED
        if (!act.submit || n.perform(NodeAction.IME_ENTER)) return null
        // No IME action on this field: press the keyboard's own action key, bottom right of the keyboard on every common layout.
        val ime = driver.windows().firstOrNull { it.type == WindowType.INPUT_METHOD && !it.box.empty } ?: return ActFail.REFUSED
        val x = ime.box.right - IME_KEY_INSET; val y = ime.box.bottom - IME_KEY_INSET
        return stroke(Stroke(x, y, x, y, TAP_MS))
    }

    /** Scrolls [n] (or the screen); no scroll action: a swipe across it, the finger moving against the way the content goes. */
    fun scroll(act: ScreenAct.Scroll, n: UiNode?): ActFail? {
        val forward = act.dir == ScreenAct.Dir.DOWN || act.dir == ScreenAct.Dir.RIGHT
        if (n != null && n.scrollable && n.perform(if (forward) NodeAction.SCROLL_FORWARD else NodeAction.SCROLL_BACKWARD)) return null
        return stroke(Strokes.swipe(n?.box?.takeIf { !it.empty } ?: Box(0, 0, driver.screenWidth, driver.screenHeight), act.dir))
    }

    private fun stroke(s: Stroke): ActFail? = if (driver.gesture(s)) null else ActFail.REFUSED

    companion object {
        const val TAP_MS = 60L
        const val LONG_PRESS_MS = 800L
        const val IME_KEY_INSET = 60
    }
}

/** What she is shown of a window's tree: the items with something to say or to do, in reading order. Pure. */
object ScreenItems {
    const val MAX_ITEMS = 150
    const val MAX_LABEL = 200
    const val MAX_CHILD_WORDS = 4
    /** The items of [root] on a [w] x [h] screen, numbered from 0, and the node behind each. On-screen items are kept first. */
    fun read(root: UiNode, w: Int, h: Int): Pair<List<ScreenItem>, List<UiNode>> {
        val found = mutableListOf<Pair<ScreenItem, UiNode>>()
        collect(root, found)
        val kept = found.withIndex()
            .sortedBy { (i, f) -> if (onScreen(f.first.box, w, h)) i else i + found.size }
            .take(MAX_ITEMS).sortedBy { it.index }.map { it.value }
        return kept.mapIndexed { n, f -> f.first.copy(id = n) } to kept.map { it.second }
    }

    private fun collect(n: UiNode, out: MutableList<Pair<ScreenItem, UiNode>>) {
        if (!n.visible) return
        item(n)?.let { out += it to n }
        n.children.forEach { collect(it, out) }
    }

    /** The item for [n], or null when it has nothing to say and nothing to do (a plain layout). A password field: no words at all. */
    fun item(n: UiNode): ScreenItem? {
        if (n.password) return ScreenItem(0, ItemKind.FIELD, "", n.box, clickable = n.clickable, editable = n.editable, hidden = true)
        val kind = kindOf(n)
        // A tappable row with no words of its own takes its children's ("Arijit Singh · Tum Hi Ho"), or she could not name it.
        val label = if (kind == ItemKind.FIELD) fieldName(n) else words(n) ?: if (n.clickable) childWords(n).orEmpty() else ""
        if (label.isEmpty() && !n.actionable) return null
        return ScreenItem(
            0, kind, label.take(MAX_LABEL), n.box, valueOf(n, kind),
            clickable = n.clickable, editable = n.editable, scrollable = n.scrollable, selected = n.selected,
        )
    }

    private fun valueOf(n: UiNode, kind: ItemKind): String? = when (kind) {
        ItemKind.FIELD -> n.text.takeUnless { n.showingHint }
        ItemKind.SWITCH -> if (n.checked) "on" else "off"
        ItemKind.CHECKBOX -> if (n.checked) "checked" else "unchecked"
        else -> null
    }

    private fun words(n: UiNode) = n.text?.trim()?.takeIf { it.isNotEmpty() } ?: n.desc?.trim()?.takeIf { it.isNotEmpty() }

    /** A field's name: its description or hint, never its text (that is its value). */
    private fun fieldName(n: UiNode) = n.desc?.trim()?.takeIf { it.isNotEmpty() } ?: n.hint?.trim().orEmpty()

    private fun childWords(n: UiNode): String? = buildList { gather(n, this) }.distinct().joinToString(" · ").takeIf { it.isNotEmpty() }

    private fun gather(n: UiNode, out: MutableList<String>) {
        for (c in n.children) {
            if (out.size >= MAX_CHILD_WORDS) return
            if (!c.visible || c.password) continue
            words(c)?.let { out += it }
            gather(c, out)
        }
    }

    /** What the class name says, by its ending (android.widget.Button, androidx...SwitchCompat, com.google...Chip). */
    private val BY_CLASS: List<Pair<(String) -> Boolean, ItemKind>> = listOf(
        { c: String -> c.endsWith("EditText") } to ItemKind.FIELD,
        { c: String -> c.endsWith("Switch") || c.endsWith("SwitchCompat") || c.endsWith("ToggleButton") } to ItemKind.SWITCH,
        { c: String -> c.endsWith("CheckBox") || c.endsWith("RadioButton") || c.endsWith("CheckedTextView") } to ItemKind.CHECKBOX,
        // "Tab" but not "Table": a settings row in a TableLayout (android.widget.TableRow) is a row to tap, not a tab.
        { c: String -> c.contains("Tab") && !c.contains("Table") } to ItemKind.TAB,
        { c: String -> c.endsWith("Button") } to ItemKind.BUTTON,
        { c: String -> listOf("RecyclerView", "ListView", "ScrollView", "GridView", "ViewPager").any(c::endsWith) } to ItemKind.LIST,
    )

    fun kindOf(n: UiNode): ItemKind {
        val c = n.cls.orEmpty()
        if (n.editable) return ItemKind.FIELD
        BY_CLASS.firstOrNull { it.first(c) }?.let { return it.second }
        return when {
            c.endsWith("ImageView") -> if (n.clickable) ItemKind.BUTTON else ItemKind.IMAGE
            c.endsWith("TextView") -> if (n.clickable) ItemKind.BUTTON else ItemKind.TEXT
            n.checkable -> ItemKind.SWITCH
            n.scrollable -> ItemKind.LIST
            n.clickable -> ItemKind.BUTTON
            else -> ItemKind.OTHER
        }
    }

    fun onScreen(b: Box, w: Int, h: Int) = !b.empty && b.right > 0 && b.bottom > 0 && b.left < w && b.top < h
}

/** Her finger's moves. */
object Strokes {
    const val SWIPE_MS = 300L
    private const val SWIPE_PART = 3

    /** A press at the centre of [b], held [ms]. */
    fun press(b: Box, ms: Long) = Stroke(b.centerX, b.centerY, b.centerX, b.centerY, ms)

    /** A swipe across the middle of [b] that moves its content [dir]: to scroll down, the finger goes up. */
    fun swipe(b: Box, dir: ScreenAct.Dir): Stroke {
        val dx = (b.right - b.left) / SWIPE_PART; val dy = (b.bottom - b.top) / SWIPE_PART
        val x = b.centerX; val y = b.centerY
        return when (dir) {
            ScreenAct.Dir.DOWN -> Stroke(x, y + dy, x, y - dy, SWIPE_MS)
            ScreenAct.Dir.UP -> Stroke(x, y - dy, x, y + dy, SWIPE_MS)
            ScreenAct.Dir.RIGHT -> Stroke(x + dx, y, x - dx, y, SWIPE_MS)
            ScreenAct.Dir.LEFT -> Stroke(x - dx, y, x + dx, y, SWIPE_MS)
        }
    }
}
