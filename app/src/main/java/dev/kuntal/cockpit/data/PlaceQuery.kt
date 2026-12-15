package dev.kuntal.cockpit.data

/**
 * A place as a driver says it, made into what the place search understands. Speech brings fillers ("umm", "please", "the"), and
 * "nearest petrol pump" found nothing at all: the search engine reads every word as part of a name. So fillers and "nearest / near me"
 * are dropped, and everyday kinds of place (petrol pump, petrol bunk, hospital, ATM, medical shop ...) are asked for by the word the
 * map data uses. [nearest] is true for a kind of place or an explicit "nearest": then the closest one is meant, not the best known.
 * Pure: tested on the JVM.
 */
data class PlaceQuery(val text: String, val nearest: Boolean, val kind: Boolean) {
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
            val kind = KINDS.entries.firstOrNull { (_, says) -> text in says }?.key
            // A known kind is asked for by the map's own word; anything else keeps the driver's words (original letters kept).
            return if (kind != null) PlaceQuery(kind, nearest = true, kind = true) else PlaceQuery(keepCase(spoken, kept), near, kind = false)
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

        /** The map data's word for a kind of place, and what drivers in India call it. */
        private val KINDS = mapOf(
            "fuel" to setOf(
                "petrol pump", "petrol bunk", "petrol station", "petrol", "diesel", "fuel", "fuel station", "gas station", "petrol pamp",
                "pump", "bunk", "cng", "cng station", "cng pump",
            ),
            "hospital" to setOf("hospital", "hospitals", "emergency", "clinic hospital"),
            "pharmacy" to setOf("pharmacy", "medical shop", "medical store", "chemist", "medicals", "medical"),
            "atm" to setOf("atm", "cash machine", "atm machine"),
            "parking" to setOf("parking", "car parking", "parking lot"),
            "toilets" to setOf("toilet", "toilets", "washroom", "restroom", "loo"),
            "charging station" to setOf("ev charging", "charging station", "charger", "ev charger", "charging point"),
            "police" to setOf("police station", "police"),
        )
    }
}
