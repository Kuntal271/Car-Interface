package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Money apps after the first run (guard G-10): installed later, or known only to the longer list; an untick stays. */
class ScreenBlockingLaterTest {
    private fun app(label: String, pkg: String) = AppEntry(label, pkg, "")
    private val maps = app("Maps", "com.google.android.apps.maps")
    private val cred = app("CRED", "com.dreamplug.androidapp")
    private val groww = app("Groww", "com.nextbillion.groww")
    private val sbi = app("SBI Card", "com.sbicard.app")

    @Test fun `names that only look like money are not blocked`() {
        for (l in listOf("Navigation", "Wi-Fi Analyzer", "Sliced Bread", "Credits Roll", "Kitchen", "YouTube Music")) {
            assertFalse(l, ScreenBlocking.looksLikeMoney(l))
        }
    }

    @Test fun `a money app installed after the first run is ticked, one seen before and unticked stays unticked`() {
        val seen = setOf(maps.pkg, cred.pkg)                 // CRED was there before, and the driver unticked it
        assertEquals(setOf(groww.pkg), ScreenBlocking.later(listOf(maps, cred, groww), own = "dev.kuntal.cockpit", seen = seen))
    }

    @Test fun `the first look after an update ticks only what the shorter list could not know`() {
        val bank = app("HDFC Bank", "com.hdfcbank.android.now")   // the old words knew it: ticked once, maybe unticked since
        assertEquals(setOf(cred.pkg, sbi.pkg), ScreenBlocking.later(listOf(maps, bank, cred, sbi), own = "x", seen = null))
    }

    @Test fun `this launcher is never blocked`() {
        assertTrue(ScreenBlocking.later(listOf(app("Cockpit Money", "dev.kuntal.cockpit")), own = "dev.kuntal.cockpit", seen = emptySet()).isEmpty())
    }
}
