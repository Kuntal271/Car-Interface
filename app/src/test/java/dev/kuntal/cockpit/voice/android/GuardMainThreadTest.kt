package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.NavSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The guard's finding G-12 (docs/teams/findings/guard.md): Meg's notes and her trip log are written, and synced, on the main thread. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardMainThreadTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** The file is there as soon as the call returns: nobody else wrote it, so the caller's thread did (fsync included). */
    private fun wroteInline(name: String, act: () -> Unit): Boolean {
        assertTrue(Looper.myLooper() == Looper.getMainLooper())
        val f = File(app.filesDir, name)
        f.delete()
        act()
        return f.exists()
    }

    @Test fun `a note is not written on the main thread`() {
        val k = MegKnows(app) { null }
        assertFalse(wroteInline("meg-notes.tsv") { k.memos.add("the locker code is 4417", 1_700_000_000_000L) })
    }

    @Test fun `a trip she started is not logged on the main thread`() {
        val k = MegKnows(app) { null }
        assertFalse(wroteInline("meg-navigations.tsv") { k.after(Outcome.Done(emptyList(), "", nav = NavSession("airport", "Airport"))) })
    }
}
