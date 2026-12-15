package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Arch #7: the quick panel reads [SystemVolume.muted] in its body. It must be snapshot state of its own: a volume step must not
 * invalidate it (the whole panel recomposed on every pixel of a drag), and a mute that keeps the level (another app, a real stream
 * mute) must.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class SystemVolumeStateTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val am get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun readsOf(block: () -> Unit): Set<Any> {
        val reads = mutableSetOf<Any>()
        val s = Snapshot.takeSnapshot { reads.add(it) }
        try { s.enter(block) } finally { s.dispose() }
        return reads
    }

    @Test fun aVolumeStepDoesNotInvalidateMutedReaders() {
        shadowOf(am).setStreamMaxVolume(15)
        val v = SystemVolume(am, frozen = false)
        v.set(9)
        val reads = readsOf { v.muted }
        assertFalse("muted reads the level state", reads.contains(v.level))
    }

    @Test fun aMuteFromAnotherAppReachesMutedReaders() {
        shadowOf(am).setStreamMaxVolume(15)
        val v = SystemVolume(am, frozen = false)
        v.set(9)
        Snapshot.sendApplyNotifications()
        val reads = readsOf { assertFalse(v.muted) }
        val changed = mutableSetOf<Any>()
        val h = Snapshot.registerApplyObserver { c, _ -> changed.addAll(c) }
        try {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)   // another app; the level stays 9
            v.refresh()                                                                      // what the mute broadcast does
            Snapshot.sendApplyNotifications()
        } finally { h.dispose() }
        assertTrue(v.muted)
        assertTrue("a reader of muted is not told", changed.any { it in reads })
    }
}
