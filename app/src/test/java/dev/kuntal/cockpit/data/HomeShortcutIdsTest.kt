package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PM item 21: the ids of the shortcuts that do something, and a damaged one falling back to the default. */
class HomeShortcutIdsTest {
    @Test fun goHomeGoToWorkAndCallAreShortcuts() {
        assertTrue(HomeLayout.validLink("GoHome")); assertTrue(HomeLayout.validLink("GoWork"))
        assertTrue("in Lite too", HomeLayout.validLink("GoHome", car = false))
        assertEquals(42L, HomeLayout.callId("call:42"))
        assertTrue(HomeLayout.validLink("call:42"))
    }

    @Test fun aDamagedCallFallsBackToTheDefault() {
        for (bad in listOf("call:", "call:Aarav", "call:-3", "call:12345678901234567890", "call:42;drop")) {
            assertNull(bad, HomeLayout.callId(bad)); assertFalse(bad, HomeLayout.validLink(bad))
        }
        val h = HomeLayout.parse(null, "call:Aarav,Parking,Diagnose,Sound,DashCam", null)
        assertEquals("the hole gets the default that is not shown elsewhere", "Trips", h.links[0])
    }

    @Test fun theNamesAreKeptNotTheNumber() {
        val h = HomeLayout().withLink(1, "call:11")
        assertEquals("call:11", h.links[1])
        assertEquals(h, h.normalised())
    }

    @Test fun everyShortcutHasAnIconAndAnAction() {
        HomeLink.entries.forEach { l ->
            dev.kuntal.cockpit.ui.screens.HomeParts.linkIcon(l)
            dev.kuntal.cockpit.ui.screens.HomeParts.linkAction(l)
        }
    }
}
