package dev.kuntal.cockpit

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.ui.screens.placeLine
import dev.kuntal.cockpit.data.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * A location a friend sent: shown, nothing started before a tap, nothing looked up; a short link or junk gets one plain line and
 * the screen goes. The sending app is treated as hostile: a huge or broken text is no place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class LocationShareTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun open(i: Intent) = Robolectric.buildActivity(LocationShareActivity::class.java, i).setup().get().also {
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aGeoLinkIsShownAndNothingStartsBeforeGo() {
        val a = open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=12.9719,77.6412(Toit)")))
        assertFalse("shown, waiting for Go", a.isFinishing)
        assertNull("the map is not even built before the tap", OpenMaps.running(app))
        assertTrue(ShadowToast.shownToastCount() == 0)
    }

    @Test fun aShortLinkSaysToOpenItInGoogleMaps() {
        val a = open(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://maps.app.goo.gl/AbC123"))
        assertTrue(a.isFinishing)
        assertEquals("That is a short link: open it in Google Maps", ShadowToast.getTextOfLatestToast())
        assertNull(OpenMaps.running(app))
    }

    @Test fun junkAHugeTextOrAnotherSchemeIsOnePlainLine() {
        for (i in listOf(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "x".repeat(10_000) + " 12.97,77.59"),
            Intent(Intent.ACTION_SEND).setType("text/plain"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/12.97,77.59")),
        )) {
            assertTrue(open(i).isFinishing)
            assertEquals("No place to show in that", ShadowToast.getTextOfLatestToast())
        }
    }

    @Test fun theDistanceIsFromWhereTheCarLastWas() {
        assertEquals("12.97190, 77.64120", placeLine(LatLon(12.9719, 77.6412), null))
        assertTrue(placeLine(LatLon(12.9719, 77.6412), LatLon(12.9756, 77.6066)).endsWith("away · 12.97190, 77.64120"))
    }

    /** "Find parking nearby" with no Google Maps: Cockpit must not answer its own geo: link with "No place to show in that". */
    @Test fun megsOwnMapSearchGoesToAnotherMapAppNeverBackToCockpit() {
        val meg = dev.kuntal.cockpit.voice.android.TaskLauncher(app)
        fun last() = generateSequence { shadowOf(app).nextStartedActivity }.last()
        shadowOf(app).checkActivities(true)
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=parking"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.example/parking"))
        fun handler(pkg: String) = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = pkg; name = "$pkg.Map"; exported = true
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
            }
        }
        @Suppress("DEPRECATION") shadowOf(app.packageManager).addResolveInfoForIntent(web, handler("org.browser"))
        meg.openUrl(web.dataString!!, "com.google.android.apps.maps", geo.dataString)
        assertEquals("the browser, not Cockpit", "https", last().data?.scheme)
        @Suppress("DEPRECATION") shadowOf(app.packageManager).addResolveInfoForIntent(geo, handler("org.othermaps"))
        shadowOf(app).checkActivities(false)
        meg.openUrl(web.dataString!!, null, geo.dataString)
        assertEquals("org.othermaps", last().`package`)
    }
}
