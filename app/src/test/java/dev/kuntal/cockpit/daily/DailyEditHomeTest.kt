package dev.kuntal.cockpit.daily

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.view.KeyEvent
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.InstalledApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Everyday journey 12 (docs/teams/home-daily.md): Edit Home. The owner opens Settings > Home from Home, picks a tile, a shortcut and a
 * reading in the chooser, and goes back to Home: the new choice is there at once, in the slot it was chosen for, never twice, and it
 * does what it says.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyEditHomeTest : DailyBase() {

    @Test fun swappingATileShowsOnHomeAtOnceInTheRightSlotWithNoDuplicate() {
        val d = drive("Home")
        d.tap("Edit Home ›")
        assertEquals("Settings > Home", d.screen())
        d.tapAt(TILE_PILL_X0, TILE_PILL_Y)                     // big tile 1 (Maps)
        assertTrue("the chooser opened: ${d.texts()}", d.has("Big tile 1 shows…"))
        d.tap("Climate")                                       // what tile 3 shows: the two swap
        assertFalse("the chooser closed", d.has("Big tile 1 shows…"))
        assertEquals(listOf(HomeTile.Climate, HomeTile.Radio, HomeTile.Maps), stored.home.tiles)
        assertEquals("the pills say so", listOf("Climate", "Radio", "Maps"), row(d, TILE_PILL_Y, x0 = 400f, x1 = 1150f))

        d.dock(0)
        assertEquals("Home", d.screen())
        assertEquals("Home's tiles, in order, at once", listOf("Climate", "Radio", "Maps"), row(d, TILE_LABEL_Y, x1 = 720f))
        // each slot does what its new tile says
        d.tapAt(TILE_X[0], TILE_Y)
        assertTrue("slot 1 (Climate) opens Car: ${d.texts()}", d.has("Odometer"))
        d.back()
        d.tapAt(TILE_X[2], TILE_Y)
        assertTrue("slot 3 (Maps) opens the map: ${d.texts()}", d.has("Google Maps"))
        d.back()
        d.m.processDeath()
        assertEquals("the layout survives a restart", listOf("Climate", "Radio", "Maps"), row(d, TILE_LABEL_Y, x1 = 720f))
    }

    @Test fun aShortcutAndAReadingChangedInSettingsShowOnHomeInTheirSlots() {
        val d = drive("Home")
        d.tap("Edit Home ›")
        d.tapAt(LINK_PILL_X0, LINK_PILL_Y)                     // shortcut 1 (Trips)
        assertTrue("the chooser opened: ${d.texts()}", d.has("Shortcut 1 shows…"))
        d.tap("Media")
        d.tapAt(LINK_PILL_X0 + LINK_PILL_STEP * 4, LINK_PILL_Y) // shortcut 5 (Dash cam)
        assertTrue("the chooser opened: ${d.texts()}", d.has("Shortcut 5 shows…"))
        d.tap("Trips")
        d.tapAt(TILE_PILL_X0, VITAL_PILL_Y)                    // reading 1 (Coolant)
        assertTrue("the chooser opened: ${d.texts()}", d.has("Reading 1 shows…"))
        d.tap("Battery")
        assertEquals(listOf("Media", "Parking", "Diagnose", "Sound", "Trips"), stored.home.links)
        assertEquals(listOf(HomeVital.Battery, HomeVital.EngineLoad), stored.home.vitals)

        d.dock(0)
        assertEquals("Home", d.screen())
        val links = row(d, LINK_LABEL_Y, x1 = 720f)
        assertEquals("Home's shortcuts, in order", listOf("Media", "Parking", "Diagnostics", "Sound", "Trips"), links)
        assertFalse("Dash cam is gone from Home", "Dash cam" in links)
        assertEquals("Home's readings, in order", listOf("Battery", "Engine load"), row(d, VITAL_LABEL_Y, x0 = 720f, x1 = 1150f))
        assertFalse("no Coolant card left on Home", d.has("Coolant"))
        assertTrue("the Battery card shows volts: ${d.seen().filter { it.y0 > 690 && it.x0 > 720 }}",
            d.seen().any { it.text == "V" && it.x0 in 752f..940f && it.y0 > 700f })
        d.tapAt(LINK_X[0], LINK_Y)
        assertTrue("shortcut 1 (Media) opens Media: ${d.texts()}", d.has("Get YouTube Music"))
        d.back()
        d.tapAt(LINK_X[4], LINK_Y)
        assertTrue("shortcut 5 (Trips) opens Trips: ${d.texts()}", d.has("Export CSV"))
    }

    @Test fun choosingAReadingTheOtherCardShowsSwapsThemAndOriginalLayoutPutsAllBack() {
        val d = drive("Home")
        d.tap("Edit Home ›")
        d.tapAt(TILE_PILL_X0, VITAL_PILL_Y)
        d.tap("Engine load")                                   // what reading 2 shows
        assertEquals(listOf(HomeVital.EngineLoad, HomeVital.Coolant), stored.home.vitals)
        d.tap("Original layout")
        assertEquals(HomeLayout(), stored.home)
        d.dock(0)
        assertEquals(listOf("Coolant", "Engine load"), row(d, VITAL_LABEL_Y, x0 = 720f, x1 = 1150f))
        assertEquals(listOf("Maps", "Radio", "Climate"), row(d, TILE_LABEL_Y, x1 = 720f))
        assertEquals(listOf("Trips", "Parking", "Diagnostics", "Sound", "Dash cam"), row(d, LINK_LABEL_Y, x1 = 720f))
    }

    @Test fun anInstalledAppAsAShortcutShowsByNameOpensTheAppAndJoinsRecents() {
        install("com.example.music", "Music Box")
        val d = drive("Home")
        d.tap("Edit Home ›")
        d.tapAt(LINK_PILL_X0 + LINK_PILL_STEP * 2, LINK_PILL_Y) // shortcut 3 (Diagnostics)
        assertTrue("the installed app is offered: ${d.texts()}", d.waitFor { d.has("Music Box") })
        d.tap("Music Box")
        assertEquals(HomeLayout.APP + "com.example.music", stored.home.links[2])
        d.dock(0)
        assertTrue("Home names the app in slot 3", d.waitFor { row(d, LINK_LABEL_Y, x1 = 720f).getOrNull(2) == "Music Box" })
        assertEquals(listOf("Trips", "Parking", "Music Box", "Sound", "Dash cam"), row(d, LINK_LABEL_Y, x1 = 720f))
        while (shadowOf(app).nextStartedActivity != null) Unit
        d.tapAt(LINK_X[2], LINK_Y)
        val started = shadowOf(app).nextStartedActivity
        assertEquals("the shortcut opened the app", "com.example.music", started?.component?.packageName ?: started?.`package`)
        assertEquals("and it joined the recents", "com.example.music", InstalledApps.recents(app).firstOrNull())
        assertEquals("Home is still there under the app", "Home", d.screen())
        d.m.processDeath()
        assertTrue(d.waitFor { row(d, LINK_LABEL_Y, x1 = 720f).getOrNull(2) == "Music Box" })
    }

    @Test fun aShortcutWhoseAppWasRemovedSaysSoAndItsTapOffersAReplacement() {
        install("com.example.music", "Music Box")
        settings { it.copy(home = it.home.withLink(2, HomeLayout.APP + "com.example.music")) }
        val d = drive("Home")
        assertTrue(d.waitFor { row(d, LINK_LABEL_Y, x1 = 720f).getOrNull(2) == "Music Box" })
        shadowOf(app.packageManager).removePackage("com.example.music")      // uninstalled while the launcher was behind another app
        d.m.stopStart()
        d.dock(1); d.dock(0)                                                   // the next visit to Home
        assertTrue("the shortcut says the app is gone: ${row(d, LINK_LABEL_Y, x1 = 720f)}",
            d.waitFor { row(d, LINK_LABEL_Y, x1 = 720f).getOrNull(2) == "Not installed" })
        while (shadowOf(app).nextStartedActivity != null) Unit
        d.tapAt(LINK_X[2], LINK_Y)
        assertEquals("its tap opens Settings > Home to choose another", "Settings > Home", d.screen())
        assertTrue("where its pill is marked missing: ${d.texts()}", d.waitFor { d.has("Missing") })
        assertEquals("nothing was launched", null, shadowOf(app).nextStartedActivity?.component)
    }

    @Test fun everyOtherTileChosenInSettingsShowsItsOwnWordsOnHomeAndOpensWhatItSays() {
        install("com.example.music", "Music Box"); install("com.example.maps", "Maps Pro")
        settings { it.copy(splitLeft = "com.example.music", splitRight = "com.example.maps") }
        val d = drive("Home")
        val opens = listOf("Service" to "Command guard", "Mileage" to "Export CSV", "Last trip" to "Export CSV", "Drive score" to "Export CSV")
        for ((tile, expect) in opens) {
            d.tap("Edit Home \u203A")
            d.tapAt(TILE_PILL_X0, TILE_PILL_Y)
            d.tap(tile)
            d.dock(0)
            assertEquals("$tile is in slot 1 on Home", tile, row(d, TILE_LABEL_Y, x1 = 720f).firstOrNull())
            assertTrue("$tile shows its own words, not Loading: ${tileWords(d)}", d.waitFor { "Loading" !in tileWords(d) && tileWords(d).size >= 2 })
            d.tapAt(TILE_X[0], TILE_Y)
            assertTrue("$tile opens what it says (\"$expect\"): ${d.texts()}", d.waitFor { d.has(expect) })
            d.dock(0)
        }
        d.tap("Edit Home \u203A")
        d.tapAt(TILE_PILL_X0, TILE_PILL_Y)
        d.tap("Side by side")
        d.dock(0)
        assertTrue("Side by side names the saved pair: ${tileWords(d)}", d.waitFor { "Your pair" in tileWords(d) || "Music Box + Maps Pro" in tileWords(d) })
        while (shadowOf(app).nextStartedActivity != null) Unit
        d.tapAt(TILE_X[0], TILE_Y)
        d.waitFor(MonkeyHarness.SETTLE_MS) { false }
        val started = generateSequence { shadowOf(app).nextStartedActivity }.mapNotNull { it.component?.packageName ?: it.`package` }.toSet()
        val said = d.texts().firstOrNull { "side by side" in it || "installed" in it }
        if (said == null || "I've asked Android" in said) assertEquals("\"$said\": the pair was really started", setOf("com.example.music", "com.example.maps"), started)
        else assertTrue("\"$said\": nothing claims to have opened", started.size < 2)
    }

    // ------------------------------------------------------------------ helpers

    /** What the first big tile on Home says under its label (value, title, subtitle). */
    private fun tileWords(d: HomeDriver) = d.seen().filter { it.x0 in 40f..240f && it.y0 in 490f..620f }.map { it.text }

    /** The words on one row of the screen (texts whose box spans [y]), left to right. */
    private fun row(d: HomeDriver, y: Float, x0: Float = 0f, x1: Float = 1280f): List<String> =
        d.seen().filter { y in it.y0..it.y1 && it.x0 >= x0 && it.x0 < x1 }.sortedBy { it.x0 }.map { it.text }

    private fun HomeDriver.dock(slot: Int) = tapAt(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * slot)
    private fun HomeDriver.back() { m.key(KeyEvent.KEYCODE_BACK); settle() }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai })
        val c = ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(c)
        shadowOf(app.packageManager).addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private companion object {
        const val TILE_PILL_X0 = 522f
        const val TILE_PILL_Y = 230f
        const val LINK_PILL_X0 = 478f
        const val LINK_PILL_STEP = 142f
        const val LINK_PILL_Y = 354f
        const val VITAL_PILL_Y = 478f
        const val TILE_LABEL_Y = 482f
        const val LINK_LABEL_Y = 744f
        const val VITAL_LABEL_Y = 695f
        const val TILE_Y = 540f
        const val LINK_Y = 720f
        val TILE_X = floatArrayOf(24f + 110, 255f + 110, 485f + 110)
        val LINK_X = floatArrayOf(24f + 63, 162f + 63, 301f + 63, 439f + 63, 578f + 63)
    }
}
