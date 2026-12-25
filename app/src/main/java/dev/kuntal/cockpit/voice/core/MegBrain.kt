package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import java.util.Locale

/*
 * Meg's harness: what she says to anything that is not a command ("I'm bored in this traffic", "tell me a joke", "yaar bura din
 * tha"), and what she does when talk means an action ("bhookh lagi hai"). Commands stay with LocalGrammar, instant and offline; the
 * rest goes to a small model through OpenRouter (docs/VOICE.md 2.5). The prompt is MegHarness.kt: who she is, what she knows, what
 * she can do (written from ActForms) and the talk so far, and a second round that tells the model what really happened. This file
 * has the model and the clean-up of what comes back. Pure: every part is a JVM test; the request itself is voice/android/BrainWire.kt.
 */

/** One exchange of the chat so far: what the driver said and what Meg answered. */
data class ChatTurn(val driver: String, val meg: String)

/** What Meg knows when she chats: the time ("Monday, 7:40 pm"), the car's readings, the trip, and her notes. */
data class BrainFacts(
    val time: String,
    val car: CarFacts? = null,
    val nav: NavSession? = null,
    val memos: List<Memo> = emptyList(),
    /** "Tum Hi Ho by Arijit Singh (paused)", when a player says. */
    val playing: String? = null,
    /** Where the car is and the weather there ([WorldFacts.sentence]); empty when unknown. */
    val world: String = "",
    /** The units the screens show: the car's readings are given in them. */
    val temp: TempUnit = TempUnit.C,
    val dist: SpeedUnit = SpeedUnit.KMH,
    /** The route a map is guiding, or that Google Maps' cannot be seen ([TripFacts.line]); null when the host cannot tell. */
    val maps: String? = null,
    /** Picks the fresh angle she gets for a joke this time ([MegHarness.spark]): any number, new for every request. */
    val seed: Int = 0,
    /** Cockpit's own screen in front with its key figures, and its settings ("which theme is on?"); empty when unknown. */
    val cockpit: String = "",
)

/**
 * A message to the model: role "system", "user", "assistant" or "tool". An assistant message that acted carries the [act] phrases
 * it sent; the tool message after it answers that call ([callId]).
 */
data class BrainMessage(val role: String, val content: String, val act: List<String> = emptyList(), val callId: String? = null)

/**
 * A chat reply as it will be spoken: [mood] from the tag the model put first (or from its words), [text] with no tag left. [asks]:
 * she asked the driver something and waits for the answer (the model's [asking] tag, or failing that a question mark at the end).
 */
data class BrainReply(val mood: Mood, val text: String, val asks: Boolean = false)

/**
 * One answer from the brain: what she says ([reply], null when she only acts) and what she does ([commands], phrases in her own
 * grammar, "navigate to Indiranagar", "play Arijit Singh"). The phrases go through [LocalGrammar] and [Planner] like anything the
 * driver says, so the model can never do something the grammar cannot.
 */
data class BrainTurn(val reply: BrainReply?, val commands: List<String>)

/** What one question to the brain came to. */
sealed interface BrainAnswer {
    /** It answered: [turn], and the messages it was sent ([sent]), which a second round ([MegHarness.report]) continues. */
    data class Said(
        val turn: BrainTurn,
        val sent: List<BrainMessage>,
        /** What she already said of [turn]'s words while the reply streamed ([StreamHold]); the rest is still to be said. */
        val spoken: String = "",
    ) : BrainAnswer
    /** No network, too slow, or the service failed. */
    data object Unreachable : BrainAnswer
    /** OpenRouter turned the key down (revoked). */
    data object KeyRefused : BrainAnswer
    /** The OpenRouter account has no credit left, or the key reached its spending limit: it works again once there is some. */
    data object NoCredit : BrainAnswer
    /** It answered with nothing she can say or do. */
    data object Empty : BrainAnswer
}

/** What she says once the brain's commands were planned and carried out. */
sealed interface Telling {
    /** The brain's own first words: everything it said it would do was done. */
    data class Words(val reply: BrainReply) : Telling
    /** A second round: [happened] goes back to the model; [fallback] is said when it does not answer in time. */
    data class Retell(val happened: String, val fallback: String) : Telling
    /** The planner asks a question (which Rahul?): its words, cards and hint, as for any command. */
    data object Asks : Telling
    data object Close : Telling
}

object MegBrain {
    /**
     * Tencent Hy4 Flash: about a second to a reply and $0.00004 a reply, natural in Hinglish, and the best at picking the right
     * action of the models tried (docs/VOICE.md 2.5).
     */
    const val MODEL = "tencent/hy4-flash"
    /** Who made [MODEL], named in Settings (night round M37, backlog 15): OpenRouter runs it, so the words go "via OpenRouter". */
    const val MODEL_MAKER = "Tencent"
    const val MAX_TOKENS = 120
    const val TEMPERATURE = 0.8

    /** The one tool she has: carry out commands, as phrases her grammar knows. */
    const val TOOL = "act"

    /** The call id the second round answers. The model's own id is not kept: one call per turn, and some providers send none. */
    const val CALL_ID = "act_1"

    /** At most this many commands from one answer: a reply is a sentence or two, not a script. */
    const val MAX_COMMANDS = 4

    /** The chat she remembers: the last few exchanges, and none after a pause this long (a new drive, a new subject). */
    const val MAX_TURNS = 6
    const val FORGET_AFTER_MS = 5 * 60_000L

    private const val MAX_CHARS = 260
    private const val MAX_COMMAND_CHARS = 120

    /**
     * What came back, ready to speak: the mood tag taken off the front, markdown, emoji and Devanagari-free text kept short (a long
     * answer is cut at the last sentence that fits). Null when nothing sayable is left.
     */
    fun reply(raw: String?): BrainReply? = reply(raw, MAX_CHARS)

    /** [reply] kept within [maxChars]: the rest of a reply whose first sentences were already spoken ([StreamHold]). */
    fun reply(raw: String?, maxChars: Int): BrainReply? {
        val s = raw?.trim().orEmpty()
        // "[Hinglish? The driver used Hindi words...": the model thinking aloud, which must never be spoken.
        if (REASONING.containsMatchIn(s.take(REASONING_LOOK))) return null
        // Leading tags, in any order: a tone ("[warmly]") and "[asking]" when she waits for an answer.
        val tags = LEADING_TAGS.find(s)?.value.orEmpty()
        val names = TAG.findAll(tags).map { it.groupValues[1].lowercase(Locale.US).trim() }.toList()
        val mood = names.firstNotNullOfOrNull { TAGS[it] }
        val text = clean(s.substring(tags.length), maxChars)
        // A reply in Devanagari leaves only its "।" once the script is taken out: punctuation alone is silence, not an answer.
        if (text.none(Char::isLetterOrDigit)) return null
        // "[asking]" now and then comes at the end ("...something soothing? [asking]"): it still means she waits for the answer.
        val askingLate = TAG.findAll(s.substring(tags.length)).any { it.groupValues[1].lowercase(Locale.US).trim() == ASKING }
        return BrainReply(mood ?: Mood.of(text), text, asks = ASKING in names || askingLate || text.endsWith("?"))
    }

    /** The turn from the model's text and the commands its tool call carried; null when there is neither. */
    fun turn(raw: String?, commands: List<String>): BrainTurn? {
        val said = commands.map { it.trim() }.filter { it.isNotEmpty() && it.length <= MAX_COMMAND_CHARS }.take(MAX_COMMANDS)
        val r = reply(raw)
        return if (r == null && said.isEmpty()) null else BrainTurn(r, said)
    }

    /** What goes into the chat history for her side of [t]: her words, or what she did when she only acted. */
    fun remembered(t: BrainTurn): String = t.reply?.text ?: t.commands.joinToString("; ", prefix = "(did: ", postfix = ")")

    /** Whether [raw] opens like the model thinking aloud ("[Hinglish? The driver used..."), which is never spoken. */
    fun thinking(raw: String): Boolean = REASONING.containsMatchIn(raw.trim().take(REASONING_LOOK))

    /** The most of one reply she says. */
    const val MAX_REPLY_CHARS = MAX_CHARS

    private fun clean(s: String, maxChars: Int = MAX_CHARS): String {
        val plain = AnswerScript.latin(s.replace(BOLD, "$1").replace(STAGE, "").replace(MARKUP, "").replace(EMOJI, "")).replace(NON_LATIN, "").replace(TAG, "")
            .replace(SPACE, " ").trim()
        if (plain.length <= maxChars) return plain
        if (maxChars <= 0) return ""
        val cut = plain.take(maxChars)
        val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        return if (end > 0) cut.take(end + 1) else cut.substringBeforeLast(' ') + "."
    }

    const val CHAT_ON = "Chat's on. Talk to me about anything, just start with Hey Meg."
    const val NEEDS_KEY = "I can't chat yet: this version of the app was built without an OpenRouter key."

    /** When the chat could not be reached: no network, or the key was refused. */
    fun offline(lang: Lang): String = if (lang == Lang.En) {
        "I can't reach my chat right now, but quick commands still work."
    } else {
        "Abhi chat se connect nahi ho pa rahi, par quick commands chal rahe hain."
    }

    /**
     * When her chat said it did something but sent no command, and asked again still did not: nothing happened, and she says so
     * instead of the claim ([MegClaims.claims]).
     */
    fun didNotDo(lang: Lang): String = if (lang == Lang.En) {
        "Sorry, I didn't actually do that. Try saying it as a quick command, like navigate to the airport."
    } else {
        "Sorry, maine woh kiya nahi. Quick command ki tarah bolo, jaise navigate to the airport."
    }

    /** The reply broke off after she had begun saying it: a short word, not silence. */
    fun lostLine(lang: Lang): String = if (lang == Lang.En) "Sorry, I lost the line there." else "Sorry, line kat gayi."

    /** When OpenRouter refused the key: it was revoked or has run out of credit. */
    fun keyRefused(lang: Lang): String = if (lang == Lang.En) {
        "My chat key isn't working any more. The app needs to be rebuilt with a new OpenRouter key."
    } else {
        "Mera chat key ab kaam nahi kar raha. App ko naye OpenRouter key ke saath dobara build karna hoga."
    }


    private val TAGS = mapOf(
        "warmly" to Mood.Warm, "cheerfully" to Mood.Cheerful, "playfully" to Mood.Playful, "excited" to Mood.Cheerful,
        "concerned" to Mood.Concerned, "gently" to Mood.Calm, "calmly" to Mood.Calm, "apologetic" to Mood.Sorry, "sympathetic" to Mood.Calm,
    )
    private val TAG = Regex("""\[([a-zA-Z ]{2,20})]\s*""")
    private val LEADING_TAGS = Regex("""^(?:\[[a-zA-Z ]{2,20}]\s*)+""")
    const val ASKING = "asking"
    /** "**Tum Hi Ho**": what she recommends, set in bold: the words stay. */
    private val BOLD = Regex("""\*\*([^*\n]+)\*\*""")
    /** "*plays a romantic song*": stage directions some models add; never spoken. With a capital it is a name ("*Truffles in
     * Koramangala*"); Hindi letters have none. */
    private val STAGE = Regex("""\*(?=[\p{Ll}\p{Lo}])[^*\n]{0,80}\s[^*\n]{0,80}\*""")
    private val MARKUP = Regex("""[*_#`>~]+""")
    internal val EMOJI = Regex("""[\x{1F000}-\x{1FFFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]""")
    /**
     * The prompt asks for Latin script, yet a word of Devanagari or Chinese ("road pe滚动") slips through now and then: the voice
     * would read it as nothing or as noise, and the caption would show it. Letters of any other script are dropped.
     */
    private val NON_LATIN = Regex("""[[\p{L}\p{M}]&&[^\p{IsLatin}\p{IsInherited}]]+""")
    private val SPACE = Regex("""\s+""")
    private val REASONING = Regex("""^\[[^\]]{21}|\b(the driver (said|used|wants|is asking)|I should respond|No act\.)""", RegexOption.IGNORE_CASE)
    private const val REASONING_LOOK = 120
}

/** Her answer in the letters she speaks from. */
private object AnswerScript {
    /**
     * Hindi letters in her answer read out as Hinglish: cut, a lost "नहीं" or "मत" turned the meaning round (night M7). A word given
     * in both scripts side by side is said once.
     */
    fun latin(s: String): String = HinglishScript.toLatin(
        HINDI_FIRST.replace(s) { m -> if (same(m.groupValues[1], m.groupValues[2])) m.groupValues[2] else m.value }
            .replace(LATIN_FIRST) { m -> if (same(m.groupValues[2], m.groupValues[1])) m.groupValues[1] else m.value },
    )

    private fun same(hindi: String, latin: String) = HinglishScript.toLatin(hindi).equals(latin, ignoreCase = true)

    private val HINDI_FIRST = Regex("([\\u0900-\\u0963]+) ([A-Za-z]+)")
    private val LATIN_FIRST = Regex("([A-Za-z]+) ([\\u0900-\\u0963]+)")
}
