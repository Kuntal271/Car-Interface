package dev.kuntal.cockpit.source

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.voice.android.Brain
import dev.kuntal.cockpit.voice.android.Ears
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegNavigator
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.Mouth
import dev.kuntal.cockpit.voice.android.WakeEar
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.MapMiss
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.URLDecoder
import java.time.Duration

/**
 * The owner's report: "set the destination" to Meg got an answer and nothing was set, while every layer's own tests passed. Here the
 * everyday map journeys run through the whole chain as it is wired on the phone: the words as the recogniser hands them over -> the
 * local grammar -> the planner -> her effects -> the host's navigator (OpenMapsNavigator, as CockpitApp builds it) -> OpenNav -> the
 * real Nominatim and OSRM answers recorded around Bengaluru centre (maps/blr). Only the microphone, her voice, the wake word and the
 * chat model are fakes. Each journey checks both what happened on the map and what the driver heard.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MapsEverydayVoiceTest {
    // ---- the open map, over recorded answers ----

    private val blr = LatLon(12.9716, 77.5946)              // where the recordings were made
    private val asked = mutableListOf<String>()
    private var online = true
    private var routerUp = true                              // false: the router fails (its demo server down) though Nominatim answers
    private val scheduler = TestCoroutineScheduler()
    private val net = StandardTestDispatcher(scheduler)     // the network answers when the test lets it ([network])
    // The main thread's Dispatchers.Main.immediate: a GPS fix and a drive's state change land at once, as on the phone.
    private val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private var lastKnown: LatLon? = null
    private val gpsHeld = mutableListOf<Boolean>()
    private val nav = OpenNav(OpenRoute(pause = {}, get = ::answer), null, fixes, scope, net, { 0L }, { 0L }, { gpsHeld += it }) { lastKnown }

    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/blr/$name")) { name }.readText()

    /**
     * Nominatim and OSRM as recorded. A bounded search answers only what lies inside its box, as Nominatim does, so the small first
     * circles of a "nearest" search find nothing when the recording has nothing that close. Every other search is a stand-in (said so
     * where it is used).
     */
    private fun answer(url: String): String? {
        asked += url
        if (!online) return null
        if (url.startsWith(OpenRoute.OSRM)) return if (routerUp) osrm(url) else null
        val q = URLDecoder.decode(url.substringAfter("&q=").substringBefore('&'), "UTF-8").lowercase()
        val key = KEYS.entries.firstOrNull { (_, says) -> says.any { it in q } }?.key ?: return "[]"
        if (!url.contains("bounded=1")) return unbounded(key)
        val box = url.substringAfter("viewbox=").substringBefore('&').split(',').map { it.toDouble() }
        // The 3 km circle of a kind of place has its own recording; wider ones fall back to the 50 km one, cut to the box.
        val small = box[2] - box[0] < SMALL_BOX_DEG && key in KINDS_3KM
        val all = JSONArray(res(if (small) "nominatim_${KINDS_3KM[key]}_3km.json" else "nominatim_${key}_bounded.json"))
        val inside = JSONArray()
        for (i in 0 until all.length()) {
            val o = all.getJSONObject(i)
            val lat = o.getString("lat").toDouble()
            val lon = o.getString("lon").toDouble()
            if (lon in box[0]..box[2] && lat in box[3]..box[1]) inside.put(o)
        }
        return inside.toString()
    }

    /** A search not held to the box: the world. A stand-in for what OpenRoute's notes say it answered ("airport": Helsinki first). */
    private fun unbounded(key: String) =
        """[{"name":"Helsinki Airport","display_name":"Helsinki Airport, Vantaa, Finland","lat":"60.3172","lon":"24.9633"},""" +
        res("nominatim_${key}_bounded.json").trim().removePrefix("[")

    /** The recorded route whose end is closest to the destination asked for. */
    private fun osrm(url: String): String {
        val to = url.substringAfter("/driving/").substringBefore('?').split(';')[1].split(',').map { it.toDouble() }
        return ROUTES.minBy { (_, end) -> (end.first - to[1]) * (end.first - to[1]) + (end.second - to[0]) * (end.second - to[0]) }
            .let { res("osrm_${it.first}.json") }
    }

    /** Lets the network answer everything asked so far. */
    // runCurrent, not advanceUntilIdle: that would also jump the map's own timers (a forgotten drive ends after 40 minutes)
    private fun network() { scheduler.runCurrent(); idle() }

    // ---- Meg, with fake ears, voice and wake word ----

    private class Ears1 : Ears {
        override val available = true
        private var final: ((String) -> Unit)? = null
        override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) { final = onFinal }
        override fun stop() { final = null }
        val open get() = final != null
        fun hear(text: String) { val f = requireNotNull(final) { "not listening" }; stop(); f(text) }
    }

    private class Mouth1 : Mouth {
        val said = mutableListOf<String>()
        private var pending: (() -> Unit)? = null
        override fun prepare() = Unit
        override fun speak(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) { finish(); said += text; pending = onDone }
        override fun stop() = finish()
        override fun shutdown() = finish()
        fun finish() { pending?.let { pending = null; it() } }
    }

    private class Wake1 : WakeEar {
        override val check: StateFlow<WakeCheck> = MutableStateFlow(WakeCheck())
        override fun start(now: Boolean) = Unit
        override fun pause() = Unit
        override fun shutdown() = Unit
    }

    /** The chat model: not reached in these journeys, which the grammar must understand by itself, unless a test gives [answer]. */
    private class Brain1 : Brain {
        val asked = mutableListOf<String>()
        var answer: (String) -> BrainAnswer = { BrainAnswer.Unreachable }
        override val hasKey = true
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer { asked += said; return answer(said) }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? = null
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val ears = Ears1()
    private val mouth = Mouth1()
    private val brain = Brain1()
    private val meg = MegController(ctx, MegParts(ears, mouth, Wake1(), brain, inCall = { false }, online = { online }))
    private var shown = 0
    private val screens = mutableListOf<String>()

    /** As CockpitApp wires it: the map's answer reaches Meg through navigate()'s callback; she waits for it before she speaks. */
    private val navigator = OpenMapsNavigator(
        { nav }, notice = { RouteNotice.show(ctx, it) }, clearNotice = { RouteNotice.clear(ctx) },
    ) { shown++ }
    private var front = true                                 // Cockpit in front (false: YouTube Music is)
    private var onSplitNow = false

    private val host = object : MegHost {
        override val navigator: MegNavigator get() = this@MapsEverydayVoiceTest.navigator
        override fun openScreen(screen: String) { screens += screen; onSplitNow = screen == "split" }
        override val inFront get() = front
        override val onSplit get() = onSplitNow
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = false
        override fun control(ctl: MediaCtl) = false
    }

    init { meg.host = host }

    @After fun end() { meg.shutdown(); scope.cancel() }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said} brain=${brain.asked}", until())
    }

    /**
     * One whole turn: she wakes (by "Hey Meg" when [byVoice], else the steering key), hears [text], answers; the network answers while
     * she speaks; she finishes and closes.
     */
    private fun say(text: String, byVoice: Boolean = false): String {
        val before = mouth.said.size
        meg.begin(byVoice = byVoice)
        ears.hear(text)
        // The network answers while she waits: she speaks once the map has said whether it found the place.
        settleServing { mouth.said.size > before }
        val reply = mouth.said[before]
        network()
        finishTalking()
        return reply
    }

    private fun settleServing(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { network(); Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said} brain=${brain.asked}", until())
    }

    private fun finishTalking() {
        repeat(TURN_ENDS) { mouth.finish(); idle(MegController.LINGER_MS + 1) }
    }

    private val state get() = nav.state.value
    private fun guidingTo(): String = (state as? NavState.Guiding)?.route?.to?.name ?: "not guiding: $state"

    private fun inBengaluru() { fixes.value = GeoFix(blr.lat, blr.lon, bearing = null, speedMps = 0f) }

    private fun assertNotClaimed(reply: String) =
        assertFalse("she claimed a start that did not happen: $reply", reply.contains("Starting navigation") || reply.startsWith("Done"))

    // ---- the journeys ----

    @Test fun navigateToTheAirport() {
        inBengaluru()
        val reply = say("navigate to the airport")
        assertEquals("Kempegowda International Airport", guidingTo())
        assertTrue(reply, reply.startsWith("Starting navigation to"))
        assertEquals(listOf("split"), screens)
        assertTrue("never the whole world from Bengaluru", asked.first().contains("bounded=1"))
    }

    @Test fun onTheOpenMapHowLongLeftAndTheNextTurnComeFromItsOwnRoute() {
        inBengaluru()
        say("navigate to the airport")
        val left = say("aur kitna time lagega")
        assertTrue(left, Regex("""^Lagbhag (\d+ h )?\d+ min aur\. \d{1,2}:\d{2} [AP]M tak pahunch jayenge\.$""").matches(left))
        val far = say("how far is it")
        assertTrue(far, Regex("""^\d+(\.\d)? km to go, about .+\.$""").matches(far))
        val next = say("whats my next turn")
        assertTrue(next, next.startsWith("In "))
        assertTrue("the grammar answered, offline: ${brain.asked}", brain.asked.isEmpty())
        assertEquals("Kempegowda International Airport", guidingTo())
    }

    @Test fun takeMeToMgRoadPlease() {
        inBengaluru()
        say("take me to MG road please")
        assertEquals("Mahatma Gandhi Road", guidingTo())
    }

    @Test fun heyMegUmmIndiranagarChalo() {
        inBengaluru()
        say("Hey Meg umm Indiranagar chalo", byVoice = true)
        assertEquals("Indiranagar", guidingTo())
    }

    @Test fun setDestinationKoramangalaWithTheToDropped() {
        inBengaluru()
        say("set destination Koramangala")
        assertEquals("Koramangala", guidingTo())
    }

    @Test fun changeDestinationMidDrive() {
        inBengaluru()
        say("navigate to Koramangala")
        assertEquals("Koramangala", guidingTo())
        say("change destination to Whitefield")
        assertTrue(guidingTo(), guidingTo().startsWith("Whitefield"))
    }

    @Test fun aBareSetTheDestinationAsksThenTheAnswerIsDrivenTo() {
        inBengaluru()
        meg.begin()
        ears.hear("set the destination")
        settle { mouth.said.isNotEmpty() }
        assertEquals("Where to?", mouth.said.last())
        mouth.finish(); idle()
        assertTrue("she listens for the answer", ears.open)
        ears.hear("Orion mall")
        settleServing { mouth.said.size == 2 }
        assertEquals("Orion Mall", guidingTo())
        assertTrue(mouth.said.last(), mouth.said.last().startsWith("Starting navigation to"))
    }

    @Test fun aSentenceSplitByAPauseArrivesWholeAndIsDrivenTo() {
        // SpeechInput joins the two halves of "set the destination … Orion mall" (SpeechInputTest): this is what reaches her.
        inBengaluru()
        say("set the destination Orion mall")
        assertEquals("Orion Mall", guidingTo())
    }

    @Test fun goToMajestic() {
        inBengaluru()
        say("go to majestic")
        assertEquals("Kempegowda Bus Station", guidingTo())
    }

    @Test fun findTheNearestPetrolPumpShowsTheListWithoutStartingADrive() {
        inBengaluru()
        val reply = say("find the nearest petrol pump")
        assertEquals(NavState.Idle, state)
        assertTrue(reply, reply.startsWith("Looking for"))
        assertEquals("Shell", nav.search.value.results.firstOrNull()?.name)      // 50 m from the car: the closest recorded
        assertEquals(1, shown)
    }

    @Test fun petrolPumpKahanHai() {
        inBengaluru()
        say("petrol pump kahan hai", byVoice = true)
        assertEquals(NavState.Idle, state)
        assertEquals("searched: ${nav.search.value}", "Shell", nav.search.value.results.firstOrNull()?.name)
    }

    @Test fun nearestHospitalIsTheClosestOne() {
        inBengaluru()
        say("nearest hospital")
        assertEquals("searched: ${nav.search.value}", "St Philomenas Hospital OPD Building", nav.search.value.results.firstOrNull()?.name)
    }

    @Test fun stopNavigationAndItsHinglishEndTheDrive() {
        inBengaluru()
        say("navigate to the airport")
        assertTrue(state is NavState.Guiding)
        assertEquals("Navigation stopped.", say("stop navigation"))
        assertEquals(NavState.Idle, state)
        say("navigate to the airport")
        assertTrue(state is NavState.Guiding)
        say("navigation band karo")
        assertEquals(NavState.Idle, state)
    }

    // ---- the phone's states ----

    @Test fun noFixYetButALastKnownPlaceSearchesAroundItAndRoutesFromThere() {
        lastKnown = blr
        val reply = say("navigate to the airport")
        assertTrue(asked.first(), asked.first().contains("bounded=1"))            // around the car, not the world
        assertTrue(reply, reply.startsWith("Starting navigation to"))
        // No fix yet (the map's GPS rests on this screen): the route starts from the last known position, not "Waiting for GPS".
        network()
        assertEquals("Kempegowda International Airport", guidingTo())
        assertEquals("the GPS is held for the drive", true, gpsHeld.last())
        inBengaluru(); network()                                                   // the first fixes follow the same route
        assertEquals("Kempegowda International Airport", guidingTo())
    }

    @Test fun noInternetSendsTheTripToGoogleMapsAndSheSaysSo() {
        inBengaluru()
        online = false
        val reply = say("navigate to the airport")
        assertEquals(NavState.Idle, state)
        // She waits for the map's answer (team maps' finding: she used to say "Starting navigation" and correct herself), and
        // offline nothing was searched, so she does not say she couldn't find it.
        assertEquals("There's no internet for our map, so Google Maps is taking you to Airport.", reply)
        assertEquals(1, mouth.said.size)
    }

    @Test fun aPlaceTheMapDoesNotKnowGoesToGoogleMapsAndSheSaysSo() {
        inBengaluru()
        say("navigate to Xyzzy Plaza")
        assertEquals(NavState.Idle, state)
        assertEquals("I couldn't find Xyzzy Plaza on our map, so Google Maps is taking you there.", mouth.said.last())
    }

    /** Google Maps takes the new trip: ours must not go on guiding to the old one beside it. */
    @Test fun aPlaceOnlyGoogleMapsKnowsEndsOurOwnRoute() {
        inBengaluru()
        say("navigate to the airport")
        assertEquals("Kempegowda International Airport", guidingTo())
        say("navigate to Xyzzy Plaza")
        assertEquals("I couldn't find Xyzzy Plaza on our map, so Google Maps is taking you there.", mouth.said.last())
        assertEquals(NavState.Idle, state)
    }

    @Test fun ourOwnRouteStaysWhenGoogleMapsCannotTakeTheNewOne() {
        inBengaluru()
        say("navigate to the airport")
        shadowOf(ctx as android.app.Application).checkActivities(true)       // no app answers: Google Maps is not there
        say("navigate to Xyzzy Plaza")
        assertTrue(started().isEmpty())
        assertEquals("Kempegowda International Airport", guidingTo())
    }

    @Test fun aSlowLookupGetsAHoldingLineThenTheTruth() {
        inBengaluru()
        online = false
        meg.begin()
        ears.hear("navigate to the airport")
        settle { shown > 0 }                                        // planned off the main thread, then handed to the map
        idle(MegController.MAP_HOLD_MS + 1)                         // a slow network: no answer yet, so she says she is looking
        assertEquals("Looking up Airport.", mouth.said.single())
        network()
        settle { mouth.said.size == 2 }
        assertEquals("There's no internet for our map, so Google Maps is taking you to Airport.", mouth.said.last())
        assertFalse(mouth.said.any { it.startsWith("Starting navigation") })
    }

    @Test fun noPositionAtAllSendsTheTripToGoogleMapsAndSheSaysSo() {
        // Location permission off looks the same to the map: no fix ever comes and there is no last known place.
        val reply = say("navigate to the airport")
        assertEquals(NavState.Idle, state)
        assertTrue("never searched the whole world: $asked", asked.none { it.startsWith(OpenRoute.NOMINATIM) })
        val all = mouth.said.joinToString(" | ")
        assertTrue("she must tell the driver Google Maps has the trip: $all", all.contains("Google Maps"))
        assertFalse("nothing was searched, so not 'couldn't find': $all", all.contains("couldn't find"))
        assertNotClaimed(reply)
    }

    // ---- honest navigation: "Starting navigation" only on a real route, and a route started from behind another app is shown ----

    /** YouTube Music in front: Android sees only Meg's microphone service ([overlay]: "Display over other apps" granted or not). */
    private fun youTubeMusicInFront(overlay: Boolean) {
        front = false
        val me = android.app.ActivityManager.RunningAppProcessInfo().apply {
            pid = android.os.Process.myPid(); importance = android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        }
        shadowOf(ctx.getSystemService(android.app.ActivityManager::class.java)).setProcesses(listOf(me))
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(overlay)
    }

    private val notices get() = shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java)).allNotifications
    private fun started() = generateSequence { shadowOf(ctx as android.app.Application).nextStartedActivity }.toList()

    @Test fun youTubeMusicInFrontAirportChaloBringsTheSplitScreenWithTheRoute() {
        inBengaluru()
        youTubeMusicInFront(overlay = true)
        val reply = say("Hey Meg airport chalo", byVoice = true)
        assertEquals("Kempegowda International Airport", guidingTo())
        assertEquals("Chalo, Airport. Navigation shuru.", reply)         // said once the route was there, not on the place alone
        assertEquals(listOf("split"), screens)
        assertTrue("Cockpit brought to the front", started().any { it.component?.className == dev.kuntal.cockpit.MainActivity::class.java.name })
        assertTrue(notices.isEmpty())
    }

    @Test fun youTubeMusicInFrontWithoutDisplayOverAppsTheRouteIsANoticeToTap() {
        inBengaluru()
        youTubeMusicInFront(overlay = false)
        val reply = say("hey meg umm airport chalo", byVoice = true)
        assertEquals("Kempegowda International Airport", guidingTo())
        assertEquals("Airport ka route taiyaar hai. Dekhne ke liye notification pe tap kijiye.", reply)
        assertTrue("Android would drop the start: none is tried", started().none { it.component?.className == dev.kuntal.cockpit.MainActivity::class.java.name })
        val n = notices.single()
        assertEquals("Route to Kempegowda International Airport is ready", n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertEquals(dev.kuntal.cockpit.MainActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component!!.className)
        // the route ends: the notice goes with it
        say("navigation band karo")
        assertTrue(notices.isEmpty())
        assertEquals(NavState.Idle, state)
    }

    /** Meg's review: a route the chat started behind another app said the model's own words, and the notice was never said. */
    @Test fun aChatStartedRouteBehindYouTubeMusicSaysTheNoticeNotTheModelsWords() {
        inBengaluru()
        youTubeMusicInFront(overlay = false)
        brain.answer = { said ->
            BrainAnswer.Said(
                dev.kuntal.cockpit.voice.core.BrainTurn(BrainReply(Mood.Cheerful, "Taking you to the airport!"), listOf("navigate to the airport")),
                listOf(dev.kuntal.cockpit.voice.core.BrainMessage("user", said)),
            )
        }
        val reply = say("airport chalo yaar traffic kam hoga kya")
        assertTrue("the chat chose the trip: ${brain.asked}", brain.asked.isNotEmpty())
        assertEquals("Kempegowda International Airport", guidingTo())
        val all = mouth.said.joinToString(" | ")
        assertTrue(all, all.contains("Airport ka route taiyaar hai. Dekhne ke liye notification pe tap kijiye.") ||
            all.contains("The route to Airport is ready. Tap the notification to see it."))
        assertEquals("Route to Kempegowda International Airport is ready",
            notices.single().extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertNotClaimed(reply)
    }

    /** Meg closed while the map looked the place up (meg's cancel): the look-up stops and its late answer reaches nobody. */
    @Test fun anAbandonedLookUpStopsAndItsAnswerReachesNobody() {
        inBengaluru()
        val answers = mutableListOf<Boolean>()
        assertTrue(navigator.navigate("Indiranagar") { answers += it })
        navigator.abandon()
        network()                                            // the network answers after all
        assertEquals("no answer, so no Google Maps and no line from her", emptyList<Boolean>(), answers)
        assertEquals(NavState.Idle, state)
        assertEquals("the GPS held for the look-up rests", false, gpsHeld.last())
        // a drive already under way is not ended by abandoning a later look-up
        say("navigate to Koramangala")
        assertEquals("Koramangala", guidingTo())
        navigator.navigate("Whitefield") { answers += it }
        navigator.abandon()
        network()
        assertEquals("Koramangala", guidingTo())
        assertTrue(answers.isEmpty())
    }

    // ---- item 1: "take me home" really goes home ----

    private val flat = dev.kuntal.cockpit.data.Destination("Koramangala 5th Block", "Bengaluru", LatLon(12.9352, 77.6245))

    @Test fun takeMeHomeWithHomeSavedDrivesThereWithNoSearch() {
        inBengaluru()
        nav.save(dev.kuntal.cockpit.data.SavedKind.Home, flat)
        val reply = say("hey meg umm take me home please", byVoice = true)
        assertEquals("Koramangala 5th Block", guidingTo())
        assertEquals("Starting navigation to Home.", reply)
        assertTrue("no search for the word home: $asked", asked.none { it.startsWith(OpenRoute.NOMINATIM) })
    }

    @Test fun officeChaloWithWorkSavedDrivesThere() {
        inBengaluru()
        nav.save(dev.kuntal.cockpit.data.SavedKind.Work, flat.copy(name = "Manyata Tech Park", at = LatLon(13.0450, 77.6200)))
        say("office chalo")
        assertEquals("Manyata Tech Park", guidingTo())
        assertTrue(asked.toString(), asked.none { it.startsWith(OpenRoute.NOMINATIM) })
    }

    @Test fun gharChaloWithNoHomeSavedGoesToGoogleMapsAndSaysWhereToSaveIt() {
        inBengaluru()
        val reply = say("ghar chalo")
        assertEquals(
            "Ghar abhi humare map pe save nahi hai, isliye Google Maps le chalega. Save karne ke liye map ki search mein Set home dabaiye.",
            reply,
        )
        assertTrue("nothing searched, nothing routed: $asked", asked.isEmpty())
        assertEquals(NavState.Idle, state)
    }

    @Test fun navigateToHomeCentreIsStillAShopSearch() {
        inBengaluru()
        nav.save(dev.kuntal.cockpit.data.SavedKind.Home, flat)
        say("navigate to Home Centre")
        assertTrue(asked.toString(), asked.first().startsWith(OpenRoute.NOMINATIM))
    }

    @Test fun airplaneModeNavigateToIndiranagarNeverSaysStartingNavigation() {
        inBengaluru()
        online = false
        val reply = say("umm navigate to Indiranagar")
        assertEquals("There's no internet for our map, so Google Maps is taking you to Indiranagar.", reply)
        assertFalse(mouth.said.any { it.startsWith("Starting navigation") })
        assertEquals(NavState.Idle, state)
    }

    @Test fun gpsOffWithTheSplitScreenHiddenSheSaysWhy() {
        // location switched off: no fix comes and Android remembers no position (the feed says none when location is off)
        front = false
        lastKnown = null
        val reply = say("Indiranagar le chalo")
        assertEquals("Gaadi ki location nahi mili, isliye Indiranagar tak Google Maps le chalega.", reply)
        assertNotClaimed(reply)
        assertTrue("the GPS was not left on for nothing: $gpsHeld", gpsHeld.lastOrNull() != true)
    }

    @Test fun aPlaceFoundButNoRouteGoesToGoogleMapsNotStartingNavigation() {
        inBengaluru()
        routerUp = false                                     // Nominatim finds Indiranagar, the router does not answer
        val reply = say("navigate to Indiranagar")
        assertFalse("no route, no start: $reply", reply.startsWith("Starting navigation"))
        assertTrue(reply, reply.contains("Google Maps"))
        assertFalse("the place was found: not 'couldn't find' ($reply)", reply.contains("couldn't find"))
        assertEquals(MapMiss.NoRoute, navigator.miss("Indiranagar"))
        assertTrue(reply, reply.startsWith("I found Indiranagar, but I couldn't get a route there right now"))
        assertEquals("the map does not keep trying beside Google Maps", NavState.Idle, state)
    }

    @Test fun theLookupHoldsTheGpsAndLetsItRestWhenNothingIsFound() {
        inBengaluru()
        say("navigate to Xyzzy Plaza")
        assertEquals("resting, held for the lookup, resting again", listOf(false, true, false), gpsHeld)
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
        const val TURN_ENDS = 3
        const val SMALL_BOX_DEG = 0.1
        val KINDS_3KM = mapOf("petrol" to "fuel", "hospital" to "hospital")
        val KEYS = linkedMapOf(
            "airport" to listOf("airport"), "mg_road" to listOf("mg road", "mahatma"), "indiranagar" to listOf("indiranagar"),
            "koramangala" to listOf("koramangala"), "whitefield" to listOf("whitefield"), "phoenix" to listOf("phoenix"),
            "orion" to listOf("orion"), "majestic" to listOf("majestic"), "hospital" to listOf("hospital"),
            "petrol" to listOf("fuel", "petrol"),
        )
        /** Each recorded route's end (lat, lon). */
        val ROUTES = listOf(
            "airport" to (13.197569 to 77.707486), "hospital" to (12.936611 to 77.584323), "indiranagar" to (12.97339 to 77.640463),
            "koramangala" to (12.935824 to 77.623995), "majestic" to (12.977379 to 77.572385), "mg_road" to (12.975475 to 77.606777),
            "orion" to (13.010903 to 77.555875), "petrol" to (13.017538 to 77.929913), "phoenix" to (12.997245 to 77.696463),
            "whitefield" to (12.995698 to 77.758094),
        )
    }
}
