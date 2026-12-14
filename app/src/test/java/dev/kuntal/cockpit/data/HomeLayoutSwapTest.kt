package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings > Home (PM #20): choosing something already shown in another slot swaps the two, so Home never shows it twice. */
class HomeLayoutSwapTest {
    @Test fun aTileUsedInAnotherSlotSwapsPlaces() {
        val h = HomeLayout().withTile(0, HomeTile.Climate)             // Maps, Radio, Climate
        assertEquals(listOf(HomeTile.Climate, HomeTile.Radio, HomeTile.Maps), h.tiles)
    }

    @Test fun aShortcutUsedInAnotherSlotSwapsPlaces() {
        val h = HomeLayout().withLink(4, "Trips")                       // Trips, Parking, Diagnose, Sound, DashCam
        assertEquals(listOf("DashCam", "Parking", "Diagnose", "Sound", "Trips"), h.links)
        val apps = h.withLink(1, "app:com.x.y").withLink(3, "app:com.x.y")
        assertEquals(listOf("DashCam", "Sound", "Diagnose", "app:com.x.y", "Trips"), apps.links)
    }

    @Test fun aReadingUsedInTheOtherSlotSwapsPlaces() {
        assertEquals(listOf(HomeVital.EngineLoad, HomeVital.Coolant), HomeLayout().withVital(1, HomeVital.Coolant).vitals)
    }

    @Test fun somethingNotShownYetSimplyReplacesTheSlot() {
        assertEquals(listOf(HomeTile.Maps, HomeTile.Service, HomeTile.Climate), HomeLayout().withTile(1, HomeTile.Service).tiles)
        assertEquals(HomeLayout(), HomeLayout().withTile(2, HomeTile.Climate))
    }

    @Test fun anAlreadyDamagedLayoutWithRepeatsStillGetsTheChoice() {
        val h = HomeLayout(tiles = listOf(HomeTile.Maps, HomeTile.Maps, HomeTile.Climate)).withTile(2, HomeTile.Maps)
        assertEquals(HomeTile.Maps, h.tiles[2])
        assertEquals(3, h.tiles.size)
    }
}
