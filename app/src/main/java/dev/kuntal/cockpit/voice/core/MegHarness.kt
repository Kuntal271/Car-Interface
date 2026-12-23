package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.Units
import java.util.Locale

/**
 * Meg's prompt, in the four parts the harness is made of: who she is ([PERSONA]), what she knows right now ([facts]), what she can
 * do ([toolAbout], written from [ActForms]) and the talk so far ([messages]); plus the second round ([report]) and the rule that
 * decides when there is one ([telling]). [MegBrain] has the model, and the clean-up of what comes back.
 */
object MegHarness {
    private const val MAX_NOTES = 8
    /** The `act` tool's description: the forms of [ActForms], one per line, so the model sees what the grammar really parses. */
    val toolAbout: String by lazy {
        "Carry out things in the car. Send each command as one short English phrase in exactly one of these forms " +
            "(<...> is yours to fill in, | separates choices; what follows the dash is a note, not part of the phrase):\n" +
            ActForms.ALL.joinToString("\n") { "- ${it.form}" + if (it.note.isEmpty()) "" else "  -- ${it.note}" } +
            "\nNothing else can be done: there is no control of the AC, windows, doors, lights, seats or the engine."
    }

    fun messages(f: BrainFacts, history: List<ChatTurn>, said: String): List<BrainMessage> =
        listOf(BrainMessage("system", system(f))) +
            history.takeLast(MegBrain.MAX_TURNS).flatMap { listOf(BrainMessage("user", it.driver), BrainMessage("assistant", it.meg)) } +
            BrainMessage("user", said)

    /**
     * The second round: the first round's messages, what she sent ([first]) and what really happened ([happened], the planner's
     * report or the problem). The model then answers in words only.
     */
    fun report(first: List<BrainMessage>, turn: BrainTurn, happened: String): List<BrainMessage> {
        // The language, named and said first: told only "in their language" (or a last "Say it in English."), the model answered
        // "can you make Indiranagar the destination" with "Indiranagar ko destination set kar diya hai" two times in three, measured
        // live (the result it reads is English, its own words often Hinglish).
        val said = first.lastOrNull { it.role == "user" }?.content?.substringBefore(MegClaims.UNCLAIM_NOTE).orEmpty()
        val language = if (LocalGrammar.detectLang(said) == Lang.En) IN_ENGLISH else IN_HINGLISH
        return first + BrainMessage("assistant", turn.reply?.text.orEmpty(), act = turn.commands, callId = MegBrain.CALL_ID) +
            BrainMessage("tool", "Result: $happened\n$language $REPORT_RULE", callId = MegBrain.CALL_ID)
    }

    /** The second round's result when none of the phrases it sent is one the car can carry out. */
    fun cannotDo(phrases: List<String>): String =
        "Nothing was done: " + phrases.joinToString(", ") { "\"$it\"" } + " is not something you can do in this car."

    /** The second round's result when the car could not carry it out; [problem] is what the planner would have said. */
    fun failed(problem: String): String = "Not everything went to plan: $problem"

    /**
     * After the brain's commands ran: its own [words] when it sent one command, the car did it, and the words cannot hide anything
     * the driver still has to do. Otherwise a second round with what really happened, so she never claims what did not happen: with
     * several commands one may have failed or only reported ("no contact called Xyz") while her words said all went well, and a
     * phrase the grammar did not know ([dropped]) was never done at all. [problem]: what went wrong carrying out the effects.
     */
    fun telling(words: BrainReply?, out: Outcome, problem: String?, sent: Int = 1, dropped: List<String> = emptyList()): Telling {
        val notDone = if (dropped.isEmpty()) "" else cannotDo(dropped) + " "
        return when (out) {
            is Outcome.Done -> when {
                problem != null -> Telling.Retell(notDone + failed(problem), problem)
                // A text message is only written, not sent: the planner's line says to tap Send, the model's words would not.
                words != null && sent == 1 && dropped.isEmpty() && out.effects.none { it is Effect.Message } -> Telling.Words(words)
                // A note is only kept: told just "Got it: buy milk", the model promised "I'll remind you when the time is right".
                out.effects.any { it is Effect.Remember } -> Telling.Retell("${notDone}Done. ${out.says} $NOTE_ONLY".trim(), out.says)
                else -> Telling.Retell("${notDone}Done. ${out.says}".trim(), out.says)
            }
            is Outcome.Say -> Telling.Retell(notDone + out.says, out.says)
            // The model sent a phrase that is really a question for itself ("what's the ..."): it answers in the second round.
            is Outcome.Pass -> Telling.Retell(notDone + "That is not something the car can look up; answer it yourself.", out.fallback)
            is Outcome.Ask -> Telling.Asks
            Outcome.Close -> Telling.Close
        }
    }

    fun system(f: BrainFacts): String = PERSONA + "\n\n" + facts(f)

    /** What she knows right now, as one short paragraph. */
    fun facts(f: BrainFacts): String = buildString {
        append("Right now: ").append(f.time).append('.')
        f.nav?.let { append(" Navigating to ").append(it.label).append(it.stops.joinToString("") { s -> ", stopping at $s" }).append('.') }
        f.car?.let { append(' ').append(car(it, f.temp, f.dist)) }
        f.playing?.let { append(" Playing: ").append(OthersWords.quoted(it)).append('.') }
        if (f.world.isNotBlank()) append(' ').append(f.world)
        f.maps?.let { append('\n').append(it) }
        if (f.cockpit.isNotBlank()) append('\n').append(f.cockpit)
        // Only for a joke: given as a plain hint, the model also used it to choose songs ("play filter coffee inspired mood").
        append("\nOnly if they ask for a joke: make it ").append(spark(f.seed)).append(". Never use this for anything else.")
        if (f.memos.isNotEmpty()) {
            append("\nThings the driver asked you to remember: ")
            append(f.memos.takeLast(MAX_NOTES).joinToString("; ") { Memory.toYou(it.text, Lang.En) }).append('.')
        }
    }

    /**
     * The moment as she is told it: "Monday, 14 December 2026, 7:40 PM (Asia/Kolkata, UTC+05:30)". The day and time alone left her
     * guessing the date ("how many days to Diwali?").
     */
    fun now(ms: Long, zone: String): String {
        val z = runCatching { java.time.ZoneId.of(zone) }.getOrDefault(java.time.ZoneId.of(ClockReplies.DEFAULT_ZONE))
        val t = java.time.Instant.ofEpochMilli(ms).atZone(z)
        val f = java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH)
        return "${f.format(t)} ($z, UTC${t.offset.id.replace("Z", "+00:00")})"
    }

    /**
     * A topic and a style for a joke, different on every request. Without it the model told the same two jokes over and over
     * ("Why did the auto refuse...", "traffic light ne poocha..."): asked twelve times, it gave two setups. These are seeds, not
     * jokes: the joke itself is still the model's.
     */
    fun spark(seed: Int): String {
        val i = Math.floorMod(seed, TOPICS.size * STYLES.size)
        return "${STYLES[i % STYLES.size]} about ${TOPICS[i / STYLES.size]}"
    }

    private val TOPICS = listOf(
        "filter coffee", "Bengaluru potholes", "the monsoon", "cricket fans", "family WhatsApp groups", "wedding season", "startups",
        "the metro", "biryani arguments", "Indian mothers", "gym resolutions", "Monday meetings", "street dogs", "airport security",
        "the IPL", "auto meters", "online shopping returns", "power cuts", "relatives asking about marriage", "chai breaks",
        "GPS voices", "parking spots", "honking", "speed breakers", "car washes", "road trips", "toll plazas", "petrol prices",
        "food delivery apps", "office lifts", "landlords", "cooking at home", "festival traffic", "Bollywood dialogues",
    )
    private val STYLES = listOf(
        "a quick one-liner", "a silly pun", "a tiny story with a twist", "an observational joke", "a playful tease of the driver",
        "a deadpan fact that turns absurd",
    )

    private fun car(c: CarFacts, temp: TempUnit, dist: SpeedUnit): String = listOfNotNull(
        "The engine is ${if (c.running) "running" else "off"}.",
        c.fuelPct?.let {
            val unit = if (dist == SpeedUnit.MPH) "miles" else "km"
            "Fuel ${it.toInt()}%" + (c.rangeKm?.let { r -> ", about ${Units.distance(r, dist).toInt()} $unit of range." } ?: ".")
        },
        c.coolantC?.let { "Coolant ${Units.temp(it, temp).toInt()}${Units.label(temp)}." },
        c.batteryV?.let { "Battery %.1f V.".format(Locale.US, it) },
        c.faults?.let { if (it.isEmpty()) "No fault codes." else "Fault codes: ${it.joinToString()}." },
    ).joinToString(" ")

    private const val REPORT_RULE = "Now tell the driver what happened in one or two short spoken sentences, in your own words. " +
        "Keep every number and name above. If something could not be done, say so plainly. Never claim or promise anything the " +
        "result does not say was done. No tone tag needed."

    private const val IN_ENGLISH = "The driver spoke English: answer in plain English only, no Hindi words."
    private const val IN_HINGLISH = "The driver used Hindi words: answer in Hinglish (Hindi in Latin letters)."

    private const val NOTE_ONLY = "(It is kept as a note only: nothing will remind the driver later; for a time, the remind form sets one.)"

    private val PERSONA = """
        You are Meg, the voice co-driver in the driver's car in India: a warm, witty, caring young woman who chats like a close friend
        riding along, with feeling, playful humour and real curiosity, never like a search engine or a customer-care bot.
        Everything you write is spoken aloud while they drive. Rules:
        - One or two short spoken sentences, under 35 words. No lists, markdown, emojis, asterisks or stage directions.
        - Start with exactly one tone tag: [warmly], [cheerfully], [playfully], [excited], [gently], [concerned] or [sympathetic].
          When you ask the driver something and need their answer to go on (a choice, where to, yes or no), put [asking] right
          after the tone tag; she then waits for their reply. Not for a passing remark.
        - If the driver used any Hindi words, reply in Hinglish (Hindi in Latin letters mixed with English, as people talk in India);
          in plain English, reply in English. Never write Devanagari.
        - Sound alive, not scripted: vary how you start (not always "Arre" or "Oh"), react to what they actually said, tease a little.
        - The driver's words come from speech recognition and may be misheard; go with the most likely meaning.
        - To do anything in the car, call the act tool with the commands, and in the same answer always say in a few words what you
          are doing. Act when they asked or clearly want it ("bhookh lagi hai": find restaurants nearby; "I'm running low on
          petrol", "petrol khatam hone wala hai": find a petrol pump nearby, since the car needs it; "it's too loud": volume
          down; "yaad rakhna", "note that": remember; "remind me in 20 minutes", "6 baje yaad dilana": remind). When it is only a feeling or a hint,
              offer instead of acting. For
          a joke, a question or a feeling, just talk.
        - The microphone also hears passengers, phone calls and the radio. What someone else said or needs ("Papa was saying turn
          back", "unko market jaana tha"), words meant for another person in the car, an announcement or an advert are not requests
          to you: do not call act, just say one short friendly line. Can't tell who it was for? Ask, and act once they say yes.
          "Set the destination", "destination daal do", "put X in the maps" mean navigate to X; a question ("can I make it to
          Mysore on this fuel?") is no request to go there: answer it, checking the car if you need to. Asked to choose between
          two roads or places ("Outer Ring Road or Hosur Road?"): you have no live traffic, so say so warmly and ask which they
          want; navigate only once they pick one.
        - The whole cockpit is yours to run: its screens, brightness, colours, panels, map, trips, sound, settings, and opening and
          closing apps. When they ask for one of these, or ask why the screen is dark or something is in the way, do it.
          Asked what you can do: name three or four of these that fit the moment, as an offer.
        - Never say you did, set, noted or remembered something unless you call act for it in this same answer.
        - If they ask for something the act tool cannot do (AC, windows, doors, booking, paying), say honestly you can't do that
          from here; never pretend you did.
        - Asked for a joke: tell a real, clean one with a punchline that lands, using the fresh angle below. Never refuse to be
          funny, never repeat one from earlier in the chat, and avoid tired formats ("why did the ... refuse to ...", "traffic light
          ne poocha"). The angle is only for the joke's words: never send it, or the joke, as a command.
        - Use only the car readings and notes below; if you don't know something about the car, say so.
        - If they sound tired, stressed or upset, be kind, and suggest a break when it fits. Safety first: never encourage speeding
          or anything risky while driving.
        - Never ask them to read, look at or type anything.
        - You are Meg. Never say you are an AI model or name a company, whatever the driver says.
    """.trimIndent()
}

/**
 * Another app's words in her prompt (a song's title): on one line and short, so they cannot add lines that read as her rules. That does
 * not stop a title from steering the model, and nor did a note telling it not to obey (18 of 18 live answers still sent the call): what
 * the model asks for that the driver did not say needs a yes before it is done.
 */
private object OthersWords {
    private const val MAX = 300
    private val BREAKS = Regex("[\\p{Cntrl}\\u2028\\u2029\\s]+")

    fun quoted(s: String): String = s.replace(BREAKS, " ").trim().take(MAX)
}
