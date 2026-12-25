package dev.kuntal.cockpit.data

/** The language of the spoken directions (Settings > Maps): the driver's own, or always one. The arrows on screen stay English. */
enum class DirectionsLang(val label: String) { AsISpeak("As I speak"), English("English"), Hinglish("Hinglish") }

/**
 * The open navigation's directions in Hinglish, as a Bengaluru driver says them ("300 metre baad left lo, Hosur Road par", "gol chakkar
 * se doosra exit"). Built from the manoeuvre itself, never by translating the English line; road and place names are said as they are.
 * Each line is at most two words longer than its English one. Pure.
 */
object NavHinglish {
    /**
     * Whether directions are said in Hinglish: by the driver's choice ([DirectionsLang], As I speak by default, which follows the language
     * they last spoke to Meg in), and only with a Hindi voice on the unit ([hindiVoice]); otherwise English, as before.
     */
    fun wanted(choice: DirectionsLang, driver: dev.kuntal.cockpit.voice.core.Lang?, hindiVoice: Boolean): Boolean = hindiVoice && when (choice) {
        DirectionsLang.English -> false
        DirectionsLang.Hinglish -> true
        DirectionsLang.AsISpeak -> driver == dev.kuntal.cockpit.voice.core.Lang.Hinglish || driver == dev.kuntal.cockpit.voice.core.Lang.Hi
    }

    const val ARRIVED = "Aap pahunch gaye"
    const val NEW_ROUTE = "Naya route"
    const val NEEDS_SIGNAL = "Route se hat gaye. Naye route ke liye signal chahiye"
    const val GOOGLE_TOO = "Google Maps bhi abhi rasta bata raha hai. Uska route Google Maps mein band karein"

    /** The manoeuvre as a sentence of its own; [stop]: the name of a stop it arrives at (an arrival names the stop, never the destination). */
    fun say(s: Step, stop: String?): String {
        val road = s.road.trim()
        val on = if (road.isEmpty()) "" else ", $road par"
        return when (s.turn) {
            Turn.Depart -> if (road.isEmpty()) "Route par chalo" else "$road par chalo"
            Turn.Arrive -> stop?.let { "${it.trim()} aage hai" } ?: side(s.instruction)?.let { "Aapki manzil $it mein hai" } ?: "Aapki manzil aage hai"
            else -> TURNS[s.turn]?.let { "$it$on" } ?: roundabout(s, on)
        }
    }

    private fun roundabout(s: Step, on: String) =
        s.exit?.takeIf { it in 1..ORDINALS.size }?.let { "Gol chakkar se ${ORDINALS[it - 1]} exit$on" } ?: "Gol chakkar mein jaao$on"

    private val TURNS = mapOf(
        Turn.Straight to "Seedha chalo", Turn.Left to "Left lo", Turn.Right to "Right lo", Turn.SlightLeft to "Thoda left",
        Turn.SlightRight to "Thoda right", Turn.SharpLeft to "Tez left", Turn.SharpRight to "Tez right", Turn.UTurn to "U-turn lo",
    )

    /** "300 metre baad left lo, Hosur Road par": the line said ahead of the turn. */
    fun inDistance(distance: String, line: String) = "$distance baad ${line.replaceFirstChar { it.lowercaseChar() }}"

    /** ", phir right lo": the turn right after, when it comes soon. */
    fun then(line: String) = ", phir ${line.replaceFirstChar { it.lowercaseChar() }}"

    /** "Toit ka route shuru, 23 minute". */
    fun start(to: String, left: String) = "${to.trim()} ka route shuru" + if (left.isEmpty()) "" else ", $left"

    /** "Shell aa gaya. Ab Toit ki taraf." */
    fun reached(n: StopNote.Reached) = "${n.place.name.trim()} aa gaya. Ab ${n.next.trim()} ki taraf."

    /** "300 metre", "1.2 kilometre", "400 feet", "aadha mile": [RouteWords.distance] read aloud; Hindi keeps the unit singular. */
    fun distance(m: Double, miles: Boolean = false): String {
        val parts = RouteWords.distance(m, miles).split(' ')
        val num = parts[0].removeSuffix(".0")
        val unit = when (parts.getOrElse(1) { "" }) {
            "km" -> "kilometre"
            "mi" -> if (num == "0.5") return "aadha mile" else "mile"
            "ft" -> "feet"
            else -> "metre"
        }
        return "$num $unit"
    }

    /** "23 minute", "1 ghanta 5 minute", "2 ghante". */
    fun duration(s: Double): String = RouteWords.duration(s).split(' ').chunked(2).filter { it.size == 2 }.joinToString(" ") { (n, u) ->
        if (u == "h") (if (n == "1") "$n ghanta" else "$n ghante") else "$n minute"
    }

    private fun side(instruction: String) = listOf("left", "right").firstOrNull { instruction.endsWith("on the $it") }

    private val ORDINALS = listOf("pehla", "doosra", "teesra", "chautha", "paanchva", "chhatha", "saatva", "aathva")
}
