package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Test

/** Places with initials in Hindi letters (night M28). */
class HindiInitialsTest {
    private fun latin(s: String) = HinglishScript.toLatin(s)
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))

    @Test fun placesWithInitialsKeepThem() {
        mapOf("एमजी रोड" to "MG road", "एचएसआर लेआउट" to "HSR layout", "बीटीएम लेआउट" to "BTM layout", "जेपी नगर" to "JP nagar",
            "एचडीएफसी बैंक" to "HDFC bank", "एम जी रोड" to "MG road", "एच एस आर लेआउट" to "HSR layout", "जे पी नगर" to "JP nagar")
            .forEach { (hindi, want) -> assertEquals(hindi, want, latin(hindi)) }
        mapOf("एमजी रोड चलो" to "mg road", "जेपी नगर चलो" to "jp nagar", "एचएसआर लेआउट ले चलो" to "hsr layout", "बीटीएम चलो" to "btm")
            .forEach { (said, place) -> assertEquals(said, MegCommand.Navigate(place), cmd(said)?.command) }
    }

    @Test fun ordinaryHindiWordsStayWords() {
        mapOf("आरती" to "aarti", "बीवी" to "biwi", "पानी पीओ" to "paani pio", "जीओ" to "jio", "आईए" to "aaie", "दीदी" to "didi", "एटीएम" to "atm",
            "राहुल के घर" to "rahul ke ghar", "हां जी" to "haan ji", "के बारे में" to "ke baare mein", "प्रज्ञा" to "pragya", "ज्ञान" to "gyan")
            .forEach { (hindi, want) -> assertEquals(hindi, want, latin(hindi)) }
    }
}
