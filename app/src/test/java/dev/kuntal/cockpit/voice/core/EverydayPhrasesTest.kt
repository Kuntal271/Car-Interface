package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.PlaceQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words around a request that are no part of the song, the place or the stop it names. */
class EverydayPhrasesTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val play = MegCommand.Media(MediaOp.Play)
    private val next = MegCommand.Media(MediaOp.Next)

    @Test fun `the verb after nearest is no part of the place`() {
        mapOf(
            "nearest petrol pump kahan hai" to "petrol pump", "nearest hospital le chalo" to "hospital", "nearest petrol pump pe le chalo" to "petrol pump",
            "nearest hospital ka rasta dikhao" to "hospital", "nearest petrol pump chalo" to "petrol pump",
                "sabse paas ka petrol pump kahan hai" to "petrol pump",
            "sabse paas ka hospital le chalo" to "hospital", "is there a toilet nearby" to "toilet", "are there any atms near me" to "atms",
            "the nearest hospital" to "hospital",
        ).forEach { (s, q) ->
            assertEquals(s, MegCommand.FindNearby(q), cmd(s))
            assertTrue(q, PlaceQuery.of(q).kind)
        }
        assertEquals(MegCommand.Navigate("airport"), cmd("airport le chalo"))
    }

    @Test fun `words said to her or about when are no song and no place`() {
        for (s in listOf("yaar gaana lagao", "bhai gaana lagao", "abhi gaana bajao", "jaldi gaana lagao", "ab gaana chalao", "yaar kuch gaana bajao")) {
            assertEquals(s, play, cmd(s))
        }
        for (s in listOf("ab ghar chalo", "abhi ghar chalo", "jaldi ghar chalo", "chalo ghar chalte hain", "yaar ab ghar chalo", "phir ghar chalo")) {
            assertEquals(s, MegCommand.Navigate("home"), cmd(s))
        }
        for (s in listOf("ab airport chalo", "jaldi airport chalo", "abhi airport chalo")) assertEquals(s, MegCommand.Navigate("airport"), cmd(s))
        // after an English "navigate to" they begin a name
        for (s in listOf("ab road", "chalo punjab", "ab convention centre", "phir se cafe", "haan ji dhaba")) {
            assertEquals(s, MegCommand.Navigate(s), cmd("navigate to $s"))
        }
        assertEquals(MegCommand.Navigate("home"), cmd("navigate to ab ghar"))
        assertEquals(MegCommand.Navigate("office"), cmd("navigate to wapas office"))
        // real titles that begin with one of those words
        for (s in listOf("abhi na jaao", "phir bhi tumko chaahunga", "ab tumhare hawale", "yaar bina chain", "bhai bhai")) {
            assertEquals(s, MegCommand.PlayMusic(s), cmd("$s bajao"))
        }
    }

    @Test fun `a command after a stop is not the stop's name`() {
        val stop = { q: String -> MegCommand.AddStop(q) }
        assertEquals(MegCommand.Multi(listOf(stop("the airport"), MegCommand.Call("mom"))), cmd("add a stop at the airport and call mom"))
        assertEquals(MegCommand.Multi(listOf(stop("starbucks"), play)), cmd("stop at starbucks and play some music"))
        assertEquals(MegCommand.Multi(listOf(stop("petrol pump"), MegCommand.Call("mom"))), cmd("add a petrol pump and call mom"))
        assertEquals(stop("bread and butter"), cmd("add a stop at bread and butter"))
    }

    @Test fun `a request that names no song is not searched for`() {
        for (s in listOf("play me a song", "play me some music", "play us something")) assertEquals(s, play, cmd(s))
        for (s in listOf("play another song", "play another one", "play something else", "play something different", "play a different song",
            "play the next one")) {
            assertEquals(s, next, cmd(s))
        }
        for (s in listOf("me porto bonito", "me and you", "another love")) assertEquals(s, MegCommand.PlayMusic(s), cmd("play $s"))
    }

    @Test fun `a title in bold or italics is said and a stage direction is not`() {
        assertEquals("I'd go with Tum Hi Ho tonight, it fits the rain.", MegBrain.reply("[warmly] I'd go with **Tum Hi Ho** tonight, it fits the rain.")?.text)
        assertEquals("Try Truffles in Koramangala for burgers!", MegBrain.reply("Try *Truffles in Koramangala* for burgers!")?.text)
        assertEquals("Heading out!", MegBrain.reply("Heading out! *starts the music*")?.text)
        assertEquals("Sure! chalo chalte hain.", MegBrain.reply("Sure! *हँसते हुए* चलो चलते हैं.")?.text)
        assertEquals("Try Truffles, it's great, or Toit.", MegBrain.reply("Try *Truffles*, it's great, or *Toit*.")?.text)
    }

    @Test fun `a Home tile that is not there is said without her own name for it`() {
        for (s in listOf("make the fourth tile maps", "replace the fifth tile with trips")) {
            val c = HomePhrases.parse(s) as MegCommand.EditHome
            val out = HomePlan.plan(c, dev.kuntal.cockpit.data.HomeLayout.defaultFor(true), true, emptyList(), Lang.En)
            assertEquals(s, Outcome.Say("That isn't on Home."), out)
        }
    }
}
