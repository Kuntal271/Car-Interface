package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.StopNote

/**
 * What she says about a stop on the way, from what the cockpit's own map really did with it (team maps' [StopNote], item 14): the
 * stop's name and the minutes it adds once the route is there, and the plain truth when it failed. "Nothing there" only after a real
 * search; with no signal she says so.
 */
class StopReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun say(note: StopNote): String = when (note) {
        is StopNote.Added -> if (note.addedMin <= 0) t("Added ${note.place.name} on the way; it adds no time.",
            "${note.place.name} raste mein jod diya; time nahi badhega.")
            else t("Added ${note.place.name} on the way; it adds ${note.addedMin} min.",
                "${note.place.name} raste mein jod diya; ${note.addedMin} minute zyada lagenge.")
        is StopNote.NotFound -> t("I found no ${note.query} near the route, so the route stays as it was.",
            "Raste ke paas koi ${note.query} nahi mila, route waisa hi hai.")
        is StopNote.NotSearched -> t("There's no signal to look for ${note.query}; the route goes on as it was.",
            "${note.query} dhoondhne ke liye signal nahi hai; route waisa hi chal raha hai.")
        is StopNote.NoRoute -> t("I found ${note.place.name}, but no route through it came back; the old route goes on.",
            "${note.place.name} mil gaya, par uske raste route nahi bana; purana route chal raha hai.")
        StopNote.TooMany -> t("That's three stops already, the most our map takes.", "Teen stop ho chuke hain, isse zyada nahi.")
        StopNote.NoTrip -> Replies(lang).noTrip()
        // team maps, drive finding 43: taken off before its route came
        is StopNote.Removed -> t("Okay, ${note.place.name} is off the route.", "Theek hai, ${note.place.name} route se hata diya.")
        is StopNote.Reached -> t("Here's ${note.place.name}; then on to ${note.next}.", "${note.place.name} aa gaya; ab ${note.next} ki taraf.")
    }
}
