package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.SavedWords

/**
 * What she says when "take me home" or "navigate to work" finds nothing saved on the cockpit's map (team maps' item 1): the trip went
 * to Google Maps, which knows the driver's own Home, and she says where to save it here. English, and Hinglish in Latin script.
 */
object SavedPlaceTalk {
    /** [place]: the words said ("Home", "Office"); [failed]: why Google Maps did not open either, or null when it did. */
    fun notSaved(lang: Lang, place: String, failed: String?): String {
        val kind = SavedWords.of(place) ?: SavedKind.Home
        val en = lang == Lang.En
        val name = if (en) kind.label else if (kind == SavedKind.Home) "Ghar" else "Office"
        val head = if (en) "$name isn't saved on our map yet" else "$name abhi humare map pe save nahi hai"
        val how = if (en) "To save it, open the map's search and tap Set ${kind.label.lowercase()}."
            else "Save karne ke liye map ki search mein Set ${kind.label.lowercase()} dabaiye."
        val trip = when {
            failed != null -> if (en) ", and Google Maps didn't open. $failed" else ", aur Google Maps bhi nahi khula. $failed"
            else -> if (en) ", so Google Maps is taking you there." else ", isliye Google Maps le chalega."
        }
        return "$head$trip $how"
    }
}
