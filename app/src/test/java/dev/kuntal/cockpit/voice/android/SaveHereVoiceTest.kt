package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.source.OpenMapsNavigator
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Replies
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * "Set this as home" through her effects and the real map navigation (OpenNav, team maps), not a fake: a resting GPS woken and a fix
 * a few seconds later, no fix at all, a wait dropped by a new command, and a moving car. What she says now, and what later.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SaveHereVoiceTest {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private val held = mutableListOf<Boolean>()
    private val later = mutableListOf<String>()
    private var now = 1_000_000L
    private val here get() = GeoFix(12.9719, 77.6412, speedMps = 0f, atMs = now - 2_000, accuracyM = 8f)

    @Before fun clear() { app.getSharedPreferences("opennav-meg-here", Context.MODE_PRIVATE).edit().clear().commit() }

    private fun TestScope.effects(): Pair<MegEffects, OpenNav> {
        val d = UnconfinedTestDispatcher(testScheduler)
        val nav = OpenNav(OpenRoute(pause = {}) { "" }, app.getSharedPreferences("opennav-meg-here", Context.MODE_PRIVATE), fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + kotlinx.coroutines.Job() + d), d, { now }, { 1_766_480_000_000L },
            hereGps = { held += it }, precise = { true })
        val maps = OpenMapsNavigator({ nav }) {}
        val host = object : MegHost {
            override fun openScreen(screen: String) = Unit
            override val volumeMax = 30
            override fun setVolume(level: Int) = Unit
            override fun stepVolume(step: Int) = Unit
            override fun mute(on: Boolean) = Unit
            override fun media(op: MediaOp) = false
            override fun control(ctl: MediaCtl) = false
            override val navigator: MegNavigator get() = maps
        }
        val memos = FileMemoStore(File.createTempFile("meg-notes", ".tsv").apply { deleteOnExit() })
        return MegEffects(app, Handler(Looper.getMainLooper()), memos, { host }, {}) { s, _ -> later += s } to nav
    }

    private fun MegEffects.save(kind: SavedKind) = run(Effect.SaveHere(kind, false), Replies(Lang.En))

    @Test fun aRestingGpsThenAFixAFewSecondsLater() = runTest {
        val (e, nav) = effects()
        assertEquals("One moment, finding where we are.", e.save(SavedKind.Home))
        assertTrue("nothing said as saved before it is", later.isEmpty())
        assertEquals("the GPS woken", listOf(true), held)
        testScheduler.advanceTimeBy(3_000); now += 3_000
        fixes.value = here
        assertEquals(listOf("Done, this place is saved as Home."), later)
        assertEquals(12.9719, nav.saved.value.home!!.at.lat, 1e-9)
        assertEquals("and it rests again", listOf(true, false), held)
    }

    @Test fun noFixSavesNothingAndSaysWhy() = runTest {
        val (e, nav) = effects()
        assertEquals("One moment, finding where we are.", e.save(SavedKind.Work))
        testScheduler.advanceTimeBy(10_001)
        assertEquals(listOf("I can't tell where we are right now, so I haven't saved Office. Check that location is on."), later)
        assertNull(nav.saved.value.work)
    }

    @Test fun aNewCommandDropsTheWaitAndNothingIsSaid() = runTest {
        val (e, nav) = effects()
        e.save(SavedKind.Home)
        e.saver.cancel()                                                        // what MegController does when the driver speaks again
        fixes.value = here
        testScheduler.advanceTimeBy(10_001)
        assertTrue(later.isEmpty())
        assertNull(nav.saved.value.home)
        assertEquals(listOf(true, false), held)
    }

    @Test fun aFreshFixIsAnsweredAtOnceAndAMovingCarSavesNothing() = runTest {
        val (e, nav) = effects()
        fixes.value = here
        assertNull("the planned \"Done\" stands", e.save(SavedKind.Home))
        assertTrue(nav.saved.value.home != null)
        fixes.value = here.copy(speedMps = 11f)
        assertEquals("I save Home and Office while we're parked, not on the move. Ask me again once we've stopped.", e.save(SavedKind.Work))
        assertNull(nav.saved.value.work)
        assertTrue(later.isEmpty())
    }
}
