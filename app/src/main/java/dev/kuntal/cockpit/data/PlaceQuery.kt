package dev.kuntal.cockpit.data

/**
 * A place as a driver says it, made into what the place search understands. Speech brings fillers ("umm", "please", "the"), and
 * "nearest petrol pump" found nothing at all: the search engine reads every word as part of a name. So fillers and "nearest / near me"
 * are dropped, and everyday kinds of place (petrol pump, petrol bunk, hospital, ATM, medical shop ...) are asked for by the word the
 * map data uses. [nearest] is true for a kind of place or an explicit "nearest": then the closest one is meant, not the best known.
 * Pure: tested on the JVM.
 */
data class PlaceQuery(val text: String, val nearest: Boolean, val osmType: String? = null) {
    /** A kind of place (petrol pump, ATM ...), not a name: only places of that kind count, closest first. */
    val kind: Boolean get() = osmType != null


    companion object {
        fun of(spoken: String): PlaceQuery {
            val words = spoken.lowercase().replace(PUNCT, " ").split(' ').filter { it.isNotBlank() }
            var near = false
            val kept = ArrayList<String>()
            var i = 0
            while (i < words.size) {
                val w = words[i]
                val two = if (i + 1 < words.size) "$w ${words[i + 1]}" else ""
                when {
                    two in NEAR_PAIRS -> { near = true; i += 2; continue }
                    w in NEAR_WORDS -> near = true
                    w !in FILLERS -> kept += w
                }
                i++
            }
            val text = kept.joinToString(" ")
            val kind = KINDS.firstOrNull { text in it.says }
            // A known kind is asked for by the map's own word; anything else keeps the driver's words (original letters kept).
            return if (kind != null) PlaceQuery(kind.word, nearest = true, osmType = kind.type) else PlaceQuery(keepCase(spoken, kept), near)
        }

        /** The kept words in the driver's own spelling ("MG Road", not "mg road"), so the result list reads as they said it. */
        private fun keepCase(spoken: String, kept: List<String>): String {
            val original = spoken.replace(PUNCT, " ").split(' ').filter { it.isNotBlank() }
            val left = kept.toMutableList()
            return original.filter { o -> left.indexOf(o.lowercase()).takeIf { it >= 0 }?.let { left.removeAt(it); true } ?: false }
                .joinToString(" ")
        }

        private val PUNCT = Regex("""[,.!?;:"“”]""")
        private val FILLERS = setOf(
            "umm", "um", "uh", "hmm", "please", "pls", "the", "a", "an", "any", "some", "to", "for", "me", "us", "hey", "meg",
            "ok", "okay", "karo", "jaana", "hai", "chalo",
        )
        private val NEAR_WORDS = setOf("nearest", "nearby", "closest", "nearer", "paas")
        private val NEAR_PAIRS = setOf("near me", "near by", "close by", "around me", "ke paas", "najdeek wala", "nazdeek wala")

        /** A kind of place: the word the search engine knows it by, its OpenStreetMap type, what to call one with no name, what drivers say. */
        class Kind(val word: String, val type: String, val label: String, val says: Set<String>)

        private val KINDS = listOf(
            Kind(
                "fuel", "fuel", "Petrol pump",
                setOf(
                    "petrol pump", "petrol bunk", "petrol station", "petrol", "diesel", "fuel", "fuel station", "gas station", "petrol pamp",
                    "pump", "bunk", "cng", "cng station", "cng pump",
                ),
            ),
            Kind("hospital", "hospital", "Hospital", setOf("hospital", "hospitals", "emergency")),
            Kind("pharmacy", "pharmacy", "Pharmacy", setOf("pharmacy", "medical shop", "medical store", "chemist", "medicals", "medical")),
            Kind("atm", "atm", "ATM", setOf("atm", "cash machine", "atm machine")),
            Kind("parking", "parking", "Parking", setOf("parking", "car parking", "parking lot")),
            Kind("toilets", "toilets", "Toilets", setOf("toilet", "toilets", "washroom", "restroom", "loo")),
            Kind(
                "charging station", "charging_station", "EV charging",
                setOf("ev charging", "charging station", "charger", "ev charger", "charging point"),
            ),
            Kind("police", "police", "Police station", setOf("police station", "police")),
        )

        /** What to call a place of OpenStreetMap [type] that has no name of its own ("Petrol pump", "ATM"); null for other types. */
        fun label(type: String): String? = KINDS.firstOrNull { it.type == type }?.label
    }
}
