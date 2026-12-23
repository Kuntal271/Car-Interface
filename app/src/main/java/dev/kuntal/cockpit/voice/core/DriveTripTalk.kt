package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Units
import java.util.Locale

/** A trip as she tells it: its name from the saved places ("Home to Work", null when neither end was seen), length and time. */
data class DriveTrip(val label: String?, val km: Double, val minutes: Int)

/**
 * "How long was my drive to work", "office ka drive kitna tha": the latest trip with that end, by the trips' names (team car's
 * TripEnds); "how long was my last drive": the latest of all. None with that end: she says so. Pure: the trips come from the host.
 */
object DriveTripPhrases {
    fun parse(s: String): MegCommand? {
        val m = FORMS.firstNotNullOfOrNull { it.matchEntire(s) } ?: return null
        // not every form has both groups: a Hinglish place is where the drive went
        val way = runCatching { m.groups["way"]?.value }.getOrNull()
        val kind = runCatching { m.groups["place"]?.value }.getOrNull()?.let { if (it in HOME) SavedKind.Home else SavedKind.Work }
        return if (way == "from") MegCommand.LastDrive(from = kind) else MegCommand.LastDrive(to = kind)
    }

    private val HOME = setOf("home", "ghar")
    private const val PLACE = "(?<place>home|work|office|ghar|daftar)"
    private const val TRIP = "(?:drive|trip|commute|journey|ride)"
    private val FORMS = listOf(
        Regex("^how (?:long|far) was (?:my |the )?(?:last |latest )?$TRIP(?: (?<way>to|from) (?:the )?$PLACE)?$"),
        Regex("^how (?:long|far) did (?:my |the )?(?:last )?$TRIP (?<way>to|from) (?:the )?$PLACE take$"),
        Regex("^how (?:long|far) did i drive (?<way>to|from) (?:the )?$PLACE(?: last time| today)?$"),
        Regex("^$PLACE (?:ka|ki|tak ka|tak ki|wala|wali) (?:drive|trip|safar) (?:kitna|kitni|kitne) ?(?:lamba|lambi|der|time|minute)? ?" +
            "(?:ka|ki)? ?(?:tha|thi)$"),
        Regex("^$PLACE (?:tak|jaane mein|pahunchne mein) kitna (?:time|samay|der) laga(?: tha)?$"),
        Regex("^(?:last|pichla|pichhla|aakhri) (?:drive|trip) kitna (?:lamba |der |time )?(?:tha|thi)$"),
    )
}

/** Her words for a trip. */
class DriveTripReplies(private val lang: Lang, private val dist: SpeedUnit) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun plan(cmd: MegCommand.LastDrive, ctx: PlanContext): Outcome {
        val trip = ctx.lastDrive(cmd.to, cmd.from) ?: return Outcome.Say(none(cmd.to ?: cmd.from, cmd.from != null))
        return Outcome.Say(tell(trip))
    }

    /** "Your drive from Home to Work: 12 km in 34 minutes"; without names, "Your last drive: ...". */
    fun tell(trip: DriveTrip): String {
        val d = String.format(Locale.US, "%.1f", Units.distance(trip.km, dist)).removeSuffix(".0")
        val unit = if (dist == SpeedUnit.MPH) "miles" else "km"
        val name = trip.label?.let(::named)
        return if (name == null) t("Your last drive: $d $unit in ${trip.minutes} minutes.", "Aapki pichhli drive: $d $unit, ${trip.minutes} minute.")
        else t("Your drive $name: $d $unit in ${trip.minutes} minutes.", "Aapki drive ($name): $d $unit, ${trip.minutes} minute.")
    }

    /** "Home to Work" is "from Home to Work"; "From Home" and "To Work" read on as they are, lower-cased. */
    private fun named(label: String): String = when {
        label.startsWith("From ") || label.startsWith("To ") -> label.replaceFirstChar { it.lowercase() }
        label.endsWith(" and back") -> "from $label"
        else -> "from $label"
    }

    private fun none(kind: SavedKind?, from: Boolean): String {
        val place = when (kind) { SavedKind.Home -> t("Home", "Ghar"); SavedKind.Work -> t("Work", "Office"); null -> null }
        return when {
            place == null -> t("There's no drive on record yet.", "Abhi tak koi drive record nahi hui.")
            from -> t("I have no drive from $place on record.", "$place se koi drive record mein nahi hai.")
            else -> t("I have no drive to $place on record.", "$place tak koi drive record mein nahi hai.")
        }
    }
}
