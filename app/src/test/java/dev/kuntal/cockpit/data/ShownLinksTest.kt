package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** A fresh Lite Home on a unit without Google's apps: built-in shortcuts in their place, never "Not installed" twice. */
class ShownLinksTest {
    private val lite = HomeLayout.defaultFor(car = false).links

    @Test fun missingDefaultAppsGiveWayToBuiltInShortcuts() {
        val shown = HomeLayout.shownLinks(lite, car = false) { false }
        assertEquals(listOf("Diagnose", "GoHome", "GoWork", "SideBySide", "Trips"), shown)
    }

    @Test fun installedOnesAndUnknownStay() {
        assertEquals(lite, HomeLayout.shownLinks(lite, car = false) { true })
        assertEquals("not read yet: as set", lite, HomeLayout.shownLinks(lite, car = false) { null })
    }

    @Test fun anAppTheDriverChoseStaysAsChosen() {
        val mine = HomeLayout(links = listOf("app:com.spotify.music", "Trips", "Diagnose", "Media", "Phone"))
        assertEquals(mine.links, HomeLayout.shownLinks(mine.links, car = false) { false })
    }
}
