package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.voice.core.CallGate
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.CallWatch
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.MAX_VOLUME_DEFAULT
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.voice.core.DriveFacts
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Compound
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.ReplyGate
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.VoiceStatus
import dev.kuntal.cockpit.SettingsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.SplitReplies
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
 * Runs one Meg turn after another (docs/VOICE.md 3.1): wake word -> listen -> understand (local grammar, V1 adds Claude) -> act ->
 * speak -> back to the wake word. Every call happens on the main thread. One instance per process ([Meg.get]); the foreground
 * service keeps it hearing while Maps or YouTube Music is in front.
 */
class MegController(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val _ui = MutableStateFlow<MegUi>(MegUi.Idle)
    val ui: StateFlow<MegUi> = _ui
    private val _wakeStatus = MutableStateFlow("off")
    val wakeStatus: StateFlow<String> = _wakeStatus

    /** Set by the app while it is composed. A screen asked for while the app was behind Maps opens once it is back. */
    @Volatile var host: MegHost? = null
        set(h) { field = h; if (h != null) pendingScreen?.let { pendingScreen = null; h.openScreen(it) } }
    private var pendingScreen: String? = null
    private val launcher = TaskLauncher(ctx)
    private val speech = SpeechInput(ctx)
    private val secrets = SecretBox(ctx)
    @Volatile private var keyCache: String? = null
    @Volatile private var keyRead = false
    private val settings = SettingsStore.get(ctx)
    /**
     * Settings > Meg > Voice and Chat, read from the stored settings each time: Meg also runs from her service with no screen open,
     * where nothing else would tell her the driver's choice.
     */
    private val voice: String get() = settings.flow.value.megVoice
    private val chat: Boolean get() = settings.flow.value.megChat
    private val _voiceStatus = MutableStateFlow(VoiceStatus(CloudVoices.DEFAULT, hasKey = false))
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val voiceStatus: StateFlow<VoiceStatus> = _voiceStatus
    private val speaker = MegSpeaker(ctx, { cloudVoice() }) { why -> cloudSaid(why) }
    private val brain = BrainClient(secrets)
    private val wake = WakeWord(ctx, onWake = { main.post { begin(byVoice = true) } }, onStatus = { s -> _wakeStatus.value = s })
    /** Planning reads the phone book for "call X": on a big book that froze the UI, so it runs on its own thread. */
    private val offMain = OffMain(Executors.newSingleThreadExecutor { r -> Thread(r, "meg-plan").apply { isDaemon = true } }) { main.post(it) }

    private var nav: NavSession? = null
    /** Her notes and the navigations she started (for routines): files of the app's own, on the unit. */
    val memos = FileMemoStore(java.io.File(ctx.filesDir, "meg-notes.tsv"))
    val navLog = FileNavLog(java.io.File(ctx.filesDir, "meg-navigations.tsv"))
    private var question: Question? = null
    /** The rest of a several-part request, carried out once [question] is answered. */
    private var after: List<MegCommand> = emptyList()
    private var questionLang = Lang.En
    private var misses = 0
    private var byVoice = false                // this turn was opened by the wake word, not a tap or the key: see [ReplyGate]
    private var turn = 0                       // bumps on every new turn, so a stale callback from an old one is ignored
    // Looked up once: CallWatch asks [inCall] every 500 ms of a turn, and getSystemService is a map lookup plus a cast each time.
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
    private val telephony = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
    /** A call that starts mid-turn ends it: she stops listening and talking, and nothing still pending is carried out. */
    private val callWatch = CallWatch(::inCall, { r, ms -> main.postDelayed(r, ms) }) { ++turn; close() }

    /** Arms "Hey Meg". Called when the app starts and after every turn. */
    fun arm() { if (_ui.value == MegUi.Idle) wake.start() }

    /** The cloud voice to speak with: the key and voice id, or null for the phone's voice. Any thread. */
    private fun cloudVoice(): Pair<String, String>? {
        val v = CloudVoices.of(voice) ?: return null
        if (!keyRead) { keyCache = secrets.get(SecretBox.ELEVENLABS) ?: BuiltInKeys.elevenLabs; keyRead = true }
        return keyCache?.let { it to v.id }
    }

    /**
     * Settings > Meg > Voice: picks [v] and says a line in it. An ElevenLabs voice needs the driver's key, taken from the clipboard
     * the first time (only then is [clipboard] read); with none there she says, in the phone's voice, how to give it.
     */
    fun pickVoice(v: String, clipboard: () -> String?) {
        if (voice != v) settings.update { it.copy(megVoice = v) }
        val needsKey = CloudVoices.of(v) != null && cloudVoice() == null
        val says = if (needsKey && !saveVoiceKey(clipboard())) CloudVoices.NEED_KEY else CloudVoices.SAMPLE
        refreshVoice()
        announce("Meg's voice", says, Mood.Warm)
    }

    /** Settings > Meg: the voice status, worked out afresh (reads the stored key once). */
    fun refreshVoice() {
        cloudVoice()
        _voiceStatus.value = VoiceStatus(voice, keyCache != null, _voiceStatus.value.failure.takeIf { voice == _voiceStatus.value.picked })
    }

    /** After a reply the cloud voice was asked for. A refused key is dropped, so the next tap on a voice reads the clipboard again. */
    private fun cloudSaid(why: String?) {
        if (why != null && VoiceStatus.keyRefused(why)) dropVoiceKey(keyCache)
        _voiceStatus.value = VoiceStatus(voice, keyCache != null, why)
    }

    private fun dropVoiceKey(k: String?) {
        if (k == null || keyCache != k) return
        secrets.remove(SecretBox.ELEVENLABS); keyCache = null
    }

    /** Keeps the key encrypted; one ElevenLabs turns down is dropped again, so the next pick reads the clipboard afresh. */
    private fun saveVoiceKey(pasted: String?): Boolean {
        val k = CloudVoices.cleanKey(pasted) ?: return false
        if (!secrets.put(SecretBox.ELEVENLABS, k)) return false
        keyCache = k; keyRead = true
        Thread({ if (speaker.keyRejected(k)) main.post { dropVoiceKey(k); cloudSaid("http 401") } }, "meg-key-check").start()
        return true
    }

    /** The "Hey Meg" listener as Settings > Meg shows it. */
    val wakeCheck get() = wake.check

    /** Settings > Meg > Try again. */
    fun retryWake() { if (_ui.value == MegUi.Idle) wake.start(now = true) }

    /**
     * A wake from the steering key or the wake word. Barge-in: a wake while she talks stops her and listens. During a phone call a
     * wake is ignored (holding PICKUP then belongs to the call, and "Hey Meg" said to the caller is not for her).
     * [byVoice]: opened by the wake word, so what follows may not be for her: she answers only what she can act on ([ReplyGate]).
     */
    fun begin(answering: Boolean = false, byVoice: Boolean = false) {
        if (!answering && inCall()) {
            if (_ui.value == MegUi.Idle) wake.start()          // the wake word paused itself on hearing her name: listen again
            return
        }
        val t = ++turn
        speaker.stop()
        speaker.prepare()                                   // the voice engine starts while the driver speaks, not at app start
        wake.pause()
        callWatch.start()
        if (!answering) { question = null; after = emptyList(); misses = 0; this.byVoice = byVoice }
        _ui.value = MegUi.Listening("", answering)
        // No recogniser installed: say so, not "quick commands only".
        if (!speech.available) { finishWith("", Replies(questionLang).noRecognizer(), questionLang); return }
        speech.listen(
            onPartial = { p -> if (t == turn) _ui.value = MegUi.Listening(p, answering) },
            onFinal = { text -> if (t == turn) heard(text) },
            onError = { code -> if (t == turn) missed(code) },
        )
    }

    /** Debug and tests: act as if [text] had been heard. */
    fun inject(text: String) { ++turn; byVoice = false; speaker.stop(); wake.pause(); speech.stop(); callWatch.start(); heard(text) }

    fun cancel() { ++turn; close() }

    fun shutdown() { ++turn; callWatch.stop(); speech.stop(); speaker.shutdown(); wake.shutdown() }

    private fun heard(text: String) {
        misses = 0
        _ui.value = MegUi.Working(text)
        val q = question
        val lang: Lang
        val plan: () -> Outcome
        if (q != null) {
            question = null; lang = questionLang
            val rest = after; after = emptyList()
            val c = context(lang); plan = { Compound.then(Planner.answer(q, text, c), rest, c) }
        } else {
            val spoken = LocalGrammar.detectLang(text)              // once: it normalises the whole text
            val parsed = LocalGrammar.parse(text, spoken)
            // A wake by voice that led to talk she cannot act on was most likely not for her: she closes without a word.
            // Not a command: the brain answers (and acts, through the same grammar). With chat off she says only quick commands work.
            if (!ReplyGate.replies(byVoice, answering = false, text, parsed?.command, chat)) { close(); return }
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
     * are phrases of her own grammar, so they go through [LocalGrammar] and [Planner] exactly as if the driver had said them, and the
     * model can never do what the grammar cannot. After words alone she listens again, so the chat can go on; silence ends it.
     */
    private fun talk(text: String, lang: Lang) {
        if (!brain.hasKey) { finishWith(text, MegBrain.NEEDS_KEY, lang, Mood.Sorry); return }
        val t = turn
        val h = host
        offMain.run({ brain.ask(facts(h), text, System.currentTimeMillis()) }, stillWanted = { t == turn }) { r ->
            val answer = r.getOrNull()
            val acts = answer?.commands.orEmpty().mapNotNull { LocalGrammar.parse(it, Lang.En)?.command }.filter { it != MegCommand.Cancel }
            val said = answer?.reply
            when {
                answer == null -> finishWith(text, MegBrain.offline(lang), lang)
                acts.isNotEmpty() -> {
                    val cmd = acts.singleOrNull() ?: MegCommand.Multi(acts)
                    val c = context(lang)
                    offMain.run({ Planner.plan(cmd, c) }, stillWanted = { t == turn }) { p ->
                        p.fold({ handle(it, text, lang, said) }, { finishWith(text, Replies(lang).somethingWentWrong(), lang) })
                    }
                }
                said == null -> finishWith(text, Replies(lang).notSure(), lang)
                else -> {
                    _ui.value = MegUi.Speaking(text, said.text)
                    speaker.speak(said.text, LocalGrammar.detectLang(said.text), said.mood) { main.post { if (t == turn) begin(byVoice = true) } }
                }
            }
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
    private fun inCall(): Boolean {
        val mode = audio?.mode ?: 0
        @Suppress("DEPRECATION")                     // deprecated on Android 12 for targetSdk 31+; this app targets 30 (Android 11 unit)
        val state = runCatching { telephony?.callState }.getOrNull() ?: 0
        return CallGate.inCall(mode, state)
    }

    private fun missed(code: Int) {
        val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (quiet && !ReplyGate.asksAgain(byVoice, answering = question != null)) close()
        else if (quiet && misses == 0) {
            misses++
            val r = Replies(questionLang)
            _ui.value = MegUi.Speaking("", r.didntCatch())
            val t = turn                                    // a cancel or barge-in while she says it must not reopen the mic
            speaker.speak(r.didntCatch(), questionLang, Mood.Sorry) { main.post { if (t == turn) begin(answering = true) } }
        } else if (quiet) close()
        else if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) finishWith("", Replies(questionLang).needsPermission("the microphone"), questionLang)
        else finishWith("", Replies(questionLang).couldntHear(), questionLang)       // the recogniser failed: not a grammar miss
    }

    /** [said]: the brain's own words for this turn, spoken instead of the planned reply when everything was done. */
    private fun handle(out: Outcome, heard: String, lang: Lang, said: BrainReply? = null) {
        val r = Replies(lang)
        when (out) {
            is Outcome.Done -> {
                val problem = out.effects.firstNotNullOfOrNull { run(it, r) }
                if (out.clearNav) nav = null
                out.nav?.let { started(it); nav = it }
                if (problem == null && said != null) finishWith(heard, said.text, lang, said.mood) else finishWith(heard, problem ?: out.says, lang)
            }
            is Outcome.Ask -> {
                out.before.forEach { run(it, r) }
                out.nav?.let { started(it); nav = it }
                question = out.question; questionLang = lang; after = out.after
                _ui.value = MegUi.Asking(heard, out.says, out.hint, out.question.options)
                val t = turn
                speaker.speak(out.says, lang) { main.post { if (t == turn) begin(answering = true) } }
            }
            is Outcome.Say -> finishWith(heard, out.says, lang)
            Outcome.Close -> close()
        }
    }

    /** Carries out one effect; returns what to say instead of the planned reply when it could not be done. */
    private fun run(e: Effect, r: Replies): String? = when (e) {
        is Effect.OpenScreen -> { host?.let { h -> h.openScreen(e.screen); if (!h.inFront) bringAppToFront(null) } ?: bringAppToFront(e.screen); null }
        // No host: the cockpit is not composed, nothing would change, so she must not say "Volume 12."
        // (Not `host?.let { …; null } ?: closed`: the let's null would fall through to the elvis after every success.)
        is Effect.SetVolume -> withHost(r) { it.setVolume(e.level); null }
        is Effect.StepVolume -> withHost(r) { it.stepVolume(e.step); null }
        is Effect.Mute -> withHost(r) { it.mute(e.on); null }
        is Effect.Media -> if (host?.media(e.op) == true) null else r.failed("the music player")
        is Effect.OpenUrl -> when (launcher.openUrl(e.url, e.pkg, e.fallback)) {
            Handoff.NoApp -> r.failed("Maps")
            else -> backToSplit(e.url)
        }
        is Effect.Call -> when (launcher.call(TaskSpecs.tel(e.number))) {
            Handoff.Done -> null
            Handoff.NeedsTap -> r.needsPermission("calls")
            Handoff.NoApp -> r.failed("the phone")
        }
        is Effect.Control -> withHost(r) { if (it.control(e.ctl)) null else r.controlUnsupported() }
        // The planned reply already says to tap a video: YouTube never starts one by itself, so Done and NeedsTap read the same.
        is Effect.YouTubeSearch -> when (launcher.youTubeSearch(e.query)) { Handoff.NoApp -> r.failed("YouTube"); else -> null }
        is Effect.ShowApp -> if (launcher.showApp(e.pkg)) null else r.failed(if (e.pkg == TaskSpecs.YOUTUBE) "YouTube" else "YouTube Music")
        is Effect.Split -> SplitReplies(r.lang).said(launcher.splits.open(e.left, e.right))
        is Effect.MarkServiced -> withHost(r) { h ->
            if (!h.clockSet()) r.clockNotSet() else if (h.markServiced(e.item)) null else r.failed("the service log")
        }
        is Effect.LogFuel -> withHost(r) { h ->
            if (!h.clockSet()) r.clockNotSet() else if (h.logFuel(e.litres, e.rupees, e.odoKm)) null else r.failed("the fuel log")
        }
        is Effect.Remember -> { memos.add(e.text, System.currentTimeMillis()); null }
        is Effect.Forget -> { memos.delete(e.ids); null }
        is Effect.Message -> when (launcher.message(e.number, e.body)) { Handoff.NoApp -> r.failed("Messages"); else -> null }
        is Effect.PlayFromSearch -> when (launcher.playFromSearch(e.query, e.pkg)) {
            Handoff.Done -> null
            Handoff.NeedsTap -> r.searchOpened(Planner.titleCase(e.query))        // only the web search opened: nothing plays yet
            Handoff.NoApp -> r.failed("YouTube Music")
        }
    }

    /** A new route (not a stop added to one) goes into the log routines are learned from. */
    /** A route started from the split screen: Maps keeps guiding behind it, and the split screen comes back. Nothing to say. */
    private fun backToSplit(url: String): String? {
        if (host?.onSplit == true && TaskSpecs.startsNavigation(url)) main.postDelayed({ bringAppToFront(null) }, BACK_TO_SPLIT_MS)
        return null
    }

    private fun started(n: NavSession) {
        if (n.stops.isEmpty() && n != nav) navLog.add(NavStart(System.currentTimeMillis(), n.destination, n.label))
    }

    private inline fun withHost(r: Replies, act: (MegHost) -> String?): String? = host.let { h -> if (h == null) r.appClosed() else act(h) }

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
     * the wake word pauses meanwhile and comes back after, and "Hey Meg" or a tap during it barges in as usual.
     */
    fun announce(title: String, says: String, mood: Mood = Mood.Concerned) {
        if (!canAnnounce) return
        val t = ++turn
        wake.pause()
        callWatch.start()
        speaker.prepare()
        question = null
        _ui.value = MegUi.Speaking("", says, alert = title)
        speaker.speak(says, Lang.En, mood) { main.postDelayed({ if (t == turn) close() }, LINGER_MS) }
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
        byVoice = false; misses = 0
        question = q; questionLang = lang; after = emptyList()
        _ui.value = MegUi.Asking("", says, Replies(lang).hintYesNo(), q.options)
        speaker.speak(says, lang, Mood.Warm) { main.post { if (t == turn) begin(answering = true) } }
        return true
    }

    private fun finishWith(heard: String, says: String, lang: Lang, mood: Mood? = null) {
        val t = turn
        _ui.value = MegUi.Speaking(heard, says)
        speaker.speak(says, lang, mood) { main.postDelayed({ if (t == turn) close() }, LINGER_MS) }
    }

    private fun close() {
        callWatch.stop()
        speech.stop(); speaker.stop(); question = null; after = emptyList()           // cancel while she talks: she stops talking too
        _ui.value = MegUi.Idle
        wake.start()
    }

    /** Brings the cockpit back over Maps; [screen], when given, opens as soon as the app registers its host again. */
    private fun bringAppToFront(screen: String?) {
        if (screen != null) pendingScreen = screen
        val i = android.content.Intent(ctx, dev.kuntal.cockpit.MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { ctx.startActivity(i) }
    }

    companion object {
        const val LINGER_MS = 2_500L
        const val BACK_TO_SPLIT_MS = 6_000L          // long enough for Maps to start the route and speak its first instruction
    }
}

/** The one MegController of the process. */
object Meg {
    @Volatile private var instance: MegController? = null
    fun get(ctx: Context): MegController = instance ?: synchronized(this) { instance ?: MegController(ctx.applicationContext).also { instance = it } }
}
