package dev.kuntal.cockpit.voice.core

/*
 * WhatsApp by voice: "WhatsApp Rahul I'm late", "Rahul ko WhatsApp karo ki main late hoon". The chat opens in WhatsApp with the words
 * typed and the driver taps Send: she never sends, and says so. The number and the words go to WhatsApp on this unit and nowhere else.
 */

/** [message] for WhatsApp and not the text messages. */
data class WhatsAppSay(val message: MegCommand.Message) : MegCommand

/** The chat with [number] (as the phone book has it) open in [pkg], [body] typed in its box. */
data class WhatsAppChat(val number: String, val body: String, val pkg: String) : Effect

/** Written and not sent: the driver still has to tap Send. */
internal fun leftToSend(e: Effect): Boolean = e is Effect.Message || e is WhatsAppChat

object WhatsAppPhrases {
    private const val W = "whats ?app"
    private const val DO = "(?:karo|kar do|kar dena|bhejo|bhej do|bhej dena|likho|likh do|bolo|bol do|batao|bata do)"
    private const val ON = "(?: (?:pe|par|mein|me))?"
    /** "Rahul ko WhatsApp karo ki ...", "WhatsApp pe Rahul ko bolo ki ...": who, then the words. */
    private val HINGLISH = listOf(
        Regex("^(.+?) ko $W$ON(?: (?:message|msg))? $DO(?: (?:ki|ke))?(?: (.+))?$"),
        Regex("^$W$ON (.+?) ko(?: (?:message|msg))? $DO(?: (?:ki|ke))?(?: (.+))?$"),
        Regex("^$W $DO (.+?) ko(?: (?:ki|ke))?(?: (.+))?$"),
    )
    /** Everything after the verb, who and what still together; the last two have "on WhatsApp" in the middle or at the end. */
    private val ENGLISH = listOf(
        Regex("^(?:send (?:a )?)?$W(?: (?:a )?(?:message|msg|text))?(?: to)? (.+)$"),
        Regex("^send (.+?) a $W(?: (?:message|msg|text))? (.+)$"),
        Regex("^(?:tell|message|text|msg|send a message to) (.+?) on $W (.+)$"),
        Regex("^(?:tell|message|text|msg|send a message to) (.+) on $W$"),
    )
    /** WhatsApp itself, or something in it, and no person: "WhatsApp call", "WhatsApp chats dikhao", "WhatsApp khol do". */
    private val NOT_WHO = WordRule.words(
        "call video voice status web app business settings chat chats message messages msg notification notifications group groups update install " +
            "open kholo khol kholiye dikhao dikha chalao chala launch start karo kar pe par mein me us a an the and aur or is ka ki ke ko it",
    )

    fun parse(s: String): MegCommand? {
        if (!s.contains(NAME)) return null
        val m = HINGLISH.firstNotNullOfOrNull { it.matchEntire(s) }?.let { who(it.groupValues[1], it.groupValues[2]) }
            ?: ENGLISH.firstNotNullOfOrNull { it.matchEntire(s) }?.let { r ->
                MessagePhrases.english(r.groupValues.drop(1).joinToString(" "), texting = true)
            }
        return m?.takeIf { (it.name ?: it.text).substringBefore(' ') !in NOT_WHO }?.let(::WhatsAppSay)
    }

    private val NAME = Regex("\\b$W\\b")

    private fun who(name: String, text: String): MegCommand.Message? {
        val n = name.trim().removePrefix("mere ").removePrefix("meri ").removePrefix("my ")
        return if (n.split(' ').size <= MessageText.MAX_NAME_WORDS) MegCommand.Message(text.trim(), name = n) else null
    }
}

object WhatsApp {
    const val PKG = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
    private const val INDIA = "91"
    private const val NATIONAL = 10
    private const val LONGEST = 15

    /** WhatsApp, or WhatsApp Business when it is the only one; null with neither on the unit. */
    fun installed(apps: List<String>): String? = listOf(PKG, BUSINESS).firstOrNull { it in apps }

    /**
     * [raw] as WhatsApp wants it, digits with the country code, for a number the phone's own rules made nothing of: one written with
     * its code, or an Indian one when the phone is [indian] (or its country is unknown). Null: no number to open a chat with.
     */
    fun digits(raw: String, indian: Boolean): String? {
        val main = raw.substringBefore(',').substringBefore(';').trim()
        val d = main.filter(Char::isDigit)
        val local = d.trimStart('0')
        return when {
            main.startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            indian && local.length == NATIONAL -> INDIA + local
            indian && local.length == NATIONAL + INDIA.length && local.startsWith(INDIA) -> local
            else -> null
        }?.takeIf { it.length in NATIONAL..LONGEST }
    }
}

/** From the contact on; finding who is meant, and "which Rahul", are the text messages' ([Compound.message]). */
object WhatsAppPlan {
    fun text(c: Contact, body: String, ctx: PlanContext): Outcome {
        val say = WhatsAppReplies(ctx.lang)
        val r = Replies(ctx.lang)
        if (body.isBlank()) return Outcome.Ask(say.what(), r.hintMessage(), Question.WriteMessage(c, whatsApp = true))
        val pkg = WhatsApp.installed(ctx.apps().map { it.pkg }) ?: return Outcome.Ask(
            say.notHere(), r.hintYesNo(), Question.Confirm(MegCommand.Message(body, name = c.name), say.asText(), say.no()),
        )
        val n = c.numbers.firstOrNull { it.type == NumberType.Mobile } ?: c.numbers[0]
        return Outcome.Done(listOf(WhatsAppChat(n.number, body, pkg)), say.typed())
    }
}

/** None of these says who or what: her lines join the online chat's history, and her cloud voice says them. */
class WhatsAppReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun typed() = t("It's typed in WhatsApp. Tap send.", "WhatsApp mein likh diya hai. Send dabaiye.")
    fun what() = t("What should I write on WhatsApp?", "WhatsApp pe kya likhun?")
    fun notHere() = t("WhatsApp isn't on this unit. Shall I write it as a text message?", "WhatsApp is unit pe nahi hai. Text message likh doon?")
    fun badNumber() = t("I can't open WhatsApp for that number. Save it with its country code.",
        "Is number se WhatsApp nahi khul raha. Number country code ke saath save kijiye.")
    fun asText() = t("Write a text", "Text likho")
    fun no() = t("No", "Nahi")

    companion object {
        private val OWN = listOf(Lang.En, Lang.Hinglish).map(::WhatsAppReplies).flatMap { listOf(it.typed(), it.notHere(), it.badNumber()) }

        /** Whether [says] ends a WhatsApp turn: what the driver said in it (a name, the message) is then kept out of the chat's history. */
        fun ends(says: String): Boolean = OWN.any { it in says }
    }
}
