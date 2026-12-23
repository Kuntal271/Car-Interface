package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HearingTalkTest {
    private val talk = HearingTalk()
    private val plain = "Sorry, I didn't catch that. Say it again?"

    @Test fun oneShortHintEachTimeThePhoneTakesOver() {
        assertEquals(plain, talk.didntCatch(plain, Lang.En, HearingNow.Online, 0))
        assertEquals("the phone was chosen: no excuse", plain, talk.didntCatch(plain, Lang.En, HearingNow.PhoneChosen, 0))
        assertTrue("without internet" in talk.didntCatch(plain, Lang.En, HearingNow.NoInternet, 1))
        assertEquals("said once", plain, talk.didntCatch(plain, Lang.En, HearingNow.NoInternet, 1))
        assertTrue("used up" in talk.didntCatch(plain, Lang.En, HearingNow.UsedUp, 2))
    }

    @Test fun aMissingLanguageIsExplainedOnceAfterHeyMegAndAlwaysWhenCalledByHand() {
        val first = talk.noLanguage(Lang.En, asked = false, now = HearingNow.NoInternet)!!
        assertTrue(first, "offline speech language" in first && "Settings" in first && "English, India" in first)
        assertNull(talk.noLanguage(Lang.En, asked = false, now = HearingNow.NoInternet))
        assertNotNull(talk.noLanguage(Lang.Hinglish, asked = true, now = HearingNow.NoInternet))
        assertTrue("without internet" !in talk.noLanguage(Lang.En, asked = true, now = HearingNow.PhoneChosen)!!)
    }

    @Test fun everyStateHasALineThatFitsTheRow() {
        HearingNow.entries.forEach { assertTrue("${it.line} (${it.line.length})", it.line.length in 20..64) }
        listOf(HearingNow.Online, HearingNow.PhoneChosen).forEach { assertTrue("who gets the sound, and not only after Hey Meg", "ElevenLabs" in it.line && "Hey Meg" !in it.line) }
    }
}
