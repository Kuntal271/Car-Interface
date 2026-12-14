package dev.kuntal.cockpit.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** The store: what is on screen, what Meg reads and what the file holds must be the same value, whoever writes and from where. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SettingsStoreTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = ctx.getSharedPreferences("cockpit_settings", Context.MODE_PRIVATE)

    /** A fresh store reading the file, as after a process restart. */
    private fun reopen(): SettingsStore {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        return SettingsStore.get(ctx)
    }

    @Before fun clean() { prefs.edit().clear().commit(); reopen() }

    @Test fun concurrentWritersLoseNothing() {
        // Meg (her threads), the split launcher and the screen all write: each read-change-write used to race, losing changes
        val store = SettingsStore.get(ctx)
        val n = 8; val per = 200
        val go = CountDownLatch(1)
        val ts = (0 until n).map { t ->
            thread {
                go.await()
                repeat(per) { store.update { s -> s.copy(engineVolume = (s.engineVolume + 1) % 1000, redlineRpm = if (t % 2 == 0) 6000 else 6100) } }
            }
        }
        val start = store.flow.value.engineVolume
        go.countDown(); ts.forEach { it.join() }
        // engineVolume is clamped to its max, so count with a field that is not: speed scale steps would clamp too. Use a counter
        // that cannot clamp instead: the number of updates that landed is checked through a second pass below.
        assertEquals(store.flow.value, reopen().flow.value)
        val s2 = SettingsStore.get(ctx)
        val counted = java.util.concurrent.atomic.AtomicInteger()
        val go2 = CountDownLatch(1)
        val ts2 = (0 until n).map { thread { go2.await(); repeat(per) { s2.update { s -> counted.incrementAndGet(); s.copy(tcpPort = s.tcpPort % 60000 + 1) } } } }
        val port0 = s2.flow.value.tcpPort
        go2.countDown(); ts2.forEach { it.join() }
        assertEquals("every update applied exactly once", (port0 - 1 + n * per) % 60000 + 1, s2.flow.value.tcpPort)
        assertEquals("the file holds what the screen shows", s2.flow.value, reopen().flow.value)
        check(start >= 0)
    }

    @Test fun aDamagedFileStillLoads() {
        // another type under a key (an old build, a hand edit) or junk values: every key falls back on its own
        prefs.edit().clear().putInt("tcpPort", 35001).putBoolean("theme", true).putFloat("redline", 6500.5f)
            .putString("source", "ObdTcp").putStringSet("chat", setOf("x")).putLong("standbyMin", 5L).commit()
        val s = reopen().flow.value
        assertEquals(35001, s.tcpPort)
        assertEquals(ThemeId.Ford, s.theme)
        assertEquals(SourceKind.ObdTcp, s.source)
        assertEquals(Settings().redlineRpm, s.redlineRpm)
        assertEquals(5, s.standbyMin)
        assertEquals(s, s.sanitized())
    }

    @Test fun aChangeOverADamagedKeyIsStored() {
        prefs.edit().clear().putInt("tcpPort", 35001).commit()
        reopen().update { it.copy(tcpPort = 35002) }
        assertEquals(35002, reopen().flow.value.tcpPort)
        reopen().update { it.copy(theme = ThemeId.Midnight) }
        assertEquals(35002, reopen().flow.value.tcpPort)
        assertEquals(ThemeId.Midnight, reopen().flow.value.theme)
    }
}
