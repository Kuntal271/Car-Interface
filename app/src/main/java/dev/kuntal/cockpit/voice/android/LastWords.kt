package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Mood

/**
 * Her voice, remembering what it last said, for "say that again": the reply of the last turn that spoke, all its sentences (a
 * streamed reply comes in parts), or the last alert. Only words really handed to the voice count. Main thread.
 */
class LastWords(private val inner: Mouth, private val turn: () -> Int) : Mouth by inner {
    /** Her last spoken words, or null when she has said nothing since the app started. */
    var text: String? = null
        private set
    var lang: Lang = Lang.En
        private set
    private var at = Int.MIN_VALUE

    override fun speak(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) {
        note(text, lang)
        inner.speak(text, lang, mood, onDone)
    }

    /** Words only shown, for "say that again". */
    fun shown(text: String, lang: Lang) = note(text, lang)

    private fun note(said: String, lang: Lang) {
        if (said.isBlank()) return
        val now = turn()
        text = if (now == at) listOfNotNull(text, said).joinToString(" ") else said
        this.lang = lang
        at = now
    }
}
