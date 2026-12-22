package dev.kuntal.cockpit.voice.core.speech

import org.junit.Assert.assertEquals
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

    @Test fun nothingButThePhraseLeavesNothing() = assertEquals("", WakeTrim.strip("Hey Meg."))

    @Test fun aSentenceWithoutThePhraseIsLeftAlone() {
        listOf("Make it louder", "Call Maggie", "volume 12", "Navigate to MG Road", "", "Hey").forEach { assertEquals(it, WakeTrim.strip(it)) }
    }
}
