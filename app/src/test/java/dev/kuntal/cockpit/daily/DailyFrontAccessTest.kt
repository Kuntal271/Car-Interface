package dev.kuntal.cockpit.daily

import android.app.Application
import android.content.Context
import android.provider.Settings as AndroidSettings
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.UiStarts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

/**
 * "Display over other apps" (team meg's S24 finding): behind YouTube Music or Maps, Android hid the screen a route Meg started, so it
 * ran unseen. Cockpit offers the access once, the first time a start was really blocked, never before and never again; Allow opens
 * Android's page for it, Not now and BACK record the answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyFrontAccessTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        Meg.get(app).cancel()
        app.getSharedPreferences("shell", Context.MODE_PRIVATE).edit().clear().commit()
        ShadowSettings.setCanDrawOverlays(false)
        UiStarts.blocked.value = false
        DailyRig.freshViewModelFactory()
    }

    @After fun tearDown() {
        harnesses.forEach { runCatching { it.finish() } }
        UiStarts.blocked.value = false
        ShadowSettings.setCanDrawOverlays(false)
        SettingsStore.get(app).update { Settings() }
    }

    private fun rig(): DailyRig = DailyRig(MonkeyHarness(0).also { harnesses += it }).also { it.m.start("Home") }
    private fun DailyRig.offered() = OFFER in texts()
    private fun blockedStart(r: DailyRig) { UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE) }

    @Test fun noOfferUntilAStartWasReallyBlocked() {
        val r = rig()
        assertFalse("nothing was blocked yet: no card", r.offered())
        assertTrue("Home works as usual", "Edit Home ›" in r.texts())
    }

    @Test fun notNowIsTheAnswerForGood() {
        val r = rig()
        blockedStart(r)
        assertTrue("the first blocked start offers the access", r.offered())
        while (shadowOf(app).nextStartedActivity != null) Unit       // what start-up opened (the microphone prompt)
        r.tapText("Not now")
        assertFalse("Not now closes the card", r.offered())
        assertTrue("and records the answer", FrontAccess.asked(app))
        assertEquals("Not now opened nothing", null, shadowOf(app).nextStartedActivity)
        r.m.processDeath(); blockedStart(r)
        assertFalse("never asked again, even after a restart and another blocked start", r.offered())
    }

    @Test fun allowOpensAndroidsPageForThisApp() {
        val r = rig()
        blockedStart(r)
        while (shadowOf(app).nextStartedActivity != null) Unit       // what start-up opened (the microphone prompt)
        r.tapText("Allow")
        val page = shadowOf(app).nextStartedActivity
        assertEquals(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, page?.action)
        assertEquals("package:" + app.packageName, page?.dataString)
        assertFalse("the card is gone", r.offered())
        assertTrue(FrontAccess.asked(app))
    }

    @Test fun backAnswersNotNowAndTheScreenUnderStays() {
        val r = rig()
        blockedStart(r)
        assertTrue(r.offered())
        r.m.key(KeyEvent.KEYCODE_BACK); r.m.idle(DailyRig.SETTLE)
        assertFalse("BACK closes the card", r.offered())
        assertTrue("on Home still", "Edit Home ›" in r.texts())
        assertTrue(FrontAccess.asked(app))
    }

    /**
     * Changed on purpose (the owner: "no blocker on the screen"): the card used to dim the screen and swallow every tap beside it
     * until answered. Now it is a small card that leaves the screen live: a tap beside it does what it does without the card.
     */
    @Test fun aTapBesideTheCardReachesTheScreenUnderIt() {
        val r = rig()
        blockedStart(r)
        r.m.tapDesign(EDIT_HOME_X, EDIT_HOME_Y); r.m.idle(DailyRig.SETTLE)   // Home's "Edit Home ›" sits outside the card
        assertTrue("Home opened Settings as if the card were not there", "Big tiles" in r.texts())
        assertTrue("the card still asks", r.offered())
    }

    @Test fun noOfferWhenTheAccessIsAlreadyOn() {
        ShadowSettings.setCanDrawOverlays(true)
        val r = rig()
        blockedStart(r)
        assertFalse(r.offered())
    }

    private companion object {
        const val OFFER = "Let Meg bring Cockpit to the front"
        const val EDIT_HOME_X = 640f
        const val EDIT_HOME_Y = 645f
    }
}
