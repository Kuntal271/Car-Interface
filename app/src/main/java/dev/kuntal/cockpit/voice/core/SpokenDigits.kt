package dev.kuntal.cockpit.voice.core

/**
 * A phone number read out digit by digit, as people say one: "nine eight four five zero one two three four five", "double nine",
 * "oh" for zero, digits mixed in. "Call nine eight four five ..." was looked up as a contact with that name. Null when any word is
 * not part of a number (then it is a name).
 */
object SpokenDigits {
    fun of(said: String): String? {
        val spoken = said.replace(TAIL, "")                                                 // "112 pe call karo"
        // Already digits ("98450 12345", "+91 98450-12345"): dialled as written.
        if (DIALLED.matches(spoken) && spoken.count(Char::isDigit) >= MIN_DIGITS) return spoken.filter { it.isDigit() || it == '+' }
        val out = StringBuilder()
        var repeat = 1
        for (w in spoken.lowercase().split(' ').filter { it.isNotBlank() }) {
            when {
                w in REPEATS -> { repeat = REPEATS.getValue(w); continue }
                w.all(Char::isDigit) -> out.append(w.repeat(repeat))
                w == "plus" && out.isEmpty() -> out.append('+')
                DIGITS[w] != null -> out.append(DIGITS.getValue(w).toString().repeat(repeat))
                else -> return null
            }
            repeat = 1
        }
        return out.toString().takeIf { it.count(Char::isDigit) >= MIN_DIGITS }
    }

    private val TAIL = Regex(" (?:pe|par|ko|number|पे|पर|को)$")
    private val DIALLED = Regex("^\\+?[0-9][0-9 -]*$")
    private const val MIN_DIGITS = 3                     // 100, 112: short codes are numbers too
    private val REPEATS = mapOf("double" to 2, "triple" to 3)
    private val DIGITS = mapOf(
        "zero" to 0, "oh" to 0, "o" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5,
        "chhe" to 6, "chhah" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "shunya" to 0,
    )
}

/** "Raul" for Rahul: a near miss is asked about before anyone rings ([confirm]); a yes calls that contact by its full name. */
object CallPlan {
    /** India's one emergency number, for police, fire and ambulance. */
    const val EMERGENCY = "112"
    /** Those Android lets no app but the phone's own ring: 112, police, fire, ambulance (102 and 108). The dialer opens, the driver taps. */
    val DIALER_ONLY = setOf(EMERGENCY, "100", "101", "102", "108")
    private val RX_EMERGENCY = Regex(
        "(?:an |the |a )?(?:ambulance|police|cops|fire brigade|fire engine|fire service|emergency(?: services?| number)?|एम्बुलेंस|पुलिस)",
    )

    /**
     * "Call an ambulance": nobody of that name is in the phone book. She offers 112 and rings only after a yes, so a misheard word
     * never rings it. A contact really saved under such a name was found before this is asked.
     */
    fun emergency(name: String, r: Replies): Outcome? = if (!RX_EMERGENCY.matches(name.trim().lowercase())) null else Outcome.Ask(
        r.emergencyAsk(EMERGENCY), r.hintYesNo(), Question.Confirm(MegCommand.Call(EMERGENCY), "Call $EMERGENCY", r.dontCall()),
    )

    /**
     * Who [name] is in [book], and the name it was found by: as it was said first ("The Dentist" may be saved so), then without a "the"
     * ("call the doctor" is Doctor).
     */
    fun lookUp(name: String, book: List<Contact>): Pair<String, List<Contact>> {
        val whole = ContactMatch.match(name, book)
        val bare = name.removePrefix("the ")
        return if (whole.isNotEmpty() || bare == name) name to whole else bare to ContactMatch.match(bare, book)
    }

    /** More than one contact of that name: which? With more than the cards show, the full name is asked for. */
    fun which(q: Question.PickContact, name: String, r: Replies): Outcome {
        val n = q.contacts.size
        val title = Planner.titleCase(name)
        return if (n > Planner.MAX_CHOICES) Outcome.Ask(r.manyContacts(n, title), r.hintFullName(), q)
        else Outcome.Ask(r.severalContacts(n, title), r.hintPick(), q)
    }

    fun confirm(c: Contact, type: NumberType?, r: Replies): Outcome = Outcome.Ask(
        r.confirmContact(c.name), r.hintYesNo(),
        Question.Confirm(MegCommand.Call(c.name + type?.let { " " + it.label().lowercase() }.orEmpty()), c.name, r.someoneElse()),
    )
}
