package dev.kuntal.cockpit.voice.core

/**
 * Which sentences of a streaming reply she may say before the reply is complete, and what is left to say once it is. A sentence is
 * said early only when nothing that comes later can change it:
 *  - Not once the model has started calling act: what she says after acting comes from what really happened ([MegHarness.telling]),
 *    so the rest of the words wait for the commands to run.
 *  - Not a sentence that claims an action ([MegClaims.claims], "maine volume kam kar diya"): with no act call it is replaced by her
 *    asking the model again or by "I didn't actually do that", so it, and everything after it, waits for the whole reply.
 *  - Not the model thinking aloud ([MegBrain.thinking]): such a reply is never spoken at all.
 *  - Not past [MegBrain.MAX_REPLY_CHARS] in all: the whole reply would be cut there.
 * Once one sentence is held, every later one is held too, so the order she speaks in is the order written. What was said early is
 * never taken back: [rest] is only what comes after it. Feed it the text as it streams ([text]); one per reply. Not thread-safe.
 */
class StreamHold {
    private val split = SentenceSplitter()
    private val raw = StringBuilder()
    private val said = ArrayList<String>()
    private var held = false
    private var consumed = 0                     // how much of [raw] the said (or skipped) sentences took
    private var mood: Mood? = null
    private val pending = ArrayList<String>()

    /** Everything the model has written so far, tags and all. */
    val written: String get() = raw.toString()

    /** The sentences said early so far, joined as she said them. */
    val spoken: String get() = said.joinToString(" ")

    /** The model started calling act: from here on nothing more is said early. */
    fun acting() { held = true }

    /** Adds streamed [delta]; the sentences she may say now, in order (cleaned, tags off), each with the reply's mood. */
    fun text(delta: String): List<BrainReply> {
        raw.append(delta)
        pending += split.feed(delta)
        // An opening bracket not yet closed may be the model thinking aloud ("[Hinglish? The driver..."): wait until it is settled.
        if (!settled()) return emptyList()
        val out = ArrayList<BrainReply>()
        while (pending.isNotEmpty() && !held) take(pending.removeAt(0))?.let { out += it }
        if (held) pending.clear()
        return out
    }

    /** One sentence: said (returned), skipped (nothing in it to say), or held, which holds every later one too. */
    private fun take(s: String): BrainReply? {
        val start = raw.indexOf(s, consumed)
        val r = clear(s)
        if (r == null) { held = true; return null }
        if (start >= 0) consumed = start + s.length
        if (r.text.none { it.isLetterOrDigit() }) return null
        said += r.text
        return r
    }

    /** The reply's opening is known not to be the model thinking aloud: no bracket, or one closed within a tag's length. */
    private fun settled(): Boolean {
        val t = raw.trimStart()
        if (!t.startsWith("[")) return true
        val close = t.indexOf(']')
        return close in 1..MAX_TAG || t.length > THINK_LOOK
    }

    /**
     * The whole reply as it ended: the full text ([BrainReply.text] = what was said early + the rest), its mood and whether it asks.
     * [rest] is what is still to be said. Null [full] when nothing at all is sayable.
     */
    fun end(): Ended {
        split.rest()
        val whole = MegBrain.reply(raw.toString())
        val after = if (said.isEmpty()) whole?.text.orEmpty() else fit(MegBrain.reply(raw.substring(consumed))?.text.orEmpty())
        val text = listOf(spoken, after).filter { it.isNotEmpty() }.joinToString(" ")
        val full = if (text.isEmpty()) null else BrainReply(mood ?: whole?.mood ?: Mood.of(text), text, whole?.asks ?: text.endsWith("?"))
        return Ended(full, after)
    }

    /** The whole sentences of [rest] that fit within the reply's limit after what was said: never half a sentence. */
    private fun fit(rest: String): String {
        var left = MegBrain.MAX_REPLY_CHARS - spoken.length - 1
        if (rest.length <= left) return rest
        val kept = ArrayList<String>()
        for (sentence in rest.split(SENTENCE_GAP)) {
            if (sentence.length > left) break
            kept += sentence
            left -= sentence.length + 1
        }
        return kept.joinToString(" ")
    }

    /** What the reply came to: the [full] reply, and the [rest] she has still to say. */
    data class Ended(val full: BrainReply?, val rest: String)

    /** [s] as she would say it, or null when it (and all after it) must wait; an empty text when there is nothing in it to say. */
    private fun clear(s: String): BrainReply? {
        if (MegBrain.thinking(raw.toString())) return null
        val r = MegBrain.reply(s)
        if (r == null) {
            // Only a tone tag ("[warmly]" on a line of its own): nothing to say, but it sets the reply's mood.
            if (said.isEmpty() && mood == null) mood = MegBrain.reply("$s x.")?.mood
            return BrainReply(mood ?: Mood.Calm, "")
        }
        if (said.isEmpty() && mood == null) mood = r.mood
        val claim = MegClaims.claims(r.text)
        val tooLong = spoken.length + r.text.length + 1 > MegBrain.MAX_REPLY_CHARS
        return if (claim || tooLong) null else r.copy(mood = mood ?: r.mood)
    }

    private companion object {
        /** The longest tone tag ("[sympathetic]" and the like); a longer bracket opening is the model thinking aloud. */
        const val MAX_TAG = 21
        const val THINK_LOOK = 120
        val SENTENCE_GAP = Regex("""(?<=[.!?।])\s+""")
    }
}

/**
 * Speaks a reply that arrives in parts, one after another on the same voice: [part] as each sentence is cleared, [last] with the rest
 * and what to do once all of it has been heard. [speak] is the voice (its onDone once per part, spoken or not); [ahead] lets the voice
 * fetch a part that waits its turn. [stop] drops what waits, and a later [last] then finishes at once. Main thread.
 */
class SayChain<T>(private val speak: (T, () -> Unit) -> Unit, private val ahead: (T) -> Unit = {}) {
    private val waiting = ArrayDeque<T>()
    private var talking = false
    private var done: (() -> Unit)? = null
    private var closed = false
    private var gen = 0

    /** A part has been given since the last [reset]: the reply is being spoken in parts. */
    var open = false
        private set

    fun part(p: T) {
        if (closed) return
        open = true
        if (talking) { waiting += p; ahead(p) } else say(p)
    }

    /** The last of the reply ([p] null: nothing more to say); [onDone] once everything given has been heard. */
    fun last(p: T?, onDone: () -> Unit) {
        if (closed) { reset(); onDone(); return }
        done = onDone
        closed = true
        if (p != null) { if (talking) { waiting += p; ahead(p) } else say(p) } else if (!talking) finish()
    }

    /** Stops: nothing waiting is said, and the reply's [last] finishes at once. The part being said is the voice's to stop. */
    fun stop() {
        gen++
        waiting.clear()
        talking = false
        if (done != null) finish() else closed = true
    }

    /** Forgets everything: the next turn starts afresh. */
    fun reset() { gen++; waiting.clear(); talking = false; done = null; closed = false; open = false }

    private fun say(p: T) {
        talking = true
        val g = gen
        speak(p) { if (g == gen) next() }
    }

    private fun next() {
        talking = false
        val p = waiting.removeFirstOrNull()
        when {
            p != null -> say(p)
            closed -> finish()
        }
    }

    private fun finish() {
        val d = done
        reset()
        d?.invoke()
    }
}
