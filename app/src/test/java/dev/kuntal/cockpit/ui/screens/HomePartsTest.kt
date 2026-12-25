package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.ui.shell.Dest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where Home's tiles and shortcuts go, and what the header says about the engine (PM round 1: #1, #2, #10, #12). */
class HomePartsTest {
    @Test fun theRadioTileOffersToSwapItself() {
        // no radio app can be launched yet (AppLauncher): Settings > Home instead of a refusal
        assertEquals(HomeAction.Edit, HomeParts.tileAction(HomeTile.Radio))
    }

    @Test fun theMapsTileGoesWhereTheDockMapsGoes() {
        assertEquals(HomeAction.Go(Dest.Maps), HomeParts.tileAction(HomeTile.Maps))
    }

    @Test fun sideBySideWithoutAPairOpensAppsNotTheMapsAndMusicScreen() {      // the pair itself: HomeScreenTest
        assertEquals(HomeAction.Go(Dest.Apps), HomeParts.tileAction(HomeTile.SideBySide))
        assertEquals(HomeAction.Go(Dest.Apps), HomeParts.linkAction(HomeLink.SideBySide))
    }

    @Test fun theSavedPairOnlyWhenBothAppsAreInstalled() {
        val apps = listOf(AppEntry("Spotify", "com.spotify.music", ""), AppEntry("Waze", "com.waze", ""))
        assertEquals(apps[0] to apps[1], HomeParts.splitPair(apps, "com.spotify.music", "com.waze"))
        assertNull(HomeParts.splitPair(apps, "com.spotify.music", "com.gone"))
        assertNull(HomeParts.splitPair(apps, "", "com.waze"))
        assertNull(HomeParts.splitPair(emptyList(), "com.spotify.music", "com.waze"))
    }

    @Test fun noDataIsNeverReadAsEngineOff() {
        assertEquals("No OBD data", HomeParts.engineText(Link.Off, null))
        assertEquals("Not connected", HomeParts.engineText(Link.Lost, 900.0))
        assertEquals("Not connected", HomeParts.engineText(Link.Connecting, null))
        assertEquals("No OBD data", HomeParts.engineText(Link.Connected, null))
        assertEquals("Engine on", HomeParts.engineText(Link.Connected, 800.0))
        assertEquals("Engine off", HomeParts.engineText(Link.Connected, 0.0))
        assertEquals("Engine on", HomeParts.engineText(Link.Simulated, 900.0))
    }
}
