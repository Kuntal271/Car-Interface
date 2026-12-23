package dev.kuntal.cockpit.source

import android.content.Context
import android.net.ConnectivityManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.FakeOfflineDevice
import dev.kuntal.cockpit.data.FakeOfflineStore
import dev.kuntal.cockpit.data.KeepAsk
import dev.kuntal.cockpit.data.OfflineAreas
import dev.kuntal.cockpit.data.OfflineKeeper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The connection callback of kept-area downloads: registered while one runs, gone when none does, and it really tells the keeper. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ConnectionWatchTest {
    private val cm = ApplicationProvider.getApplicationContext<Context>().getSystemService(ConnectivityManager::class.java)
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `registered while a download runs, it pauses a Wi-Fi-only one on mobile data, and goes when all are done`() {
        val store = FakeOfflineStore()
        val device = FakeOfflineDevice()
        val keeper = OfflineKeeper(store, device) { 1L }
        val watch = ConnectionWatch(cm, keeper)
        keeper.watch = watch::hold
        assertEquals(0, shadowOf(cm).networkCallbacks.size)
        keeper.keep(keeper.ask(OfflineAreas.square(12.97, 77.59, 20.0)) as KeepAsk.Confirm, "A"); idle()
        assertTrue(watch.registered)
        assertEquals(1, shadowOf(cm).networkCallbacks.size)
        device.metered = true
        shadowOf(cm).networkCallbacks.single().onLost(cm.activeNetwork ?: android.net.Network::class.java.getDeclaredConstructor(Int::class.java).newInstance(1))
        idle()
        assertEquals(AreaState.Paused, keeper.areas.value.single().state)
        store.areas.clear()
        keeper.delete(keeper.areas.value.single().id); idle()
        assertFalse("nothing downloads: no callback left", watch.registered)
        assertEquals(0, shadowOf(cm).networkCallbacks.size)
    }
}
