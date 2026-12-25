package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.FileNavLog
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.Answers
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CallWatch
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Compound
import dev.kuntal.cockpit.voice.core.DriveFacts
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.MAX_VOLUME_DEFAULT
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.MusicSearch
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.OffMain
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.PlayerStatus
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.ReplyGate
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.Telling
import dev.kuntal.cockpit.voice.core.TurnDeadline
import dev.kuntal.cockpit.voice.core.VoiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/** What Meg may change inside the cockpit app. The app registers itself while it is composed (CockpitApp). */
interface MegHost : MegCarHost {
    fun openScreen(screen: String)
    /**
     * Whether the last [openScreen] opened anything (false: the unit has no such app and there is no stand-in), so she does not say
     * it did. A property, not a second open method: a host made by delegation keeps its own openScreen and still answers this.
     */
    val opened: Boolean get() = true
    /** Top of the unit's volume scale (what the volume bar shows as "/ max"). */
    val volumeMax: Int
    /** The volume now, on that scale: she says the new number after a change, and "already at full volume" at the top. */
    val volumeLevel: Int? get() = null
    /** The music is muted now: "quieter" then changes nothing and she says so. */
    val volumeMuted: Boolean get() = false
    fun setVolume(level: Int)
    fun stepVolume(step: Int)
    /** Mute, or unmute back to the level before. */
    fun mute(on: Boolean)
    /** False when no player is known, so Meg can say so. */
    fun media(op: MediaOp): Boolean
    /** Seek, restart, shuffle, repeat, like. False when no player is known or it did not take the control. */
    fun control(ctl: MediaCtl): Boolean
    /** "Play X" through the music app's own session when it is the player and takes searches: it plays with nothing coming to the front. */
    fun playSearch(query: String, pkg: String): Boolean = false
    /** Media's recent searches: a song she hands to the player joins them (night M7). */
    val songs: dev.kuntal.cockpit.data.RecentSearches? get() = null
    /** False while the app is composed but behind another app (Maps): a screen change then also brings it to the front. */
    val inFront: Boolean get() = true
    /** The cockpit's own Maps and music screen is showing: after starting a route in Google Maps she brings it back. */
    val onSplit: Boolean get() = false
    /** Cockpit's Media screen is in front: "search for Kesariya" is a song there, not a place. */
    val onMedia: Boolean get() = false
    /** The cockpit's own map, when it has one: routes go there instead of to Google Maps. Null: Google Maps, as before. */
    val navigator: MegNavigator? get() = null
    /** The themes Settings > Display offers, by name, and the switch to one ("switch to Midnight theme"). False: not switched. */
    val themeNames: List<String> get() = emptyList()
    fun setTheme(name: String, night: Boolean = false): Boolean = false
    /** The themes "next theme" and "surprise me" go through: those with something to show. */
    val themeRound: List<String> get() = themeNames
    /** The theme on now, by name; null when the host cannot tell. */
    val themeName: String? get() = null
    /** Google Maps' route as its navigation notification shows it, or why it cannot be seen; null when the host cannot tell. */
    val mapsSight: MapsSight? get() = null
    /** The driver's screen-control choices (Settings > Screen control), read at each use (ADR-0016). */
    val screenPrefs: dev.kuntal.cockpit.voice.core.ScreenPrefs get() = dev.kuntal.cockpit.voice.core.ScreenPrefs()
    /** Cockpit's own screen in front and its key figures ("The Drive screen is open: 42 km/h..."), for her chat; null when unknown. */
    val cockpitScreen: String? get() = null
    /** The settings she can be asked about: theme, units, wake words, voice. Null when unknown. */
    val cockpitSettings: String? get() = null
    /** The car's speed in km/h, for screen control's parked-only setting; null when the car data does not say. */
    val speedKmh: Double? get() = null
    /** Where [speedKmh] comes from (team maps' speed picker: car adapter, GPS, simulator, or none); null when the host cannot tell. */
    val speedSource: dev.kuntal.cockpit.data.SpeedSource? get() = null
    /** Her hands on other apps (ADR-0016): the accessibility service while the driver has it switched on; null otherwise. */
    val screen: dev.kuntal.cockpit.voice.core.ScreenHands? get() = null
    /** One of the cockpit's own controls (brightness, night colours, the map's zoom...); what came of it. */
    fun cockpit(act: CockpitAct): CockpitDid = CockpitDid.NotHere
    /** The package of the app whose sound plays now, or null when none does (or it cannot be told). */
    val soundFrom: String? get() = null
    /** Ends Google Maps' route through its navigation notification. False: none, or it cannot be reached. */
    fun endMapsRoute(): Boolean = false
    /**
     * The microphone was refused: Android's question for it, from the app in front. False when Android will not ask again (or the
     * app is not in front), and Meg opens Cockpit's page in Android's settings instead.
     */
    val askMicrophone: (() -> Boolean)? get() = null
    /** The rear view shows and the car is in reverse: she takes no screen in front of it. */
    val reversing: Boolean get() = false
    /** The newest fill-up's (true) or trip's id in the cockpit's logs, or null: "delete my last trip" asks about that one. */
    val lastRecord: ((Boolean) -> Long?)? get() = null
    /** "Keep this area" (backlog 17): the question for the map on screen, or why not; null where there is no map engine. */
    val keepArea: (() -> dev.kuntal.cockpit.data.KeepAsk?)? get() = null
}

/**
 * The cockpit's own (open) map, as Meg drives it. The shell wires it to the map it shows (team maps' OpenMaps navigator). Every call
 * comes on the main thread.
 */
interface MegNavigator {
    /**
     * Starts a route to [destination] through [stops] in the app. False: it cannot take this trip at all (stops not supported), and
     * Meg falls back to Google Maps at once. True: it is looking the place up, and [answer] says once whether there is a route to
     * drive (true) or not (false: no such place, no route, no internet, no position). Meg waits for that answer before she says anything.
     */
    fun navigate(destination: String, stops: List<String> = emptyList(), answer: (Boolean) -> Unit = {}): Boolean
    /** Shows what matches [query] near the car. False when the map cannot search: Meg falls back to Google Maps. */
    fun search(query: String): Boolean = false
    /** Ends the route. */
    fun stop()
    /**
     * Takes the next stop ([next]) or the last added off the route, or the one at [at] (0: the next) when given; false when there is
     * none there or the map cannot (team maps builds it).
     */
    fun removeStop(next: Boolean, at: Int? = null): Boolean = false
    /** Drops a look-up or a route still being planned (Meg was closed meanwhile); a route being guided goes on. Team maps implements it. */
    fun abandon() = Unit
    /** What came of the last stop asked for on the way (item 14): added with its minutes, or why not; null before any. */
    val stopNote: dev.kuntal.cockpit.data.StopNote? get() = null

    /** "Set this as home": where the car stands saved as Home or Work (team maps, [dev.kuntal.cockpit.data.PlaceBook.saveHere]). */
    fun saveHere(
        kind: dev.kuntal.cockpit.data.SavedKind, replace: Boolean = false, done: (dev.kuntal.cockpit.data.SaveHere) -> Unit,
    ): dev.kuntal.cockpit.data.SaveWait { done(dev.kuntal.cockpit.data.SaveHere.NotHere); return dev.kuntal.cockpit.data.SaveWait.DONE }
    /** The place saved as [kind] now, or null; "set this as home" asks before replacing it. Main thread; never builds the map. */
    fun saved(kind: dev.kuntal.cockpit.data.SavedKind): dev.kuntal.cockpit.data.Destination? = null
    /** Whether a route is running right now: true, false, or null when the map cannot tell. A false clears Meg's own idea of the trip. */
    val active: Boolean? get() = null
    /** The route it is guiding now (next turn, time and distance left), or null when none is. */
    val guide: NavGuide? get() = null
    /** The trip it is guiding (where to, and the stops still ahead by name), however it was started: by touch, by Meg, kept over a restart. */
    val trip: dev.kuntal.cockpit.voice.core.NavSession? get() = null
    /**
     * The route to [destination] is ready, but Android kept Cockpit behind another app: shows the driver a way to it (a notification
     * to tap). True when shown; false: nothing could be shown, and she says to open Cockpit.
     */
    fun ready(destination: String): Boolean = false
    /**
     * Why the last route to [destination] was not taken, when the map knows better than found or not ([MapMiss.NoRoute]: the place
     * was found but no route came). Null: Meg goes by her own rules (offline, no position, not found).
     */
    fun miss(destination: String): dev.kuntal.cockpit.voice.core.MapMiss? = null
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
    /** What came of it; [dev.kuntal.cockpit.data.FuelLogged.OdoRefused] says why an odometer was refused (team car's OdoRule). */
    fun logFuel(litres: Double, rupees: Int?, odoKm: Int?, jumpOk: Boolean = false): dev.kuntal.cockpit.data.FuelLogged =
        dev.kuntal.cockpit.data.FuelLogged.NotSaved
    /** Service items as Meg talks about them, for "what's due". Called off the main thread. */
    fun service(): List<ServiceLine>? = null
    /** Records [item] as done today; false when there is no service log. */
    fun markServiced(item: String): Boolean = false
    /** Records [item] as done on that day ([LocalDate.toEpochDay]), a day the driver said; false when there is no service log. */
    fun markServicedOn(item: String, epochDay: Long): Boolean = false
    /** The last scored drive, for "how was my drive". Called off the main thread; null when no drive has a score. */
    fun drive(): DriveFacts? = null
    /** The latest trip ending at the first kind (or starting at the second); both null: the latest. Null when none. */
    val lastDrive: (dev.kuntal.cockpit.data.SavedKind?, dev.kuntal.cockpit.data.SavedKind?) -> dev.kuntal.cockpit.voice.core.DriveTrip?
        get() = { _, _ -> null }
    /** What the player is playing, for her chat ("Tum Hi Ho by Arijit Singh"). Called off the main thread; null when nothing. */
    fun playing(): String? = null
    /** The same as plain values, for "what's playing", "what's next", "how much is left". Called off the main thread. */
    fun playingFacts(): dev.kuntal.cockpit.voice.core.PlayingFacts? = null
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
    private val life: MegTurnLife = MegTurnLife(ctx, parts, object : MegTurnLife.Hooks {
        override fun woke() = begin(byVoice = true)
        override fun expired(ui: MegUi) = this@MegController.expired(ui)
        override fun forget() = this@MegController.forget()
        override fun finishing() { chats.afterEffects = null }
        override fun waitsForMap() = maps.waiting
    })
    val ui: StateFlow<MegUi> get() = life.ui
    val wakeStatus: StateFlow<String> get() = life.wakeStatus
    /** Arms "Hey Meg". Called when the app starts and after every turn. */
    fun arm() = life.arm()
    /** The service is going away (see [MegTurnLife.shutdown]). */
    fun shutdown() { reminders.stop(); song.cancel(); effects.saver.cancel(); life.shutdown() }
    /** True when an alert can be spoken now: she is not in a turn and there is no phone call. */
    val canAnnounce: Boolean get() = life.canAnnounce

    /** Whether her voice here can read Hinglish: a warning nobody can follow is said in English instead ([Mouth.hinglish]). */
    val readsHinglish: Boolean get() = life.speaker.hinglish

    /** Set by the app while it is composed. A screen asked for while the app was behind Maps opens once it is back. */
    @Volatile var host: MegHost? = null
        set(h) { field = h; if (h != null) effects.arrived(h) }
    /** Settings > Meg > Chat, read from the stored settings each time (she also runs from her service with no screen open). */
    private val chat: Boolean get() = life.settings.flow.value.megChat
    /** Whether the unit has internet now; tests pass their own ([MegParts.online]). */
    private val online: () -> Boolean = parts.online ?: BrainClient.online(ctx)
    /** What Settings > Meg shows under Voice: the voice she really speaks with, and why when it is not the one picked. */
    val voiceStatus: StateFlow<VoiceStatus> = life.voices.status
    /** Planning reads the phone book for "call X": on a big book that froze the UI, so it runs on its own thread. */
    private val offMain = OffMain(Executors.newSingleThreadExecutor { r -> Thread(r, "meg-plan").apply { isDaemon = true } }) { life.main.post(it) }

    private val knows = MegKnows(ctx) { host }
    /** Timed reminders, said when they come due (team meg, backlog 9); started here, stopped by [shutdown]. */
    // With no screen hosting her, the car alerts' notification (CarNotice): a reminder is never silent while the process lives.
    // ...and not over a turn the car is taking, ours or Google Maps', for a minute at most (team car: TurnWatch.kt)
    private val turnHold = dev.kuntal.cockpit.data.TurnHold()
    private val reminders: MegReminders = MegReminders(ctx, life.main, {
        (host == null || canAnnounce) && !dev.kuntal.cockpit.TurnWatch.holds(ctx, turnHold)
    }, { s, l ->
        if (host == null) dev.kuntal.cockpit.CarNotice.post(ctx, "Reminder", s)
        else announce("Reminder", s, Mood.Warm, l) { reminders.cutOff() }
    })
    /** Her notes and the navigations she started (for routines). */
    val memos get() = knows.memos
    val navLog get() = knows.navLog
    // what came of a place saved after waiting for a fix: said when she is free, never over something else; else the car's notice
    private val effects = MegEffects(ctx, life.main, memos, { host }, { RecentPlaces.forget(ctx, knows.navLog) }) { s, l ->
        if (host != null && canAnnounce) announce("Meg", s, Mood.Warm, l) else dev.kuntal.cockpit.CarNotice.post(ctx, "Meg", s)
    }
        .also { e -> e.mapAnswer = { place, found, searched -> maps.answered(place, found, searched) }; e.prefs.onVoice = { life.voices.refresh() } }
    /** A route the cockpit's own map is looking up: her reply waits for its answer. */
    private val maps: MapWait by lazy {
        MapWait(life.main, effects, parts.online ?: BrainClient.online(ctx), object : MapWait.Turn {
            override val now get() = life.turn
            override fun holding(heard: String, says: String, lang: Lang) { life.show(MegUi.Speaking(heard, says)); life.speaker.speak(says, lang) {} }
            override fun found(p: MapWait.Pending) = told(p.out, p.also, null, p.heard, p.lang, p.talk)
            override fun missed(heard: String, says: String, lang: Lang) = life.finishWith(heard, says, lang)
            override fun later(says: String, lang: Lang) = aboutMaps(says, lang)
            override val driverLang get() = life.driverLang
        })
    }
    private val callCheck = CallCheck(life.main, life.inCall) { l -> if (canAnnounce) announce("Phone", Replies(l).callDidNotStart(), lang = l) }
    /** "Play": her "Playing." waits until music is heard, else YouTube Music opens or she says nothing started (team media). */
    private val plays by lazy {
        PlayWait(life.main, ctx, { life.turn }, { p -> told(p.out, p.also, null, p.heard, p.lang, p.talk) }, { h, s, l -> life.finishWith(h, s, l) },
            loading = { host?.playingFacts()?.let { it.status == PlayerStatus.Known && it.playing } == true })
    }
    /** "Play Kesariya": said to play only once it does ([SongWait]). */
    private val song = SongWait(life.main, { musicOn(ctx) }, { host?.playingFacts() }, object : SongWait.Turn {
        override val now get() = life.turn
        override fun waiting(heard: String, says: String) { life.show(MegUi.Speaking(heard, says)); life.guard(life.state.value, SongWait.WAIT_MS) }
        override fun heard(heard: String, shows: String, lang: Lang) {
            chats.afterEffects = null
            life.remember(heard, shows)
            life.show(MegUi.Speaking(heard, shows))
            life.lingerThenClose(life.turn)
        }
        override fun silent(heard: String, says: String, lang: Lang) = life.finishWith(heard, says, lang)
        override fun later(says: String, lang: Lang) = canAnnounce.also { if (it) announce("Music", says, Mood.Warm, lang, light = true) }
    })
    private var question: Question? = null
    /** The rest of a several-part request, carried out once [question] is answered. */
    private var after: List<MegCommand> = emptyList()
    private var questionLang = Lang.En
    private var reasks = 0                     // how often this question was asked again: talk that is no answer must not loop it
    private var answeredQ: Question? = null    // the question the words being planned answer; null for a fresh command
    private var asked = ""                     // what she asked last, shown above the cards while she listens for the answer
    /** A listen that brought no words ([MegMisses]). */
    private val misses = MegMisses(life, object : MegMisses.Turn {
        override val lang get() = questionLang
        override val asked get() = ReplyGate.asksAgain(byVoice, answering = question != null || chatAsked)
        override fun listenAgain() = begin(answering = true)
        override fun microphone() = askForMicrophone(ctx, host, Replies(questionLang))
    })
    private var followUps = 0                  // chat replies in a row that reopened the mic by themselves
    private var chatAsked = false              // her chat asked the driver something: what comes next is the answer
    private var listenUntil = 0L               // the latest a listen may run, partials or not
    private var musicWas = false               // music played as the driver began to speak (the mic may have paused it since)
    private var byVoice = false                // this turn was opened by the wake word, not a tap or the key: see [ReplyGate]



    init {
        reminders.start()
        // Keys pasted from the clipboard by older versions: every key now comes from the build (config/ApiKeys.kt).
        ctx.deleteSharedPreferences(LEGACY_SECRETS)
    }

    /** Settings > Meg > Voice: picks [v] and says a line in it (see [MegVoiceChoice.pick]). */
    fun pickVoice(v: String) = announce("Meg's voice", life.voices.pick(v), Mood.Warm, light = true)

    /** Settings > Meg: the voice status, worked out afresh (reads the stored key once). */
    fun refreshVoice() = life.voices.refresh()

    /** The "Hey Meg" listener as Settings > Meg shows it. */
    val wakeCheck get() = life.wake.check

    /** Settings > Meg > Try again. */
    fun retryWake() { if (life.state.value == MegUi.Idle) life.armWake(now = true) }

    /** A phone call is on: she can neither listen nor speak. */
    val inCall: Boolean get() = life.inCall()

    /**
     * A wake from the steering key, a tap, or the wake word. Barge-in: a wake while she talks or thinks stops her and listens (the
     * wake word itself is paused while she talks, so her own voice cannot wake her: that barge-in is the key's or a tap's). During
     * a phone call a wake is ignored (holding PICKUP then belongs to the call, and "Hey Meg" said to the caller is not for her).
     * [byVoice]: opened by the wake word, so what follows may not be for her: she answers only what she can act on ([ReplyGate]).
     */
    fun begin(answering: Boolean = false, byVoice: Boolean = false) {
        if (!answering && life.inCall()) { duringCall(byVoice); return }
        val t = ++life.turn
        life.brain.cancel()
        // a new command: a place still waiting for a fix is not saved; a route still looked up goes on, and is told when it is there
        if (!answering) { effects.saver.cancel(); song.cancel(); maps.letGo() }
        chats.afterEffects = null                                // the last command's result is no answer to what is asked now
        life.voice.hush()
        life.speaker.prepare()                                   // the voice engine starts while the driver speaks, not at app start
        if (chat) knows.world.refresh()                           // where the car is and the weather, ready by the time she answers
        life.wake.pause()
        life.callWatch.start()
        if (!answering) {
            question = null; after = emptyList(); misses.none(); reasks = 0; questionLang = life.driverLang; asked = ""; this.byVoice = byVoice
            chatAsked = false; musicWas = musicOn(ctx)
            if (!followingUp) followUps = 0
        }
        val listening = MegUi.Listening("", answering, if (answering) asked else "", question?.options.orEmpty(), own = answering && ui.value.hers)
        life.show(listening)
        listenUntil = SystemClock.uptimeMillis() + TurnDeadline.LISTEN_CAP_MS
        // No recogniser installed: say so, not "quick commands only".
        if (!life.speech.available) { life.finishWith("", Replies(questionLang).noRecognizer(), questionLang); return }
        life.speech.listen(
            onPartial = { p -> if (t == life.turn) partial(listening.copy(heard = p)) },
            onFinal = { text -> if (t == life.turn) heard(text) },
            onError = { code -> if (t == life.turn) misses.missed(code) },
        )
    }

    /** Words keep coming: the listen may go on (a dictated message is long), up to [TurnDeadline.LISTEN_CAP_MS] in all. */
    private fun partial(l: MegUi.Listening) {
        val changed = (life.state.value as? MegUi.Listening)?.heard != l.heard
        life.state.value = l
        if (changed) life.guard(l, minOf(TurnDeadline.LISTEN_MS, listenUntil - SystemClock.uptimeMillis()).coerceAtLeast(0))
    }

    /**
     * Tap on answer card [index]: the same as saying "the first one". The cards are up while she still reads the question, so a tap
     * then stops her and answers; the turn moves on first, or the end of her voice would open the mic for an answer already given.
     */
    fun pick(index: Int) {
        val s = life.state.value
        val cards = (s as? MegUi.Asking)?.options ?: (s as? MegUi.Listening)?.takeIf { it.answering }?.options ?: return
        if (question == null || index !in cards.indices) return
        if (s is MegUi.Asking) { ++life.turn; life.voice.hush() }
        life.speech.stop()
        heard(ORDINALS.getOrElse(index) { "first" })
    }

    /** Debug and tests: act as if [text] had been heard. */
    fun inject(text: String) {
        ++life.turn; life.brain.cancel(); chats.afterEffects = null; byVoice = false
        life.voice.hush(); life.wake.pause(); life.speech.stop(); life.callWatch.start(); heard(text)
    }

    fun cancel() { effects.saver.cancel(); life.close() }

    /** A song searched for on the Media screen, played as "play [song]" is. What to tell the driver when it could not be; else null. */
    fun play(song: String): String? = effects.run(Effect.PlayFromSearch(song, TaskSpecs.YOUTUBE_MUSIC), Replies(Lang.En)).also { effects.songs.asked = null }


    private fun heard(text: String) {
        misses.none()
        // A run of screen control: "Meg, stop" stops it, and the answer to its question goes back to it.
        if (screen.heard(question, text) || aside(text)) return
        life.show(MegUi.Working(text))
        val q = question
        val lang: Lang
        val plan: () -> Outcome
        answeredQ = q
        val answeringChat = chatAsked
        chatAsked = false
        if (q != null) {
            question = null; lang = questionLang
            val rest = after; after = emptyList()
            val c = knows.plan(lang); plan = { Compound.then(Planner.answer(q, text, c), rest, c) }
        } else {
            val spoken = LocalGrammar.detectLang(text)              // once: it normalises the whole text
            dev.kuntal.cockpit.data.DriverLang.heard(spoken)       // her first words tomorrow, in the driver's language (GoodStart)
            val canChat = chat && life.brain.hasKey
            val read = LocalGrammar.parse(text, spoken)?.let { MusicSearch.onMedia(it, text, host?.onMedia == true) }
            val parsed = read.takeUnless { forChat(it?.command, text, answeringChat, canChat) }
            // A wake by voice that led to talk she cannot act on (or chat about) was most likely not for her: she closes silently.
            // Not a command: the brain answers (and acts, through the same grammar). With chat off she says only quick commands work.
            if (!ReplyGate.replies(byVoice, answering = answeringChat, text, parsed?.command, canChat)) { life.close(); return }
            if (parsed == null) { if (chat) chats.talk(text, spoken, read?.command.takeUnless { answeringChat }) else chats.quick(text, spoken); return }
            // Cancel closes; "read the screen" and a screen task are screen control's (MegScreen).
            if (parsed.command == MegCommand.Cancel || screen.takes(parsed.command, text, parsed.lang, null)) {
                if (parsed.command == MegCommand.Cancel) { maps.abandon(all = true); life.close() }
                return
            }
            lang = parsed.lang
            val c = knows.plan(lang); plan = { Planner.plan(parsed.command, c) }
        }
        carryOut(plan, text, lang, null)
    }

    /** Off the main thread (the plan may read the phone book); a cancel or barge-in meanwhile bumps [turn] and the result is dropped. */
    private fun carryOut(plan: () -> Outcome, heard: String, lang: Lang, talk: MegChat.Talk?) {
        val t = life.turn
        offMain.run(plan, stillWanted = { t == life.turn }) { r ->
            r.fold({ handle(it, heard, lang, talk) }, { life.finishWith(heard, Replies(lang).somethingWentWrong(), lang, keep = false) })
        }
    }

    /** About what she just said, asked or logged: answered here, before any planning. */
    private fun aside(text: String) = sayAgain(text, question) || screenAgreed(text) || undone(text)

    /** "Nahi, galat", said right after she logged a fill-up ([FuelUndo]). */
    private fun undone(text: String): Boolean {
        val e = (if (question == null) effects.undo.asked(text) else null) ?: return false
        done(Outcome.Done(listOf(e), ""), text, LocalGrammar.detectLang(text), null)
        return true
    }

    /** A yes to a screen task her chat came up with: the planner cannot run one, so it goes to screen control as if just said. */
    private fun screenAgreed(text: String): Boolean {
        val task = (question as? Question.Confirm)?.then as? MegCommand.ScreenTask ?: return false
        if (LocalGrammar.parseAnswer(text).let { it != MegCommand.Yes && (it as? MegCommand.Pick)?.index != 0 }) return false
        question = null
        return screen.takes(task, text, questionLang, null)
    }

    /**
     * What the chat takes though the grammar parsed it: "Home or the office?" "Home" (her chat's answer, not Cockpit's Home screen),
     * and a guess from a word or two ([MegCommand.Loose]), which the chat reads whole when it can; offline she asks first.
     */
    private fun forChat(c: MegCommand?, text: String, answeringChat: Boolean, canChat: Boolean): Boolean =
        canChat && (answeringChat && Answers.bareScreen(text, c) || c is MegCommand.Loose && online())

    /** The chat's side of a turn ([MegChat]): what it needs from the turn it runs in. */
    private val chatTurn = object : MegChat.Turn {
        override val now: Int get() = life.turn
        override fun post(r: Runnable) { life.main.post(r) }
        override fun early(heard: String, part: BrainReply, lang: Lang) = life.voice.early(heard, part, lang)
        override fun finish(heard: String, says: String, lang: Lang, mood: Mood?, keep: Boolean) = life.finishWith(heard, says, lang, mood, keep)
        override fun plan(cmd: MegCommand, heard: String, lang: Lang, talk: MegChat.Talk) {
            // a screen task nobody asked for is asked about first (ChatAsks, in the plan); the yes comes back to [screenAgreed]
            if ((cmd as? MegCommand.ScreenTask)?.fromChat != true && screen.takes(cmd, heard, lang, talk)) return
            planned(cmd, heard, lang, talk)
        }
        override fun planOwn(cmd: MegCommand, heard: String, lang: Lang) = planned(cmd, heard, lang, null)
        private fun planned(cmd: MegCommand, heard: String, lang: Lang, talk: MegChat.Talk?) {
            val c = knows.plan(lang)
            carryOut({ Planner.plan(cmd, c) }, heard, lang, talk)
        }
        override fun chatted(heard: String, words: BrainReply) {
            val t = life.turn
            life.remember(heard, words.text)
            // A question of hers reopens the mic too: counted with the follow-ups, so a chain of them always ends.
            if (words.asks && followUps < MAX_CHAT_TURNS) { followUps++; chatAsks(heard, words); return }
            life.show(MegUi.Speaking(heard, words.text))
            // With chat still on she listens again, so the talk can go on; silence then ends it without a word. Only a few times in
            // a row: radio or passengers talking would otherwise keep her answering forever.
            life.say(words.text, LocalGrammar.detectLang(words.text), words.mood) {
                life.main.post { if (t == life.turn) { if (chat && followUps < MAX_FOLLOW_UPS) followUp() else life.lingerThenClose(t) } }
            }
        }
    }
    private val chats = MegChat(life.brain, chatTurn) { knows.facts() }
    /** Screen control (ADR-0016): "read the screen" and runs in other apps, which outlive the turn that starts them. */
    private val screen: MegScreen = life.screen(ctx, parts.screen, chats, { host }, parts.online ?: BrainClient.online(ctx), ::offer) { says ->
        canAnnounce.also { if (it) announce("Meg", says, Mood.Warm) }
    }

    /**
     * Her chat asked the driver something ("Coffee or chai?"): the "your turn" state, as for the planner's own questions. The
     * question stays on screen, she listens for the answer with the reply gate open (a short "haan" is not dropped), one gentle
     * "didn't catch that" at most, then she closes quietly.
     */
    private fun chatAsks(heard: String, words: BrainReply) {
        val t = life.turn
        asked = words.text
        questionLang = LocalGrammar.detectLang(words.text)
        life.show(MegUi.Asking(heard, words.text, "", emptyList()))
        life.say(words.text, questionLang, words.mood) {
            life.main.post { if (t == life.turn) { chatAsked = true; begin(answering = true) } }
        }
    }

    private var followingUp = false

    private fun followUp() {
        followUps++
        followingUp = true
        begin(byVoice = true)
        followingUp = false
    }


    /** Settings > Meg > Chat. */
    fun setChat(on: Boolean) {
        if (chat != on) life.settings.update { it.copy(megChat = on) }
        if (on) announce("Meg's chat", if (life.brain.hasKey) MegBrain.CHAT_ON else MegBrain.NEEDS_KEY, Mood.Warm, light = true)
    }

    /**
     * Carries out [out]. [brain]: the brain started this turn. When everything was done she says its own words; a report or a
     * problem goes back to it for a second round ([MegChat.tell]), so what she says is what really happened.
     */
    private fun handle(out: Outcome, heard: String, lang: Lang, talk: MegChat.Talk? = null) {
        val slow = out.waitsForDisk
        if (slow.isEmpty()) { act(out, heard, lang, talk, emptyMap()); return }
        // A reminder is on disk before she says so: waited for off the main thread, which froze the screen for as long as the storage took.
        val t = life.turn
        offMain.run({ effects.prefs.keep(slow, Replies(lang)) }, stillWanted = { t == life.turn }) { r ->
            act(out, heard, lang, talk, r.getOrDefault(emptyMap()))
        }
    }

    /** [kept]: the effects already carried out, with what came of them. */
    private fun act(out: Outcome, heard: String, lang: Lang, talk: MegChat.Talk?, kept: Map<Effect, Did>) {
        when (out) {
            is Outcome.Done -> done(out, heard, lang, talk, kept)
            is Outcome.Ask -> ask(out, heard, lang, kept)
            is Outcome.Say -> if (talk != null) chats.tell(talk, out, null, heard, lang) else life.finishWith(heard, out.says, lang)
            // Not the grammar's after all ("what's the weather"): the chat answers when it can, else the plain line.
            is Outcome.Pass -> when {
                talk != null -> chats.tell(talk, out, null, heard, lang)
                chat && life.brain.hasKey -> { life.show(MegUi.Working(heard)); chats.talk(heard, lang) }
                else -> life.finishWith(heard, out.fallback, lang, keep = false)
            }
            Outcome.Close -> life.close()
        }
    }

    private fun done(out: Outcome.Done, heard: String, lang: Lang, talk: MegChat.Talk?, kept: Map<Effect, Did> = emptyMap()) {
        // Every effect runs, even after one fails: "play jazz and take me home" must still take her home when the song only opened
        // a search. She tells what worked in its own words ([Did.Saying]), then the first problem.
        val did = effects.carry(out.effects, Replies(lang), kept)
        val left = effects.awaited()
        val problem = did.problem
        // An earlier route's late answer is said after this reply ([MegTurnLife.lingerThenClose]), not in its place; a new route ends it.
        if (left.place != null) life.mapNotice = null
        knows.after(out)
        if (did.calling) callCheck.watch(lang)
        if (song.takes(left.song, problem == null && talk == null && out.effects.size == 1, heard, out.says, lang)) return
        val held = MapWait.Pending(life.turn, left.place.orEmpty(), out, heard, lang, talk, did.also)
        if (left.place != null && problem == null) { maps.await(held); return }
        if (left.playing && problem == null) { plays.await(held); return }
        // a tap left to the driver is no failure: her chat is told what to say, not that it went wrong
        if (talk != null && did.failed == null && did.instead != null) told(out.copy(says = did.instead), did.also, null, heard, lang, talk, own = true)
        else told(out, did.also, problem, heard, lang, talk)
    }

    /**
     * The end of a request carried out: what worked in its own words ([also]), with the [problem] or else the planned reply. [own]: the
     * effects had words of their own, so her chat tells those, never only what it had guessed.
     */
    private fun told(out: Outcome.Done, also: String, problem: String?, heard: String, lang: Lang, talk: MegChat.Talk?, own: Boolean = also.isNotEmpty()) {
        val says = if (problem != null) also.then(problem) else out.says.then(also)
        val shown = talk == null && problem == null && out.heardByItself && (musicWas || musicOn(ctx))
        when {
            shown -> { chats.afterEffects = null; life.finishShown(heard, says, lang) }
            talk == null -> life.finishWith(heard, says, lang)
            else -> chats.tell(talk, out.copy(says = says), says.takeIf { problem != null }, heard, lang, own)
        }
    }

    /** Asked for during a phone call: she cannot listen (the call has the microphone). */
    private fun duringCall(byVoice: Boolean) {
        if (life.state.value == MegUi.Idle) life.notInACall(byVoice)
    }

    /**
     * "Say that again" (PM item 4): her last words, word for word and offline, without running their command again. While she waits
     * for an answer she asks the question again, and still takes the answer; it does not count as one more asking ([MAX_REASKS]).
     */
    private fun sayAgain(heard: String, q: Question?): Boolean {
        if (LocalGrammar.parse(heard)?.command != MegCommand.SayAgain) return false
        val asking = life.lastAsking
        val t = life.turn
        if ((q != null || chatAsked) && asking != null) {          // her chat's question is one too
            life.show(asking.copy(heard = heard))
            life.say(asking.says, questionLang, null) { life.main.post { if (t == life.turn) begin(answering = true) } }
            return true
        }
        life.repeat(heard)
        return true
    }

    /**
     * She asks and listens for the answer. The same question asked again more than [MAX_REASKS] times (the passengers talk, the
     * radio plays, and none of it is an answer) is dropped, rather than asked every few seconds until someone taps.
     */
    private fun ask(out: Outcome.Ask, heard: String, lang: Lang, kept: Map<Effect, Did>) {
        val r = Replies(lang)
        // The earlier parts are over with the question: the answer's own reply must not wait for their route or song.
        val did = effects.carry(out.before, r, kept)
        effects.awaited().song?.let { song.follow(it, lang) }
        val says = did.also.then(did.problem?.then(out.asks) ?: out.says)
        out.nav?.let { knows.started(it) }
        if (out.question != answeredQ) reasks = 0
        if (out.question == answeredQ && ++reasks > MAX_REASKS) { life.finishWith(heard, r.okayLeftIt(), lang, keep = false); return }
        question = out.question; questionLang = lang; after = out.after; asked = says
        life.remember(heard, says)
        life.show(MegUi.Asking(heard, says, out.hint, out.question.options))
        val t = life.turn
        life.say(says, lang, null) { life.main.post { if (t == life.turn) begin(answering = true) } }
    }


    /**
     * Meg speaks first (a car alert): [says] is spoken and captioned, [title] is the amber line above it. Only when [canAnnounce];
     * the wake word pauses meanwhile and comes back after, and a tap or the key during it barges in as usual. [onCut]: a call or another
     * app's sound cut it off before its end (not the driver). [light]: only a small line in the status bar, for
     * what the driver need not act on: a hello, a voice picked, a late word about a song or a place. Alerts, reminders and answers keep the band.
     */
    fun announce(title: String, says: String, mood: Mood = Mood.Concerned, lang: Lang = Lang.En, light: Boolean = false, onCut: () -> Unit = {}) {
        if (!canAnnounce) return
        val t = ++life.turn
        life.onCut = t to onCut
        life.wake.pause()
        life.callWatch.start()
        life.speaker.prepare()
        question = null
        life.show(MegUi.Speaking("", says, alert = title.takeIf { !light }, light = light))
        life.speaker.speak(says, lang, mood) {
            life.onCut = life.onCut?.takeIf { it.first != t }                 // heard to the end: nothing to say again
            life.lingerThenClose(t)
        }
    }

    /**
     * The open map could not find [destination] she sent it (or could not look it up: no internet). Google Maps takes the trip, as it
     * did before there was a map, and she says so when she is free to (the map answers a moment after her own "Starting navigation").
     */
    fun notOnMap(destination: String, searched: Boolean = true) {
        aboutMaps(maps.says(destination, life.driverLang, searched), life.driverLang)
    }

    /**
     * Mid-turn (no internet or no position: the map answers at once, before or while she says "Starting navigation"), an announcement was
     * dropped and the driver only heard the start that never happened. She says it in that turn instead.
     */
    private fun aboutMaps(says: String, lang: Lang) {
        if (canAnnounce) announce("Maps", says, Mood.Warm, lang, light = true) else life.mapNotice = says to lang
    }

    /**
     * Meg asks first (a routine trip): [says] is spoken, then she listens for the answer to [q] as in any turn. Only when
     * [canAnnounce]. False when she could not ask now. [own]: nobody asked for it, so the screen beside her cards stays the driver's.
     */
    fun offer(says: String, q: Question, lang: Lang = Lang.En, hint: String = Replies(lang).hintYesNo(), own: Boolean = false): Boolean {
        if (!canAnnounce || !life.speech.available) return false
        val t = ++life.turn
        life.wake.pause()
        life.callWatch.start()
        life.speaker.prepare()
        byVoice = false; misses.none(); reasks = 0
        question = q; questionLang = lang; after = emptyList(); asked = says
        life.show(MegUi.Asking("", says, hint, q.options, own))
        life.speaker.speak(says, lang, Mood.Warm) { life.main.post { if (t == life.turn) begin(answering = true) } }
        return true
    }

    /**
     * The split screen's Set destination: she asks "Where to?" and waits for the answer, asking again (at most [MAX_REASKS] times)
     * until a place is clear, then navigates through the planner as for "navigate to ...". False when she cannot ask now (a turn
     * or a call is going on, or there is no recogniser).
     */
    fun askDestination(lang: Lang = life.driverLang): Boolean {
        val r = Replies(lang)
        return offer(r.whereTo(), Question.Destination, lang, r.hintWhereTo())
    }

    private fun expired(ui: MegUi) {
        when (ui) {
            // The recogniser never answered: treated as silence (a voice wake closes, a tap asks once more).
            is MegUi.Listening -> { life.speech.stop(); misses.missed(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }
            // Nothing came back from planning or the brain: a new turn, so their late answer is dropped.
            // When the effects already ran (only the second round is late), she says what the planner said, not "something went wrong".
            is MegUi.Working -> {
                val done = chats.afterEffects
                ++life.turn; life.brain.gaveUp()
                if (done != null) life.finishWith(ui.heard, done, questionLang)
                else life.finishWith(ui.heard, Replies(questionLang).somethingWentWrong(), questionLang, keep = false)
            }
            // The voice never said it had finished: stopping it calls its onDone, and the turn goes on as if it had.
            is MegUi.Speaking, is MegUi.Asking -> life.voice.cutShort()
            MegUi.Idle -> Unit
        }
    }

    /** On close: the question, the rest of a request and anything still awaited are dropped. */
    private fun forget() { question = null; after = emptyList(); answeredQ = null; chats.afterEffects = null; maps.abandon(); screen.dropped() }

    companion object {
        const val LINGER_MS = MegTurnLife.LINGER_MS
        const val MAP_HOLD_MS = MapWait.HOLD_MS
        const val MAP_WAIT_MS = MapWait.WAIT_MS
        private const val LEGACY_SECRETS = "meg_secrets"
        /** A question asked again this many times without an answer is dropped. */
        const val MAX_REASKS = 2
        /** How long after placing a call it must have started (ringing counts) before she says it did not go through. */
        const val CALL_CHECK_MS = CallCheck.CHECK_MS
        const val CALL_POLL_MS = WakeArming.POLL_MS
        /** How long "I can't listen during a call" stays on the screen. */
        const val NOT_DURING_CALL_MS = 4_000L
        /** Chat replies in a row after which she stops reopening the mic by herself. */
        const val MAX_FOLLOW_UPS = 2
        /** Her own questions and follow-ups in a row, at most: past this she answers and closes. */
        const val MAX_CHAT_TURNS = 4
        private val ORDINALS = listOf("first", "second", "third")
    }
}

/** Only the player and the volume: with music on, the driver hears it happen, and her voice would lie over the song. */
private val Outcome.Done.heardByItself: Boolean
    get() = effects.isNotEmpty() && effects.all { e ->
        e is Effect.Media || e is Effect.SetVolume || e is Effect.StepVolume ||
            e is Effect.Control && (e.ctl is MediaCtl.SeekBy || e.ctl == MediaCtl.Restart)
    }

/** The one MegController of the process. */
object Meg {
    @Volatile private var instance: MegController? = null
    fun get(ctx: Context): MegController = instance ?: synchronized(this) { instance ?: MegController(ctx.applicationContext).also { instance = it } }
    /** Meg when this process has made her, without making her: for the car watch, which runs with no screen too. */
    fun current(): MegController? = instance
}
