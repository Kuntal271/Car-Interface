package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SpeedUnit
import java.util.Locale
import kotlin.math.roundToInt

/*
 * "Where did I park?" without having told her: the app notes the spot when a recorded trip ends (data/Parking.kt), and here it is
 * said: a newer note about parking first ("level 3, pillar B12"), then how long ago and how far from here. "Walk there" opens
 * walking directions in Google Maps: the only time the spot leaves the unit. "Forget where I parked" deletes it and the notes about it.
 */

/** The spot the car was left at, as the app sees it now: [metres] from here (null: no position now), [atMs] when. */
data class ParkedFacts(val lat: Double, val lon: Double, val atMs: Long, val metres: Int?)

/** "Walk there", "walk to my car": walking directions to where the car was left. */
data object WalkToCar : MegCommand

/** Delete the spot where the car was left (data/Parking.kt). */
data object ForgetParked : Effect

/** What the app knows about where the car was left; its host implements it beside MegHost. */
interface ParkedHost {
    /** The spot, with how far from here; null when no spot is kept. Off the main thread. */
    fun parked(): ParkedFacts?
    /** Deletes the kept spot; false when there was none. */
    fun forgetParked(): Boolean
}

/** "walk there", "take me to my car", "gaadi tak le chalo". Input is normalised. */
object ParkingPhrases {
    fun parse(s: String): MegCommand? = if (s in WALK) WalkToCar else null

    private val WALK = setOf(
        "walk there", "walk to my car", "walk to the car", "take me to my car", "take me back to my car", "take me to the car",
        "walking directions to my car", "walking directions to the car", "directions to my car", "show me where i parked",
        "navigate to my car", "gaadi tak le chalo", "gaadi tak chalo", "car tak le chalo",
    )
}

object ParkingTalk {
    private const val ROUND_M = 10
    private const val KM = 1_000
    private const val METRES_PER_MILE = 1_609.344

    /** "Where did I park": the noted spot with its note, or null for any other note question (the notes answer it). */
    fun recall(cmd: MegCommand.Recall, ctx: PlanContext): Outcome? {
        if (cmd.query != MemoryPhrases.PARK) return null
        val spot = ctx.parked()
        val note = Memory.find(ctx.memos(), MemoryPhrases.PARK).firstOrNull()
        val m = MemoryReplies(ctx.lang)
        if (spot == null) {
            return note?.let { Outcome.Say(m.recall(it, ctx.nowMs())) }
                ?: Outcome.Say(t(ctx.lang, "I don't know where you parked: there was no GPS position when the last drive ended.",
                    "Pata nahi gaadi kahan park hui: pichhli drive khatam hui tab GPS position nahi thi."))
        }
        // a note about parking newer than the spot is what the driver added there ("level 3"): said first
        val first = note?.takeIf { it.atMs >= spot.atMs }
            ?.let { Memory.toYou(it.text, ctx.lang).replaceFirstChar { c -> c.uppercase(Locale.US) } + ". " }.orEmpty()
        val far = spot.metres?.let { t(ctx.lang, ", ${distance(it, ctx.dist)} from here", ", yahan se ${distance(it, ctx.dist)}") }.orEmpty()
        val walk = t(ctx.lang, " Say \"walk there\" for directions.", " Raasta chahiye toh boliye \"walk there\".")
        val ago = m.ago(ctx.nowMs() - spot.atMs)
        return Outcome.Say(first + t(ctx.lang, "You parked $ago", "Aapne $ago park kiya") + far + "." + walk)
    }

    /** "Forget where I parked": the spot and the notes about parking. Null for any other forget. */
    fun forget(cmd: MegCommand.Forget, ctx: PlanContext): Outcome? {
        if (cmd.all || cmd.query?.contains(MemoryPhrases.PARK) != true) return null
        val notes = Memory.find(ctx.memos(), MemoryPhrases.PARK).map { it.id }.toSet()
        val effects = listOfNotNull(ForgetParked, notes.takeIf { it.isNotEmpty() }?.let { Effect.Forget(it) })
        return Outcome.Done(effects, t(ctx.lang, "Done, I've forgotten where you parked.", "Theek hai, park wali jagah bhool gayi."))
    }

    /** Walking directions to the spot in Google Maps, or why not. */
    fun walk(ctx: PlanContext): Outcome {
        val s = ctx.parked() ?: return Outcome.Say(t(ctx.lang, "I don't know where you parked.", "Pata nahi gaadi kahan park hui."))
        val at = String.format(Locale.US, "%.6f,%.6f", s.lat, s.lon)
        val url = "https://www.google.com/maps/dir/?api=1&destination=$at&travelmode=walking"
        return Outcome.Done(listOf(Effect.OpenUrl(url, TaskSpecs.GOOGLE_MAPS, "geo:$at?q=$at")),
            t(ctx.lang, "Walking directions to your car in Google Maps.", "Google Maps mein gaadi tak ka raasta."))
    }

    /** "300 metres", "1.2 km", "0.2 miles". */
    fun distance(m: Int, u: SpeedUnit): String = when {
        u == SpeedUnit.MPH -> String.format(Locale.US, "%.1f miles", m / METRES_PER_MILE)
        m < KM -> "${(m / ROUND_M.toDouble()).roundToInt() * ROUND_M} metres"
        else -> String.format(Locale.US, "%.1f km", m / KM.toDouble())
    }

    private fun t(lang: Lang, en: String, hi: String) = if (lang == Lang.En) en else hi
}
