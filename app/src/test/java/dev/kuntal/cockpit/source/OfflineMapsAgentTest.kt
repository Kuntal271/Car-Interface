package dev.kuntal.cockpit.source

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The User-Agent goes to the tile server with every map request: unique to the app, with nothing personal in it. */
class OfflineMapsAgentTest {
    @Test fun `the user agent names the app and nothing personal`() {
        val ua = OfflineMaps.USER_AGENT
        assertTrue(ua, ua.startsWith("Cockpit-car-launcher/"))
        for (bad in listOf("github", "kuntal", "@", "http", "dev.kuntal", ".com", "/Car-Interface")) assertFalse("$bad in $ua", ua.lowercase().contains(bad.lowercase()))
    }
}
