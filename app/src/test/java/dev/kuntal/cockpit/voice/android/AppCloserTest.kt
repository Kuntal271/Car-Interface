package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.CloseReplies
import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MapsSight
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** "Close X": the app's sound stops, Cockpit comes over it, and she says only what happened. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AppCloserTest {
    private class Host(override var inFront: Boolean = true) : MegHost {
        val did = mutableListOf<Any>()
        var sound: String? = null
        var ends = false
        var guiding = false
        var sight: MapsSight? = null
        override fun openScreen(screen: String) { did += screen }
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp): Boolean { did += op; return true }
        override fun control(ctl: MediaCtl) = true
        override fun cockpit(act: CockpitAct): CockpitDid { did += act; return if (act == CockpitAct.Back) CockpitDid.Nothing else CockpitDid.Done() }
        override val soundFrom get() = sound
        override fun endMapsRoute() = ends
        override val mapsSight: MapsSight? get() = if (guiding) MapsSight.Live(dev.kuntal.cockpit.data.NavGuide("Turn left"), 0L, own = false) else sight
    }

    private val say = CloseReplies(Lang.En)
    private val host = Host()
    private var fronts = 0
    private var allowed = true
    private var handed = false
    private val closer = AppCloser(ApplicationProvider.getApplicationContext<Application>(), Handler(Looper.getMainLooper()), { allowed }, { host }, { handed }) { fronts++; true }

    private fun close(what: CloseWhat, pkg: String? = null, label: String? = null) = closer.close(Effect.Close(what, pkg, label), Replies(Lang.En)).line!!
    private fun youTube() = close(CloseWhat.App("youtube"), YT, "YouTube")
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @After fun tearDown() = OpenedApps.backInFront()

    @Test fun aVideoIsPausedBeforeCockpitComesOverItSoItLeavesNoFloatingPicture() {
        OpenedApps.opened(YT)
        host.inFront = false; host.sound = YT
        assertEquals(say.closed("YouTube", paused = true), youTube())
        assertEquals(listOf<Any>(MediaOp.Pause), host.did)
        assertEquals("not before the pause has landed", 0, fronts)
        later(AppCloser.PAUSE_FIRST_MS)
        assertEquals(1, fronts)
    }

    @Test fun aPopUpOverCockpitIsClosedToo() {
        OpenedApps.opened(YT)                 // in a window: Cockpit is still on screen behind it
        assertEquals(say.closed("YouTube", paused = false), youTube())
        assertEquals(1, fronts)
    }

    @Test fun musicOfAnotherAppPlaysOn() {
        OpenedApps.opened(YT); host.sound = "com.spotify.music"
        youTube()
        assertFalse("${host.did}", MediaOp.Pause in host.did)
    }

    @Test fun anAppAlreadyBehindLeavesTheOneInFrontAlone() {
        OpenedApps.opened("com.whatsapp"); host.inFront = false
        assertEquals(say.closed("YouTube", paused = false), youTube())
        assertEquals("WhatsApp stays in front", 0, fronts)
    }

    @Test fun whenAndroidKeepsCockpitBehindSheSaysSo() {
        OpenedApps.opened(YT); host.inFront = false; allowed = false
        assertEquals(say.cannot("YouTube"), youTube())
    }

    @Test fun googleMapsEndsItsRouteOrSheSaysItStillGuides() {
        OpenedApps.opened(TaskSpecs.GOOGLE_MAPS); host.guiding = true
        assertEquals(say.stillGuiding("Maps"), close(CloseWhat.App("maps"), TaskSpecs.GOOGLE_MAPS, "Maps"))
        host.ends = true
        assertEquals(say.closed("Maps", paused = false), close(CloseWhat.App("maps"), TaskSpecs.GOOGLE_MAPS, "Maps"))
    }

    /** Megandroid1-8: a route handed to Google Maps, and no way to see whether it goes on. "Closed Maps." while Maps talked on. */
    @Test fun googleMapsGivenARouteCockpitCannotSeeIsNotCalledClosed() {
        fun closed(sight: MapsSight?): String {
            OpenedApps.opened(TaskSpecs.GOOGLE_MAPS); host.sight = sight
            return close(CloseWhat.App("maps"), TaskSpecs.GOOGLE_MAPS, "Maps")
        }
        val plain = say.closed("Maps", paused = false)
        assertEquals("no route was given to it", plain, closed(MapsSight.NoAccess))
        handed = true
        for (s in listOf(MapsSight.NoAccess, MapsSight.NoListener, null)) assertEquals("$s", say.mayStillGuide("Maps"), closed(s))
        assertEquals("its notification can be read, and is gone: over", plain, closed(MapsSight.Idle()))
        assertEquals("another app is closed as always", say.closed("YouTube", paused = false), youTube())
    }

    @Test fun closeThisWithNothingOverCockpitClosesItsOwnPanelOrSaysNothingIsOpen() {
        assertEquals(say.nothingOpen(), close(CloseWhat.This))
        assertEquals(listOf<Any>(CockpitAct.Back), host.did)
    }

    @Test fun closeEverythingClearsTheCockpitAndLeavesTheMusicOn() {
        OpenedApps.opened(YT); host.sound = "com.spotify.music"
        assertEquals(say.everything(), close(CloseWhat.Everything))
        assertTrue(CockpitAct.Clear in host.did && MediaOp.Pause !in host.did)
        assertEquals(1, fronts)
    }

    @Test fun closingSettingsGoesHomeOnlyWhenCockpitIsWhatTheDriverSees() {
        assertEquals(say.screenClosed(), close(CloseWhat.Screen("settings")))
        assertEquals(listOf<Any>(CockpitAct.CloseScreen("settings")), host.did)
    }

    private companion object { const val YT = "com.google.android.youtube" }
}
