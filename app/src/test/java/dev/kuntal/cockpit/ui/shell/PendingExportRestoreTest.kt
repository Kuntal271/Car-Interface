package dev.kuntal.cockpit.ui.shell

import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.MutableState
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripSelection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * STRESS-17 on Android: the trips waiting for the system "save as" dialog (held by [rememberPendingExport]) survive the activity being
 * torn down and rebuilt, and still resolve to the same trips when the dialog answers. Two ways: a configuration-change recreation
 * (ActivityScenario.recreate), and a process death, where the saved Bundle is written to a Parcel and read back (as the system does)
 * before a fresh activity is created from it. The pure id <-> trip mapping is covered by NewFeaturesHostileTest.
 *
 * (Compose's StateRestorationTester was tried first: under Robolectric its second idle sync never completes, so it is not used.)
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class PendingExportRestoreTest {
    private fun trip(id: Long) = TripRecord(id, id * 1_000, id * 1_000 + 60_000, 1.0, 40.0, 80.0, null, null, emptyList(), emptyList())
    private val store = MemoryTripStore().apply { listOf(10L, 20L, 30L).forEach { add(trip(it)) } }
    private val chosen = listOf(trip(20), trip(30))
    private var pending: MutableState<LongArray>? = null
    private fun host(a: ComponentActivity) = a.setContent { pending = rememberPendingExport() }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `pending export survives activity recreation`() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            var first: ComponentActivity? = null
            scenario.onActivity { first = it; host(it) }
            idle()
            pending!!.value = TripSelection.ids(chosen)
            pending = null

            scenario.recreate()
            scenario.onActivity { assertNotSame("a new activity instance", first, it); host(it) }
            idle()

            assertArrayEquals(longArrayOf(20, 30), pending!!.value)
            assertEquals(chosen, TripSelection.resolve(pending!!.value, store))
        }
    }

    @Test fun `pending export survives process death (saved state parcelled and read back)`() {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val before = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        host(before.get()); idle()
        pending!!.value = TripSelection.ids(chosen)
        val saved = Bundle().also { before.pause().stop().saveInstanceState(it) }
        before.destroy()
        pending = null

        val parcel = Parcel.obtain()
        val restored = try {
            parcel.writeBundle(saved); parcel.setDataPosition(0)
            parcel.readBundle(ComponentActivity::class.java.classLoader)!!
        } finally { parcel.recycle() }

        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val after = Robolectric.buildActivity(ComponentActivity::class.java).create(restored)
        host(after.get())
        after.start().restoreInstanceState(restored).postCreate(restored).resume().visible()
        idle()

        assertArrayEquals(longArrayOf(20, 30), pending!!.value)
        assertEquals(chosen, TripSelection.resolve(pending!!.value, store))
        after.pause().stop().destroy()
    }
}
