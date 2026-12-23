package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegCommand.AddStop
import dev.kuntal.cockpit.voice.core.MegCommand.Call
import dev.kuntal.cockpit.voice.core.MegCommand.Media
import dev.kuntal.cockpit.voice.core.MegCommand.Navigate
import dev.kuntal.cockpit.voice.core.MegCommand.OpenScreen
import dev.kuntal.cockpit.voice.core.MegCommand.PlayMusic
import dev.kuntal.cockpit.voice.core.MegCommand.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalGrammarTest {

    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun destinationInEnglishHinglishAndHindi() {
        val cases = mapOf(
            "Hey Meg, set destination to Phoenix" to Navigate("phoenix"),
            "set the destination to Phoenix Marketcity Whitefield" to Navigate("phoenix marketcity whitefield"),
            "navigate to Indiranagar metro station" to Navigate("indiranagar metro station"),
            "take me to the airport" to Navigate("airport"),
            "Phoenix chalo" to Navigate("phoenix"),
            "airport tak chalo" to Navigate("airport"),
            // "X jana hai" is as often a plan as a request: a guess she asks about offline (two levels of sure; changed by team meg)
            "mujhe MG Road jana hai" to MegCommand.Loose(Navigate("mg road")),
            "Koramangala ka rasta dikhao" to Navigate("koramangala"),
            "एयरपोर्ट चलो" to Navigate("एयरपोर्ट"),
        )
        cases.forEach { (said, want) -> assertEquals(said, want, cmd(said)) }
    }

    /**
     * The owner's report: "set the destination" was answered but nothing was set. These went to the chat model, which may say it set
     * a destination without doing so; the grammar now takes them, a dropped "to" included.
     */
    @Test fun destinationSaidEveryOtherWayIsANavigation() {
        val cases = mapOf(
            "set destination Indiranagar" to Navigate("indiranagar"),
            "set the destination Toit Indiranagar" to Navigate("toit indiranagar"),
            "set my destination for the airport" to Navigate("airport"),
            "change destination to Koramangala" to Navigate("koramangala"),
            "change my destination to the airport" to Navigate("airport"),
            "set the location to MG Road" to Navigate("mg road"),
            "set navigation to Phoenix Marketcity" to Navigate("phoenix marketcity"),
            "start navigation to HSR Layout" to Navigate("hsr layout"),
            "navigate me to Whitefield" to Navigate("whitefield"),
            "destination to Jayanagar" to Navigate("jayanagar"),
            "set destination home" to Navigate("home"),
        )
        cases.forEach { (said, want) -> assertEquals(said, want, cmd(said)) }
    }

    /** No place said: she asks "Where to?" and waits, instead of the chat model answering and setting nothing. */
    @Test fun destinationWithNoPlaceIsAskedFor() {
        listOf(
            "set the destination", "Hey Meg, set destination", "set a destination", "I want to set a destination", "change the destination",
            "set a new destination", "start navigation", "navigate", "set the destination to", "destination set karo", "kahan chalna hai",
        ).forEach { assertEquals(it, MegCommand.AskDestination, cmd(it)) }
        assertEquals(Navigate("phoenix"), cmd("destination Phoenix set karo"))       // a place said with it is still the place
    }

    @Test fun screensWinOverPlaces() {
        assertEquals(OpenScreen("settings"), cmd("go to settings"))
        assertEquals(OpenScreen("trips"), cmd("open my trips"))
        assertEquals(OpenScreen("trips"), cmd("trips kholo"))
        assertEquals(OpenScreen("phone"), cmd("phone kholo"))
        assertEquals(OpenScreen("drive"), cmd("show the dashboard"))
        assertEquals(OpenScreen("home"), cmd("go home"))                     // the launcher's Home screen
        assertEquals(OpenScreen("home"), cmd("open the home screen"))
        assertEquals(OpenScreen("settings"), cmd("kholo settings"))            // the verb first, as it is also said
        assertEquals(OpenScreen("trips"), cmd("dikhao my trips"))
        assertEquals(OpenScreen("settings"), cmd("खोलो settings"))
    }

    @Test fun takeMeHomeDrivesHome() {
        listOf("take me home", "Hey Meg, take me home please", "drive home", "let's go home", "head home", "ghar le chalo", "घर ले चलो")
            .forEach { assertEquals(it, Navigate("home"), cmd(it)) }
    }

    @Test fun findSomethingNearby() {
        val cases = listOf(
            "find a petrol pump" to "petrol pump",
            "find the nearest petrol pump" to "petrol pump",
            "find me a coffee shop nearby" to "coffee shop",
            "nearest ATM" to "atm",
            "where is the nearest hospital" to "hospital",
            "petrol pump near me" to "petrol pump",
            "i need a pharmacy" to "pharmacy",
            "paas mein ATM dhundo" to "atm",
            "petrol pump dhundo" to "petrol pump",
            "paas mein petrol pump kahan hai" to "petrol pump",
            "koi chai ki dukaan dhundo" to "chai ki dukaan",
        )
        cases.forEach { (said, want) -> assertEquals(said, MegCommand.FindNearby(want), cmd(said)) }
        assertNull(cmd("Aarav kahan hai"))                                       // a person, not a place to find
        assertNull(cmd("find settings"))                                         // a screen is not a place to search for
        assertEquals(AddStop("petrol pump"), cmd("raste mein petrol pump dhundo"))
    }

    @Test fun stopsAndEndingNavigation() {
        assertEquals(AddStop("petrol pump"), cmd("Raste mein petrol pump?"))
        assertEquals(AddStop("petrol pump"), cmd("raste mein koi petrol pump dhundo"))
        assertEquals(AddStop("atm"), cmd("add a stop at an ATM"))
        assertEquals(AddStop("coffee"), cmd("coffee on the way"))
        assertEquals(MegCommand.StopNavigation, cmd("stop navigation"))
        assertEquals(MegCommand.StopNavigation, cmd("navigation band karo"))
    }

    @Test fun calls() {
        assertEquals(Call("aarav"), cmd("Aarav ko call karo"))
        assertEquals(Call("aarav mehta"), cmd("call Aarav Mehta"))
        assertEquals(Call("mummy"), cmd("mummy ko phone lagao"))
        assertEquals(Call("papa"), cmd("Hey Meg, call papa please"))
        assertEquals(Call("आरव"), cmd("आरव को कॉल करो"))
    }

    @Test fun musicOnYoutubeMusic() {
        assertEquals(PlayMusic("arijit"), cmd("Arijit ka koi gaana lagao"))
        assertEquals(PlayMusic("kesariya"), cmd("Kesariya bajao"))
        assertEquals(PlayMusic("kesariya"), cmd("play Kesariya on YouTube Music"))
        assertEquals(PlayMusic("ar rahman"), cmd("play songs by AR Rahman"))
        assertEquals(Media(MediaOp.Play), cmd("gaana chalao"))
        assertEquals(Media(MediaOp.Play), cmd("play music"))
        // PM item 4: "say that again" is not the song's restart, and the restart stays the song's
        for (s in listOf("say that again", "phir se bolo", "what did you say", "kya kaha", "meg say that again please", "pardon", "dobara bolo")) {
            assertEquals(s, MegCommand.SayAgain, cmd(s))
        }
        assertEquals(MegCommand.Control(dev.kuntal.cockpit.voice.core.MediaCtl.Restart), cmd("dobara bajao"))
        assertEquals(MegCommand.Control(dev.kuntal.cockpit.voice.core.MediaCtl.Restart), cmd("dobara chalao"))
        org.junit.Assert.assertTrue(cmd("repeat this song") !is MegCommand.SayAgain)
        // qa-drive round 2, item 23: they went to the chat, and with no network nothing played
        for (s in listOf("play something", "kuch gaana bajao", "play anything", "koi gaana lagao", "meg play something please")) {
            assertEquals(s, Media(MediaOp.Play), cmd(s))
        }
        assertEquals(Media(MediaOp.Next), cmd("gaana badlo"))
        assertEquals(Media(MediaOp.Next), cmd("next song"))
        assertEquals(Media(MediaOp.Prev), cmd("pichla gaana"))
        assertEquals(Media(MediaOp.Pause), cmd("pause"))
    }

    @Test fun volume() {
        assertEquals(Volume(level = 12), cmd("volume 12"))
        assertEquals(Volume(level = 12), cmd("awaaz 12 kar do"))
        assertEquals(Volume(level = 12), cmd("set volume to twelve"))
        assertEquals(Volume(level = 12), cmd("volume barah karo"))
        assertEquals(Volume(step = -2), cmd("awaaz thoda kam kar do"))
        assertEquals(Volume(step = 2), cmd("volume up"))
        assertEquals(Volume(step = 2), cmd("louder"))
        assertEquals(MegCommand.Mute(true), cmd("mute"))
        assertEquals(MegCommand.Mute(true), cmd("awaaz band karo"))
        assertEquals(MegCommand.Mute(false), cmd("unmute"))
        assertEquals(MegCommand.Mute(false), cmd("sound back on"))
        assertEquals(MegCommand.Mute(false), cmd("awaaz chalu karo"))
        assertEquals(Volume(level = 0), cmd("volume zero"))                    // a level, not a mute
        listOf("volume max", "max volume", "full volume", "volume full", "volume maximum", "awaaz poori kar do", "turn it all the way up")
            .forEach { assertEquals(it, Volume(level = Volume.MAX), cmd(it)) }
    }

    @Test fun cancelAndUnknown() {
        assertEquals(MegCommand.Cancel, cmd("never mind"))
        assertEquals(MegCommand.Cancel, cmd("rehne do"))
        assertNull(cmd("why is my boost low"))
        assertNull(cmd(""))
        assertNull(cmd("hey meg"))
    }

    @Test fun answers() {
        assertEquals(MegCommand.Pick(0), LocalGrammar.parseAnswer("pehla"))
        assertEquals(MegCommand.Pick(0), LocalGrammar.parseAnswer("the first one"))
        assertEquals(MegCommand.Pick(1), LocalGrammar.parseAnswer("doosra wala"))
        assertEquals(MegCommand.Pick(1), LocalGrammar.parseAnswer("number 2"))
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("haan"))
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("Yes please"))
        assertEquals(MegCommand.No, LocalGrammar.parseAnswer("nahi"))
        assertEquals(MegCommand.Cancel, LocalGrammar.parseAnswer("cancel"))
        assertNull(LocalGrammar.parseAnswer("Whitefield"))
    }

    @Test fun language() {
        assertEquals(Lang.Hinglish, LocalGrammar.detectLang("Aarav ko call karo"))
        assertEquals(Lang.Hi, LocalGrammar.detectLang("एयरपोर्ट चलो"))
        assertEquals(Lang.En, LocalGrammar.detectLang("set destination to Phoenix"))
        assertEquals(Lang.En, LocalGrammar.detectLang("do it"))
    }
}
