package dev.kuntal.cockpit.source

import android.app.ActivityManager
import android.app.Application
import android.content.pm.ConfigurationInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The map's library is read in away from the main thread, some time before the first visit; without it nothing happens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MapPreloadTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun gles(version: Int) = shadowOf(app.getSystemService(ActivityManager::class.java))
        .setDeviceConfigurationInfo(ConfigurationInfo().apply { reqGlEsVersion = version })

    @Test fun theLibraryIsReadOffTheMainThreadAndTheMapIsNotBuilt() {
        gles(0x30000)
        val threads = mutableListOf<Thread>()
        val names = mutableListOf<String>()
        assertTrue(runBlocking { MapLibreSurface.preload(app, Dispatchers.IO) { names += it; threads += Thread.currentThread() } })
        assertEquals(listOf("maplibre"), names)
        assertTrue("$threads", threads.none { it === Looper.getMainLooper().thread })
        assertNull("only the library: the map waits for its first use", OpenMaps.running(app))
    }

    @Test fun aMissingLibraryIsNoCrash() {
        gles(0x30000)
        assertFalse(runBlocking { MapLibreSurface.preload(app) { throw UnsatisfiedLinkError(it) } })
        assertFalse(runBlocking { MapLibreSurface.preload(app) { throw SecurityException(it) } })
        assertFalse("this JVM has none", runBlocking { MapLibreSurface.preload(app) })
    }

    @Test fun aGpuThatCannotDrawTheMapLoadsNothing() {
        gles(0x20000)
        assertFalse(runBlocking { MapLibreSurface.preload(app) { error("loaded") } })
    }
}
