package dev.kuntal.cockpit.voice.core

/*
 * Test side of screen control (ADR-0016): recorded screens (test resources screens/, one ScreenLook per file), a fake ScreenHands
 * whose screen moves along a transition table the test gives, and a scripted step brain and driver. Plain JVM: the JSON is read by
 * the small parser below, so no Robolectric is needed for android's org.json.
 */

/** The recorded screens, by file name without ".json". */
object ScreenFixtures {
    private val cache = HashMap<String, ScreenLook>()

    fun look(name: String): ScreenLook = cache.getOrPut(name) {
        val text = ScreenFixtures::class.java.classLoader!!.getResource("screens/$name.json")?.readText()
            ?: error("No screen fixture screens/$name.json")
        parseLook(text)
    }

    @Suppress("UNCHECKED_CAST")
    fun parseLook(text: String): ScreenLook {
        val o = MiniJson(text).value() as Map<String, Any?>
        val items = (o["items"] as List<Map<String, Any?>>).map { i ->
            val b = (i["box"] as List<Number>).map { it.toInt() }
            ScreenItem(
                id = (i["id"] as Number).toInt(),
                kind = ItemKind.valueOf(i["kind"] as String),
                label = i["label"] as String? ?: "",
                box = Box(b[0], b[1], b[2], b[3]),
                value = i["value"] as String?,
                clickable = i["clickable"] == true,
                editable = i["editable"] == true,
                scrollable = i["scrollable"] == true,
                selected = i["selected"] == true,
                hidden = i["hidden"] == true,
            )
        }
        return ScreenLook(
            pkg = o["pkg"] as String,
            app = o["app"] as String,
            items = items,
            width = (o["width"] as Number).toInt(),
            height = (o["height"] as Number).toInt(),
            secure = o["secure"] == true,
        )
    }
}

/** The id of the first item labelled exactly [label] that can be acted on (or any, failing that). */
fun ScreenLook.id(label: String, kind: ItemKind? = null): Int {
    val all = items.filter { it.label == label && (kind == null || it.kind == kind) }
    return (all.firstOrNull { it.clickable || it.editable || it.scrollable } ?: all.firstOrNull())?.id
        ?: error("No item \"$label\" on ${app}'s screen")
}

/** The first editable, not hidden item. */
fun ScreenLook.field(): Int = items.first { it.editable && !it.hidden }.id

/** Just enough JSON for the fixtures: objects, arrays, strings (with escapes), numbers, true/false/null. */
private class MiniJson(private val s: String) {
    private var i = 0

    fun value(): Any? {
        ws()
        return when (val c = s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> word("true", true)
            'f' -> word("false", false)
            'n' -> word("null", null)
            else -> if (c == '-' || c.isDigit()) num() else error("Bad JSON at $i: '$c'")
        }
    }

    private fun obj(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        i++; ws()
        if (s[i] == '}') { i++; return m }
        while (true) {
            ws(); val k = str(); ws(); expect(':')
            m[k] = value(); ws()
            if (s[i] == ',') { i++; continue }
            expect('}'); return m
        }
    }

    private fun arr(): List<Any?> {
        val l = ArrayList<Any?>()
        i++; ws()
        if (s[i] == ']') { i++; return l }
        while (true) {
            l += value(); ws()
            if (s[i] == ',') { i++; continue }
            expect(']'); return l
        }
    }

    private fun str(): String {
        expect('"')
        val b = StringBuilder()
        while (s[i] != '"') {
            val c = s[i++]
            if (c != '\\') { b.append(c); continue }
            when (val e = s[i++]) {
                'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                'u' -> { b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                else -> b.append(e)
            }
        }
        i++
        return b.toString()
    }

    private fun num(): Number {
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] in "-+.eE")) i++
        val t = s.substring(start, i)
        return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
    }

    private fun word(w: String, v: Any?): Any? { check(s.startsWith(w, i)) { "Bad JSON at $i" }; i += w.length; return v }
    private fun expect(c: Char) { check(s[i] == c) { "Expected '$c' at $i, got '${s[i]}'" }; i++ }
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
}

/**
 * A ScreenHands over recorded screens. [screen] is what [look] returns; an act carried out moves it along the first matching rule
 * (or leaves it as it is: a tap that does nothing). Records every act that reached it, counts looks, pictures and settles, and can
 * be told it is not [ready], that [look] gives null, that the driver touched the screen after so many acts, or to fail acts.
 */
class FakeHands(start: ScreenLook?) : ScreenHands {
    var screen: ScreenLook? = start
    override var ready = true
    var lookNull = false
    /** The driver touches the screen once this many acts have been carried out; null: never. */
    var touchAfterActs: Int? = null
    /** Answers for the next acts, in order (null: carried out); once empty every act is carried out. */
    val fails = ArrayDeque<ActFail?>()

    val acts = ArrayList<ScreenAct>()
    /** The acts as they are said ("tapped Send"), against the look each was chosen from. */
    val said = ArrayList<String>()
    var looks = 0
    var pictures = 0
    var settles = 0
    private var touched = false
    /** The driver touches the app now. */
    fun touch() { touched = true }

    private class Rule(val from: ScreenLook?, val match: (ScreenAct, ScreenLook) -> Boolean, val to: (ScreenLook) -> ScreenLook)
    private val rules = ArrayList<Rule>()

    /** On [from] (any screen when null), an act [match]ing moves the screen to [to]. */
    fun on(from: ScreenLook?, to: ScreenLook, match: (ScreenAct, ScreenLook) -> Boolean): FakeHands = apply {
        rules += Rule(from, match) { to }
    }

    /** Like [on], with the next screen made from the current one (a feed that scrolls on and on). */
    fun onEach(from: ScreenLook?, to: (ScreenLook) -> ScreenLook, match: (ScreenAct, ScreenLook) -> Boolean): FakeHands = apply {
        rules += Rule(from, match, to)
    }

    fun tap(from: ScreenLook, label: String, to: ScreenLook): FakeHands =
        on(from, to) { a, l -> a is ScreenAct.Tap && l.item(a.id)?.label == label }

    fun type(from: ScreenLook, to: ScreenLook): FakeHands = on(from, to) { a, _ -> a is ScreenAct.Type }

    fun launch(pkg: String, to: ScreenLook): FakeHands = on(null, to) { a, _ -> a is ScreenAct.Launch && a.pkg == pkg }

    override fun look(): ScreenLook? {
        looks++
        return if (!ready || lookNull) null else screen
    }

    override fun picture(maxSide: Int): ByteArray? {
        pictures++
        val s = screen ?: return null
        return if (s.secure) null else byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    }

    override fun act(act: ScreenAct, on: ScreenLook): ActFail? {
        if (!ready) return ActFail.OFF
        val fail = fails.removeFirstOrNull()
        if (fail != null) return fail
        acts += act
        said += ScreenCheck.did(act, on)
        val now = screen ?: on
        rules.firstOrNull { (it.from == null || it.from == now) && it.match(act, on) }?.let { screen = it.to(now) }
        touchAfterActs?.let { if (acts.size >= it) touched = true }
        return null
    }

    override fun settle(timeoutMs: Long): Boolean { settles++; return true }

    override fun touchedByDriver(): Boolean = touched
}

/** A step brain answering from [script] (the look, the notes, the picture), recording each call. */
class ScriptBrain(private val script: (call: ScriptBrain.Call) -> StepChoice?) : StepBrain {
    data class Call(val goal: String, val look: ScreenLook, val picture: ByteArray?, val notes: List<StepNote>)

    val calls = ArrayList<Call>()

    override fun next(goal: String, look: ScreenLook, picture: ByteArray?, notes: List<StepNote>): StepChoice? {
        val c = Call(goal, look, picture, notes)
        calls += c
        return script(c)
    }
}

/** A driver who answers her questions from [answers] in order (null: no answer), at [speed] km/h. */
class ScriptDriver(vararg answers: String?, var speed: Double? = 0.0) : ScreenDriver {
    private val answers = ArrayDeque(answers.toList())
    val questions = ArrayList<Pair<String, Boolean>>()
    /** Called while she waits for an answer: what the overlay showed then, say. */
    var onAsk: (String) -> Unit = {}

    override fun ask(question: String, yesNo: Boolean): String? {
        questions += question to yesNo
        onAsk(question)
        return answers.removeFirstOrNull()
    }

    override fun speedKmh(): Double? = speed
}
