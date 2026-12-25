package dev.kuntal.cockpit.daily

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.FakePlayer
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import dev.kuntal.cockpit.ui.screens.SplitHost
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * The week, round two: a call on the way, the adapter dropping, no network mid-route, the microphone refused, and a commute by voice.
 * docs/teams/findings/drive.md says which of these fail for a finding and which pass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekRoundTwoTest : DriveWeekRig() {
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val adapter = FakeAdapter()

    @Before fun clean() { freshMeg(); cleanRecords(); ShadowMediaSessionManager.reset() }
    @After fun over() { audio.mode = AudioManager.MODE_NORMAL; adapter.close(); ShadowMediaSessionManager.reset() }

    /** Meg is one per process and keeps the first test's Application: what she opens would be started there (ShellDailyTest). */
    private fun freshMeg() {
        val f = Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (f.get(Meg) as? MegController)?.let { runCatching { it.shutdown() } }
        f.set(Meg, null)
    }

    /** What the map's services answer from now on: [get] in place of the network. */
    private fun network(get: (String) -> String?) =
        OpenNav::class.java.getDeclaredField("client").apply { isAccessible = true }.set(maps.nav, OpenRoute(pause = {}, get = get))

    private fun recogniser() {
        val name = ComponentName("com.google.android.googlequicksearchbox", "Recogniser")
        val pm = shadowOf(app.packageManager)
        pm.addOrUpdateService(ServiceInfo().apply { packageName = name.packageName; this.name = name.className })
        pm.addIntentFilterForService(name, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    // ---- a call while navigating -------------------------------------------------------------------------------------------------

    /** On the phone hands-free, the driver taps the blue button on the map. Meg may refuse, but not in silence. */
    @Test fun duringACallSetDestinationSaysWhyNothingHappens() {
        gpsOn(); recogniser()
        val d = drive("Split")
        fix(40f); d.settle(1_000)
        audio.mode = AudioManager.MODE_IN_CALL
        val before = d.texts().toSet()
        d.tap("Set destination"); d.settle(1_500)
        assertTrue("the tap changed nothing on screen", d.texts().toSet() != before)
    }

    @Test fun withNoCallSetDestinationAsksWhereTo() {
        gpsOn(); recogniser()
        val d = drive("Split")
        fix(40f); d.settle(1_000)
        d.tap("Set destination"); d.settle(1_500)
        assertTrue("${Meg.get(app).ui.value}", Meg.get(app).ui.value !is MegUi.Idle)
    }

    @Test fun theTurnCardStaysUpAndFollowsTheCarDuringACall() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        audio.mode = AudioManager.MODE_IN_CALL
        assertTrue(d.has("1.3 km"))
        fix(40f, lon = SplitHost.CAR.lon + 0.006); d.settle(1_000)
        assertTrue("${d.texts()}", d.has("Turn left onto 100 Feet Road") && !d.has("1.3 km"))
    }

    // ---- the last stretch --------------------------------------------------------------------------------------------------------

    @Test fun afterTheLastTurnTheCardDoesNotSayYouHaveArrived() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); d.settle(1_500)
        fix(40f, lat = 12.9756 + 0.0012, lon = 77.6186); d.settle(1_000)                  // the left is behind, 670 m to go
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertFalse("past the turn: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
        assertFalse("still on the way: ${d.texts()}", d.has("You have arrived"))
    }

    // ---- no network mid-route ----------------------------------------------------------------------------------------------------

    @Test fun offTheRouteWithNoNetworkSaysSoAndRoutesAgainOnceItIsBack() {
        gpsOn()
        val d = drive("Split")
        fix(40f); network { null }; startGuiding(); fix(40f); d.settle(1_000)
        var east = 77.6120                                                    // on the move: only a changed position is a new fix to the app
        val off = { east += 0.0001; fix(40f, lat = 12.9680, lon = east) }
        assertTrue("${d.texts()}", d.waitReal(10_000) { off(); d.settle(1_000); d.has("No signal: following the last route") })
        network(::answers)
        assertTrue("${d.texts()}", d.waitReal(10_000) { off(); d.settle(5_000); d.has("Turn right onto Outer Ring Road") })
        assertFalse("${d.texts()}", d.has("No signal: following the last route"))
    }

    // ---- the adapter's Bluetooth drops -------------------------------------------------------------------------------------------

    @Test fun whenTheAdapterDropsHomeSaysItIsReconnecting() {
        val d = onTheAdapter()
        adapter.drop()
        assertTrue("${d.texts()}", d.waitReal(10_000) { d.has("No data") })
        assertFalse("Cockpit retries by itself; the driver at 60 km/h is told to: ${d.texts()}", d.has("Tap to connect the OBD adapter"))
    }

    @Test fun theAdapterComingBackBringsTheSpeedBack() {
        val d = onTheAdapter()
        adapter.drop()
        assertTrue("${d.texts()}", d.waitReal(10_000) { d.has("No data") })
        assertTrue("no tap needed: ${d.texts()}", d.waitReal(20_000) { d.has("60") })
    }

    private fun onTheAdapter(): HomeDriver {
        settings { it.copy(source = SourceKind.ObdTcp, tcpHost = "127.0.0.1", tcpPort = adapter.port, demoData = false) }
        val d = drive("Home")
        assertTrue("60 km/h from the adapter: ${d.texts()}", d.waitReal(20_000) { d.has("60") })
        return d
    }

    // ---- the first start, microphone refused ---------------------------------------------------------------------------------------

    @Test fun microphoneRefusedMegSaysAllowItOnTheScreenAndTheScreenOffersIt() {
        lite(); recogniser()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val d = drive("Home")
        val ask = shadowOf(d.m.activity).lastRequestedPermission
        org.junit.Assert.assertNull("night round S25: nothing is asked at the start", ask)
        while (shadowOf(app).nextStartedActivity != null) Unit
        Meg.get(app).begin(); d.settle(500)
        // with nothing asked at the start (S25) she may already know the microphone is missing before listening; else the recogniser says so
        ShadowSpeechRecognizer.getLatestSpeechRecognizer()?.let { shadowOf(it).triggerOnError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
        d.settle(500)
        val says = (Meg.get(app).ui.value as? MegUi.Speaking)?.says.orEmpty()
        assertTrue("she names the microphone: $says", "microphone" in says)
        val offered = shadowOf(d.m.activity).lastRequestedPermission !== ask || shadowOf(app).nextStartedActivity != null
        assertTrue("\"$says\" and nothing on the screen to allow it with: ${d.texts()}", offered)
    }

    // ---- a commute by voice ------------------------------------------------------------------------------------------------------

    @Test fun aCommuteByVoiceAlone() {
        gpsOn()
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(ComponentName(app, MediaListener::class.java), true)
        launchable(YOUTUBE, "YouTube")
        val ytm = FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state(PlaybackState.STATE_PAUSED))
        Shadow.extract<ShadowGatedMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(ytm.controller)
        // Home saved once on the map: without it her answer is Google Maps, and how to save it
        val home = listOf("HSR Layout", "Bengaluru", "12.9116", "77.6389").joinToString("\t")
        app.getSharedPreferences("opennav", Context.MODE_PRIVATE).edit().putString("nav.saved.home", home).commit()
        val d = drive("Home")
        fix(0f); network(::answers); d.settle(1_000)

        d.say("take me home")
        val homeSays = Meg.get(app).ui.value
        assertTrue("the route: ${maps.nav.state.value}, $homeSays", d.waitReal(5_000) { maps.nav.state.value is NavState.Guiding })
        assertTrue("on the map: ${d.texts()}", d.waitFor { d.has("End") })

        d.say("play some music")
        assertEquals(listOf("play"), ytm.transport)

        d.say("open YouTube"); val opening = Meg.get(app).ui.value; d.m.leave()
        val opened = started()
        assertTrue("YouTube opened: $opening, $opened", opened.any { it.component?.packageName == YOUTUBE || it.`package` == YOUTUBE })
        d.say("close YouTube")
        assertTrue("Cockpit comes over it", started().any { it.component?.packageName == app.packageName })
        d.m.comeBack(); d.settle(1_000)
        assertTrue("the route is still up: ${d.texts()}", d.has("End"))

        val bright = d.m.activity.window.attributes.screenBrightness
        d.say("brightness kam karo")
        val now = d.m.activity.window.attributes.screenBrightness
        assertTrue("dimmer: $bright to $now", now >= 0 && (bright < 0 || now < bright))

        d.say("go back")
        assertTrue(d.screen(), d.waitFor { d.screen() == "Home" })
        assertTrue("the drive goes on behind Home", maps.nav.state.value is NavState.Guiding)

        d.say("stop navigation")
        assertEquals(NavState.Idle, maps.nav.state.value)
    }

    /** The lead's own words for it. "Play some music" needs no network; these go to the chat, so in a dead spot nothing plays. */
    @Test fun playSomethingIsUnderstoodWithoutTheChat() {
        assertNotNull("the control", LocalGrammar.parse("play some music"))
        val missed = listOf("play something", "kuch gaana bajao").filter { LocalGrammar.parse(it) == null }
        assertEquals("left to the chat", emptyList<String>(), missed)
    }

    private fun HomeDriver.say(words: String) { Meg.get(app).inject(words); waitReal(1_500) { false } }
    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.toList()
    private fun launchable(pkg: String, label: String) {
        YtmFixtures.install(app, pkg, label)
        val main = ComponentName(pkg, "$pkg.Main")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(main)
        pm.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT) })
    }

    /** Nominatim and OSRM in their own shapes: one place, and a route to it with one right turn. */
    private fun answers(url: String): String = if ("nominatim" in url) {
        """[{"name":"HSR Layout","display_name":"HSR Layout, Bengaluru, Karnataka","lat":"12.9116","lon":"77.6389","type":"suburb"}]"""
    } else {
        val line = listOf(12.9680 to 77.6120, 12.9680 to 77.6389, 12.9116 to 77.6389)
        fun at(i: Int) = "[${line[i].second},${line[i].first}]"
        """{"code":"Ok","routes":[{"geometry":"${polyline6(line)}","distance":9200,"duration":1500,"legs":[{"steps":[
            {"name":"","maneuver":{"type":"depart","location":${at(0)}}},
            {"name":"Outer Ring Road","maneuver":{"type":"turn","modifier":"right","location":${at(1)}}},
            {"name":"","maneuver":{"type":"arrive","location":${at(2)}}}]}]}]}"""
    }

    private fun polyline6(points: List<Pair<Double, Double>>): String {
        val out = StringBuilder()
        fun put(delta: Long) {
            var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
            while (v >= 0x20) { out.append(((v and 0x1f) or 0x20).plus(63).toInt().toChar()); v = v shr 5 }
            out.append((v + 63).toInt().toChar())
        }
        var lat = 0L; var lon = 0L
        for ((a, b) in points) {
            val y = Math.round(a * 1e6); val x = Math.round(b * 1e6)
            put(y - lat); put(x - lon); lat = y; lon = x
        }
        return out.toString().replace("\\", "\\\\")
    }

    private companion object { const val YOUTUBE = "com.google.android.youtube" }
}

/** An ELM327 on the loopback that says 60 km/h at 2,000 rpm. [drop] cuts the link, as Bluetooth going out of range; it answers again at once. */
private class FakeAdapter {
    private val server = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
    private val links = CopyOnWriteArrayList<Socket>()
    val port: Int get() = server.localPort

    init {
        thread(isDaemon = true) {
            runCatching { while (true) server.accept().let { s -> links += s; thread(isDaemon = true) { runCatching { talk(s) } } } }
        }
    }

    fun drop() { links.forEach { it.close() }; links.clear() }
    fun close() { server.close(); drop() }

    private fun talk(s: Socket) {
        val asked = StringBuilder()
        while (true) {
            val c = s.getInputStream().read()
            if (c < 0) return
            if (c != '\r'.code) { asked.append(c.toChar()); continue }
            s.getOutputStream().run { write("${reply(asked.toString().replace(" ", "").uppercase())}\r\r>".toByteArray()); flush() }
            asked.clear()
        }
    }

    private fun reply(q: String) = when {
        q == "ATZ" || q == "ATI" -> "ELM327 v1.5"
        q.startsWith("AT") -> "OK"
        q.startsWith("0100") -> "410018198001"
        q.startsWith("0120") -> "412000000000"
        q.startsWith("010C") -> "410C1F40"
        q.startsWith("010D") -> "410D3C"
        q.startsWith("0105") -> "410578"
        else -> "NO DATA"
    }

    private companion object { const val BACKLOG = 5 }
}
