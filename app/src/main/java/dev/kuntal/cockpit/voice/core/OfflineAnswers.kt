package dev.kuntal.cockpit.voice.core

/**
 * What she can still answer herself when her chat cannot be reached. "How much fuel is left", "kitna petrol hai", "what's my range"
 * stay the chat's on purpose (it weaves the readings into an answer to what was really asked: "can I make it to Mysore?"), so with
 * no network they got "I can't reach my chat" although the car's readings were right there. Only then is this asked.
 */
object OfflineAnswers {
    /** The command that answers [text] from the car's own readings, or null when it is not a question about them. */
    fun carQuestion(text: String): MegCommand? {
        val words = LocalGrammar.normalize(text).split(' ').toSet()
        return when {
            // "Enough to reach Pune?" with no chat: the fuel reading itself, short, in the units Settings shows, not the whole car.
            words.any { it in FUEL_WORDS } -> MegCommand.CarQuery(if ("range" in words) CarTopic.Range else CarTopic.Fuel)
            words.any { it in CAR_WORDS } -> MegCommand.CarHealth
            else -> null
        }
    }

    private val FUEL_WORDS = setOf(
        "fuel", "petrol", "diesel", "tank", "tel", "range", "refuel", "refill", "filling", "fill", "bharwana", "पेट्रोल", "डीज़ल",
    )

    private val CAR_WORDS = setOf(
        "fuel", "petrol", "diesel", "tank", "range", "coolant", "battery", "engine", "temperature", "mileage", "पेट्रोल", "डीज़ल",
    )
}
