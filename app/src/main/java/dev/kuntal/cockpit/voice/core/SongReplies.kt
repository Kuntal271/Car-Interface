package dev.kuntal.cockpit.voice.core

/** What Meg says about a song she was asked for, once it is known whether it plays ([dev.kuntal.cockpit.data.SongCheck]). */
class SongReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /** Shown, not spoken: the song itself is the answer. */
    fun playing(song: String) = t("Playing $song.", "$song chal raha hai.")

    /** Nothing is heard. [opened]: YouTube Music's own screen was opened for it. */
    fun notStarted(song: String, opened: Boolean) =
        t("$song hasn't started yet.", "$song abhi shuru nahi hua.") + if (opened) t(" YouTube Music is open.", " YouTube Music khula hai.") else ""

    /** Other music goes on, or the player gave an error. */
    fun didNotStart(song: String) = t("YouTube Music didn't start $song.", "YouTube Music ne $song shuru nahi kiya.")
}
