package dev.kuntal.cockpit.data

/** Cockpit's own voices: Meg, and the open navigation's turn prompts. */
enum class Voice { Meg, Nav }

/** What another app did to the audio focus Cockpit holds while one of its voices speaks. */
enum class OtherApp {
    /** Focus is back (the other app finished). */
    Gain,
    /** Another app speaks over us for a moment and lets us go on quietly (Google Maps' own voice): we get quieter. */
    Duck,
    /** Another app needs silence for a moment (another assistant, a short system sound): we pause and go on after it. */
    Pause,
    /** Another app took the audio for good (a phone call, music the driver started): we stop. */
    Lost,
}

/** The platform's audio focus for Cockpit's voices: one request at a time, given back when both voices are quiet. */
interface FocusPort {
    /** Asks for transient, duck-allowing focus with [voice]'s audio usage; false when the system refused (a call). */
    fun request(voice: Voice): Boolean
    fun abandon()
}

/** A delayed call on the arbiter's thread; the returned function cancels it. */
fun interface Later { fun post(ms: Long, run: () -> Unit): () -> Unit }

/**
 * One arbiter for Cockpit's own voices, so Meg and the turn prompts share the speakers with each other and with the music:
 *  - Focus is held once for as long as either voice speaks and given back only when both are quiet (after [LINGER_MS], which also
 *    covers the gap between two of Meg's sentences), so the music ducks once and comes back once.
 *  - One part plays at a time. A turn prompt that arrives while Meg speaks waits for the end of her sentence and plays before her
 *    next one; a newer prompt replaces an older one that is still waiting (the car has moved on).
 *  - An urgent prompt (the "now" band, the turn is seconds away) cuts in: Meg's sentence stops, the prompt plays, and she says that
 *    sentence again from its start. Safety call: a missed turn instruction at the junction can put the car wrong; a repeated
 *    sentence costs a second. Restarting the sentence rather than skipping it keeps her answer whole (a joke keeps its punchline).
 *  - A prompt whose turn has passed by the time it could play ([Part.fresh] false) is dropped, never said late.
 *  - While Meg listens ([listen]) the focus is held as if she spoke, so the music is down when the driver answers, and a prompt
 *    that is not urgent waits: her microphone would take it for the driver's words. An urgent one still plays at once.
 *  - Other apps: [OtherApp.Duck] makes the voices quieter ([onDuck]); [OtherApp.Pause] stops the part that plays and says it again
 *    on [OtherApp.Gain]; [OtherApp.Lost] stops everything, closes Meg's turn ([onLost]) and finishes every waiting part unsaid.
 * Pure and single-threaded (the app calls it on the main thread), so every case is a JVM test.
 */
class AudioArbiter(private val focus: FocusPort, private val later: Later) {
    /**
     * One thing to say: a sentence of Meg's or one turn prompt. [play] starts its sound, and the voice calls [done] when the sound
     * ended. [cut] stops the sound at once without reporting done (it may be played again). [gone] is called instead of [play] when
     * the part is dropped unsaid, so the voice can finish its own bookkeeping (Meg's turn waits for every sentence's end).
     */
    class Part(
        val voice: Voice,
        val urgent: Boolean = false,
        val fresh: () -> Boolean = { true },
        val play: () -> Unit,
        val cut: () -> Unit = {},
        val gone: () -> Unit = {},
    )

    /** Called with true when another app asks us to get quieter, false when it is over. */
    var onDuck: (Boolean) -> Unit = {}
    /** Another app took the audio for good: Meg's turn closes. */
    var onLost: () -> Unit = {}

    private var now: Part? = null
    private val waiting = ArrayDeque<Part>()
    @Volatile private var holding = false                       // read off the main thread too ([holds])
    private var releasing: (() -> Unit)? = null
    private var paused = false
    /** Meg's microphone is open ([listen]). */
    private var listening = false
    /**
     * The audio was lost for good while she spoke or listened: her sentences are finished unsaid until her speaker is next stopped
     * ([drop]). Not when only a prompt spoke: no turn of hers closes then, and her next words were dropped unheard. In the app the
     * turn closes at once ([onLost] -> close -> her speaker's stop -> [drop]), which clears this straight away: what keeps her off
     * the call there is the closed turn (and the call check that refuses a new one). This only guards a host that does not close.
     */
    private var lostMeg = false
    var ducked = false
        private set

    /** What plays now (tests and the overlay). */
    val playing: Voice? get() = now?.voice
    /** True while the focus is held (the music is ducked). Any thread: the engine sound's playback thread asks too. */
    val holds: Boolean get() = holding

    fun say(p: Part) {
        if (lostMeg && p.voice == Voice.Meg) { p.gone(); return }
        if (p.voice == Voice.Nav) dropWaiting { it.voice == Voice.Nav }       // a newer prompt replaces one that still waits
        val cur = now
        when {
            cur == null -> waiting.addLast(p)
            p.voice == Voice.Nav && cur.voice == Voice.Nav -> { now = null; cur.cut(); waiting.addFirst(p) }   // the car moved on
            p.voice == Voice.Nav && p.urgent -> { now = null; cur.cut(); waiting.addFirst(cur); waiting.addFirst(p) }
            p.voice == Voice.Nav -> waiting.add(waiting.indexOfFirst { it.voice == Voice.Meg }.let { if (it < 0) waiting.size else it }, p)
            else -> waiting.addLast(p)
        }
        pump()
    }

    /** [p]'s sound ended. A part that is no longer the one playing (it was cut or dropped) changes nothing. */
    fun done(p: Part) {
        if (now === p) { now = null; pump() }
    }

    /** Meg opens her microphone ([on]) or closes it. The music stays down from her question through the answer: one request, one return. */
    fun listen(on: Boolean) {
        if (listening == on && (!on || holding)) return            // still open, but the focus went ([drop] in a pause): asked for again
        listening = on
        if (on) hold(Voice.Meg) else pump()
    }

    /** Silence for [voice] now ("Meg, stop", barge-in, mute): what plays of it is already stopped by the caller; what waits goes. */
    fun drop(voice: Voice) {
        if (voice == Voice.Meg) lostMeg = false                 // her turn closed: the next one may speak
        dropWaiting { it.voice == voice }
        if (now?.voice == voice) now = null
        // Nothing of hers is left to go on with after the other app: what comes next asks for the focus afresh, as it would had
        // none been held. Waiting for that app's Gain kept her next turn, and every prompt, silent for a whole voice note.
        if (paused && waiting.none { it.voice == Voice.Meg }) release()
        pump()
    }

    fun other(change: OtherApp) {
        // A change that arrives after the focus was given back is about nothing of ours, and no Gain would ever follow it.
        if (!holding && (change == OtherApp.Duck || change == OtherApp.Pause)) return
        when (change) {
            OtherApp.Gain -> {
                if (ducked) { ducked = false; onDuck(false) }
                if (paused) { paused = false; pump() }
            }
            OtherApp.Duck -> if (!ducked) { ducked = true; onDuck(true) }
            OtherApp.Pause -> { paused = true; now?.let { now = null; it.cut(); waiting.addFirst(it) } }
            OtherApp.Lost -> lost()
        }
    }

    private fun lost() {
        lostMeg = now?.voice == Voice.Meg || listening || waiting.any { it.voice == Voice.Meg }
        holding = false; paused = false; listening = false
        releasing?.invoke(); releasing = null
        if (ducked) { ducked = false; onDuck(false) }
        val cur = now
        now = null
        cur?.cut()
        dropWaiting { it.voice == Voice.Nav }
        onLost()                                               // first: Meg's turn closes, so finishing her sentence starts no next one
        cur?.gone()
        dropWaiting { true }                                   // whatever is left is finished unsaid, never played over the call
    }

    private fun dropWaiting(which: (Part) -> Boolean) {
        val out = waiting.filter(which)
        waiting.removeAll(which)
        out.forEach { it.gone() }
    }

    private fun pump() {
        if (now != null || paused) return
        dropWaiting { !it.fresh() }                                       // the turn went by while it waited: never late
        if (now != null) return                                           // one that was dropped had the next one start
        // Over her open microphone only an urgent prompt may play (or herself).
        val n = waiting.firstOrNull { !listening || it.urgent || it.voice == Voice.Meg }?.also { waiting.remove(it) }
        if (n != null) {
            hold(n.voice)
            now = n
            n.play()
            return
        }
        if (holding && !listening && releasing == null) {
            releasing = later.post(LINGER_MS) { releasing = null; if (now == null && waiting.isEmpty()) release() }
        }
    }

    private fun hold(v: Voice) {
        releasing?.invoke(); releasing = null
        if (!holding) holding = focus.request(v)
    }

    private fun release() {
        releasing?.invoke(); releasing = null
        if (!holding) return
        holding = false
        paused = false                                         // with the focus goes the Gain that would end the pause: it muted her for good
        focus.abandon()
        if (ducked) { ducked = false; onDuck(false) }
    }

    companion object {
        /** How long focus outlives the last part: longer than the gap between two streamed sentences, short enough to feel instant. */
        const val LINGER_MS = 600L
    }
}
