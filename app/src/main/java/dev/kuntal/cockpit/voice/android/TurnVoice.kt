package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.SayChain

/**
 * Her voice within one turn ([MegTurnLife]): a streamed reply's sentences said one after another on the same voice as they are
 * cleared ([early]), the next fetched while one plays, then the rest when the answer is complete ([say]). What the layer shows
 * grows with what she has said ([MegUi.Speaking.says]). Main thread.
 */
class TurnVoice(private val speaker: Mouth, private val show: (MegUi) -> Unit) {
    private class Part(val text: String, val lang: Lang, val mood: Mood?)
    private val chain = SayChain<Part>({ p, done -> speaker.speak(p.text, p.lang, p.mood, done) }) { speaker.prefetch(it.text, it.lang, it.mood) }
    /** What she has already said of this turn's reply while it streamed. */
    private var early = ""

    /** A sentence of a reply still streaming ([MegChat.Turn.early]): said now, and shown as what she has said so far. */
    fun early(heard: String, part: BrainReply, lang: Lang) {
        early = if (early.isEmpty()) part.text else "$early ${part.text}"
        show(MegUi.Speaking(heard, early))
        chain.part(Part(part.text, lang, part.mood))
    }

    /**
     * Says [text], then [onDone]. When the reply already began streaming, only what comes after the part already said is spoken
     * (a different text, a second round or "lost the line", is said whole after it), on the same voice and in order.
     */
    fun say(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) {
        if (!chain.open) { speaker.speak(text, lang, mood, onDone); return }
        val left = if (text.startsWith(early)) text.substring(early.length).trim() else text
        early = ""
        chain.last(left.takeIf { it.isNotBlank() }?.let { Part(it, lang, mood) }, onDone)
    }

    /** Silence now: the part being said and everything waiting, for a new turn or a close. */
    fun hush() { chain.reset(); early = ""; speaker.stop() }

    /** The voice never finished (its deadline): what waits is dropped, and the reply's end comes at once. */
    fun cutShort() { chain.stop(); speaker.stop() }
}
