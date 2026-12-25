package dev.kuntal.cockpit.ui.screens

import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.FakeOfflineDevice
import dev.kuntal.cockpit.data.FakeOfflineStore
import dev.kuntal.cockpit.data.OfflineArea
import dev.kuntal.cockpit.data.OfflineAreas
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Keep this area" on the map and the list in Settings (backlog 17), with a fake map store: the driver starts every download, hears
 * the size first, and can delete what was kept. One test, as the split screen's others, so the scenes share one sandbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
class OfflineMapsUiTest {
    @Test fun keepingAnAreaAndTheList() {
        try {
            theMapsButtonAsksTheSizeAndAYesStartsIt()
            onMobileDataTheButtonSaysSoAndNotNowStartsNothing()
            aQuestionLeftAsADriveStartsIsGoneAfterIt()
            theListShowsEachAreaAndDeletesWithTwoTaps()
        } finally {
            OfflineHub.set(null); OfflineHub.shown = { null }; OfflineHub.open = { null }
        }
    }

    private fun keeper(store: FakeOfflineStore, device: FakeOfflineDevice = FakeOfflineDevice()) =
        OfflineKeeper(store, device) { 1_766_400_000_000L }.also { OfflineHub.set(it) }

    private fun theMapsButtonAsksTheSizeAndAYesStartsIt() {
        val store = FakeOfflineStore()
        keeper(store)
        OfflineHub.shown = { OfflineAreas.square(SplitHost.CAR.lat, SplitHost.CAR.lon, 25.0) }
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.idle(300)
        h.tap(KEEP.first, KEEP.second)
        h.idle(300)
        h.tapUntil(YES.first, YES.second) { store.did.isNotEmpty() }
        assertEquals(1, store.did.size)
        assertTrue(store.did.single(), store.did.single().startsWith("keep Area of ") && store.did.single().endsWith("mobile=false"))
        h.close()
    }

    private fun onMobileDataTheButtonSaysSoAndNotNowStartsNothing() {
        val store = FakeOfflineStore()
        keeper(store, FakeOfflineDevice(metered = true))
        OfflineHub.shown = { OfflineAreas.square(SplitHost.CAR.lat, SplitHost.CAR.lon, 25.0) }
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.idle(300)
        h.tap(KEEP.first, KEEP.second); h.idle(300)
        h.tap(NOT_NOW.first, NOT_NOW.second); h.idle(300)
        h.tap(YES.first, YES.second); h.idle(300)                // the card is gone: this tap lands on the map
        assertTrue("nothing downloaded on mobile data without a yes: ${store.did}", store.did.isEmpty())
        h.close()
    }

    private fun aQuestionLeftAsADriveStartsIsGoneAfterIt() {
        val store = FakeOfflineStore()
        keeper(store)
        OfflineHub.shown = { OfflineAreas.square(SplitHost.CAR.lat, SplitHost.CAR.lon, 25.0) }
        val h = SplitHost(media = MockMediaSource())
        h.fix.value = SplitHost.CAR
        h.idle(300)
        h.tap(KEEP.first, KEEP.second); h.idle(300)
        h.nav.state.value = dev.kuntal.cockpit.data.NavState.Guiding(SplitHost.route(), null); h.idle(500)
        h.nav.state.value = dev.kuntal.cockpit.data.NavState.Idle; h.idle(500)
        h.tap(YES.first, YES.second); h.idle(300)                // it lands on the map
        assertTrue("the old question came back: ${store.did}", store.did.isEmpty())
        h.close()
    }

    private fun theListShowsEachAreaAndDeletesWithTwoTaps() {
        val done = OfflineArea(7, "Area of 21 Dec, 09:10", 1_766_300_000_000L, 21L shl 20, 100, 100, AreaState.Done)
        val store = FakeOfflineStore(listOf(done))
        keeper(store).start()
        val h = SplitHost(media = MockMediaSource())
        h.activity.setContent { DesignCanvas { OfflineMapsPage() } }
        h.idle(300)
        assertTrue(h.descriptions().toString(), "Delete Area of 21 Dec, 09:10" in h.descriptions())
        h.tap(DELETE.first, DELETE.second); h.idle(200)
        assertTrue("one tap only arms it", store.areas.isNotEmpty())
        h.tapUntil(DELETE.first, DELETE.second) { store.areas.isEmpty() }
        assertTrue(store.did.toString(), "delete 7" in store.did)
        h.close()
    }

    private companion object {
        // design coordinates on the 1280x800 canvas: the map card starts at x 24, y 80
        val KEEP = 24 + 238 + 110 to 80 + 592 + 28
        val YES = 24 + 16 + 20 + 100 to 80 + 176 + 96 + 28
        val NOT_NOW = 24 + 16 + 232 + 80 to 80 + 176 + 96 + 28
        val DELETE = 412 + 590 + 59 to 380 + 84 + 8 + 26   // the first area row, under the directions, drive-times and recent-places rows
    }
}
