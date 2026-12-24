package dev.kuntal.cockpit.film

import androidx.activity.compose.setContent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.util.concurrent.TimeUnit

/** How the 1280x800 design sits on a phone in landscape (Galaxy S24: 2340x1080, 3x). Opt-in: -PphoneShot=<dir>. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w780dp-h360dp-land-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PhoneShot {
    @Test fun shots() {
        val dir = System.getProperty("phoneShot").orEmpty()
        assumeTrue(dir.isNotEmpty())
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        for (screen in System.getProperty("phoneShotScreens")?.split(",") ?: listOf("Home", "Drive", "Media")) {
            dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
            dev.kuntal.cockpit.testing.FreshViewModels.reset()   // and no ViewModel built on an earlier test's Application
            val c = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).putExtra("screen", screen.substringBefore(':')).putExtra("page", screen.substringAfter(':', ""))).setup()
            shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
            val v = c.get().window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(dir).mkdirs()
            File(dir, "${screen.replace(':', '-')}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("shot: $screen ${v.width}x${v.height}")
            c.pause().stop().destroy()
        }
    }

    /** Home with a song on: the design's own sample content, on the head unit's 1280 x 800. */
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun playing() {
        val dir = System.getProperty("phoneShot").orEmpty()
        assumeTrue(dir.isNotEmpty())
        dev.kuntal.cockpit.testing.ComposeMain.unstick()
        val c = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        val car = androidx.compose.runtime.mutableStateOf(dev.kuntal.cockpit.data.VehicleUiState())
        c.get().setContent {
            dev.kuntal.cockpit.ui.theme.DesignCanvas {
                dev.kuntal.cockpit.ui.screens.HomeScreen(car, dev.kuntal.cockpit.data.HomeContent.DEMO, {})
            }
        }
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        val v = c.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir).mkdirs()
        File(dir, "Playing.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        c.pause().stop().destroy()
    }
}
