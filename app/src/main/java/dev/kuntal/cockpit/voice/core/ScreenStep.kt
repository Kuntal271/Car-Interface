package dev.kuntal.cockpit.voice.core

/*
 * The parts of a screen-control run ([ScreenLoop]) besides the screen itself ([ScreenHands]): the step brain that picks the next act,
 * the driver she asks, and how a run ended. Small interfaces, so tests drive a whole run with scripted answers and recorded screens.
 */

/** What the step brain chose for one look. */
sealed interface StepChoice {
    /** Do [act]; [doing] is a few words for the overlay ("Typing the message"). */
    data class Act(val act: ScreenAct, val doing: String = "") : StepChoice
    /** It wants a picture of the screen with the next look. */
    data object Picture : StepChoice
    /** The task is done, or the question answered: [answer] is what it read or did, in its words. */
    data class Done(val answer: String) : StepChoice
    /** It needs the driver to choose or tell it something ("Which Rahul, Rahul Sharma or Rahul K?"). */
    data class Ask(val question: String) : StepChoice
    /** It cannot do the task here: [reason]. */
    data class GiveUp(val reason: String) : StepChoice
}

/** One thing that happened in the run so far, as the step brain is told it on the next step ("tapped [4] 'Rahul': done"). */
data class StepNote(val step: Int, val what: String)

/** The model behind each step. Blocking, off the main thread. */
interface StepBrain {
    /** The next choice for [goal] on [look] ([picture]: a JPEG of it, when one was taken). Null: the model could not be reached. */
    fun next(goal: String, look: ScreenLook, picture: ByteArray?, notes: List<StepNote>): StepChoice?
}

/** The driver, as a run reaches them. Blocking, off the main thread. */
interface ScreenDriver {
    /**
     * Says [question] aloud and waits for the answer: the words heard, or null when none came (silence, a cancel, the stop button,
     * a phone call). [yesNo]: a confirmation before a final act.
     */
    fun ask(question: String, yesNo: Boolean): String?

    /** The car's speed now in km/h; null when the car data does not say (no adapter). */
    fun speedKmh(): Double? = null
}

/** Why a run ended. */
enum class ScreenWhy {
    /** The task is done and the screen agrees. */
    DONE,
    /** A question about the screen, answered. */
    ANSWERED,
    /** "Meg, stop", or the overlay's stop button. */
    STOPPED,
    /** The driver touched the screen. */
    TOUCHED,
    /** The accessibility service is off, or screen control is off in Settings. */
    OFF,
    /** The app is on the list she stays out of. */
    BLOCKED,
    /** It needed a password field. */
    PASSWORD,
    STEP_CAP, TIME_CAP,
    /** The screen stopped changing. */
    STUCK,
    /** The step brain said it cannot be done. */
    GAVE_UP,
    /** The driver said no to a final act. */
    DECLINED,
    /** The driver did not answer her question. */
    NO_ANSWER,
    /** The step brain said done twice while the screen showed it was not. */
    NOT_DONE,
    /** The model could not be reached (no internet, too slow, the service failed). */
    UNREACHABLE,
    /** The app was built without a chat key. */
    NO_KEY,
    /** Screen control is set to parked only, and the car moves. */
    MOVING,
    /** Screen control is set to parked only, and nothing tells the car's speed (no adapter, no GPS speed). */
    NO_SPEED,
}

/**
 * How a run ended: [why], in which app, after how many [steps], what it really did ([did], in the past tense, from what [ScreenHands]
 * reported done), the brain's [answer] when it read something, and [detail] (the question declined, the reason given up, what the
 * screen showed against a false "done").
 */
data class ScreenEnd(
    val why: ScreenWhy,
    val goal: String,
    val app: String = "",
    val steps: Int = 0,
    val did: List<String> = emptyList(),
    val answer: String? = null,
    val detail: String? = null,
    /** Those of [did] that cannot be taken back: a message sent, an order placed. */
    val finals: List<String> = emptyList(),
)
