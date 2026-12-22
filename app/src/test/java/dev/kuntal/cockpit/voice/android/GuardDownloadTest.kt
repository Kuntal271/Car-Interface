package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The guard's finding G-08 (docs/teams/findings/guard.md): how often the wake-word model is fetched again when a download never becomes a
 * model. Opt-in, because it replaces the JVM's https handler for good: run it alone.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*GuardDownloadTest*' -PperfProbe=1
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardDownloadTest {
    @Test fun `a model that never installs is not fetched again every minute`() {
        org.junit.Assume.assumeTrue("needs -PperfProbe=1", System.getProperty("perfProbe").orEmpty().isNotEmpty())
        val bytes = AtomicLong(); val reqs = AtomicLong()
        val size = 37L * 1024 * 1024
        URL.setURLStreamHandlerFactory { p ->
            if (p != "https") null else object : URLStreamHandler() {
                override fun openConnection(u: URL): URLConnection = object : HttpURLConnection(u) {
                    override fun disconnect() = Unit
                    override fun usingProxy() = false
                    override fun connect() = Unit
                    override fun getInputStream(): InputStream {
                        reqs.incrementAndGet()
                        return object : InputStream() {
                            var left = size
                            override fun read(): Int = if (left-- > 0) { bytes.incrementAndGet(); 0 } else -1
                            override fun read(b: ByteArray, o: Int, l: Int): Int {
                                if (left <= 0) return -1
                                val n = minOf(l.toLong(), left).toInt(); left -= n; bytes.addAndGet(n.toLong()); return n
                            }
                        }
                    }
                }
            }
        }
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val st = ArrayList<String>()
        val w = WakeWord(app, onWake = {}, onStatus = { synchronized(st) { st += it } }, phrases = { setOf("hey_meg") })
        w.start()
        val looper = shadowOf(Looper.getMainLooper())
        repeat(600) {                               // ten minutes of the unit's time, a second at a time, the load thread given time to finish
            looper.idleFor(1, TimeUnit.SECONDS)
            var k = 0
            while (Thread.getAllStackTraces().keys.any { it.name == "meg-wake-load" } && k++ < 500) Thread.sleep(2)
            looper.idle()
        }
        println("guard: wake model, 10 min: ${reqs.get()} downloads, ${bytes.get() / 1024 / 1024} MB; statuses ${st.distinct()}")
        w.shutdown()
        org.junit.Assert.assertTrue("${reqs.get()} downloads in ten minutes", reqs.get() <= 4)
    }
}
