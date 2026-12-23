package dev.kuntal.cockpit

import dev.kuntal.cockpit.data.FakeOfflineDevice
import dev.kuntal.cockpit.data.FakeOfflineStore
import dev.kuntal.cockpit.data.KeepAsk
import dev.kuntal.cockpit.data.OfflineAreas
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.voice.core.CockpitDid
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The act behind Meg's yes (backlog 17): the area on screen is kept; with no map on screen, or no map engine, nothing starts. */
class OfflineVoiceTest {
    private val store = FakeOfflineStore()
    private val keeper = OfflineKeeper(store, FakeOfflineDevice()) { 1L }

    @After fun end() { OfflineHub.set(null); OfflineHub.shown = { null }; OfflineHub.open = { null } }

    @Test fun `with the map on screen the yes keeps its area, also while a route is guided`() {
        OfflineHub.set(keeper); OfflineHub.shown = { OfflineAreas.square(12.97, 77.59, 20.0) }
        assertTrue(OfflineVoice.ask(onMap = true) is KeepAsk.Confirm)
        assertEquals(CockpitDid.Done(), OfflineVoice.keep(onMap = true))
        assertTrue(store.did.single(), store.did.single().startsWith("keep Area of "))
    }

    @Test fun `no map on screen - she says to open it, and nothing starts`() {
        OfflineHub.set(keeper); OfflineHub.shown = { OfflineAreas.square(12.97, 77.59, 20.0) }
        assertEquals("Open the map first: I keep the area it shows.", (OfflineVoice.ask(onMap = false) as KeepAsk.Refused).says)
        assertEquals(CockpitDid.Nothing, OfflineVoice.keep(onMap = false))
        assertTrue(store.did.isEmpty())
    }

    @Test fun `a yes given on Wi-Fi is no yes to mobile data`() {
        val device = FakeOfflineDevice()
        OfflineHub.set(OfflineKeeper(store, device) { 1L }); OfflineHub.shown = { OfflineAreas.square(12.97, 77.59, 20.0) }
        assertTrue(!(OfflineVoice.ask(onMap = true) as KeepAsk.Confirm).mobile)
        device.metered = true                                        // the Wi-Fi went between the question and the yes
        assertEquals(CockpitDid.Nothing, OfflineVoice.keep(onMap = true))
        assertTrue("${store.did}", store.did.isEmpty())
        assertTrue((OfflineVoice.ask(onMap = true) as KeepAsk.Confirm).mobile)
        assertEquals("asked about mobile data and said yes", CockpitDid.Done(), OfflineVoice.keep(onMap = true))
    }

    @Test fun `with no map on screen the map engine is not started by her question`() {
        var started = 0                                              // she plans off the main thread, where MapLibre must not be started
        OfflineHub.set(null); OfflineHub.open = { started++; null }
        assertTrue(OfflineVoice.ask(onMap = false) is KeepAsk.Refused)
        assertEquals(0, started)
    }

    @Test fun `no map engine - not here`() {
        OfflineHub.set(null)
        assertEquals(null, OfflineVoice.ask(onMap = true))
        assertEquals(CockpitDid.NotHere, OfflineVoice.keep(onMap = true))
    }
}
