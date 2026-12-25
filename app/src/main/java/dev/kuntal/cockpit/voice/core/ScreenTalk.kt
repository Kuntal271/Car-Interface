package dev.kuntal.cockpit.voice.core

/**
 * What she says about a screen-control run, all of it from the [ScreenEnd] the loop reported: [happened] is the plain account the
 * chat model words in her voice (a second round, as [MegHarness.telling]), [says] the line she says when it cannot be reached. Both
 * name what was done and what is left; neither ever says done unless the loop did. One line per ending, in tables rather than one
 * long `when`.
 */
object ScreenTalk {
    /** The account of [e] for the second round, in English (the model answers in the driver's language). */
    fun happened(e: ScreenEnd): String = HAPPENED.getValue(e.why)(e).replace(Regex(" +"), " ").trim()

    /** The line she says for [e] herself, in [lang], when the second round does not answer. */
    fun says(e: ScreenEnd, lang: Lang): String = (if (lang == Lang.En) EN else HI).getValue(e.why)(e).trim()

    /** What she says as a run starts, before the first step: a few words, then the overlay shows the rest. */
    fun starting(lang: Lang, app: String?): String = when {
        lang == Lang.En && app != null -> "On it, in $app."
        lang == Lang.En -> "On it."
        app != null -> "Haan, $app mein karti hoon."
        else -> "Haan, karti hoon."
    }

    /** When "stop" was said and a run was going: it stops at its next step. */
    fun stopping(lang: Lang): String = if (lang == Lang.En) "Stopping." else "Ruk rahi hoon."

    private val ScreenEnd.done: String get() = if (did.isEmpty()) "Nothing was done on screen." else "Carried out on screen in $app: ${did.joinToString("; ")}."
    private val ScreenEnd.left: String get() = "The task \"$goal\" is not finished."
    /** The last thing done, and before it whatever cannot be taken back: a message sent is always named, or it is asked for twice. */
    private val ScreenEnd.last: String get() = (finals.takeLast(LAST_FINAL) + did.takeLast(1)).distinct().joinToString(", ")
    private val ScreenEnd.sofar: String get() = if (did.isEmpty()) "" else " I got as far as: $last."
    private val ScreenEnd.itna: String get() = if (did.isEmpty()) "" else " Itna hua: $last."
    private const val LAST_FINAL = 3
    private val ScreenEnd.why2: String get() = detail.orEmpty()

    private val HAPPENED: Map<ScreenWhy, (ScreenEnd) -> String> = mapOf(
        ScreenWhy.DONE to { e -> "${e.done} The task is finished." + e.answer?.let { " The step model's note: $it" }.orEmpty() },
        ScreenWhy.ANSWERED to { e -> "Read from ${e.app}'s screen: ${e.answer.orEmpty()}" },
        ScreenWhy.STOPPED to { e -> "Stopped because the driver said stop. ${e.done} ${e.left}" },
        ScreenWhy.TOUCHED to { e -> "Stopped because the driver touched the screen, so the driver has it now. ${e.done} ${e.left}" },
        ScreenWhy.OFF to { e ->
            "Screen control is off: Cockpit's switch in Android Settings > Accessibility is not on, or screen control is off in " +
                "Meg's settings. ${e.done} ${e.left}"
        },
        ScreenWhy.BLOCKED to { e -> "${e.app.ifEmpty { "That app" }} is on the list of apps Meg stays out of. ${e.done} ${e.left}" },
        ScreenWhy.PASSWORD to { e ->
            "It needs a password field, which Meg never reads or types into: the driver has to do that part. ${e.done} ${e.left}"
        },
        ScreenWhy.STEP_CAP to { e -> "Stopped after ${e.steps} steps without finishing. ${e.done} ${e.left}" },
        ScreenWhy.TIME_CAP to { e -> "Stopped after three minutes without finishing. ${e.done} ${e.left}" },
        ScreenWhy.STUCK to { e -> "Stopped because the screen did not change after the last steps. ${e.done} ${e.left}" },
        ScreenWhy.GAVE_UP to { e -> "Could not do it: ${e.why2} ${e.done}" },
        ScreenWhy.DECLINED to { e -> "The driver said no to \"${e.why2}\", so that was not done. ${e.done}" },
        ScreenWhy.NO_ANSWER to { e -> "No answer to \"${e.why2}\", so she stopped there and did not do it. ${e.done} ${e.left}" },
        ScreenWhy.NOT_DONE to { e -> "It is NOT done, whatever the step model said: ${e.why2} ${e.done} ${e.left}" },
        ScreenWhy.UNREACHABLE to { e -> "The chat could not be reached (no internet, or too slow), so the screen cannot be worked now. ${e.done}" },
        ScreenWhy.NO_KEY to { _ -> "This version of the app has no chat key, so it cannot work other apps' screens. Nothing was done." },
        ScreenWhy.MOVING to { e -> "Screen control is set to work only while the car is parked, and the car is moving. ${e.done} ${e.left}" },
        ScreenWhy.NO_SPEED to { e ->
            "Screen control is set to work only while parked, and the car's speed is unknown (no GPS speed and no car adapter). " +
                "${e.done} ${e.left} Allowing location, or allowing it while moving in Settings, fixes it."
        },
    )

    private val EN: Map<ScreenWhy, (ScreenEnd) -> String> = mapOf(
        ScreenWhy.DONE to { e -> "Done in ${e.app}." },
        ScreenWhy.ANSWERED to { e -> e.answer?.takeIf { it.isNotBlank() } ?: "I couldn't read that off the screen." },
        ScreenWhy.STOPPED to { e -> "Okay, stopped.${e.sofar}" },
        ScreenWhy.TOUCHED to { e -> "You've got the screen, so I stopped.${e.sofar}" },
        ScreenWhy.OFF to { e -> "Screen control is off. Switch Cockpit on in Android's Accessibility settings first.${e.sofar}" },
        ScreenWhy.BLOCKED to { e -> "I stay out of ${e.app.ifEmpty { "that app" }}, it's on your blocked list.${e.sofar}" },
        ScreenWhy.PASSWORD to { _ -> "That needs a password, and I never touch password fields. You'll have to do that bit." },
        ScreenWhy.STEP_CAP to { e -> "That's taking too many steps, so I stopped.${e.sofar}" },
        ScreenWhy.TIME_CAP to { e -> "That's taking too long, so I stopped.${e.sofar}" },
        ScreenWhy.STUCK to { e -> "The screen isn't changing, so I stopped.${e.sofar}" },
        ScreenWhy.GAVE_UP to { e -> "I couldn't do that. ${e.why2}" },
        ScreenWhy.DECLINED to { _ -> "Okay, I didn't." },
        ScreenWhy.NO_ANSWER to { e -> "I didn't hear a yes, so I left it.${e.sofar}" },
        ScreenWhy.NOT_DONE to { e -> "I couldn't finish that: ${e.why2}" },
        ScreenWhy.UNREACHABLE to { e -> "I can't work the screen right now, I'm not getting through to my chat.${e.sofar}" },
        ScreenWhy.NO_KEY to { _ -> "I can't work other apps in this version: it was built without a chat key." },
        ScreenWhy.MOVING to { e -> "I only work the screen when we're parked. You can change that in my settings.${e.sofar}" },
        ScreenWhy.NO_SPEED to { e ->
            "I can't tell our speed, and you've set me to work the screen only when parked. " +
                "Allow location, or turn on 'while moving' in my settings.${e.sofar}"
        },
    )

    private val HI: Map<ScreenWhy, (ScreenEnd) -> String> = mapOf(
        ScreenWhy.DONE to { e -> "${e.app} mein ho gaya." },
        ScreenWhy.ANSWERED to { e -> e.answer?.takeIf { it.isNotBlank() } ?: "Screen se padh nahi payi." },
        ScreenWhy.STOPPED to { e -> "Theek hai, ruk gayi.${e.itna}" },
        ScreenWhy.TOUCHED to { e -> "Aapne screen chhui, toh main ruk gayi.${e.itna}" },
        ScreenWhy.OFF to { e -> "Screen control band hai. Pehle Android ki Accessibility settings mein Cockpit on karo.${e.itna}" },
        ScreenWhy.BLOCKED to { e -> "${e.app.ifEmpty { "Us app" }} mein main nahi jaati, woh blocked list mein hai.${e.itna}" },
        ScreenWhy.PASSWORD to { _ -> "Usme password lagta hai, aur password field main kabhi nahi chhooti. Woh aapko karna hoga." },
        ScreenWhy.STEP_CAP to { e -> "Bahut steps lag rahe the, toh ruk gayi.${e.itna}" },
        ScreenWhy.TIME_CAP to { e -> "Bahut time lag raha tha, toh ruk gayi.${e.itna}" },
        ScreenWhy.STUCK to { e -> "Screen badal hi nahi rahi, toh ruk gayi.${e.itna}" },
        ScreenWhy.GAVE_UP to { e -> "Yeh nahi ho paya. ${e.why2}" },
        ScreenWhy.DECLINED to { _ -> "Theek hai, nahi kiya." },
        ScreenWhy.NO_ANSWER to { e -> "Haan nahi suna, toh chhod diya.${e.itna}" },
        ScreenWhy.NOT_DONE to { e -> "Yeh poora nahi hua: ${e.why2}" },
        ScreenWhy.UNREACHABLE to { e -> "Abhi screen nahi chala sakti, chat se connect nahi ho raha.${e.itna}" },
        ScreenWhy.NO_KEY to { _ -> "Is version mein dusre apps nahi chala sakti: chat key ke bina bana hai." },
        ScreenWhy.MOVING to { e -> "Main screen sirf gaadi rukne par chalati hoon. Settings mein badal sakte ho.${e.itna}" },
        ScreenWhy.NO_SPEED to { e ->
            "Gaadi ki speed pata nahi chal rahi, aur aapne screen sirf rukne par chalane ko kaha hai. " +
                "Location allow karo, ya settings mein 'while moving' on karo.${e.itna}"
        },
    )
}
