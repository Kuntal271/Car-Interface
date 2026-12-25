package dev.kuntal.cockpit.voice.core

/*
 * The drive score by voice: "how was my drive?", "drive score", "meri driving kaisi thi". Pure: the app hands in [DriveFacts] worked
 * out from the recorded trips (data/DriveScore.kt).
 */

/** What cost points on a drive. */
enum class DriveHabit { Braking, Starts, Idling, Speed }

/**
 * The last scored drive: its [score] (0 to 100), the habit that cost the most and how much of it ([worstCount]: hard stops or
 * starts, or minutes for idling and speed), and the week's average over [weekDrives] scored drives (null with none).
 */
data class DriveFacts(
    val score: Int,
    val worst: DriveHabit? = null,
    val worstCount: Int = 0,
    val weekAverage: Int? = null,
    val weekDrives: Int = 0,
)

/** The phrases, tried by [LocalGrammar] before screen names (so "drive score" is not the Drive screen). Input is already normalised. */
object DrivePhrases {
    fun parse(s: String): MegCommand? = if (s in REPORT) MegCommand.DriveReport else DriveTripPhrases.parse(s)

    private val REPORT = setOf(
        "how was my drive", "how was the drive", "how was my driving", "how did i drive", "how am i driving", "how is my driving",
        "how s my driving", "drive score", "my drive score", "driving score", "my driving score", "what s my drive score",
        "what is my drive score", "what s my driving score", "what is my driving score", "rate my drive", "rate my driving",
        "score my drive", "meri driving kaisi thi", "meri driving kaisi hai", "driving kaisi thi", "drive kaisi thi",
        "drive score kya hai", "drive score kitna hai", "driving score kitna hai", "driving score kya hai",
    )
}

/** Meg's drive score sentences, in the turn's language (Hinglish in Latin script). */
/** [carData]: false in Cockpit Lite, where drives are recorded by the GPS, not an adapter. */
class DriveReplies(private val lang: Lang, private val carData: Boolean = true) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun report(f: DriveFacts?): String {
        if (f == null && !carData) return t(
            "No scored drives yet. Your next drive gets a score by itself.", "Abhi koi scored drive nahi hai. Agli drive ka score apne aap banega.",
        )
        if (f == null) return t(
            "No scored drives yet. A drive gets a score once it's recorded with the OBD adapter connected.",
            "Abhi koi scored drive nahi hai. OBD adapter connected ho toh har drive ka score banta hai.",
        )
        val score = f.score.coerceIn(0, MAX)
        val head = t("Your last drive scored $score, ${grade(score)}.", "Pichli drive ka score $score hai, ${grade(score)}.")
        val tip = f.worst?.let { tip(it, f.worstCount.coerceAtLeast(0)) }?.let { " $it" }.orEmpty()
        val week = f.weekAverage?.takeIf { f.weekDrives > 1 }?.coerceIn(0, MAX)?.let {
            t(" This week you average $it over ${f.weekDrives} drives.", " Is hafte ${f.weekDrives} drives ka average $it hai.")
        }.orEmpty()
        return head + tip + week
    }

    private fun grade(score: Int) = when {
        score >= SMOOTH -> t("smooth", "bahut smooth")
        score >= GOOD -> t("good", "achha")
        score >= FAIR -> t("fair", "theek-thaak")
        else -> t("rough", "thoda rough")
    }

    private fun tip(h: DriveHabit, n: Int): String = when (h) {
        DriveHabit.Braking -> t("$n hard ${plural(n, "stop")} cost the most, so brake a little earlier.",
            "$n baar zor se brake laga, thoda pehle brake kijiye.")
        DriveHabit.Starts -> t("$n hard ${plural(n, "start")} cost the most, so pull away gently.",
            "$n baar tez start kiya, aaram se chalaiye.")
        DriveHabit.Idling -> t("$n ${plural(n, "minute")} of long stops with the engine on cost the most, so switch off when a stop looks long.",
            "$n minute lambe stop pe engine chalta raha, lamba rukna ho to band kar dijiye.")
        DriveHabit.Speed -> t("$n ${plural(n, "minute")} over the speed mark cost the most, so ease off a little.",
            "$n minute speed zyada thi, thoda dheere chalaiye.")
    }

    private fun plural(n: Int, word: String) = if (n == 1) word else word + "s"

    private companion object {
        const val MAX = 100
        const val SMOOTH = 90
        const val GOOD = 75
        const val FAIR = 60
    }
}
