package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.NavGuide
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * "How long left", "kab pahunchenge", "what's my next turn": the live trip, answered at once and offline from what the map that is
 * guiding shows. Google Maps' route comes from the notification it keeps up while it navigates (team maps' NavWatch), so a route the
 * driver started in Maps by hand counts too. Pure: every answer is a JVM test.
 */

/** What Meg can see of a route being guided right now. */
sealed interface MapsSight {
    /** This build has no notification listener (the plain phone demo): Google Maps' route cannot be seen at all. */
    data object NoListener : MapsSight

    /** The listener is there but Notification access is not granted. */
    data object NoAccess : MapsSight

    /** Nothing is navigating. [endedAtMs]: when Google Maps' last route went away (its notification was removed), if one did. */
    data class Idle(val endedAtMs: Long? = null) : MapsSight

    /** A route is being guided: [guide] is its next turn and what is left; [own] when it is the cockpit's own map, not Google Maps. */
    data class Live(val guide: NavGuide, val sinceMs: Long = 0L, val own: Boolean = false) : MapsSight
}

/**
 * What a trip question asks. [Left]: "how much is left", "kitna baaki hai", which may mean the trip or the song ([TripPlan] decides).
 */
enum class TripQuestion { TimeLeft, Arrival, DistanceLeft, NextTurn, Left }

/** A trip question planned: [TripQuestion.Left] is the trip while a map is guiding, else the song when one plays. */
object TripPlan {
    fun plan(q: TripQuestion, ctx: PlanContext): Outcome {
        val sight = ctx.maps()
        val song = q == TripQuestion.Left && sight !is MapsSight.Live && ctx.playing()?.hasTrack == true
        if (song) return Planner.plan(MegCommand.MediaQuery(MediaAsk.Left), ctx)
        return Outcome.Say(TripReplies(ctx.lang).answer(q, sight, ctx.inAppNav, ctx.nav, ctx.nowMs(), ctx.zone))
    }
}

/**
 * The phrases, as speech recognition hands them over (already normalised: lower case, no punctuation, "what's" as "what s"),
 * English and Hinglish, with the small words it drops ("how long left", "when we reach").
 */
object TripPhrases {
    fun parse(s: String): MegCommand? = FORMS.firstOrNull { (rx, _) -> rx.matches(s) }?.let { MegCommand.TripAsk(it.second) }

    private fun rx(vararg alts: String) = Regex("^(?:${alts.joinToString("|")})$")

    private const val WE = "(?:we|i|i ll|we ll|will we|will i|do we|do i|are we|we will|i will|shall we)"
    private const val THERE = "(?:reach|arrive|get there|be there|reach there|reach home|get home|reach the destination|arrive there)"
    private const val STILL = "(?: still| more| now)?"

    private val FORMS = listOf(
        rx(
            "what(?: s| is|s) (?:my |the |our )?next turn", "(?:my |the )?next turn", "next turn kya hai",
            "next turn kahan hai", "next turn kab hai", "where (?:do|should|will) (?:i|we) turn(?: next)?", "where do i go next",
            "which way next", "what(?: s| is|s) next on the route", "next direction", "agla turn(?: kahan| kab| kya)?(?: hai)?",
            "agla mod(?: kahan| kab| kya)?(?: hai)?", "(?:ab |agla |aage )?(?:kahan|kidhar|kahaan) mudna hai", "(?:ab |aage )?kidhar jaana hai",
        ) to TripQuestion.NextTurn,
        rx(
            "when (?:$WE )?$THERE", "what time (?:$WE )?$THERE", "what(?: s| is|s) (?:my |the |our )?eta",
            "(?:my |the |our )?eta", "eta kya hai", "arrival time", "(?:hum )?kab(?: tak)? (?:pahunchenge|pahuchenge|pohchenge|pahunch jayenge)",
            "kitne baje (?:pahunchenge|pahuchenge|pahunch jayenge)", "(?:हम )?कब पहुंचेंगे",
        ) to TripQuestion.Arrival,
        rx(
            "how far$STILL", "how far(?: is it| to go| left| away| more| is it now| are we| till there| to destination| to the destination)",
            "how much (?:distance|further|farther)(?: is)?(?: left| to go| remaining| more)?", "distance left",
            "(?:how many )?(?:km|kilometers|kilometres) (?:more|to go)",
            "(?:aur )?kitna door(?: hai| bacha hai| aur| reh gaya| hai abhi)?",
            "(?:aur )?kitni door(?: hai| reh gaya| reh gayi| reh gaya hai| bacha hai| baaki hai)?", "kitni doori(?: hai| bachi hai)?",
            "(?:aur )?कितना दूर(?: है)?",
        ) to TripQuestion.DistanceLeft,
        rx(
            "how long$STILL", "how long(?: is)?(?: left| more| to go| remaining| still)", "how much longer",
            "how much (?:more )?time(?: is)?(?: left| more| remaining| to go)?",
            "how long (?:will it take|till we get there|till we reach|until we reach|to reach|to get there|to destination)", "time left",
            "how many minutes(?: left| more| to go)?", "(?:aur )?kitna time(?: aur)?(?: lagega| bacha hai| bacha| hai| reh gaya| baaki hai| lage ga)?",
            "(?:aur )?kitni der(?: aur)?(?: lagegi| hai| bachi hai)?", "(?:aur )?kitne minute(?: aur)?(?: lagenge| hain| bache hain)?",
            "(?:aur )?कितना टाइम(?: लगेगा)?", "(?:aur )?कितनी देर(?: लगेगी)?",
        ) to TripQuestion.TimeLeft,
        rx(
            "how much(?: is)? left", "how much(?: is)? remaining", "(?:aur )?kitna(?: aur)? (?:baaki|baki|bacha)(?: hai| reh gaya)?",
            "(?:aur )?कितना बाकी है",
        ) to TripQuestion.Left,
    )
}

/**
 * What she says about the trip, in the turn's language (Hinglish in Latin script). Only what the map shows: a "15 minutes" with no
 * route running would be a made-up number, and the driver would plan by it.
 */
class TripReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /**
     * The answer to [q]. [inAppNav]: the cockpit has its own map; [nav]: the trip Meg herself started, if any; [nowMs] and [zone]
     * work out an arrival time from the minutes left when Maps gives no clock time.
     */
    fun answer(q: TripQuestion, sight: MapsSight, inAppNav: Boolean, nav: NavSession?, nowMs: Long, zone: String): String = when (sight) {
        is MapsSight.Live -> live(q, sight, nowMs, zone)
        is MapsSight.Idle -> if (inAppNav) t("No route is running right now.", "Abhi koi route nahi chal raha.")
            else t("Google Maps isn't navigating right now.", "Google Maps abhi navigate nahi kar raha.")
        MapsSight.NoListener -> t(
            "I can't see Google Maps' route in this build, so I can't tell.",
            "Is build mein main Google Maps ka route nahi dekh sakti, isliye bata nahi sakti.",
        ) + sent(nav)
        MapsSight.NoAccess -> t(
            "I can't see Google Maps' route without Notification access. You can turn it on for Cockpit in Settings, under Notification access.",
            "Notification access ke bina main Google Maps ka route nahi dekh sakti. Settings mein Notification access se Cockpit ko allow kar dijiye.",
        ) + sent(nav)
    }

    /**
     * A stop asked for on a route Google Maps is guiding that she did not start: she cannot add to it (Maps takes no stop from
     * outside), and "there's no trip running" would be untrue. Null when no such route is running.
     */
    fun notMine(sight: MapsSight): String? = (sight as? MapsSight.Live)?.takeUnless { it.own }?.let {
        t(
            "Google Maps is guiding a route I didn't start, so I can't add a stop to it. " +
                "Add it in Maps, or tell me the destination again with the stop.",
            "Google Maps ka yeh route maine shuru nahi kiya, isliye main isme stop nahi jod sakti. " +
                "Maps mein jod dijiye, ya destination stop ke saath dobara boliye.",
        )
    }

    private fun sent(nav: NavSession?) =
        nav?.let { t(" I only know I sent you to ${it.label}.", " Bas itna pata hai ki maine ${it.label} ka route diya tha.") }.orEmpty()

    private fun live(asked: TripQuestion, sight: MapsSight.Live, nowMs: Long, zone: String): String {
        val g = sight.guide
        val q = if (asked == TripQuestion.Left) TripQuestion.TimeLeft else asked
        val time = g.timeLeft
        val arrive = g.arrival ?: g.minutesLeft?.let { clock(nowMs + it * MS_PER_MIN, zone) }
        // The last step: Maps counts down to "0 min" as the car reaches the door.
        if (q != TripQuestion.NextTurn && g.minutesLeft == null && time != null) return t("You're about there.", "Bas pahunch gaye.")
        return when (q) {
            TripQuestion.NextTurn -> next(g, sight.own)
            TripQuestion.TimeLeft, TripQuestion.Left -> timeLeft(time, arrive)
            TripQuestion.Arrival -> arrival(time, arrive)
            TripQuestion.DistanceLeft -> distanceLeft(g.distanceLeft, time, arrive)
        }
    }

    private fun timeLeft(time: String?, arrive: String?) = when {
        time != null && arrive != null -> t("About $time left. You'll arrive around $arrive.", "Lagbhag $time aur. $arrive tak pahunch jayenge.")
        time != null -> t("About $time left.", "Lagbhag $time aur.")
        arrive != null -> t("You'll arrive around $arrive.", "$arrive tak pahunch jayenge.")
        else -> unknown()
    }

    private fun arrival(time: String?, arrive: String?) = when {
        arrive != null && time != null -> t("Around $arrive, in about $time.", "Lagbhag $arrive tak, yaani $time mein.")
        arrive != null -> t("Around $arrive.", "Lagbhag $arrive tak.")
        else -> unknown()
    }

    private fun distanceLeft(far: String?, time: String?, arrive: String?) = when {
        far != null && time != null -> t("$far to go, about $time.", "$far aur, lagbhag $time.")
        far != null -> t("$far to go.", "$far aur.")
        // Maps' newer notification gives only the arrival time, no distance left.
        arrive != null -> t("Google Maps only shows the arrival: around $arrive.", "Google Maps sirf arrival dikha raha hai: lagbhag $arrive.")
        else -> unknown()
    }

    private fun next(g: NavGuide, own: Boolean): String {
        if (g.rerouting) return if (own) t("No turn right now, I'm finding a new route.", "Abhi koi turn nahi, naya route dhoondh rahi hoon.")
            else t("Google Maps is finding a new route.", "Google Maps naya route dhoondh raha hai.")
        if (g.starting) return t("Google Maps is just starting the route.", "Google Maps abhi route shuru kar raha hai.")
        val what = g.instruction.trim().trimEnd('.', '…')
        val d = g.distance ?: return t("Next: $what.", "Agla: $what.")
        // "In 300 m, turn left onto 100 Feet Road": Maps' own wording, a verb's first letter lowered after the comma. A road name
        // ("Kodigehalli Main Rd", Maps' older layout) keeps its capital: "In 1.2 km: Kodigehalli Main Rd."
        val verb = what.substringBefore(' ').lowercase() in VERBS
        return when {
            verb -> t("In $d, ${what.replaceFirstChar { it.lowercase() }}.", "$d mein: $what.")
            else -> t("In $d: $what.", "$d mein: $what.")
        }
    }

    private fun unknown() = t("Google Maps isn't showing that right now.", "Google Maps abhi yeh nahi dikha raha.")

    private companion object {
        const val MS_PER_MIN = 60_000L
        val VERBS = setOf(
            "turn", "head", "keep", "continue", "take", "make", "arrive", "exit", "merge", "slight", "sharp", "bear", "go", "towards",
            "toward", "at", "stay", "use", "enter", "leave",
        )
    }
}

/** The clock time [ms] falls at in [zone], as she says it ("9:47 PM"). */
private fun clock(ms: Long, zone: String): String {
    val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.of(ClockReplies.DEFAULT_ZONE))
    return DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(Instant.ofEpochMilli(ms).atZone(z))
}

/** The route as the chat model is told it: one line, or null when nothing is navigating and nothing needs saying. */
object TripFacts {
    fun line(sight: MapsSight?): String? = when (sight) {
        is MapsSight.Live -> {
            val g = sight.guide
            val who = if (sight.own) "The cockpit's map is navigating" else "Google Maps is navigating"
            val turn = if (sight.own && g.rerouting) "no turn yet, a new route is being worked out"
                else g.instruction.trim().trimEnd('.', '…') + g.distance?.let { " in $it" }.orEmpty()
            val left = listOfNotNull(g.timeLeft, g.distanceLeft?.let { "$it left" }, g.arrival?.let { "arriving $it" }).joinToString(", ")
            "$who: next, $turn" + (if (left.isNotEmpty()) "; $left" else "") + "."
        }
        MapsSight.NoListener -> "You cannot see Google Maps' route in this build: never guess the time or distance left."
        MapsSight.NoAccess -> "You cannot see Google Maps' route without Notification access: never guess the time or distance left."
        is MapsSight.Idle -> "Google Maps is not navigating."
        null -> null
    }
}
