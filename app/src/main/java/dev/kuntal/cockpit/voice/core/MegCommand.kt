package dev.kuntal.cockpit.voice.core

/** The language a turn was spoken in. Replies follow it: Hindi and Hinglish get Hinglish captions in Latin script (docs/VOICE.md 3.6a). */
enum class Lang { En, Hi, Hinglish }

/** What a [MegCommand.CarQuery] is about. */
enum class CarTopic { Fuel, Range, Tyres, Battery, Engine, Faults }

enum class MediaOp { Play, Pause, Next, Prev }

enum class Loop { Off, One, All }

/** Finer control of the player than [MediaOp], sent through its media session (YouTube Music keeps playing where it is). */
sealed interface MediaCtl {
    /** [sec] forward (negative: back). */
    data class SeekBy(val sec: Int) : MediaCtl
    data object Restart : MediaCtl
    data class Shuffle(val on: Boolean) : MediaCtl
    data class Repeat(val mode: Loop) : MediaCtl
    /** Thumbs up ([up]) or down; a thumbs down usually also skips the song in YouTube Music. */
    data class Like(val up: Boolean) : MediaCtl
}

/**
 * What the driver asked for, after the local grammar (or, later, Claude) understood it. Pure data, no Android types. `fromChat`
 * (Call, Remember, ScreenTask, ScreenSwitch, ScreenBlock, Forget): sent by the chat model and not yet agreed by the driver ([ChatAsks]).
 */
sealed interface MegCommand {
    /** [screen] is a [Screens] key: home, drive, car, media, phone, maps, apps, settings, trips, parking, diagnostics, sound, radio. */
    data class OpenScreen(val screen: String) : MegCommand
    /** An absolute [level] (on the unit's own scale, or percent when above it; [MAX] is its top), or a relative [step] when [level] is null. */
    data class Volume(val level: Int? = null, val step: Int = 0) : MegCommand {
        companion object {
            const val MAX = Int.MAX_VALUE
            /** Half the unit's own scale, worked out by the planner. */
            const val HALF = Int.MAX_VALUE - 1
            private const val PERCENT = Int.MAX_VALUE - 1_000
            private const val HUNDRED = 100
            /** [p] percent of the unit's own scale, worked out by the planner as [HALF] is. */
            fun percent(p: Int): Int = PERCENT + p.coerceIn(0, HUNDRED)
            /** [level] on a scale that ends at [max]; a number above it, up to 100, is meant as percent: "volume 50" is half, not the top. */
            fun onScale(level: Int, max: Int): Int = when (level) {
                HALF -> max / 2
                in PERCENT..PERCENT + HUNDRED -> max * (level - PERCENT) / HUNDRED
                in max + 1..HUNDRED -> (max * level / HUNDRED).coerceAtLeast(minOf(1, max))
                else -> level.coerceIn(0, max)
            }
        }
    }
    /** Mute ([on]) or unmute: unmuting brings back the level from before the mute, not a guess. */
    data class Mute(val on: Boolean) : MegCommand
    data class Media(val op: MediaOp) : MegCommand
    /** Start navigation from the current location to whatever [query] names ("Phoenix", "airport", "Indiranagar metro"). */
    data class Navigate(val query: String) : MegCommand
    /** Add a stop on the active route ("petrol pump", "ATM"). */
    data class AddStop(val query: String) : MegCommand
    /** "Remove the stop", "agla stop hatao": a stop off the active route, the next one ([next]) or the last added (team meg, for maps). */
    data class RemoveStop(val next: Boolean = true, val name: String? = null, val all: Boolean = false, val at: Int? = null) : MegCommand
    /**
     * A command caught by a word or two in a longer sentence ([LoosePhrases]): never carried out by itself. With the network the chat
     * reads the whole sentence; without, she asks one short question and does [guess] only on a yes ([LooseAsk]).
     */
    data class Loose(val guess: MegCommand) : MegCommand
    /** "Clear my recent places": the places driven to forgotten, after a yes ([confirmed]); Home and Work stay. */
    data class ForgetRecents(val confirmed: Boolean = false) : MegCommand
    /** "Set this as home", "yahi mera office hai": where the car stands saved as [kind]; [replace] once the driver said yes. */
    data class SaveHere(val kind: dev.kuntal.cockpit.data.SavedKind, val replace: Boolean = false) : MegCommand
    data object StopNavigation : MegCommand
    /** "Set the destination" with no place said: she asks "Where to?" and takes the answer as the place. */
    data object AskDestination : MegCommand
    /** "Find a petrol pump": a stop on the trip when one is running, otherwise a search for [query] near the car in Maps. */
    data class FindNearby(val query: String) : MegCommand
    /** Call the contact whose name was spoken. */
    data class Call(val name: String, val fromChat: Boolean = false) : MegCommand
    /** Search the music app (YouTube Music by default) and play the best match. */
    data class PlayMusic(val query: String) : MegCommand
    data class Control(val ctl: MediaCtl) : MegCommand
    /** "play X on YouTube": YouTube (the video app) searches for [query]; it has no way to start a video by itself. */
    data class PlayOnYouTube(val query: String) : MegCommand
    /** Bring an app to the front ([pkg]); [video] = the driver asked for the video, which is YouTube Music's own Song/Video switch. */
    data class ShowApp(val pkg: String, val video: Boolean = false) : MegCommand
    /** A fill-up at the pump: [litres], what it cost ([rupees]) and the odometer ([odoKm]) when said. */
    data class LogFuel(val litres: Double, val rupees: Int? = null, val odoKm: Int? = null, val jumpOk: Boolean = false) : MegCommand
    /** "What's my mileage": the fuel log's figures. */
    data object FuelReport : MegCommand
    /** "How's the car": the live readings and fault codes in one sentence. */
    data object CarHealth : MegCommand
    /** One reading asked about on its own: "how much fuel", "range", "tyre pressure", "battery", "engine temperature", "fault codes". */
    data class CarQuery(val topic: CarTopic) : MegCommand
    /** "What's due?": the service items that are due or close, else the next one. */
    data object ServiceReport : MegCommand
    /** "How was my drive": the last scored drive and the week's average. */
    data object DriveReport : MegCommand
    /** "How long was my drive to work": the latest trip ending at [to] (or starting at [from]); both null: the latest of all. */
    data class LastDrive(val to: dev.kuntal.cockpit.data.SavedKind? = null, val from: dev.kuntal.cockpit.data.SavedKind? = null) : MegCommand
    /** "Oil change done": [item] (a [ServiceItems] key) was done today. */
    data class MarkServiced(val item: String) : MegCommand
    /** Two apps side by side; null names mean the last pair (Maps and YouTube Music until another is picked). */
    /** A page of Settings by its key ("display", "wake", "meg"...): "change the theme", "wake phrases". */
    data class OpenSettings(val page: String) : MegCommand
    /** Screen control on or off, or allowed while the car moves; null leaves that one as it is (ADR-0016). */
    data class ScreenSwitch(val on: Boolean? = null, val whileMoving: Boolean? = null, val fromChat: Boolean = false) : MegCommand
    /** "Block PhonePe" / "unblock Paytm": an app she never reads or touches. */
    data class ScreenBlock(val name: String, val block: Boolean, val fromChat: Boolean = false) : MegCommand
    /** "Which apps are blocked". */
    data object ScreenBlockedList : MegCommand
    /** "Switch to Midnight theme": the cockpit checks the name against its themes. */
    data class SetTheme(val name: String, val night: Boolean = false) : MegCommand      // [night]: the look after sunset
    /** "Brightness 40", "zoom in", "export my trips": the cockpit's own controls; [confirmed] once the driver said yes to one that needs it. */
    data class Cockpit(val act: CockpitAct, val confirmed: Boolean = false) : MegCommand
    /** "Close YouTube", "close this app", "go back". */
    data class Close(val what: CloseWhat, val fromChat: Boolean = false) : MegCommand
    // ---- every setting and Home's layout by voice (team meg, PrefTalk.kt / HomeTalk.kt) ----
    /** A setting of [PrefTable] ([key]) set to its option [option] ("switch to miles", "chat band karo"). */
    data class SetPref(val key: String, val option: String, val fromChat: Boolean = false, val asked: Int? = null) : MegCommand
    /** "Raise the redline a bit", "engine sound thoda kam karo": the setting [key] [by] steps up (+) or down (-) from where it is. */
    data class StepPref(val key: String, val by: Int) : MegCommand
    /** "What is the clock set to", "is chat on": the setting [key] as it is now. */
    data class AskPref(val key: String) : MegCommand
    /** Home's layout: put [what] on Home, take it off, put [with] in its place, or back to the original ([HomeOp]). */
    data class EditHome(val op: HomeOp, val what: String? = null, val with: String? = null, val confirmed: Boolean = false) : MegCommand
    /** An installed app by name; with [exact] only a label equal to it, else [otherwise] (the place "go to X" also means). */
    data class OpenApp(val name: String, val otherwise: MegCommand? = null, val exact: Boolean = false) : MegCommand
    data class Split(val left: String? = null, val right: String? = null) : MegCommand
    /** "Remember I parked on level 3": [text] as said, kept on the unit. */
    data class Remember(val text: String, val fromChat: Boolean = false) : MegCommand
    /**
     * "Where did I park", "what's the locker code": the note about [query] (all of them when null). [loose]: a general question
     * ("what's the ...") that is only hers when a note matches.
     */
    data class Recall(val query: String?, val loose: Boolean = false) : MegCommand
    /** "Forget that" (the newest note, [query] null), "forget the locker code", "forget everything" ([all]). */
    data class Forget(val query: String?, val all: Boolean = false, val fromChat: Boolean = false) : MegCommand
    /** "Tell Mom we'll be late": [name] when the grammar knows it, else [text] starts with the name ("mom we ll be late"). */
    data class Message(val text: String, val name: String? = null) : MegCommand
    /** Several commands said as one ("navigate to the airport and call Rahul"), carried out in order. */
    data class Multi(val parts: List<MegCommand>) : MegCommand
    /** "Reset trip": the trip meter back to zero, once the driver said yes ([confirmed]). */
    data class ResetTrip(val confirmed: Boolean = false) : MegCommand
    /** "What's the time", "aaj kya date hai": the time, or with [date] the day and date. */
    data class Clock(val date: Boolean) : MegCommand
    /** "How long left", "kab pahunchenge", "what's my next turn": answered from the route the map is guiding ([MapsSight]). */
    data class TripAsk(val what: TripQuestion) : MegCommand
    /** "What's playing", "which app is this", "how much is left", "what's next", "who sings this": answered from the player's session. */
    data class MediaQuery(val ask: MediaAsk) : MegCommand
    /** "What's your name?": she says she is Meg. */
    data object Identity : MegCommand
    data object Cancel : MegCommand
    // ---- timed reminders (team meg, ReminderTalk.kt) ----
    /** "Remind me in 20 minutes to call Rahul": [time] null when none was said (she asks "When?"); [text] null for "remind me in 20 minutes". */
    data class SetReminder(val time: ReminderWhen?, val text: String?, val day: SaidDay? = null) : MegCommand
    /** "What are my reminders?" */
    data object Reminders : MegCommand
    /** "Cancel the reminder", "cancel the cake one": [which] the driver's words for it, "all", or null. */
    data class CancelReminder(val which: String?, val fromChat: Boolean = false) : MegCommand
    /** "10 minute baad phir", right after one was said. */
    data class SnoozeReminder(val minutes: Int) : MegCommand
    /** "Say that again", "phir se bolo": her last words again, word for word, without running anything twice (MegController). */
    data object SayAgain : MegCommand
    data object Yes : MegCommand
    data object No : MegCommand
    /** An answer to a choice: [index] is 0-based. */
    data class Pick(val index: Int) : MegCommand
    /** "Read the screen", "what's on the screen": one look at the app in front (ADR-0016), answered in her words. */
    data object ReadScreen : MegCommand
    /** "On screen: reply to Rahul saying running late", "in WhatsApp: ...": a screen-control run of [task], in [app] when named. */
    data class ScreenTask(val task: String, val app: String? = null, val fromChat: Boolean = false) : MegCommand
}

data class Parsed(val command: MegCommand, val lang: Lang)

/** The screens Meg can open, with the words people use for them (English and Hinglish). */
object Screens {
    val SYNONYMS: Map<String, List<String>> = linkedMapOf(
        "home" to listOf("home", "home screen", "ghar", "main screen"),
        "drive" to listOf("drive", "dashboard", "gauges", "cluster", "speedometer", "meter", "speed", "speedo"),
        "car" to listOf("car", "car status", "gaadi", "gadi", "doors"),
        "media" to listOf("media", "music", "music player", "player", "now playing"),
        "phone" to listOf("phone", "dialer", "dialler", "calls"),
        "maps" to listOf("maps", "map", "navigation"),
        "split" to listOf("maps and music", "music and maps", "drive mode", "split", "split mode"),
        "apps" to listOf("apps", "all apps", "app list"),
        "settings" to listOf("settings", "setting"),
        "trips" to listOf("trips", "trip", "trip history", "my trips"),
        "parking" to listOf("parking", "parking sensors", "sensors", "radar"),
        "diagnostics" to listOf("diagnostics", "diagnose", "diagnosis", "fault codes", "codes", "engine codes"),
        "sound" to listOf("sound", "equalizer", "equaliser", "eq", "sound settings"),
        "radio" to listOf("radio", "fm"),
    )

    /** The screen key for a spoken name, or null. */
    fun find(spoken: String): String? {
        val s = spoken.trim()
        return SYNONYMS.entries.firstOrNull { (_, words) -> s in words }?.key
    }
}
