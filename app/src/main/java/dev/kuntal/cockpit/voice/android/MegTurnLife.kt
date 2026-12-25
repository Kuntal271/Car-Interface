package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.core.CallWatch
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.TurnDeadline
import dev.kuntal.cockpit.voice.core.WhatsAppReplies
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The life of a Meg turn, whatever it does: what the layer shows ([ui]) and its deadline, the parts (ears, voice, wake word, brain),
 * the turn counter that makes a stale callback harmless, finishing, the caption's linger, closing, and "Hey Meg" armed again (not
 * during a call). [MegController] says what a turn does ([Hooks]) and holds one. Main thread.
 */
class MegTurnLife(private val ctx: Context, parts: MegParts, internal val hooks: Hooks) {
    /** What a turn does, which the life of a turn calls into ([MegController]). */
    interface Hooks {
        /** A wake by the wake word. */
        fun woke()
        /** A state outlived its deadline ([TurnDeadline]): the turn gives up on what it waited for. */
        fun expired(ui: MegUi)
        /** On close: the turn's own state (a question, the rest of a request) is dropped. */
        fun forget()
        /** Just before she says her last line of a turn. */
        fun finishing()
        /** A route is being looked up for this turn: losing the sound to the song asked for with it must not drop it. */
        fun waitsForMap(): Boolean
        /** The turn ended by itself with [mapNotice] still untold: she speaks first with it. */
        fun tellMap(says: String, lang: Lang)
    }

    val main = Handler(Looper.getMainLooper())
    val state = MutableStateFlow<MegUi>(MegUi.Idle)
    val ui: StateFlow<MegUi> = state
    val wakeState = MutableStateFlow("off")
    val wakeStatus: StateFlow<String> = wakeState
    val settings: SettingsStore = SettingsStore.get(ctx)
    val voices = MegVoiceChoice(settings)
    val cloudSpeaker by lazy { MegSpeaker(ctx, voices::cloudVoice, voices::said) }
    val speech: Ears = parts.ears ?: dev.kuntal.cockpit.voice.android.speech.BestEars.of(ctx)
    /** Her voice; it remembers her last words for "say that again" ([LastWords]). */
    val speaker = LastWords(parts.mouth ?: cloudSpeaker) { turn }
    /** The question she last asked, as shown: "say that again" while she waits for its answer asks it again. */
    var lastAsking: MegUi.Asking? = null
        private set
    val brain: Brain = parts.brain ?: BrainClient(BrainClient.online(ctx))
    // WakeWord already hands the wake to the main thread and drops it when paused meanwhile: a second post let a car alert start
    // in between, which the wake then cut off.
    val wake: WakeEar = parts.wake ?: WakeWord(ctx, onWake = { arming.used(); hooks.woke() }, onStatus = { s -> wakeState.value = s })
    /** The open map gave the trip to Google Maps during a turn: said instead of her reply, or as soon as she has said it. */
    var mapNotice: Pair<String, Lang>? = null
    var turn = 0                     // bumps on every new turn and on close, so a stale callback from an old one is ignored
    val deadline = Deadline(main)
    val inCall: () -> Boolean = parts.inCall ?: PhoneCalls(ctx)
    private val arming = WakeArming(main, wake, inCall, dev.kuntal.cockpit.WakeDuty(ctx)) { state.value == MegUi.Idle }
    /** A call that starts mid-turn ends it: she stops listening and talking, and nothing still pending is carried out. */
    val callWatch = CallWatch({ inCall() }, { r, ms -> main.postDelayed(r, ms) }) { cutOff() }
    /**
     * What she speaks first on ([MegController.announce]), with its turn: told when a call or another app's sound cuts it off, so it can
     * be said again. Not when the driver ends it: that is a new turn or a close, and the turn no longer matches.
     */
    var onCut: Pair<Int, () -> Unit>? = null
    private val cutOff = {
        val cut = onCut?.takeIf { it.first == turn }?.second
        onCut = null
        close()
        cut?.invoke()
    }
    /** Another app took the audio for good (a call, music the driver started): her turn closes, no half-sentence left (team media). */
    init { dev.kuntal.cockpit.source.CockpitAudio.of(ctx).onLost = {
        if (state.value != MegUi.Idle) { if (hooks.waitsForMap() && !inCall()) voice.hush() else cutOff() }
    } }

    // The grammar made ready ([MegParts.warm]) on a thread of its own: neither the screens nor a first command's plan wait behind it.
    init { main.postDelayed({ Thread(parts.warm, "meg-warm").apply { isDaemon = true }.start() }, WARM_AFTER_MS) }

    /** Arms "Hey Meg". Called when the app starts and after every turn. */
    fun arm() { if (state.value == MegUi.Idle) armWake() }

    /** The service is going away: everything stops and the layer is gone, so a restart's [arm] can arm the wake word again. */
    fun shutdown() {
        ++turn; brain.cancel(); callWatch.stop(); deadline.cancel(); arming.stop()
        speech.stop(); speaker.shutdown(); wake.shutdown()
        dev.kuntal.cockpit.source.CockpitAudio.of(ctx).onLost = {}                          // the process-wide arbiter keeps nothing of her
        hooks.forget(); mapNotice = null
        state.value = MegUi.Idle
    }

    /** What she says unasked is in the language the driver last spoke to her (night M12); English until they have. */
    val driverLang: Lang get() = dev.kuntal.cockpit.data.StartFacts.lang(dev.kuntal.cockpit.data.DriverLang.last)

    /** True when an alert can be spoken now: she is not in a turn and there is no phone call. */
    val canAnnounce: Boolean get() = state.value == MegUi.Idle && !inCall()

    /**
     * Says [says] and closes. The exchange goes into the chat's history as it really ended, so a follow-up can refer to it; [keep]
     * false for her stock lines ("I can't reach my chat"), which the model must not take for its own words.
     */
    fun finishWith(heard: String, says: String, lang: Lang, mood: Mood? = null, keep: Boolean = true) {
        val t = turn
        hooks.finishing()
        if (keep) remember(heard, says)
        show(MegUi.Speaking(heard, says))
        say(says, lang, mood) { lingerThenClose(t) }
    }

    /** Her voice within a turn, a streamed reply's parts included ([TurnVoice]). */
    val voice = TurnVoice(speaker) { show(it) }

    /** Says [text], then [onDone]; after a streamed reply's early part, only the rest ([TurnVoice.say]). */
    fun say(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) = voice.say(text, lang, mood, onDone)

    /**
     * She has finished talking: "Hey Meg" listens again at once (it was deaf for the whole linger before), while the caption stays
     * a moment to be read. A wake meanwhile bumps [turn], so the close is skipped.
     */
    fun lingerThenClose(t: Int): Boolean = main.post {
        if (t != turn) return@post
        val lang = speaker.lang
        val map = mapNotice
        val n = map?.first ?: voices.notice(lang)                  // why she sounds different, once: she is asked nothing, so it comes last
        if (n != null) {
            mapNotice = null
            show(MegUi.Speaking("", n, light = true))          // nothing to act on: not the band over Home
            speaker.speak(n, map?.second ?: lang, Mood.Warm) { lingerThenClose(t) }
            return@post
        }
        deadline.cancel()
        armWake()
        main.postDelayed({ if (t == turn) ended() }, LINGER_MS)
    }

    fun remember(heard: String, says: String) {
        if (heard.isNotBlank() && says.isNotBlank() && !WhatsAppReplies.ends(says)) brain.remember(heard, says, System.currentTimeMillis())
    }

    /** Closed by the driver (BACK, a tap, "cancel") or cut off; a turn that is simply over is [ended]. */
    fun close() {
        ++turn
        callWatch.stop(); deadline.cancel(); brain.cancel()
        speech.stop(); voice.hush()                                                         // cancel while she talks: she stops talking too
        hooks.forget(); mapNotice = null                                                     // a closed turn's notice is no later answer
        state.value = MegUi.Idle
        armWake()
    }

    /** "Hey Meg" listens again (after a phone call, if one is going on). */
    fun armWake(now: Boolean = false) = arming.arm(now)

    /** Shows [ui] and gives it a deadline: no state the layer shows may outlive what it waits for. */
    fun show(ui: MegUi) {
        if (ui is MegUi.Asking) lastAsking = ui
        state.value = ui
        guard(ui, TurnDeadline.ms(ui))
    }

    fun guard(ui: MegUi, ms: Long?) {
        if (ms == null) { deadline.cancel(); return }
        val t = turn
        deadline.set(ms) { if (t == turn) hooks.expired(ui) }
    }

    companion object {
        const val LINGER_MS = 2_500L
        /** After the start's own work, and before most drivers speak. */
        const val WARM_AFTER_MS = 3_000L
    }
}

/**
 * The turn is over and the driver did not close it (silence, words not for her, the caption gone): the map's answer that came
 * meanwhile is told now. Google Maps may have come up and our own route ended: never without a word why.
 */
internal fun MegTurnLife.ended() {
    val notice = mapNotice
    close()
    notice?.let { (says, lang) -> hooks.tellMap(says, lang) }
}

/** As [MegTurnLife.finishWith], but only on the caption: the driver hears for themselves that the song changed (night M25). */
internal fun MegTurnLife.finishShown(heard: String, says: String, lang: Lang) {
    remember(heard, says)
    show(MegUi.Speaking(heard, says))
    speaker.shown(says, lang)
    lingerThenClose(turn)
}

/** Asked for during a phone call: the wake word listens again; a tap (not her name) is told why on the screen, without a word aloud. */
internal fun MegTurnLife.notInACall(byVoice: Boolean) {
    armWake()                                                        // it paused itself on hearing her name
    if (byVoice) return
    val t = ++turn
    show(MegUi.Speaking("", Replies(driverLang).notDuringCall()))
    main.postDelayed({ if (t == turn) close() }, MegController.NOT_DURING_CALL_MS)
}

/** Her last words again, or that there are none. */
internal fun MegTurnLife.repeat(heard: String) {
    val last = speaker.text
    val lang = LocalGrammar.detectLang(heard)
    if (last == null) finishWith(heard, Replies(lang).nothingToRepeat(), lang, keep = false) else finishWith(heard, last, speaker.lang, keep = false)
}
