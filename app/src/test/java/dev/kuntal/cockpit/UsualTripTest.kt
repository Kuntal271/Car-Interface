package dev.kuntal.cockpit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.UsualTile
import dev.kuntal.cockpit.testing.Hosted
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.coroutines.CoroutineContext

/** The usual trip on Home's Maps tile: there from the first frame when Home comes back, never an old one, and looked up only while seen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class UsualTripTest {
    /** The look-ups wait here until the test lets them run. */
    private class Held : CoroutineDispatcher() {
        val waiting = ArrayDeque<Runnable>()
        var asked = 0
        override fun dispatch(context: CoroutineContext, block: Runnable) { asked++; waiting += block }
        fun run() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }
    }

    private val io = Held()
    private var t = 0L
    private val known = UsualKnown { t }
    private val data = CockpitData(demo = false, realTrips = MemoryTripStore())
    private val work = UsualTile.Usual("Work", UsualTile.Go.Saved(SavedKind.Work), 34)
    private var onHome by mutableStateOf(true)
    private val frames = mutableListOf<UsualTile.Usual?>()
    private lateinit var h: Hosted

    private fun show() { h = Hosted { if (onHome) frames += rememberUsual(data, true, known, io).value } }
    @After fun end() = h.finish()

    private fun awayAndBack(ms: Long): UsualTile.Usual? {
        onHome = false; h.idle(); t += ms; frames.clear()
        onHome = true; h.idle()
        return frames.first()
    }

    @Test fun comingBackToHomeShowsItInTheFirstFrame() {
        show(); known.keep(work)
        assertEquals("before anything was looked up again", work, awayAndBack(ms = 60_000))
    }

    @Test fun thisMorningsTripIsNotOfferedInTheEvening() {
        show(); known.keep(work)
        assertNull(awayAndBack(ms = 10 * 3_600_000L))
        known.keep(work); h.idle(); assertEquals(work, frames.last())
        h.leave(); io.run(); t += 10 * 3_600_000L; h.comeBack()               // Home stayed the screen, behind another app
        assertNull("nor on the way back from Google Maps", frames.last())
    }

    @Test fun behindAnotherAppNothingIsLookedUp() {
        show()
        assertEquals("one look when it shows", 1, io.asked)
        h.leave(); io.run(); h.idle()
        assertEquals("none while hidden", 1, io.asked)
        h.comeBack()
        assertEquals("one at once on the way back", 2, io.asked)
    }
}
