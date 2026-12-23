package dev.kuntal.cockpit.source

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the map server is told with every tile: the app's name, and nothing about its owner. */
class MapAgentTest {
    @Test fun `the map server learns the app's name and no person's`() {
        val agent = OfflineMaps.USER_AGENT
        assertTrue(agent, agent.startsWith("Cockpit"))
        listOf("kuntal", "github", "http", "@").forEach { assertFalse("$it in $agent", agent.contains(it, ignoreCase = true)) }
    }
}
