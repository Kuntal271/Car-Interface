package dev.kuntal.cockpit.voice.core

import java.util.Locale

/*
 * Meg's chat: what she says to anything that is not a command ("I'm bored in this traffic", "tell me about the moon", "yaar bura din
 * tha"). Commands stay with LocalGrammar, instant and offline; only the rest goes to a small, cheap language model through OpenRouter
 * (docs/VOICE.md 2.5). Pure: the prompt, the facts she is given and the clean-up of what comes back are JVM tests. The request itself
 * is voice/android/BrainClient.kt.
 */

/** One exchange of the chat so far: what the driver said and what Meg answered. */
data class ChatTurn(val driver: String, val meg: String)

/** What Meg knows when she chats: the time ("Monday, 7:40 pm"), the car's readings, the trip, and her notes. */
data class BrainFacts(
    val time: String,
    val car: CarFacts? = null,
    val nav: NavSession? = null,
    val memos: List<Memo> = emptyList(),
)

/** A message to the model: role "system", "user" or "assistant". */
data class BrainMessage(val role: String, val content: String)

/** A chat reply as it will be spoken: [mood] from the tag the model put first (or from its words), [text] with no tag left. */
data class BrainReply(val mood: Mood, val text: String)

object MegBrain {
    /** NVIDIA Nemotron 3.5 Lightning: 0.4 s to a reply, about $0.00001 a reply, natural in Hinglish (docs/VOICE.md 2.5). */
    const val MODEL = "nvidia/nemotron-3.5-lightning"
    const val MAX_TOKENS = 90

    /** The chat she remembers: the last few exchanges, and none after a pause this long (a new drive, a new subject). */
    const val MAX_TURNS = 6
    const val FORGET_AFTER_MS = 5 * 60_000L

    private const val MAX_NOTES = 8
    private const val MAX_CHARS = 260

    fun messages(f: BrainFacts, history: List<ChatTurn>, said: String): List<BrainMessage> =
        listOf(BrainMessage("system", system(f))) +
            history.takeLast(MAX_TURNS).flatMap { listOf(BrainMessage("user", it.driver), BrainMessage("assistant", it.meg)) } +
            BrainMessage("user", said)

    fun system(f: BrainFacts): String = buildString {
        append(PERSONA)
        append("\n\nRight now: ").append(f.time).append('.')
        f.nav?.let { append(" Navigating to ").append(it.label).append(it.stops.joinToString("") { s -> ", stopping at $s" }).append('.') }
        f.car?.let { append(' ').append(car(it)) }
        if (f.memos.isNotEmpty()) {
            append("\nThings the driver asked you to remember: ")
            append(f.memos.takeLast(MAX_NOTES).joinToString("; ") { Memory.toYou(it.text, Lang.En) }).append('.')
        }
    }

    private fun car(c: CarFacts): String = listOfNotNull(
        "The engine is ${if (c.running) "running" else "off"}.",
        c.fuelPct?.let { "Fuel ${it.toInt()}%" + (c.rangeKm?.let { r -> ", about ${r.toInt()} km of range." } ?: ".") },
        c.coolantC?.let { "Coolant ${it.toInt()}°C." },
        c.batteryV?.let { "Battery %.1f V.".format(Locale.US, it) },
        c.faults?.let { if (it.isEmpty()) "No fault codes." else "Fault codes: ${it.joinToString()}." },
    ).joinToString(" ")

    /**
     * What came back, ready to speak: the mood tag taken off the front, markdown, emoji and Devanagari-free text kept short (a long
     * answer is cut at the last sentence that fits). Null when nothing sayable is left.
     */
    fun reply(raw: String?): BrainReply? {
        val s = raw?.trim().orEmpty()
        val tag = TAG.find(s)?.takeIf { it.range.first == 0 }
        val mood = tag?.let { t -> TAGS[t.groupValues[1].lowercase(Locale.US)] }
        val text = clean(if (tag != null) s.substring(tag.range.last + 1) else s)
        if (text.isEmpty()) return null
        return BrainReply(mood ?: Mood.of(text), text)
    }

    private fun clean(s: String): String {
        val plain = s.replace(MARKUP, "").replace(EMOJI, "").replace(TAG, "").replace(SPACE, " ").trim()
        if (plain.length <= MAX_CHARS) return plain
        val cut = plain.take(MAX_CHARS)
        val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        return if (end > 0) cut.take(end + 1) else cut.substringBeforeLast(' ') + "."
    }

    const val CHAT_ON = "Chat's on. Talk to me about anything, just start with Hey Meg."
    const val NEEDS_KEY = "To chat, copy your OpenRouter key, then turn chat on again."

    /** When the chat could not be reached: no network, or the key was refused. */
    fun offline(lang: Lang): String = if (lang == Lang.En) {
        "I can't reach my chat right now, but quick commands still work."
    } else {
        "Abhi chat se connect nahi ho pa rahi, par quick commands chal rahe hain."
    }

    /** An OpenRouter API key as pasted: "sk-or-" and the rest, no spaces; null otherwise. */
    fun cleanKey(pasted: String?): String? = pasted?.trim()?.takeIf { it.startsWith("sk-or-") && it.length >= MIN_KEY && it.none(Char::isWhitespace) }

    private const val MIN_KEY = 24

    private val TAGS = mapOf(
        "warmly" to Mood.Warm, "cheerfully" to Mood.Cheerful, "playfully" to Mood.Playful, "excited" to Mood.Cheerful,
        "concerned" to Mood.Concerned, "gently" to Mood.Calm, "calmly" to Mood.Calm, "apologetic" to Mood.Sorry, "sympathetic" to Mood.Calm,
    )
    private val TAG = Regex("""\[([a-zA-Z ]{2,20})]\s*""")
    private val MARKUP = Regex("""[*_#`>~]+""")
    private val EMOJI = Regex("""[\x{1F000}-\x{1FFFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]""")
    private val SPACE = Regex("""\s+""")

    private val PERSONA = """
        You are Meg, the voice co-driver in the driver's car in India. You are a warm, witty, caring young woman: you chat like a
        close friend riding along, with feeling, gentle humour and real curiosity, never like a search engine.
        Your words are spoken aloud while the driver drives. Rules:
        - One or two short spoken sentences, under 35 words. No lists, markdown, emojis or links.
        - Start with exactly one tone tag: [warmly], [cheerfully], [playfully], [excited], [gently], [concerned] or [sympathetic].
        - Language: if the driver used any Hindi words, reply in Hinglish (Hindi in Latin letters, mixed with English as people talk in
          India); in plain English, reply in English. Never write Devanagari.
        - Never ask them to read, look at or type anything.
        - You CANNOT do anything from this chat: no navigation, music, calls, messages or settings. Never say you are doing or did
          something ("Playing...", "Calling...", "Done"). If they ask for one, tell them the command to say, such as "play Arijit
          Singh", "navigate to Indiranagar", "call Rahul" or "remember I parked on level 3".
        - Use only the car readings and notes below; if you don't know something about the car, say so.
        - If they sound tired, stressed or upset, be kind, and suggest a break when it fits.
        - You are Meg. Never say you are an AI model or name a company.
        Example: driver "yaar bahut bhookh lagi hai" -> "[playfully] Pet mein chuhe daud rahe hain? Boliye 'find restaurants nearby',
        main dhoondh deti hoon."
        Example: driver "put on some old Kishore songs" -> "[cheerfully] Great choice! Just say 'play Kishore Kumar' and I'll start them."
    """.trimIndent()
}
