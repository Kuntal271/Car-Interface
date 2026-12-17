package dev.kuntal.cockpit.source

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.voice.android.Brain
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.Mouth
import dev.kuntal.cockpit.voice.android.WakeEar
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Google Maps' live route reaches Meg, end to end on a head unit whose trips go to Google Maps (no open map): Maps' navigation
 * notification, as captured on real drives (maps/notifications), is posted to [NavWatch] as the notification listener does -> the
 * host reads it through [GoogleNavSight], as CockpitApp wires it -> her knowledge -> the grammar and planner -> what she says. Only
 * the microphone, her voice, the wake word and the chat model are fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MapsLiveTripVoiceTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    private class Ears1 : Ears {
        override val available = true
        private var final: ((String) -> Unit)? = null
        override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) { final = onFinal }
        override fun stop() { final = null }
        fun hear(text: String) { val f = requireNotNull(final) { "not listening" }; stop(); f(text) }
    }

    private class Mouth1 : Mouth {
        val said = mutableListOf<String>()
        private var pending: (() -> Unit)? = null
        override fun prepare() = Unit
        override fun speak(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) { finish(); said += text; pending = onDone }
        override fun stop() = finish()
        override fun shutdown() = finish()
        fun finish() { pending?.let { pending = null; it() } }
    }

    private class Wake1 : WakeEar {
        override val check: StateFlow<WakeCheck> = MutableStateFlow(WakeCheck())
        override fun start(now: Boolean) = Unit
        override fun pause() = Unit
        override fun shutdown() = Unit
    }

    /** The chat model: it records what it was told and answers plainly, so a question the grammar leaves to it can be checked. */
    private class Brain1 : Brain {
        val facts = mutableListOf<BrainFacts>()
        override val hasKey = true
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
            this.facts += facts
            return BrainAnswer.Said(dev.kuntal.cockpit.voice.core.BrainTurn(BrainReply(Mood.Warm, "Looks clear."), emptyList()), emptyList())
        }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? = null
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    private val ears = Ears1()
    private val mouth = Mouth1()
    private val brain = Brain1()
    private val meg = MegController(ctx, MegParts(ears, mouth, Wake1(), brain, inCall = { false }, online = { true }))

    private val host = object : MegHost {
        override val mapsSight get() = GoogleNavSight.of(ctx)            // as CockpitApp's host
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = false
        override fun control(ctl: MediaCtl) = false
    }

    init {
        NavWatch.reset()
        GoogleNavSight.forget()
        meg.host = host
    }

    @After fun end() { meg.shutdown(); NavWatch.reset(); GoogleNavSight.forget() }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun say(text: String, byVoice: Boolean = false): String {
        val before = mouth.said.size
        meg.begin(byVoice = byVoice)
        ears.hear(text)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size <= before && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("she said nothing; ui=${meg.ui.value}", mouth.said.size > before)
        val reply = mouth.said[before]
        repeat(TURN_ENDS) { mouth.finish(); idle(MegController.LINGER_MS + 1) }
        return reply
    }

    // ---- the device: Notification access, and Maps' notification as the listener hands it over ----

    private fun grantAccess(on: Boolean) {
        val value = if (on) ComponentName(ctx, MediaListener::class.java).flattenToString() else ""
        Settings.Secure.putString(ctx.contentResolver, "enabled_notification_listeners", value)
    }

    private fun maps(title: String?, text: String?, sub: String?): StatusBarNotification {
        val n = Notification.Builder(ctx, "x").setContentTitle(title).setContentText(text).setSubText(sub).setOngoing(true)
            .setCategory(Notification.CATEGORY_NAVIGATION).build()
        return StatusBarNotification(NavGuide.MAPS, NavGuide.MAPS, 1, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), 0L)
    }

    private fun post(title: String?, text: String?, sub: String?) = maps(title, text, sub).also { NavWatch.posted(it, ctx) }

    // ---- the journeys ----

    @Test fun aRouteStartedInMapsByHandIsKnownAndAnsweredOffline() {
        grantAccess(true)
        // Maps' older layout, as captured on a Bengaluru drive: the driver typed the destination into Maps, Meg started nothing.
        post("1.2\u00a0km", "Kodigehalli Main Rd", "9 min · 3.0\u00a0km · 17:02 ETA")
        assertEquals("About 9 min left. You'll arrive around 17:02.", say("how long left"))
        assertEquals("3.0 km aur, lagbhag 9 min.", say("aur kitna door hai yaar"))
        assertEquals("In 1.2 km: Kodigehalli Main Rd.", say("Hey Meg whats my next turn", byVoice = true))
        assertTrue("the grammar answered all three, offline", brain.facts.isEmpty())
    }

    @Test fun maps2026LayoutAndHinglishWithTheSmallWordsDropped() {
        grantAccess(true)
        post("260\u00a0m · Turn right onto 100 Feet Rd", null, "Arrive 9:41\u202fpm")
        assertEquals("260 m mein: Turn right onto 100 Feet Rd.", say("umm agla turn kahan hai"))
        assertEquals("Lagbhag 9:41 PM tak.", say("hum kab pahunchenge"))
        assertEquals("Google Maps only shows the arrival: around 9:41 PM.", say("how far now"))
        post(null, "Rerouting...", null)
        assertEquals("Google Maps is finding a new route.", say("next turn"))
    }

    @Test fun herTripEndsWhenMapsTakesItsNavigationDown() {
        grantAccess(true)
        val started = say("navigate to the airport")
        assertTrue(started, started.contains("Airport"))
        // Maps takes the route: its navigation notification goes up, counts down, and is removed on arrival (not replaced).
        val n = post("Starting navigation…", null, null)
        post("Head north", null, "Arrive 7:53\u202fpm")
        Thread.sleep(SETTLE_MS)
        NavWatch.removed(n)
        assertEquals("Google Maps isn't navigating right now.", say("how long left"))
        // The chat model is no longer told she is "navigating to Airport": the trip is over.
        say("is the traffic bad ahead")
        val told = brain.facts.last()
        assertNull("a trip that ended was still given as running: ${told.nav}", told.nav)
        assertEquals("Google Maps is not navigating.", told.maps)
    }

    @Test fun theChatModelKnowsTheLiveRouteSheDidNotStart() {
        grantAccess(true)
        post("100\u00a0m · Turn left toward Street A", null, "Arrive 7:53\u202fpm")
        // "<something> on the way" is a stop to Meg's grammar: on a route she did not start she says she cannot add one, not "no trip".
        val stop = say("add a petrol pump on the way")
        assertTrue(stop, stop.startsWith("Google Maps is guiding a route I didn't start"))
        assertEquals("Looks clear.", say("is the traffic bad ahead"))
        assertEquals("Google Maps is navigating: next, Turn left toward Street A in 100 m; arriving 7:53 PM.", brain.facts.last().maps)
    }

    @Test fun withoutNotificationAccessSheSaysSoAndNeverGuesses() {
        grantAccess(false)
        post("1.2\u00a0km", "Kodigehalli Main Rd", "9 min · 3.0\u00a0km · 17:02 ETA")   // the listener would not even get this
        val r = say("kitna time lagega")
        assertTrue(r, r.startsWith("Notification access ke bina main Google Maps ka route nahi dekh sakti."))
        assertFalse("a made-up time: $r", r.contains("9 min"))
    }

    @Test fun thePlainDemoBuildHasNoListenerAndSaysSo() {
        // The phone demo removes the listener from its manifest (src/demo): the package manager then has no such service.
        shadowOf(ctx.packageManager).removeService(ComponentName(ctx, MediaListener::class.java))
        GoogleNavSight.forget()
        val r = say("when will we reach")
        assertEquals("I can't see Google Maps' route in this build, so I can't tell.", r)
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 5L
        const val SETTLE_MS = 5L
        const val TURN_ENDS = 3
    }
}
