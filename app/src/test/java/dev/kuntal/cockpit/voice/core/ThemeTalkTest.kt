package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The themes by voice (night M14, M24, M26, M33) and a picture looked for to make one: the phrases, the names, and what she says. */
class ThemeTalkTest {
    private val names = Themes.all.map { it.name }
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun step(s: String) = (cmd(s) as? StepTheme)?.step

    /** The theme [s] ends up at, through the grammar, the planner and the match. */
    private fun lands(s: String, apps: List<AppEntry> = emptyList()): String? {
        val out = cmd(s)?.let { Planner.plan(it, PlanContext(Lang.En, apps = { apps }, themes = { names })) } as? Outcome.Done
        return out?.effects?.filterIsInstance<Effect.SetTheme>()?.singleOrNull()?.let { ThemeMatch.find(it.name, names) }
    }

    @Test fun everyNameAndEveryAliasFindsItsOwnTheme() {
        for (n in names) {
            assertEquals(n, n, ThemeMatch.find(n, names))
            assertEquals("squeezed $n", n, ThemeMatch.find(n.filter { it != ' ' }, names))
            for (a in ThemeNames.aliases(n)) assertEquals("$a for $n", n, ThemeMatch.find(a, names))
            assertEquals("switch to $n theme", n, lands("switch to $n theme"))
        }
        val all = names.flatMap { n -> (listOf(n) + ThemeNames.aliases(n)).map { ThemeMatch.key(it) }.distinct() }
        assertEquals("one name for two themes", emptyList<String>(), all.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.toList())
    }

    @Test fun namesAsPeopleAndRecognisersWriteThem() {
        mapOf(
            "switch to starlight theme" to "Starlite", "put on the nightpost theme" to "Night Post", "neonrain theme lagao" to "Neon Rain",
            "four color theme" to "Four Colour", "rain theme" to "Neon Rain", "ukiyo e theme" to "Ukiyo", "jantar mantar theme laga do" to "Jantar",
            "black theme" to "OLED black", "truck theme" to "Highway", "timbrline theme" to "Timberline", "monsson theme" to "Monsoon",
            "change the look to starlite" to "Starlite", "starlite look" to "Starlite",
        ).forEach { (s, want) -> assertEquals(s, want, lands(s)) }
    }

    /** Every theme on the page, asked for the ways people do, and the new worlds as a recogniser is likely to miss them. */
    @Test fun everyThemeWorksInEnglishAndHinglishAndAsMisheard() {
        for (n in names) for (said in listOf("switch to $n theme", "$n theme lagao", "$n wali theme laga do", "theme $n kar do", "change the theme to $n"))
            assertEquals(said, n, lands(said))
        mapOf(
            "vitral" to "Vitrail", "vitriol" to "Vitrail", "we trail" to "Vitrail", "you key oh" to "Ukiyo", "iron night" to "Iron Knight",
            "lava knight" to "Lava Night", "sun crust" to "Sun Crest", "dragon tied" to "Dragon Tide", "hedge row" to "Hedgerow", "ghost see" to "Ghost Sea",
            "firewatch" to "Fire Watch", "wheat strom" to "Wheat Storm", "wild stalin" to "Wild Stallion", "purl dragon" to "Pearl Dragon",
            "cosmic cliff" to "Cosmic Cliffs", "tiger" to "Tiger Mountain", "read dragon" to "Red Dragon",
        ).forEach { (heard, want) ->
            assertEquals(heard, want, lands("switch to $heard theme"))
            assertEquals("$heard, Hinglish", want, lands("$heard theme lagao"))
        }
        mapOf("आयरन नाइट थीम लगाओ" to "Iron Knight", "रेड ड्रैगन थीम लगाओ" to "Red Dragon", "घोस्ट सी थीम लगाओ" to "Ghost Sea",
            "टाइगर माउंटेन थीम लगाओ" to "Tiger Mountain", "विट्रेल थीम लगाओ" to "Vitrail", "लावा नाइट थीम लगाओ" to "Lava Night")
            .forEach { (said, want) -> assertEquals(said, want, lands(dev.kuntal.cockpit.voice.core.speech.HinglishScript.forMeg(said))) }
        // three dragons: she asks which, and none is put on by chance
        assertNull(ThemeMatch.find("dragon", names))
        assertEquals(setOf("Dragon Tide", "Pearl Dragon", "Red Dragon"), ThemeMatch.close("dragon", names).toSet())
    }

    @Test fun aNameThatCanBeNothingElseNeedsNoWordTheme() {
        listOf("switch to neon rain", "open neon rain", "neon rain lagao").forEach { assertEquals(it, "Neon Rain", lands(it)) }
        listOf("switch to night post", "night post lagao", "night post laga do").forEach { assertEquals(it, "Night Post", lands(it)) }
        // a word people also mean otherwise: only when no app has the name, and never instead of a song or a place
        assertEquals("Monsoon", lands("switch to monsoon"))
        assertNull(lands("open highway", listOf(AppEntry("Highway", "game.highway", ""))))
        assertEquals(MegCommand.PlayMusic("highway"), cmd("highway bajao"))
        assertEquals(MegCommand.PlayMusic("aurora"), cmd("play aurora"))
        assertTrue(cmd("navigate to jantar mantar") is MegCommand.Navigate)
        assertFalse("a place said on its own", cmd("jantar mantar") is MegCommand.SetTheme)
    }

    @Test fun nextPreviousAnyAndWhich() {
        listOf("next theme", "agla theme", "agli theme lagao", "another theme", "go to the next theme", "doosra theme lagao", "next look")
            .forEach { assertEquals(it, ThemeStep.Next, step(it)) }
        listOf("previous theme", "pichla theme", "pichli theme laga do", "go back to the last theme").forEach { assertEquals(it, ThemeStep.Previous, step(it)) }
        listOf("random theme", "surprise me with a theme", "surprise me with a new look", "koi bhi theme laga do").forEach { assertEquals(it, ThemeStep.Surprise, step(it)) }
        listOf("what's the theme", "which theme is on", "kaunsi theme hai", "what theme is this").forEach { assertEquals(it, ThemeStep.Which, step(it)) }
        assertNull("not only about themes: the chat's", cmd("surprise me"))
        assertEquals(MegCommand.Media(MediaOp.Next), cmd("next song"))
    }

    @Test fun theStepsWalkThePagesOrderAndGoRound() {
        assertEquals(names[1], ThemeMatch.step(ThemeStep.Next, names[0], names, 0))
        assertEquals(names[0], ThemeMatch.step(ThemeStep.Next, names.last(), names, 0))
        assertEquals(names.last(), ThemeMatch.step(ThemeStep.Previous, names[0], names, 0))
        for (seed in listOf(-7, 0, 1, 19, Int.MIN_VALUE)) {
            val any = ThemeMatch.step(ThemeStep.Surprise, "Highway", names, seed)
            assertTrue("$any", any in names && any != "Highway" && any != "My picture")
        }
        assertNull(ThemeMatch.step(ThemeStep.Next, null, emptyList(), 0))
    }

    @Test fun whatThereIsAndDarkOrLightOpenThePage() {
        listOf("what themes do you have", "show me all the themes", "kaunsi themes hain", "dark theme", "switch to light theme", "change the theme")
            .forEach { assertEquals(it, MegCommand.OpenSettings("themes"), cmd(it)) }
    }

    @Test fun aMissNamesAtMostThreeAndOnlyCloseOnes() {
        assertEquals(emptyList<String>(), ThemeMatch.close("purple", names))
        assertEquals("There's no theme called Purple. Say next theme, or see them all in Settings, Themes.", ThemeReplies(Lang.En).miss("Purple", emptyList()))
        val night = ThemeMatch.close("night city", names)
        assertTrue("$night", "Night Post" in night && night.size <= 3)
        assertEquals("There's no theme called X. Did you mean Night Post or Midnight?", ThemeReplies(Lang.En).miss("X", listOf("Night Post", "Midnight")))
        assertEquals("X naam ki theme nahi hai. Night Post chahiye thi?", ThemeReplies(Lang.Hinglish).miss("X", listOf("Night Post")))
    }

    @Test fun aPictureForAThemeIsLookedForInTheBrowser() {
        mapOf(
            "find me a mountains wallpaper" to "mountains", "find me a red sports car picture for my theme" to "red sports car",
            "search for a wallpaper of the himalayas" to "himalayas", "find a picture of old delhi for my theme" to "old delhi",
            "pahadon ka wallpaper dhundo" to "pahadon", "theme ke liye samundar ki photo dhundo" to "samundar",
            "get me a rainy mumbai night wallpaper for my home screen" to "rainy mumbai night",
        ).forEach { (s, q) -> assertEquals(s, FindPicture(q), cmd(s)) }
        val out = Planner.plan(FindPicture("old delhi & rain"), PlanContext(Lang.En)) as Outcome.Done
        assertEquals(listOf<Effect>(PictureSearch("https://www.google.com/search?tbm=isch&q=old+delhi+%26+rain+wallpaper")), out.effects)
        assertEquals("Looking for old delhi & rain pictures. Pick one, then tap Share and Cockpit.", out.says)
        assertEquals("nothing said about it", MegCommand.OpenSettings("pictures"), cmd("find me a nice wallpaper"))
        // not about a theme at all
        listOf("show me a picture of the car", "find a wallpaper shop nearby", "show my pictures").forEach { assertFalse(it, cmd(it) is FindPicture) }
    }
}
