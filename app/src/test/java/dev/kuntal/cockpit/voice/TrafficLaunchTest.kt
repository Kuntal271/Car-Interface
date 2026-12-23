package dev.kuntal.cockpit.voice

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.TrafficView
import dev.kuntal.cockpit.trafficNotice
import dev.kuntal.cockpit.voice.android.Handoff
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.showTraffic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Show traffic": Google Maps on its traffic layer, never as a pop-up over Cockpit; when it cannot, the words say why. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class TrafficLaunchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val url = TrafficView.url(LatLon(12.97, 77.59))

    @After fun clean() { Settings.Global.putInt(app.contentResolver, "enable_freeform_support", 0); dev.kuntal.cockpit.voice.android.OpenedApps.backInFront() }

    private fun mode(o: Bundle?) = o?.getInt("android.activity.windowingMode", -1) ?: -1

    @Test fun googleMapsItselfFullScreenWhereThereArePopUps() {
        Settings.Global.putInt(app.contentResolver, "enable_freeform_support", 1)
        val seen = mutableListOf<Pair<Intent, Bundle?>>()
        val h = TaskLauncher(app, windowed = { false }, canStartUi = { true }, starter = { i, o -> seen += i to o }).showTraffic(url)
        assertEquals(Handoff.Done, h)
        val (i, o) = seen.single()
        assertEquals(TrafficView.MAPS, i.`package`); assertEquals(url, i.dataString)
        assertEquals("full screen, not a pop-up over Cockpit", 1, mode(o))
    }

    @Test fun missingOrBlockedIsSaidInWords() {
        val none = TaskLauncher(app, canStartUi = { true }, starter = { _, _ -> throw ActivityNotFoundException() }).showTraffic(url)
        assertEquals(Handoff.NoApp, none)
        assertTrue(trafficNotice(none)!!.contains("Google Maps isn't on this unit"))
        assertEquals(Handoff.Blocked, TaskLauncher(app, canStartUi = { false }).showTraffic(url))
        assertNull("opened: Google's map says the rest", trafficNotice(Handoff.Done))
    }
}
