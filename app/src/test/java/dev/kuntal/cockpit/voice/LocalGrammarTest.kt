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
            "mujhe MG Road jana hai" to Navigate("mg road"),
            "Koramangala ka rasta dikhao" to Navigate("koramangala"),
            "एयरपोर्ट चलो" to Navigate("एयरपोर्ट"),
        )
        cases.forEach { (said, want) -> assertEquals(said, want, cmd(said)) }
    }

    @Test fun screensWinOverPlaces() {
        assertEquals(OpenScreen("settings"), cmd("go to settings"))
        assertEquals(OpenScreen("trips"), cmd("open my trips"))
        assertEquals(OpenScreen("trips"), cmd("trips kholo"))
        assertEquals(OpenScreen("phone"), cmd("phone kholo"))
        assertEquals(OpenScreen("drive"), cmd("show the dashboard"))
        assertEquals(OpenScreen("home"), cmd("take me home"))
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
        assertEquals(Volume(level = 0), cmd("mute"))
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
