package dev.kuntal.cockpit.voice.core.speech

/** What hears the driver at this moment, and why when it is not the online recogniser they chose. In the order the reasons count. */
enum class HearingNow {
    PhoneChosen, NoKey, Refused, NoInternet, UsedUp, NoCredit, Unreachable, Online;

    /** The phone listens although the driver chose the online recogniser, and it will be back. */
    val standIn: Boolean get() = this == Refused || this == NoInternet || this == UsedUp || this == NoCredit || this == Unreachable

    /**
     * While she listens, however she was called: "Hey Meg", a tap, the key, or her own question; and all the mic hears, passengers too.
     *
     * The line under Settings > Hearing. Each says who listens; the choice itself always names the company the sound goes to.
     */
    val line: String get() = when (this) {
        PhoneChosen -> "The phone listens. On Best, ElevenLabs gets what the mic hears"
        NoKey -> "Best (online) isn't in this version: the phone hears her"
        Refused -> "ElevenLabs refused the key: the phone listens for now"
        NoInternet -> "No internet: the phone listens until it is back"
        UsedUp -> "Today's online listening is used up: back tomorrow"
        NoCredit -> "ElevenLabs credits are used up: the phone listens"
        Unreachable -> "ElevenLabs isn't answering: the phone listens for now"
        Online -> "Online: ElevenLabs gets all the mic hears while she listens"
    }

    companion object {
        /** [chosen]: Best is the choice; [left]: today's listening is not used up; [resting]: it did not answer a moment ago. */
        fun of(chosen: Boolean, key: Boolean, refused: Boolean, internet: Boolean, left: Boolean, resting: Boolean): HearingNow = when {
            !key -> NoKey
            !chosen -> PhoneChosen
            refused -> Refused
            !internet -> NoInternet
            !left -> UsedUp
            resting -> Unreachable
            else -> Online
        }
    }
}
