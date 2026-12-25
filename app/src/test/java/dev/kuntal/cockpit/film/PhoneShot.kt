package dev.kuntal.cockpit.film

import androidx.activity.compose.setContent
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.theme.OwnPictures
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
        for (shot in System.getProperty("phoneShotScreens")?.split(",") ?: listOf("Home", "Drive", "Media")) {
            // "Settings:meg@NightPost+lite": the page, the look and Cockpit Lite (or +pic: own pictures), each optional
            val screen = shot.substringBefore('@')
            val look = shot.substringAfter('@', ThemeId.DEFAULT.id)
            if (look.endsWith("+pic")) dev.kuntal.cockpit.ui.theme.PictureSlot.entries.forEach { OwnPictures.put(app, it, System.getProperty("phoneShotPic")?.let { f -> android.net.Uri.fromFile(File(f)) } ?: sunset(app)) }
            val night = when { look.endsWith("+day") -> NightLook.Never; look.endsWith("+night") -> NightLook.Always; else -> NightLook.Sunset }
            SettingsStore.get(app).update {
                it.copy(theme = ThemeId(look.substringBefore('+')), carData = "+lite" !in look, nightLook = night, spokenAlerts = false)
            }
            if (screen == "Phone") phoneBook(app, inCall = "+call" in look)
            dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
            dev.kuntal.cockpit.testing.FreshViewModels.reset()   // and no ViewModel built on an earlier test's Application
            val c = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).putExtra("screen", screen.substringBefore(':')).putExtra("page", screen.substringAfter(':', ""))).setup()
            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            repeat(4) { Thread.sleep(200); shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS) }   // drawings are decoded on a real thread
            val v = c.get().window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(dir).mkdirs()
            File(dir, "${shot.replace(':', '-')}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("shot: $screen ${v.width}x${v.height}")
            c.pause().stop().destroy()
        }
    }

    /** The recorded phone book, a unit that can call, and a call going ("Phone@NightPost+call"). */
    private fun phoneBook(app: android.app.Application, inCall: Boolean) {
        dev.kuntal.cockpit.voice.android.ContactsReader.forget()
        Robolectric.setupContentProvider(dev.kuntal.cockpit.settings.FakeContacts::class.java, android.provider.ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        dev.kuntal.cockpit.voice.android.CallDesk.resetForTest()
        if (inCall) dev.kuntal.cockpit.voice.android.CallDesk.placed("+919876543210")
        @Suppress("DEPRECATION")
        shadowOf(app.getSystemService(android.telephony.TelephonyManager::class.java)).setCallState(if (inCall) 2 else 0)
    }

    /** Home with a song on: the design's own sample content, on the head unit's 1280 x 800. */
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun playing() {
        assumeTrue(System.getProperty("phoneShot").orEmpty().isNotEmpty())
        for (look in (System.getProperty("phoneShotTheme") ?: ThemeId.DEFAULT.id).split(",")) { playing(look); postcard(look); wayBack(look) }
    }

    private fun playing(look: String) = one(look, "Playing") { car ->
        dev.kuntal.cockpit.ui.screens.HomeScreen(car, dev.kuntal.cockpit.data.HomeContent.DEMO, {})
    }

    /** The first demo drive's postcard. */
    private fun postcard(look: String) = one(look, "Postcard") {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        val now = System.currentTimeMillis()
        val trip = dev.kuntal.cockpit.data.CockpitData(demo = true, realTrips = dev.kuntal.cockpit.data.MemoryTripStore(), nowMs = now, zone = zone).trips.all().first()
            .copy(ends = dev.kuntal.cockpit.data.TripEnds(dev.kuntal.cockpit.data.SavedKind.Home, dev.kuntal.cockpit.data.SavedKind.Work), look = null)
        dev.kuntal.cockpit.ui.screens.TripPostcard(trip, now, zone)
    }

    /** The button that lies over an app Cockpit opened, at a car screen's size and a phone's. */
    private fun wayBack(look: String) = one(look, "WayBack") {
        androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(40.dp)) {
            for (tall in listOf(72, 144)) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size((tall * 2.8f).dp, tall.dp)) {
                dev.kuntal.cockpit.ui.shell.BackButton(tall, {}, {})
            }
        }
    }

    private fun one(look: String, name: String, show: @androidx.compose.runtime.Composable (androidx.compose.runtime.State<dev.kuntal.cockpit.data.VehicleUiState>) -> Unit) {
        val dir = System.getProperty("phoneShot").orEmpty()
        dev.kuntal.cockpit.testing.ComposeMain.unstick()
        val c = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        val car = androidx.compose.runtime.mutableStateOf(dev.kuntal.cockpit.data.VehicleUiState())
        c.get().setContent {
            dev.kuntal.cockpit.ui.theme.DesignCanvas(ThemeChoices.resolve(ThemeId(look)).palette) {
                show(car)
            }
        }
        repeat(4) { Thread.sleep(200); shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS) }
        val v = c.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir).mkdirs()
        File(dir, "$name@$look.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        c.pause().stop().destroy()
    }

    /** A made-up picture for the own-picture slots. */
    private fun sunset(app: android.app.Application): android.net.Uri {
        val b = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val paint = android.graphics.Paint()
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, 900f, 0xFF27408B.toInt(), 0xFFFF8C42.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawPaint(paint)
        paint.shader = null; paint.color = 0xFFFFE08A.toInt()
        c.drawCircle(800f, 520f, 160f, paint)
        return File(app.cacheDir, "sunset.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.let(android.net.Uri::fromFile)
    }
}
