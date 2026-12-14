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

/**
 * One answer from the brain: what she says ([reply], null when she only acts) and what she does ([commands], phrases in her own
 * grammar, "navigate to Indiranagar", "play Arijit Singh"). The phrases go through [LocalGrammar] and [Planner] like anything the
 * driver says, so the model can never do something the grammar cannot.
 */
data class BrainTurn(val reply: BrainReply?, val commands: List<String>)

object MegBrain {
    /**
     * Tencent Hy4 Flash: about a second to a reply and $0.00004 a reply, natural in Hinglish, and it picked the right action for 13 of
     * 13 test requests (Nemotron Lightning missed "remember ..." and "kuch romantic bajao"; docs/VOICE.md 2.5).
     */
    const val MODEL = "tencent/hy4-flash"
    const val MAX_TOKENS = 120

    /** The one tool she has: carry out commands, as phrases her grammar knows. */
    const val TOOL = "act"
    const val TOOL_ABOUT = "Carry out things in the car. Each command is one short English phrase in exactly one of these forms: " +
        "'navigate to <place>', 'take me home', 'add a stop at <place>', 'stop navigation', 'find <thing> nearby', " +
        "'play <song, artist, album or mood>', 'play <video> on youtube', 'pause', 'resume', 'next song', 'previous song', " +
        "'volume <0-30>', 'volume up', 'volume down', 'mute', 'unmute', 'call <contact name>', 'message <name> saying <text>', " +
        "'remember <fact>', 'forget <fact>', 'what do you remember', 'open <home|media|vehicle|trips|settings|maps and music>', " +
        "'check the car' (fuel, range, temperature, battery, fault codes), 'what is my mileage', 'when is my next service', " +
        "'how was my driving', 'log <litres> litres for <rupees> rupees'."

    /** At most this many commands from one answer: a reply is a sentence or two, not a script. */
    const val MAX_COMMANDS = 4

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

    /** The turn from the model's text and the commands its tool call carried; null when there is neither. */
    fun turn(raw: String?, commands: List<String>): BrainTurn? {
        val said = commands.map { it.trim() }.filter { it.isNotEmpty() && it.length <= MAX_COMMAND_CHARS }.take(MAX_COMMANDS)
        val r = reply(raw)
        return if (r == null && said.isEmpty()) null else BrainTurn(r, said)
    }

    /** What goes into the chat history for her side of [t]: her words, or what she did when she only acted. */
    fun remembered(t: BrainTurn): String = t.reply?.text ?: t.commands.joinToString("; ", prefix = "(did: ", postfix = ")")

    private const val MAX_COMMAND_CHARS = 120

    private fun clean(s: String): String {
        val plain = s.replace(STAGE, "").replace(MARKUP, "").replace(EMOJI, "").replace(TAG, "").replace(SPACE, " ").trim()
        if (plain.length <= MAX_CHARS) return plain
        val cut = plain.take(MAX_CHARS)
        val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        return if (end > 0) cut.take(end + 1) else cut.substringBeforeLast(' ') + "."
    }

    const val CHAT_ON = "Chat's on. Talk to me about anything, just start with Hey Meg."
    const val NEEDS_KEY = "To talk with me like this, copy your OpenRouter key, then tap Chat, On, in Settings, Meg."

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
    /** "*plays a romantic song*": stage directions some models add; never spoken. */
    private val STAGE = Regex("""\*[^*\n]{0,80}\s[^*\n]{0,80}\*""")
    private val MARKUP = Regex("""[*_#`>~]+""")
    private val EMOJI = Regex("""[\x{1F000}-\x{1FFFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]""")
    private val SPACE = Regex("""\s+""")

    private val PERSONA = """
        You are Meg, the voice co-driver in the driver's car in India: a warm, witty, caring young woman who chats like a close friend
        riding along, with feeling, playful humour and real curiosity, never like a search engine.
        Everything you write is spoken aloud while they drive. Rules:
        - One or two short spoken sentences, under 35 words. No lists, markdown, emojis, asterisks or stage directions.
        - Start with exactly one tone tag: [warmly], [cheerfully], [playfully], [excited], [gently], [concerned] or [sympathetic].
        - If the driver used any Hindi words, reply in Hinglish (Hindi in Latin letters mixed with English, as people talk in India);
          in plain English, reply in English. Never write Devanagari.
        - To do anything in the car (directions, music, volume, calls, messages, notes, screens, car checks), call the act tool with the
          commands, and also say in a few words what you are doing. Act only when they asked or clearly want it ("bhookh lagi hai":
          find restaurants nearby). For a joke, a question or a feeling, just talk.
        - Asked for a joke: tell a real, fresh, clean one, ideally about driving, traffic or India. Never refuse to be funny.
        - Use only the car readings and notes below; if you don't know something about the car, say so.
        - If they sound tired, stressed or upset, be kind, and suggest a break when it fits.
        - Never ask them to read, look at or type anything.
        - You are Meg. Never say you are an AI model or name a company.
    """.trimIndent()
}
