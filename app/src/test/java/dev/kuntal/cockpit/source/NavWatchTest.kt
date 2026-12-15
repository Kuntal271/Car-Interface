package dev.kuntal.cockpit.source

import android.app.Notification
import android.content.Context
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.NavGuide
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Google Maps' turn card follows Maps' navigation notification, whatever other ongoing notifications Maps keeps up. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class NavWatchTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @After fun tearDown() = NavWatch.clear()

    private fun sbn(id: Int, title: String, text: String, category: String?): StatusBarNotification {
        val n = Notification.Builder(ctx, "x").setContentTitle(title).setContentText(text).setOngoing(true).setCategory(category).build()
        return StatusBarNotification(NavGuide.MAPS, NavGuide.MAPS, id, null, Process.myUid(), 0, n, Process.myUserHandle(), null, 0L)
    }

    @Test fun secondOngoingMapsNotificationDoesNotHijackOrClearTheTurn() {
        val nav = sbn(1, "250 m", "Turn left onto 100 Feet Road", Notification.CATEGORY_NAVIGATION)
        NavWatch.posted(nav, ctx)
        assertEquals("Turn left onto 100 Feet Road", NavWatch.guide.value?.instruction)
        // a second ongoing Maps notification (no category) arrives: the turn stays
        val other = sbn(2, "Sharing your location", "with Aarav", null)
        NavWatch.posted(other, ctx)
        assertEquals("Turn left onto 100 Feet Road", NavWatch.guide.value?.instruction)
        // and its removal does not clear the turn while Maps still navigates
        NavWatch.removed(other)
        assertEquals("Turn left onto 100 Feet Road", NavWatch.guide.value?.instruction)
        // the navigation one updates, then goes: the card goes
        NavWatch.posted(sbn(1, "100 m", "Turn left onto 100 Feet Road", Notification.CATEGORY_NAVIGATION), ctx)
        assertEquals("100 m", NavWatch.guide.value?.distance)
        NavWatch.removed(nav)
        assertNull(NavWatch.guide.value)
    }
}
