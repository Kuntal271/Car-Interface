package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.Lang

/**
 * What she says about her ears, and only when it explains why she did not understand just now: she never brings it up herself.
 * Keeps what was said already, so it is said once.
 */
class HearingTalk {
    private var hintedAt = 0
    private var toldNoLanguage = false

    /** "Sorry, I didn't catch that", with one short reason the first time after the phone took over from the online recogniser. */
    fun didntCatch(
        plain: String, lang: Lang, now: HearingNow = HearingStatus.now.value, standIns: Int = HearingStatus.standIns,
    ): String {
        if (!now.standIn || hintedAt == standIns) return plain
        hintedAt = standIns
        val why = when (now) {
            HearingNow.NoInternet -> t(lang, "I hear less well without internet.", "Internet ke bina main thoda kam samajh paati hoon.")
            HearingNow.UsedUp -> t(
                lang, "I hear less well: today's online listening is used up.",
                "Aaj ki online listening khatam ho gayi hai, isliye thoda kam samajh paa rahi hoon.",
            )
            HearingNow.NoCredit -> t(
                lang, "I hear less well: your ElevenLabs credits are used up.",
                "Aapke ElevenLabs credits khatam ho gaye hain, isliye thoda kam samajh paa rahi hoon.",
            )
            else -> t(
                lang, "I hear less well: my online listening isn't working.",
                "Meri online listening abhi kaam nahi kar rahi, isliye thoda kam samajh paa rahi hoon.",
            )
        }
        return "$why ${t(lang, "Say it again?", "Ek baar phir boliye?")}"
    }

    /**
     * The phone's recogniser cannot work: its language is not installed. Every time the driver called her by hand ([asked]); after
     * "Hey Meg", which may have been a mistake, only the first time. Null: say nothing.
     */
    fun noLanguage(lang: Lang, asked: Boolean, now: HearingNow = HearingStatus.now.value): String? {
        if (toldNoLanguage && !asked) return null
        toldNoLanguage = true
        val what = if (now == HearingNow.NoInternet) {
            t(lang, "I can't hear you without internet: this phone has no offline speech language.",
                "Internet ke bina main sun nahi sakti: is phone mein offline speech language nahi hai.")
        } else {
            t(lang, "I can't hear you: this phone's speech language isn't installed.", "Main sun nahi sakti: is phone ki speech language install nahi hai.")
        }
        val where = t(lang, "When you're online and parked, search the phone's Settings for offline speech recognition and add English, India.",
            "Jab internet ho aur gaadi khadi ho, phone ki Settings mein offline speech recognition dhoondh kar English (India) add kar lijiye.")
        return "$what $where"
    }

    private fun t(lang: Lang, en: String, hi: String) = if (lang == Lang.En) en else hi
}
