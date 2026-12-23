package dev.kuntal.cockpit.voice.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeTrimTest {
    @Test fun theWakePhraseGoesHoweverItWasWritten() {
        listOf("Hey Meg, volume 12.", "Hi, Mag. volume 12.", "hey mac volume 12.", "Hey Megan, volume 12.", "Hey, Meg... volume 12.").forEach {
            assertEquals(it, "volume 12.", WakeTrim.strip(it))
        }
    }

    /** What the service wrote for "Hey Meg, ..." over road noise and music, as loud as half the voice. */
    @Test fun theWakePhraseMisheardInNoiseGoesToo() {
        assertEquals("Volume 12.", WakeTrim.strip("Hay Mac, Volume 12."))
        assertEquals("Volume 12.", WakeTrim.strip("Handmaid, Volume 12."))
        assertEquals("Volume 12.", WakeTrim.strip("Payback, Volume 12."))
        assertEquals("play Kesariya.", WakeTrim.strip("Hey, mate, play Kesariya."))
        assertEquals("ghar le chalo.", WakeTrim.strip("Hey Mink, ghar le chalo."))
        assertEquals("gaana badlo.", WakeTrim.strip("Hey man, gaana badlo."))
    }

    @Test fun andWhatWasSaidJustBeforeIt() = assertEquals("next song", WakeTrim.strip("right hey Meg next song"))

    @Test fun theWakePhraseInHindiLetters() {
        assertEquals("gaana badlo.", HinglishScript.forMeg(WakeTrim.strip("हे मेग, गाना बदलो।")))
        assertEquals("volume thoda kam karo.", HinglishScript.forMeg(WakeTrim.strip("Handmaid, volume थोड़ा कम करो।")))
        assertEquals("ghar le chalo.", HinglishScript.forMeg(WakeTrim.strip("Hey मेघ, घर ले चलो।")))
    }

    /** Every way the service wrote a real call in the bench, quiet and in noise; and talk that is none. */
    @Test fun whetherSheWasCalled() {
        listOf("Hey Meg.", "Hey, Mac. Next song.", "Payback, Volume 12.", "Handmaid, Volume 12.", "Hey man, गाना बदलो।", "Hey मेघ, घर ले चलो।", "Meg, next song",
            "Volume 12.", "Hey, mate, play", "Hey Meg, navi-").forEach { assertTrue(it, WakeTrim.wasCalled(it)) }
        listOf("", "so I told him we would come on Sunday", "for a great change had taken place", "वो कल आएगा शायद", "you may get palmer").forEach {
            assertTrue(it, !WakeTrim.wasCalled(it))
        }
    }

    /** All 28 real calls of the bench over loud noise (3 dB), as the service wrote them: how many would be taken for a mistake. */
    @Test fun fewRealCallsInLoudNoiseAreDropped() {
        val heard = """Hey Meg, Volume 12.|Payback, Volume 12.|Hay Mac, Volume 12.|Handmaid, Volume 12.|Hey Meg, navigate to Indira Nagar.
            |Theme and narration to Indira Maru.|Hey Meg, गाना बदलो।|Hey, Meg. Come on, buddy.|Hey Meg, गाना बदलो।|Hey man, गाना बदलो।|Hey Meg, राहुल को call करो।
            |Hey man, राहुल को बुलाओ।|Hey Meg, राहुल को call करो।|Okay, मैं राहुल को call करूँ।|Hey, Meg, next song.|Hey, Mac. Next song.|Hey, Meg, next song.
            |Hey, Meg, next song.|Hey Mike, play Kesariya.|Hey, Mac, play G Sania.|Hey, mate, play Kesariya.|Hey, Mike, play Kiseria.|Hey Meg, घर ले चलो।
            |Hey Mac, घर ले चलो।|Hey Mink, ghar le chalo.|कि मैं घर ले चलूँ।|Hey, Mac, stop navigation.|Hey Mac, stop navigation.""".split('|').map { it.trim() }
        assertEquals(28, heard.size)
        assertEquals(listOf("Theme and narration to Indira Maru.", "Okay, मैं राहुल को call करूँ।", "कि मैं घर ले चलूँ।"), heard.filterNot(WakeTrim::wasCalled))
    }

    @Test fun nothingButThePhraseLeavesNothing() = assertEquals("", WakeTrim.strip("Hey Meg."))

    @Test fun aSentenceWithoutThePhraseIsLeftAlone() {
        listOf("Make it louder", "Call Maggie", "volume 12", "Navigate to MG Road", "", "Hey").forEach { assertEquals(it, WakeTrim.strip(it)) }
    }
}
