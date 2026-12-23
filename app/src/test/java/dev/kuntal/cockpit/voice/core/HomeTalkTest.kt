package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's layout by voice: the phrases ([HomePhrases]), and what each comes to on the layout as it is ([HomePlan]). */
class HomeTalkTest {
    private val apps = listOf(
        AppEntry("WhatsApp", "com.whatsapp", "com.whatsapp.Main"),
        AppEntry("Spotify", "com.spotify.music", "com.spotify.music.MainActivity"),
        AppEntry("YouTube", "com.google.android.youtube", "com.google.android.youtube.Main"),
        AppEntry("Google Maps", "com.google.android.apps.maps", "com.google.android.apps.maps.Main"),
        AppEntry("YouTube Music", "com.google.android.apps.youtube.music", "com.google.android.apps.youtube.music.Main"),
    )
    private val carHome = HomeLayout.defaultFor(true)
    private val liteHome = HomeLayout.defaultFor(false)

    private fun plan(said: String, home: HomeLayout = carHome, car: Boolean = true, lang: Lang = Lang.En): Outcome {
        val c = HomePhrases.parse(said) as? MegCommand.EditHome ?: error("not a Home edit: $said")
        return HomePlan.plan(c, home, car, apps, lang)
    }

    private fun layoutOf(out: Outcome): HomeLayout {
        assertTrue("$out", out is Outcome.Done)
        val e = (out as Outcome.Done).effects.single()
        assertTrue("$e", e is Effect.SetHome)
        return (e as Effect.SetHome).layout
    }

    /** What Home can draw: its own normal form, every slot filled, nothing shown twice. */
    private fun assertDrawable(l: HomeLayout, car: Boolean = true) {
        assertEquals(l, l.normalised(car))
        assertEquals(l.tiles.size, l.tiles.toSet().size)
        assertEquals(l.links.size, l.links.toSet().size)
        assertEquals(l.vitals.size, l.vitals.toSet().size)
    }

    // ---- the phrases ----

    @Test fun phrases() {
        val put = { w: String -> MegCommand.EditHome(HomeOp.Put, w) }
        val remove = { w: String -> MegCommand.EditHome(HomeOp.Remove, w) }
        assertEquals(put("whatsapp"), HomePhrases.parse("put WhatsApp on Home"))
        assertEquals(put("spotify"), HomePhrases.parse("add Spotify to the home screen"))
        assertEquals(put("whatsapp"), HomePhrases.parse("WhatsApp ko home pe daal do"))
        assertEquals(remove("trips"), HomePhrases.parse("remove Trips from Home"))
        assertEquals(remove("trips"), HomePhrases.parse("Trips ko home se hatao"))
        assertEquals(MegCommand.EditHome(HomeOp.Replace, "radio", "last trip"), HomePhrases.parse("replace Radio with Last trip on Home"))
        assertEquals(MegCommand.EditHome(HomeOp.Replace, "dash cam", "spotify"), HomePhrases.parse("put Spotify instead of Dash cam on home"))
        assertEquals(MegCommand.EditHome(HomeOp.Reset), HomePhrases.parse("reset Home"))
        assertEquals(MegCommand.EditHome(HomeOp.Reset), HomePhrases.parse("home screen reset karo"))
    }

    @Test fun thePhrasesReachHomeThroughTheGrammar() {
        assertEquals(MegCommand.EditHome(HomeOp.Put, "whatsapp"), LocalGrammar.parse("Hey Meg, put WhatsApp on Home", Lang.En)?.command)
        assertEquals(MegCommand.EditHome(HomeOp.Remove, "trips"), LocalGrammar.parse("Trips ko home se hatao", Lang.Hinglish)?.command)
        assertEquals(MegCommand.EditHome(HomeOp.Reset), LocalGrammar.parse("reset home", Lang.En)?.command)
    }

    @Test fun trapsAreNotHomeEdits() {
        for (said in listOf("put the phone down", "remove the song", "replace the battery", "go home", "take me home", "replace radio with jazz",
            "add a stop at home", "show me the way home", "home")) {
            assertTrue("$said -> ${HomePhrases.parse(said)}", HomePhrases.parse(said) !is MegCommand.EditHome)
            assertTrue("$said -> ${LocalGrammar.parse(said, Lang.En)?.command}", LocalGrammar.parse(said, Lang.En)?.command !is MegCommand.EditHome)
        }
        assertEquals(MegCommand.Navigate("home"), LocalGrammar.parse("take me home", Lang.En)?.command)
    }

    // ---- the plan ----

    @Test fun anAppGoesInTheLastShortcutSlot() {
        val out = plan("put WhatsApp on Home")
        val l = layoutOf(out)
        assertEquals(listOf("Trips", "Parking", "Diagnose", "Sound", "app:com.whatsapp"), l.links)
        assertEquals(carHome.tiles, l.tiles)
        assertEquals("WhatsApp is on Home now, in place of Dash cam.", (out as Outcome.Done).says)
        assertDrawable(l)
        // in Hinglish
        assertEquals("WhatsApp ab Home pe hai, Dash cam ki jagah.", (plan("WhatsApp ko home pe daal do", lang = Lang.Hinglish) as Outcome.Done).says)
    }

    @Test fun aTileAndAReadingGoInTheLastSlotOfTheirKind() {
        val tile = plan("put Last trip on Home")
        assertEquals(listOf(HomeTile.Maps, HomeTile.Radio, HomeTile.LastTrip), layoutOf(tile).tiles)
        assertEquals("Last trip is on Home now, in place of Climate.", (tile as Outcome.Done).says)
        val vital = plan("put Battery on Home")
        assertEquals(listOf(HomeVital.Coolant, HomeVital.Battery), layoutOf(vital).vitals)
        assertEquals("Battery is on Home now, in place of Engine load.", (vital as Outcome.Done).says)
    }

    @Test fun somethingAlreadyOnHomeIsAlready() {
        assertEquals(Outcome.Say("Trips is already on Home."), plan("put Trips on Home"))
        assertEquals(Outcome.Say("Radio is already on Home."), plan("add radio to home"))
        val withApp = carHome.withLink(4, "app:com.whatsapp")
        assertEquals(Outcome.Say("WhatsApp is already on Home."), plan("put WhatsApp on Home", withApp))
    }

    @Test fun removingATileGivesItsSlotSomethingNotShownElsewhere() {
        val out = plan("remove Trips from Home")
        val l = layoutOf(out)
        assertTrue(HomeLink.Trips.name !in l.links)
        assertEquals(listOf("Car", "Parking", "Diagnose", "Sound", "DashCam"), l.links)
        assertEquals("Trips is off Home; Car is in its place.", (out as Outcome.Done).says)
        assertDrawable(l)

        val tile = layoutOf(plan("remove Radio from Home"))
        assertTrue(HomeTile.Radio !in tile.tiles)
        assertEquals(HomeTile.Maps, tile.tiles[0])
        assertDrawable(tile)

        val vital = layoutOf(plan("Coolant ko home se hatao"))
        assertTrue(HomeVital.Coolant !in vital.vitals)
        assertDrawable(vital)

        // an app comes off and a default that is free takes its place
        val withApp = carHome.withLink(4, "app:com.whatsapp")
        val gone = plan("remove WhatsApp from Home", withApp)
        assertEquals(carHome.links, layoutOf(gone).links)
        assertEquals("WhatsApp is off Home; Dash cam is in its place.", (gone as Outcome.Done).says)
    }

    /** What the driver calls a shortcut: one of the cockpit's, or an app by its name. */
    private fun linkName(id: String, car: Boolean) =
        HomeLink.entries.firstOrNull { it.name == id }?.label(car) ?: apps.first { HomeLayout.APP + it.pkg == id }.label

    @Test fun everyRemovalLeavesAHomeThatCanBeDrawn() {
        for (car in listOf(true, false)) {
            val home = HomeLayout.defaultFor(car)
            val names = home.tiles.map { it.label } + home.links.map { id -> linkName(id, car) } + home.vitals.map { it.label }
            for (n in names) {
                val out = HomePlan.plan(MegCommand.EditHome(HomeOp.Remove, n), home, car, apps, Lang.En)
                val l = layoutOf(out)
                assertDrawable(l, car)
                assertTrue("$n (car=$car): $l", l != home)
            }
        }
    }

    @Test fun removingWhatIsNotOnHome() {
        assertEquals(Outcome.Say("Spotify isn't on Home."), plan("remove Spotify from Home"))
        assertEquals(Outcome.Say("Phone isn't on Home."), plan("remove Phone from Home"))
    }

    @Test fun replacingByKind() {
        // a tile with a shortcut-kind thing: refused, she says what it can be
        assertEquals(Outcome.Say("Radio is a different kind of slot; WhatsApp can only go on Home as a shortcut."),
            plan("replace Radio with WhatsApp on Home"))
        // a tile with a tile: that slot
        val out = plan("replace Radio with Last trip on Home")
        assertEquals(listOf(HomeTile.Maps, HomeTile.LastTrip, HomeTile.Climate), layoutOf(out).tiles)
        assertEquals("Last trip is on Home now, in place of Radio.", (out as Outcome.Done).says)
        // a shortcut with an app, said "instead of": that slot
        val inst = plan("put Spotify instead of Dash cam on home")
        assertEquals("app:com.spotify.music", layoutOf(inst).links[4])
        assertEquals("Spotify is on Home now, in place of Dash cam.", (inst as Outcome.Done).says)
        val parking = plan("put WhatsApp in place of Parking")
        assertEquals("app:com.whatsapp", layoutOf(parking).links[1])
        // what is to be replaced must be on Home
        assertEquals(Outcome.Say("Phone isn't on Home."), plan("replace Phone with WhatsApp on Home"))
        // a tile already shown elsewhere swaps, never shows twice
        val swap = layoutOf(plan("replace Radio with Maps on Home"))
        assertDrawable(swap)
    }

    @Test fun reset() {
        assertEquals(Outcome.Say("Home already has its original layout."), plan("reset Home"))
        assertEquals(Outcome.Say("Home already has its original layout."), plan("reset home", liteHome, car = false))
        val changed = carHome.withLink(4, "app:com.whatsapp")
        // asked first: the driver's own layout goes (the lead's decision); the yes resets it
        val asked = plan("reset Home", changed) as Outcome.Ask
        assertEquals("Put Home back to its original layout? Your changes to it go.", asked.says)
        val yes = (asked.question as Question.Confirm).then as MegCommand.EditHome
        assertEquals(Outcome.Done(listOf(Effect.SetHome(carHome)), "Home is back to its original layout."),
            HomePlan.plan(yes, changed, true, apps, Lang.En))
        assertEquals(Outcome.Say("Home's layout changes once Cockpit is open; open it and ask again."), HomePlan.plan(MegCommand.EditHome(HomeOp.Reset), null, true, apps, Lang.En))
    }

    @Test fun cockpitLiteHasNoClimate() {
        val out = plan("put Climate on Home", liteHome, car = false)
        assertEquals(Outcome.Say("Home has no climate; it can show tiles like Mileage or Last trip, and any app as a shortcut."), out)
        assertTrue(HomeTile.Climate !in HomeTile.choices(false))
        // in a car it is a tile (and on Home already)
        assertEquals(Outcome.Say("Climate is already on Home."), plan("put Climate on Home"))
        // an app in Lite takes Lite's last shortcut
        val app = plan("put Spotify on Home", liteHome, car = false)
        assertEquals("Spotify is on Home now, in place of WhatsApp.", (app as Outcome.Done).says)
        assertDrawable(layoutOf(app), car = false)
        // Fixed (QA's report): Lite's "Service" shortcut is already on Home, so nothing is swapped.
        assertEquals(Outcome.Say("Service is already on Home."), plan("put Service on Home", liteHome, car = false))
    }

    @Test fun unknownThings() {
        assertEquals(Outcome.Say("Home has no moon; it can show tiles like Mileage or Last trip, and any app as a shortcut."), plan("put the moon on Home"))
        assertNull(HomePhrases.parse(""))
    }
}
