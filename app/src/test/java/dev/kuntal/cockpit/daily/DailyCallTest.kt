package dev.kuntal.cockpit.daily

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.settings.FakeContacts
import dev.kuntal.cockpit.testing.FreshMeg
import dev.kuntal.cockpit.voice.android.CallDesk
import dev.kuntal.cockpit.voice.android.ContactsReader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSettings

/** The owner: "there should be no blockers when I tap call, the phone's app now blocks and all". Through the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyCallTest : DailyBase() {
    @Before fun phone() {
        ContactsReader.forget(); CallDesk.resetForTest(); FreshMeg.reset()
        FakeContacts.rows = FakeContacts.load()
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS)
        @Suppress("DEPRECATION")
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_DIAL, Uri.parse("tel:1")), ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply { packageName = "com.samsung.android.dialer"; name = "Dialer" }
        })
        ShadowSettings.setCanDrawOverlays(true)
    }

    @After fun hungUp() { state(TelephonyManager.CALL_STATE_IDLE); CallDesk.resetForTest(); ShadowSettings.setCanDrawOverlays(false) }

    @Suppress("DEPRECATION")
    private fun state(s: Int) = shadowOf(app.getSystemService(TelephonyManager::class.java)).setCallState(s)
    private val rung get() = shadowOf(app.getSystemService(TelecomManager::class.java)).allOutgoingCalls.map { it.address.schemeSpecificPart.filter(Char::isDigit) }
    private fun opened() = generateSequence { shadowOf(app).nextStartedActivity }.toList()
    private fun List<Intent>.cockpit() = count { it.component?.className == MainActivity::class.java.name }

    /** The follower's own timer runs on the real clock, what it reads on the test's: both move on together. */
    private fun pass(d: HomeDriver, ms: Long) { repeat((ms / STEP).toInt()) { Thread.sleep(STEP); d.m.idle(STEP) } }

    private fun phonePage(): HomeDriver = drive("Home").also { d ->
        opened()
        d.tap("Phone", inDock = true)
        assertTrue("Cockpit's own Phone screen: ${d.texts()}", d.waitFor { d.has("Aarav Mehta") })
        assertEquals("nothing of the phone's opened over it", emptyList<Intent>(), opened())
    }

    @Test fun tappingAContactRingsAndCockpitComesBackOverThePhonesCallScreen() {
        val d = phonePage()
        d.tap("Aarav Mehta")
        assertEquals(listOf("919876543210"), rung)
        d.m.leave()                                                    // Samsung's call screen opens over everything
        state(TelephonyManager.CALL_STATE_OFFHOOK)
        opened()
        pass(d, REAL_MS)
        assertTrue("Cockpit asks to be in front again", opened().cockpit() > 0)
    }

    @Test fun duringTheCallTheChipSaysWhoAndEndsIt() {
        val d = phonePage()
        d.tap("Aarav Mehta"); state(TelephonyManager.CALL_STATE_OFFHOOK)
        assertTrue("${d.texts()}", d.waitFor { d.has("End") && d.has("End call") })
        assertEquals("already in front: nothing to bring back", 0, opened().cockpit())
        d.tap("Home", inDock = true)
        assertTrue("on every screen: ${d.texts()}", d.waitFor { d.has("End") && !d.has("End call") })
        d.tap("End")
        assertFalse("the phone refused (this one always does): said, not hidden", d.texts().none { "phone app" in it })
        state(TelephonyManager.CALL_STATE_IDLE)
        assertTrue("gone with the call: ${d.texts()}", d.waitFor { !d.has("End") })
    }

    @Test fun aRingingPhoneOffersAnswerAndIsNotCovered() {
        val d = drive("Home"); d.m.idle(1_100)
        state(TelephonyManager.CALL_STATE_RINGING)
        assertTrue("${d.texts()}", d.waitFor { d.has("Answer") })
        d.m.leave(); opened()
        pass(d, REAL_MS)
        assertEquals("the phone's own ringing screen stays", 0, opened().cockpit())
        state(TelephonyManager.CALL_STATE_OFFHOOK); pass(d, REAL_MS)
        assertTrue("answered there, Cockpit comes back", opened().cockpit() > 0)
    }

    @Test fun withoutTheCallPermissionAndroidAsksOverCockpitAndThenItRings() {
        shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS)
        val d = phonePage()
        d.tap("Aarav Mehta")
        val asked = shadowOf(d.m.activity).lastRequestedPermission
        assertTrue("${asked?.requestedPermissions?.toList()}", Manifest.permission.CALL_PHONE in asked.requestedPermissions)
        assertTrue("no dialer over the screen", opened().none { it.action == Intent.ACTION_DIAL })
        shadowOf(app).grantPermissions(*asked.requestedPermissions)
        d.m.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, IntArray(asked.requestedPermissions.size) { PackageManager.PERMISSION_GRANTED })
        assertTrue("rings by itself once allowed: $rung", d.waitFor { rung == listOf("919876543210") })
    }

    @Test fun theKeysFindANameAndDialANumber() {
        val d = phonePage()
        for (k in "22728") d.tap(k.toString())                         // a a r a v
        assertTrue("${d.texts()}", d.has("Aarav Mehta") && !d.has("Mom"))
        repeat(5) { d.tapAt(445f, 136f) }                                // the delete key
        for (k in "9900012345") d.tap(k.toString())
        d.tap("Call")
        assertEquals(listOf("9900012345"), rung)
    }

    @Test fun anEmergencyNumberStillOpensTheDialerAndCockpitDoesNotComeBackOverIt() {
        val d = phonePage()
        for (k in "112") d.tap(k.toString())
        d.tap("Call")
        assertTrue(opened().any { it.action == Intent.ACTION_DIAL && it.dataString == "tel:112" })
        assertTrue("never placed by us", rung.isEmpty())
        d.m.leave(); state(TelephonyManager.CALL_STATE_OFFHOOK); pass(d, REAL_MS)
        assertEquals(0, opened().cockpit())
    }

    // ---- a call asked for by voice while Google Maps guides in front ------------------------------------------------------------

    /** Google Maps guides, as its notification says, and may be opened. */
    private fun googleMapsGuides(on: Boolean) {
        dev.kuntal.cockpit.source.GoogleNavSight.forget()
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            android.content.ComponentName(app, dev.kuntal.cockpit.source.MediaListener::class.java).flattenToString())
        val pkg = dev.kuntal.cockpit.data.NavGuide.MAPS
        val main = android.content.ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val n = android.app.Notification.Builder(app, "x").setContentTitle("250 m").setContentText("Turn left onto 100 Feet Road")
            .setOngoing(true).setCategory(android.app.Notification.CATEGORY_NAVIGATION).build()
        val sbn = android.service.notification.StatusBarNotification(pkg, pkg, 1, null, 0, 0, 0, n, android.os.Process.myUserHandle(), 0L)
        if (on) dev.kuntal.cockpit.source.NavWatch.posted(sbn, app) else dev.kuntal.cockpit.source.NavWatch.removed(sbn)
    }
    private fun List<Intent>.maps() = count { it.component?.packageName == dev.kuntal.cockpit.data.NavGuide.MAPS }

    private fun calledFromBehind(guided: Boolean): Pair<HomeDriver, List<Intent>> {
        val d = drive("Home"); d.m.idle(1_100)
        googleMapsGuides(true); if (!guided) googleMapsGuides(false)
        d.m.leave(); pass(d, REAL_MS); opened()
        d.tellMeg("call Aarav Mehta")
        assertEquals(listOf("919876543210"), rung)
        assertEquals("nothing moves before the call is up", 0, opened().size)
        state(TelephonyManager.CALL_STATE_OFFHOOK); pass(d, REAL_MS)
        return d to opened()
    }

    /** The owner's choice: End and Mute stay in reach, so nothing goes over the phone's call screen, a guided route included. */
    @Test fun aCallAskedForOverGoogleMapsLeavesTheCallScreenInFront() {
        try {
            val (d, after) = calledFromBehind(guided = true)
            assertEquals("$after", 0, after.maps() + after.cockpit())
            pass(d, 4 * REAL_MS)
            assertEquals("nor later in the call", 0, opened().size)
        } finally { googleMapsGuides(false); noAccess() }
    }

    /** Read once more: androidx keeps the last list it read, for every later test. */
    private fun noAccess() {
        android.provider.Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(app)
    }

    @Test fun aCallAskedForOverAnotherAppLeavesTheCallScreen() {
        val (_, after) = calledFromBehind(guided = false)
        noAccess()
        assertEquals("$after", 0, after.maps() + after.cockpit())
    }

    private companion object {
        /** The slowest way back: a second until the call is seen, a look, half a second to settle. With room, so "never" means it. */
        const val REAL_MS = 3_000L
        const val STEP = 50L
    }
}
