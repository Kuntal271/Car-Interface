package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CallGate
import dev.kuntal.cockpit.voice.core.CallWatch
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.Compound
import dev.kuntal.cockpit.voice.core.DriveFacts
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MAX_VOLUME_DEFAULT
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.ReplyGate
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.Telling
import dev.kuntal.cockpit.voice.core.TurnDeadline
import dev.kuntal.cockpit.voice.core.VoiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** What Meg may change inside the cockpit app. The app registers itself while it is composed (CockpitApp). */
interface MegHost : MegCarHost {
    fun openScreen(screen: String)
    /** Top of the unit's volume scale (what the volume bar shows as "/ max"). */
    val volumeMax: Int
    fun setVolume(level: Int)
    fun stepVolume(step: Int)
    /** Mute, or unmute back to the level before. */
    fun mute(on: Boolean)
    /** False when no player is known, so Meg can say so. */
    fun media(op: MediaOp): Boolean
    /** Seek, restart, shuffle, repeat, like. False when no player is known or it did not take the control. */
    fun control(ctl: MediaCtl): Boolean
    /** False while the app is composed but behind another app (Maps): a screen change then also brings it to the front. */
    val inFront: Boolean get() = true
    /** The cockpit's own Maps and music screen is showing: after starting a route in Google Maps she brings it back. */
    val onSplit: Boolean get() = false
}

/** What Meg can ask the car side of the app: readings, the fuel log and the service log. Every method has a "not here" default. */
interface MegCarHost {
    /** The live readings, for "how's the car". Called off the main thread; null when there is no vehicle data. */
    fun car(): CarFacts? = null
    /** The fuel log's figures, for "what's my mileage". Called off the main thread. */
    fun fuel(): FuelFacts? = null
    /** False while the unit's clock is not set (1970 after a cold start): fill-ups and services are then not recorded. */
    fun clockSet(): Boolean = true
    /** Saves a fill-up; false when there is no fuel log. */
    fun logFuel(litres: Double, rupees: Int?, odoKm: Int?): Boolean = false
    /** Service items as Meg talks about them, for "what's due". Called off the main thread. */
    fun service(): List<ServiceLine>? = null
    /** Records [item] as done today; false when there is no service log. */
    fun markServiced(item: String): Boolean = false
    /** The last scored drive, for "how was my drive". Called off the main thread; null when no drive has a score. */
    fun drive(): DriveFacts? = null
}

/**
 * Runs one Meg turn after another (docs/VOICE.md 3.1): wake word -> listen -> understand (the local grammar, else the chat brain) ->
 * act -> speak -> back to the wake word. Every call happens on the main thread. One instance per process ([Meg.get]); the foreground
 * service keeps it hearing while Maps or YouTube Music is in front.
 *
 * Every state the layer shows has a deadline ([guard]): a recogniser or a voice that never calls back, or an answer that never
 * comes, ends the turn instead of leaving the layer up and "Hey Meg" deaf. [turn] bumps on every new turn and on close, so a
 * callback of an older one is ignored. [parts] are fakes in tests; null parts are the Android ones.
 */
class MegController(private val ctx: Context, parts: MegParts = MegParts()) {
    private val main = Handler(Looper.getMainLooper())
    private val _ui = MutableStateFlow<MegUi>(MegUi.Idle)
    val ui: StateFlow<MegUi> = _ui
    private val _wakeStatus = MutableStateFlow("off")
    val wakeStatus: StateFlow<String> = _wakeStatus

    /** Set by the app while it is composed. A screen asked for while the app was behind Maps opens once it is back. */
    @Volatile var host: MegHost? = null
        set(h) { field = h; if (h != null) effects.arrived(h) }
    private val secrets = SecretBox(ctx)
    private val settings = SettingsStore.get(ctx)
    /** Settings > Meg > Chat, read from the stored settings each time (she also runs from her service with no screen open). */
    private val chat: Boolean get() = settings.flow.value.megChat
    private val voices = MegVoiceChoice(settings, secrets, main)
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val voiceStatus: StateFlow<VoiceStatus> = voices.status
    private val cloudSpeaker by lazy { MegSpeaker(ctx, voices::cloudVoice, voices::said) }
    private val speech: Ears = parts.ears ?: SpeechInput(ctx)
    private val speaker: Mouth = parts.mouth ?: cloudSpeaker
    private val brain: Brain = parts.brain ?: BrainClient(secrets, BrainClient.online(ctx))
    // WakeWord already hands the wake to the main thread and drops it when paused meanwhile: a second post let a car alert start
    // in between, which the wake then cut off.
    private val wake: WakeEar = parts.wake ?: WakeWord(ctx, onWake = { begin(byVoice = true) }, onStatus = { s -> _wakeStatus.value = s })
    /** Planning reads the phone book for "call X": on a big book that froze the UI, so it runs on its own thread. */
    private val offMain = OffMain(Executors.newSingleThreadExecutor { r -> Thread(r, "meg-plan").apply { isDaemon = true } }) { main.post(it) }
    /** The chat brain's requests: a thread of their own, so a slow answer never holds up planning the next command. */
    private val thinking = OffMain(Executors.newSingleThreadExecutor { r -> Thread(r, "meg-brain").apply { isDaemon = true } }) { main.post(it) }

    private var nav: NavSession? = null
    /** Her notes and the navigations she started (for routines): files of the app's own, on the unit. */
    val memos = FileMemoStore(java.io.File(ctx.filesDir, "meg-notes.tsv"))
    val navLog = FileNavLog(java.io.File(ctx.filesDir, "meg-navigations.tsv"))
    private val effects = MegEffects(ctx, main, memos) { host }
    private var question: Question? = null
    /** The rest of a several-part request, carried out once [question] is answered. */
    private var after: List<MegCommand> = emptyList()
    private var questionLang = Lang.En
    private var misses = 0
    private var reasks = 0                     // how often this question was asked again: talk that is no answer must not loop it
    private var answered: Question? = null     // the question the words being planned answer; null for a fresh command
    private var byVoice = false                // this turn was opened by the wake word, not a tap or the key: see [ReplyGate]
    private var turn = 0                       // bumps on every new turn and on close, so a stale callback from an old one is ignored
    private var deadline: Runnable? = null
    private var callEnd: Runnable? = null
    // Looked up once: CallWatch asks [inCall] every 500 ms of a turn, and getSystemService is a map lookup plus a cast each time.
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
    private val telephony = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
    private val inCall: () -> Boolean = parts.inCall ?: ::phoneInCall
    /** A call that starts mid-turn ends it: she stops listening and talking, and nothing still pending is carried out. */
    private val callWatch = CallWatch({ inCall() }, { r, ms -> main.postDelayed(r, ms) }) { close() }

    /** Arms "Hey Meg". Called when the app starts and after every turn. */
    fun arm() { if (_ui.value == MegUi.Idle) armWake() }

    /** Settings > Meg > Voice: picks [v] and says a line in it (see [MegVoiceChoice.pick]). */
    fun pickVoice(v: String, clipboard: () -> String?) {
        announce("Meg's voice", voices.pick(v, clipboard, cloudSpeaker::keyRejected), Mood.Warm)
    }

    /** Settings > Meg: the voice status, worked out afresh (reads the stored key once). */
    fun refreshVoice() = voices.refresh()

    /** The "Hey Meg" listener as Settings > Meg shows it. */
    val wakeCheck get() = wake.check

    /** Settings > Meg > Try again. */
    fun retryWake() { if (_ui.value == MegUi.Idle) wake.start(now = true) }

    /**
     * A wake from the steering key, a tap, or the wake word. Barge-in: a wake while she talks or thinks stops her and listens (the
     * wake word itself is paused while she talks, so her own voice cannot wake her: that barge-in is the key's or a tap's). During
     * a phone call a wake is ignored (holding PICKUP then belongs to the call, and "Hey Meg" said to the caller is not for her).
     * [byVoice]: opened by the wake word, so what follows may not be for her: she answers only what she can act on ([ReplyGate]).
     */
    fun begin(answering: Boolean = false, byVoice: Boolean = false) {
        if (!answering && inCall()) {
            if (_ui.value == MegUi.Idle) armWake()          // the wake word paused itself on hearing her name: listen again
            return
        }
        val t = ++turn
        brain.cancel()
        speaker.stop()
        speaker.prepare()                                   // the voice engine starts while the driver speaks, not at app start
        wake.pause()
        callWatch.start()
        if (!answering) { question = null; after = emptyList(); misses = 0; reasks = 0; questionLang = Lang.En; this.byVoice = byVoice }
        val asked = (_ui.value as? MegUi.Asking)?.takeIf { answering }
        val listening = MegUi.Listening("", answering, asked?.says.orEmpty(), question?.options.orEmpty())
        show(listening)
        // No recogniser installed: say so, not "quick commands only".
        if (!speech.available) { finishWith("", Replies(questionLang).noRecognizer(), questionLang); return }
        speech.listen(
            onPartial = { p -> if (t == turn) _ui.value = listening.copy(heard = p) },
            onFinal = { text -> if (t == turn) heard(text) },
            onError = { code -> if (t == turn) missed(code) },
        )
    }

    /** Debug and tests: act as if [text] had been heard. */
    fun inject(text: String) { ++turn; brain.cancel(); byVoice = false; speaker.stop(); wake.pause(); speech.stop(); callWatch.start(); heard(text) }

    fun cancel() = close()

    /** The service is going away: everything stops and the layer is gone, so a restart's [arm] can arm the wake word again. */
    fun shutdown() {
        ++turn; brain.cancel(); callWatch.stop(); cancelDeadline(); callEnd?.let(main::removeCallbacks)
        speech.stop(); speaker.shutdown(); wake.shutdown()
        question = null; after = emptyList()
        _ui.value = MegUi.Idle
    }

    private fun heard(text: String) {
        misses = 0
        show(MegUi.Working(text))
        val q = question
        val lang: Lang
        val plan: () -> Outcome
        answered = q
        if (q != null) {
            question = null; lang = questionLang
            val rest = after; after = emptyList()
            val c = context(lang); plan = { Compound.then(Planner.answer(q, text, c), rest, c) }
        } else {
            val spoken = LocalGrammar.detectLang(text)              // once: it normalises the whole text
            val parsed = LocalGrammar.parse(text, spoken)
            val chats = chat && brain.hasKey
            // A wake by voice that led to talk she cannot act on (or chat about) was most likely not for her: she closes silently.
            // Not a command: the brain answers (and acts, through the same grammar). With chat off she says only quick commands work.
            if (!ReplyGate.replies(byVoice, answering = false, text, parsed?.command, chats)) { close(); return }
            if (parsed == null) { if (chat) talk(text, spoken) else finishWith(text, Replies(spoken).offlineOnly(), spoken); return }
            if (parsed.command == MegCommand.Cancel) { close(); return }
            lang = parsed.lang
            val c = context(lang); plan = { Planner.plan(parsed.command, c) }
        }
        // Off the main thread (the plan may read the phone book); a cancel or barge-in meanwhile bumps [turn] and the result is dropped.
        val t = turn
        offMain.run(plan, stillWanted = { t == turn }) { r ->
            r.fold({ handle(it, text, lang) }, { finishWith(text, Replies(lang).somethingWentWrong(), lang) })
        }
    }

    /**
     * Not a command, and her chat is on: Meg's harness. The brain ([BrainClient]) answers in words, in commands, or both; the commands
     * are phrases of her own grammar ([ActForms]), so they go through [LocalGrammar] and [Planner] exactly as if the driver had said
     * them, and the model can never do what the grammar cannot. After words alone she listens again, so the chat can go on; silence
     * ends it. The brain has its own thread: a barge-in cuts its request off ([Brain.cancel]) and never delays the next plan.
     */
    private fun talk(text: String, lang: Lang) {
        if (!brain.hasKey) { finishWith(text, MegBrain.NEEDS_KEY, lang, Mood.Sorry); return }
        val t = turn
        val h = host
        thinking.run({ brain.ask(facts(h), text, System.currentTimeMillis()) }, stillWanted = { t == turn }) { r ->
            when (val a = r.getOrNull() ?: BrainAnswer.Unreachable) {
                BrainAnswer.Unreachable -> finishWith(text, MegBrain.offline(lang), lang, Mood.Sorry)
                BrainAnswer.KeyRefused -> finishWith(text, MegBrain.keyRefused(lang), lang, Mood.Sorry)
                BrainAnswer.Empty -> finishWith(text, Replies(lang).notSure(), lang)
                is BrainAnswer.Said -> answered(a, text, lang)
            }
        }
    }

    /** The brain answered [a]: words alone are spoken and the chat goes on; commands are planned and carried out. */
    private fun answered(a: BrainAnswer.Said, text: String, lang: Lang) {
        val t = turn
        val acts = ActForms.parse(a.turn.commands)
        val words = a.turn.reply
        when {
            acts.isNotEmpty() -> {
                val cmd = acts.singleOrNull() ?: MegCommand.Multi(acts)
                val c = context(lang)
                offMain.run({ Planner.plan(cmd, c) }, stillWanted = { t == turn }) { p ->
                    p.fold({ handle(it, text, lang, BrainTalk(a, words)) }, { finishWith(text, Replies(lang).somethingWentWrong(), lang) })
                }
            }
            // It meant to act but sent nothing her grammar knows ("turn on the AC"): she says so in her own words, never pretends.
            a.turn.commands.isNotEmpty() -> retold(BrainTalk(a, null), text, lang, MegHarness.cannotDo(a.turn.commands), Replies(lang).notSure())
            words == null -> finishWith(text, Replies(lang).notSure(), lang)
            else -> {
                remember(text, words.text)
                show(MegUi.Speaking(text, words.text))
                // With chat still on she listens again, so the talk can go on; silence then ends it without a word.
                speaker.speak(words.text, LocalGrammar.detectLang(words.text), words.mood) {
                    main.post { if (t == turn) { if (chat) begin(byVoice = true) else close() } }
                }
            }
        }
    }

    /** A turn the brain started: its answer, and the words it chose before knowing how things went. */
    private class BrainTalk(val answer: BrainAnswer.Said, val words: BrainReply?)

    /**
     * The second round: what really happened ([happened]: a report, or a problem) goes back to the model, which says it in her own
     * words. When it does not answer in time she says [fallback], so she is never left silent.
     */
    private fun retold(b: BrainTalk, heard: String, lang: Lang, happened: String, fallback: String = happened) {
        val t = turn
        thinking.run({ brain.report(b.answer, happened) }, stillWanted = { t == turn }) { r ->
            val again = r.getOrNull()
            if (again != null) finishWith(heard, again.text, lang, again.mood) else finishWith(heard, fallback, lang)
        }
    }

    /** What she knows when she chats. Off the main thread: the car's readings may be read from the vehicle source. */
    private fun facts(h: MegHost?) = BrainFacts(
        time = SimpleDateFormat("EEEE, h:mm a", Locale.US).format(Date()),
        car = h?.car(), nav = nav, memos = memos.all(),
    )

    /** Settings > Meg > Chat. Turning it on with no key yet takes an OpenRouter key from the clipboard (only then is it read). */
    fun setChat(on: Boolean, clipboard: () -> String?) {
        if (chat != on) settings.update { it.copy(megChat = on) }
        if (on) announce("Meg's chat", if (brain.hasKey || brain.saveKey(clipboard())) MegBrain.CHAT_ON else MegBrain.NEEDS_KEY, Mood.Warm)
    }

    /** A call ringing or in progress, from the audio mode the hands-free profile sets and (when the unit has telephony) the call state. */
    private fun phoneInCall(): Boolean {
        val mode = audio?.mode ?: 0
        @Suppress("DEPRECATION")                     // deprecated on Android 12 for targetSdk 31+; this app targets 30 (Android 11 unit)
        val state = runCatching { telephony?.callState }.getOrNull() ?: 0
        return CallGate.inCall(mode, state)
    }

    private fun missed(code: Int) {
        val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        val asked = ReplyGate.asksAgain(byVoice, answering = question != null)
        when {
            // A wake by voice that heard nothing usable was most likely not for her: no "I couldn't hear you" out of the blue.
            !asked && code != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> close()
            quiet && misses == 0 -> {
                misses++
                val r = Replies(questionLang)
                show(MegUi.Speaking("", r.didntCatch()))
                val t = turn                                    // a cancel or barge-in while she says it must not reopen the mic
                speaker.speak(r.didntCatch(), questionLang, Mood.Sorry) { main.post { if (t == turn) begin(answering = true) } }
            }
            quiet -> close()
            code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> finishWith("", Replies(questionLang).needsPermission("the microphone"), questionLang)
            else -> finishWith("", Replies(questionLang).couldntHear(), questionLang)       // the recogniser failed: not a grammar miss
        }
    }

    /**
     * Carries out [out]. [brain]: the brain started this turn. When everything was done she says its own words; a report or a
     * problem goes back to it for a second round ([retold]), so what she says is what really happened.
     */
    private fun handle(out: Outcome, heard: String, lang: Lang, brain: BrainTalk? = null) {
        when (out) {
            is Outcome.Done -> done(out, heard, lang, brain)
            is Outcome.Ask -> ask(out, heard, lang)
            is Outcome.Say -> if (brain != null) retold(brain, heard, lang, out.says) else finishWith(heard, out.says, lang)
            Outcome.Close -> close()
        }
    }

    private fun done(out: Outcome.Done, heard: String, lang: Lang, brain: BrainTalk?) {
        val problem = out.effects.firstNotNullOfOrNull { effects.run(it, Replies(lang)) }
        if (out.clearNav) nav = null
        out.nav?.let { started(it); nav = it }
        if (brain == null) { finishWith(heard, problem ?: out.says, lang); return }
        when (val tell = MegHarness.telling(brain.words, out, problem)) {
            is Telling.Words -> finishWith(heard, tell.reply.text, lang, tell.reply.mood)
            is Telling.Retell -> retold(brain, heard, lang, tell.happened, tell.fallback)
            else -> finishWith(heard, problem ?: out.says, lang)
        }
    }

    /**
     * She asks and listens for the answer. The same question asked again more than [MAX_REASKS] times (the passengers talk, the
     * radio plays, and none of it is an answer) is dropped, rather than asked every few seconds until someone taps.
     */
    private fun ask(out: Outcome.Ask, heard: String, lang: Lang) {
        val r = Replies(lang)
        out.before.forEach { effects.run(it, r) }
        out.nav?.let { started(it); nav = it }
        if (out.question == answered && ++reasks > MAX_REASKS) { finishWith(heard, r.okayLeftIt(), lang); return }
        question = out.question; questionLang = lang; after = out.after
        remember(heard, out.says)
        show(MegUi.Asking(heard, out.says, out.hint, out.question.options))
        val t = turn
        speaker.speak(out.says, lang) { main.post { if (t == turn) begin(answering = true) } }
    }

    private fun started(n: NavSession) {
        if (n.stops.isEmpty() && n != nav) navLog.add(NavStart(System.currentTimeMillis(), n.destination, n.label))
    }

    private fun context(lang: Lang): PlanContext {
        val h = host
        return PlanContext(
            lang, contacts = { ContactsReader.read(ctx) }, nav = nav, volumeMax = h?.volumeMax ?: MAX_VOLUME_DEFAULT,
            car = { h?.car() }, fuel = { h?.fuel() }, service = { h?.service() }, drive = { h?.drive() },
            memos = { memos.all() }, nowMs = { System.currentTimeMillis() },
        )
    }

    /** True when an alert can be spoken now: she is not in a turn and there is no phone call. */
    val canAnnounce: Boolean get() = _ui.value == MegUi.Idle && !inCall()

    /**
     * Meg speaks first (a car alert): [says] is spoken and captioned, [title] is the amber line above it. Only when [canAnnounce];
     * the wake word pauses meanwhile and comes back after, and a tap or the key during it barges in as usual.
     */
    fun announce(title: String, says: String, mood: Mood = Mood.Concerned) {
        if (!canAnnounce) return
        val t = ++turn
        wake.pause()
        callWatch.start()
        speaker.prepare()
        question = null
        show(MegUi.Speaking("", says, alert = title))
        speaker.speak(says, Lang.En, mood) { lingerThenClose(t) }
    }

    /**
     * Meg asks first (a routine trip): [says] is spoken, then she listens for the answer to [q] as in any turn. Only when
     * [canAnnounce]. False when she could not ask now.
     */
    fun offer(says: String, q: Question, lang: Lang = Lang.En): Boolean {
        if (!canAnnounce || !speech.available) return false
        val t = ++turn
        wake.pause()
        callWatch.start()
        speaker.prepare()
        byVoice = false; misses = 0; reasks = 0
        question = q; questionLang = lang; after = emptyList()
        show(MegUi.Asking("", says, Replies(lang).hintYesNo(), q.options))
        speaker.speak(says, lang, Mood.Warm) { main.post { if (t == turn) begin(answering = true) } }
        return true
    }

    /** Says [says] and closes. The exchange goes into the chat's history as it really ended, so a follow-up can refer to it. */
    private fun finishWith(heard: String, says: String, lang: Lang, mood: Mood? = null) {
        val t = turn
        remember(heard, says)
        show(MegUi.Speaking(heard, says))
        speaker.speak(says, lang, mood) { lingerThenClose(t) }
    }

    /**
     * She has finished talking: "Hey Meg" listens again at once (it was deaf for the whole linger before), while the caption stays
     * a moment to be read. A wake meanwhile bumps [turn], so the close is skipped.
     */
    private fun lingerThenClose(t: Int) = main.post {
        if (t != turn) return@post
        cancelDeadline()
        armWake()
        main.postDelayed({ if (t == turn) close() }, LINGER_MS)
    }

    private fun remember(heard: String, says: String) {
        if (heard.isNotBlank() && says.isNotBlank()) brain.remember(heard, says, System.currentTimeMillis())
    }

    private fun close() {
        ++turn
        callWatch.stop(); cancelDeadline(); brain.cancel()
        speech.stop(); speaker.stop(); question = null; after = emptyList()           // cancel while she talks: she stops talking too
        answered = null
        _ui.value = MegUi.Idle
        armWake()
    }

    /**
     * "Hey Meg" listens again, except during a phone call: its mic would compete with the call's audio on a hands-free unit. Then it
     * comes back once the call has ended.
     */
    private fun armWake() {
        callEnd?.let(main::removeCallbacks); callEnd = null
        if (!inCall()) { wake.start(); return }
        val check = object : Runnable {
            override fun run() { if (inCall()) main.postDelayed(this, CALL_POLL_MS) else { callEnd = null; if (_ui.value == MegUi.Idle) wake.start() } }
        }
        callEnd = check
        main.postDelayed(check, CALL_POLL_MS)
    }

    /** Shows [ui] and gives it a deadline: no state the layer shows may outlive what it waits for. */
    private fun show(ui: MegUi) {
        _ui.value = ui
        cancelDeadline()
        val t = turn
        val ms = TurnDeadline.ms(ui) ?: return
        val d = Runnable { if (t == turn) expired(ui) }
        deadline = d
        main.postDelayed(d, ms)
    }

    private fun cancelDeadline() { deadline?.let(main::removeCallbacks); deadline = null }

    private fun expired(ui: MegUi) {
        when (ui) {
            // The recogniser never answered: treated as silence (a voice wake closes, a tap asks once more).
            is MegUi.Listening -> { speech.stop(); missed(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }
            // Nothing came back from planning or the brain: a new turn, so their late answer is dropped.
            is MegUi.Working -> { ++turn; brain.cancel(); finishWith(ui.heard, Replies(questionLang).somethingWentWrong(), questionLang) }
            // The voice never said it had finished: stopping it calls its onDone, and the turn goes on as if it had.
            is MegUi.Speaking, is MegUi.Asking -> speaker.stop()
            MegUi.Idle -> Unit
        }
    }

    companion object {
        const val LINGER_MS = 2_500L
        /** A question asked again this many times without an answer is dropped. */
        const val MAX_REASKS = 2
        const val CALL_POLL_MS = 2_000L
    }
}

/** The one MegController of the process. */
object Meg {
    @Volatile private var instance: MegController? = null
    fun get(ctx: Context): MegController = instance ?: synchronized(this) { instance ?: MegController(ctx.applicationContext).also { instance = it } }
}
