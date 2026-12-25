package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.Unfinished
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Meg's everyday commands end to end (docs/teams/meg-daily.md), the way the owner uses them on the phone: the words as speech
 * recognition delivers them -> MegController with the real grammar, planner and effects -> a host, a map, a phone book and an Android
 * that record what really happened. Every test checks both what HAPPENED (a call placed, an intent started, the volume, the route) and
 * what she SAID: a reply that claims something was done when nothing happened is a bug.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegDailyTest {
    /** The phone book as ContactsContract serves it: one row per number, like a PBAP sync. */
    class PhoneBook : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            val cols = projection ?: arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.CONTACT_ID)
            val c = MatrixCursor(cols)
            rows.forEach { r ->
                c.addRow(cols.map { col -> when (col) { Phone.DISPLAY_NAME -> r.name; Phone.NUMBER -> r.number; Phone.TYPE -> r.type; else -> r.id } })
            }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

        data class Row(val id: Long, val name: String, val number: String, val type: Int)
        companion object { var rows: List<Row> = emptyList() }
    }

    /** The cockpit's own map as OpenMapsNavigator behaves: it takes a destination (and finds it later), never stops on the way. */
    class Map : MegNavigator {
        val did = mutableListOf<String>()
        var routing: String? = null
        /** What the map's look-up answers: found, or not (no such place, no internet). Null: it never answers. */
        var finds: Boolean? = true
        /** The answer of a look-up that has not answered yet ([finds] null), for a test to give later. */
        var unanswered: ((Boolean) -> Unit)? = null
        /** Stops on our own map (team maps' item 14) and what came of the last one asked for. */
        var takesStops = false
        var note: dev.kuntal.cockpit.data.StopNote? = null
        override val stopNote get() = note
        /** A drive the map guides that she did not start (picked by touch, or kept over a restart): where to, and its stops. */
        var guided: dev.kuntal.cockpit.voice.core.NavSession? = null
        override val trip get() = guided
        /** Saved places as maps keeps them, and what saving where the car stands answers ([saveHere]). */
        val places = mutableMapOf<dev.kuntal.cockpit.data.SavedKind, dev.kuntal.cockpit.data.Destination>()
        var fix: dev.kuntal.cockpit.data.SaveHere? = null
        override fun saved(kind: dev.kuntal.cockpit.data.SavedKind) = places[kind]
        /** A fix still being looked for: the answer comes when the test gives it ([answerSave]). */
        var slowFix = false
        var answerSave: ((dev.kuntal.cockpit.data.SaveHere) -> Unit)? = null
        var saveCancelled = false
        override fun saveHere(
            kind: dev.kuntal.cockpit.data.SavedKind, replace: Boolean, done: (dev.kuntal.cockpit.data.SaveHere) -> Unit,
        ): dev.kuntal.cockpit.data.SaveWait {
            did += "save $kind $replace"
            val answer = fix ?: places[kind]?.takeUnless { replace }?.let { dev.kuntal.cockpit.data.SaveHere.Taken(it) }
            if (answer != null || !slowFix) {
                done(answer ?: saveNow(kind)); return dev.kuntal.cockpit.data.SaveWait.DONE
            }
            answerSave = { a -> answerSave = null; done(if (a is dev.kuntal.cockpit.data.SaveHere.Saved) saveNow(kind) else a) }
            return object : dev.kuntal.cockpit.data.SaveWait {
                override val waiting = true
                override fun cancel() { saveCancelled = true; answerSave = null }
            }
        }
        private fun saveNow(kind: dev.kuntal.cockpit.data.SavedKind): dev.kuntal.cockpit.data.SaveHere {
            val here = dev.kuntal.cockpit.data.Destination("Saved here, 23 Dec", "", dev.kuntal.cockpit.data.LatLon(12.97, 77.6))
            places[kind] = here
            return dev.kuntal.cockpit.data.SaveHere.Saved(here)
        }
        override fun removeStop(next: Boolean, at: Int?): Boolean {
            val g = guided?.takeIf { it.stops.isNotEmpty() } ?: return false
            val i = at ?: if (next) 0 else g.stops.lastIndex
            if (i !in g.stops.indices) return false
            guided = g.copy(stops = g.stops.filterIndexed { j, _ -> j != i }); did += if (at != null) "unstop at $at" else "unstop $next"; return true
        }
        override fun navigate(destination: String, stops: List<String>, answer: (Boolean) -> Unit): Boolean {
            if ((stops.isNotEmpty() && !takesStops) || destination.isBlank()) return false
            if (stops.isNotEmpty()) did += "stops $stops"
            did += "route $destination"; routing = destination
            if (finds == null) unanswered = answer
            // A real look-up answers a moment later (a search over the network); an answer inside navigate() means nothing was searched.
            finds?.let { f -> if (!f) routing = null; android.os.Handler(android.os.Looper.getMainLooper()).post { answer(f) } }
            return true
        }
        override fun search(query: String): Boolean { did += "search $query"; return true }
        override fun stop() { did += "stop"; routing = null }
        override fun abandon() { did += "abandon"; if (unanswered != null) routing = null }
        override val active: Boolean get() = routing != null
        /** Why the last route was not taken, as OpenMapsNavigator records it (NoRoute: found, but the router failed). */
        var why: dev.kuntal.cockpit.voice.core.MapMiss? = null
        override fun miss(destination: String) = why
    }

    /** The cockpit as CockpitApp registers it, on [shown]; [player]: a media session is there. */
    class Host(var shown: String = "home", override var inFront: Boolean = true, val map: Map? = Map(), var player: Boolean = true) : MegHost {
        val did = mutableListOf<String>()
        var level = 10
        override fun openScreen(screen: String) { this.shown = screen; did += "screen $screen" }
        override val volumeMax = 30
        override val volumeLevel: Int get() = level
        override fun setVolume(level: Int) { this.level = level; did += "volume $level" }
        override fun stepVolume(step: Int) { level = dev.kuntal.cockpit.data.ShellNav.stepped(level, step, volumeMax); did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp): Boolean { if (player) did += "media $op"; return player }
        override fun control(ctl: MediaCtl): Boolean { if (player) did += "control $ctl"; return player }
        /** YouTube Music is the player and takes a search through its session. */
        var takesSearch = false
        override fun playSearch(query: String, pkg: String): Boolean { if (takesSearch) did += "search $query"; return takesSearch }
        override val songs = dev.kuntal.cockpit.data.RecentSearches()
        var playingNow: dev.kuntal.cockpit.voice.core.PlayingFacts? = null
        override fun playingFacts() = playingNow
        override val onSplit get() = shown == "split"
        /** What Cockpit can see of Google Maps: nothing without Notification access. */
        var sight: dev.kuntal.cockpit.voice.core.MapsSight? = null
        override val mapsSight get() = sight
        override val navigator: MegNavigator? get() = map
        /** The car's readings; null: no OBD adapter connected. */
        var carFacts: CarFacts? = CarFacts(coolantC = 90.0, batteryV = 14.1, running = true, fuelPct = 23.0, rangeKm = 140.0, faults = emptyList())
        override fun car() = carFacts
    }

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = MegTurnTest.FakeBrain()
    /** What went to the chat model: an everyday command must never end up there. */
    private val chatted = mutableListOf<String>()
    /** What the chat model was told about the world with each question. */
    private val facts = mutableListOf<BrainFacts>()
    private val seeing = object : Brain by brain {
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer { this@MegDailyTest.facts += facts; return brain.ask(facts, said, nowMs) }
        // The chat asks streamed: a wrapper made by delegation must route that ask through its own, or it is bypassed.
        override fun ask(facts: BrainFacts, said: String, nowMs: Long, early: (BrainReply) -> Unit) = ask(facts, said, nowMs)
    }
    /** The unit's internet, as a test sets it: the loose path goes to the chat online and asks first offline. */
    private var net = true
    private val meg = MegController(app, MegParts(ears, mouth, wake, seeing, online = { net }, inCall = { false }))
    private var host: Host? = Host()

    @Before fun setUp() {
        brain.answer = { chatted += it; BrainAnswer.Unreachable }
        Robolectric.setupContentProvider(PhoneBook::class.java, ContactsContract.AUTHORITY)
        ContactsReader.forget()
        PhoneBook.rows = listOf(
            PhoneBook.Row(1, "Mom", "+91 98450 11111", Phone.TYPE_MOBILE),
            PhoneBook.Row(2, "Rahul Sharma", "+91 98860 22222", Phone.TYPE_MOBILE),
            PhoneBook.Row(2, "Rahul Sharma", "080 4111 2222", Phone.TYPE_WORK),
            PhoneBook.Row(3, "Priya", "+91 99000 33333", Phone.TYPE_MOBILE),
        )
        grant(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        meg.host = host
    }

    @After fun end() { meg.shutdown(); PhoneBook.rows = emptyList(); ContactsReader.forget() }

    // ---- the harness ----------------------------------------------------------------------------------------------------------------

    private fun grant(vararg p: String) = shadowOf(app).grantPermissions(*p)
    private fun deny(vararg p: String) = shadowOf(app).denyPermissions(*p)
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val ui get() = meg.ui.value
    private val h get() = host!!

    /** The app is gone (the activity destroyed): only her service runs, and Android keeps a background app from opening screens. */
    private fun noActivity() {
        host = null; meg.host = null
        inBackground()
    }

    /**
     * Another app is in front: Android sees only Meg's microphone service, without which she would not hear, and that gives no right to
     * open screens (Android 10's background activity start rule).
     */
    private fun inBackground() {
        val me = ActivityManager.RunningAppProcessInfo().apply {
            pid = Process.myPid(); importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        }
        shadowOf(app.getSystemService(ActivityManager::class.java)).setProcesses(listOf(me))
    }

    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=$ui said=${mouth.said}", until())
    }

    /** A turn: the wake, then [heard] as the recogniser hands it over. Returns what she said (or asked). */
    private fun say(heard: String): String {
        meg.begin()
        return answer(heard)
    }

    /** The driver's next words while she listens (an answer to her question). */
    private fun answer(heard: String): String {
        val n = mouth.said.size
        ears.hear(heard)
        settle { mouth.said.size > n && (ui is MegUi.Speaking || ui is MegUi.Asking) }
        return mouth.said.last()
    }

    /** She finishes talking; when she asked something, she now listens for the answer. */
    private fun done() { mouth.finish(); idle() }

    /** She finishes and the caption goes: the next turn is a fresh one. */
    private fun over() { mouth.finish(); idle(MegController.LINGER_MS + 1) }

    /** A sentence split by a pause, as SpeechInput joins it: the first half must be held as unfinished, then both are one. */
    private fun sayWithPause(first: String, rest: String): String {
        assertTrue("\"$first\" must wait for the rest", Unfinished.isUnfinished(first))
        return say("$first $rest")
    }

    private val seen = mutableListOf<Intent>()
    /** Every screen of another app (or of ours) that was really asked to open, in order. */
    private val started: List<Intent> get() { generateSequence { shadowOf(app).nextStartedActivity }.forEach { seen += it }; return seen.toList() }
    private val calls get() = shadowOf(app.getSystemService(TelecomManager::class.java)).allOutgoingCalls.map { it.address.toString() }

    private fun assertNoChat() = assertTrue("went to the chat model: $chatted", chatted.isEmpty())

    // ---- calls ----------------------------------------------------------------------------------------------------------------------

    @Test fun callMomPlacesTheCall() {
        val s = say("call mom")
        assertEquals(listOf("tel:+919845011111"), calls)
        assertEquals("Calling Mom, mobile.", s)
        assertNoChat()
    }

    @Test fun mummyKoCallKaroCallsMom() {
        val s = say("mummy ko call karo")
        assertEquals(listOf("tel:+919845011111"), calls)
        assertTrue(s, "Mom" in s)
    }

    @Test fun callMumAsTheRecogniserSpellsItCallsMom() {
        say("call mum")
        assertEquals(listOf("tel:+919845011111"), calls)
    }

    @Test fun callMomMobileWithTheSmallWordsDroppedCallsMom() {
        val s = say("call mom mobile")
        assertEquals(listOf("tel:+919845011111"), calls)
        assertEquals("Calling Mom, mobile.", s)
    }

    @Test fun callRahulMobileDialsTheMobileWithoutAsking() {
        val s = say("call rahul mobile")
        assertEquals(listOf("tel:+919886022222"), calls)
        assertEquals("Calling Rahul Sharma, mobile.", s)
    }

    @Test fun rahulKoOfficePeCallKaroDialsTheOffice() {
        say("rahul ko office pe call karo")
        assertEquals(listOf("tel:08041112222"), calls)
    }

    @Test fun callRaulAsMisheardStillCallsRahulAfterAskingWhichNumber() {
        // A near miss: she asks who first (settings' finding: "Amit" for Ankit rang the wrong person), then which number.
        assertEquals("Rahul Sharma?", say("umm call raul"))
        assertTrue(calls.isEmpty())
        done()
        val q = answer("haan")
        assertEquals("Mobile or office?", q)
        assertTrue((ui as MegUi.Asking).options.size == 2)
        assertTrue(calls.isEmpty())
        done()
        val s = answer("mobile")
        assertEquals(listOf("tel:+919886022222"), calls)
        assertEquals("Calling Rahul Sharma, mobile.", s)
        assertNoChat()
    }

    @Test fun whichRahulWaitsForTheAnswerAndCallsThatOne() {
        PhoneBook.rows = PhoneBook.rows + PhoneBook.Row(4, "Rahul Verma", "+91 97400 44444", Phone.TYPE_MOBILE)
        val q = say("call rahul")
        assertTrue(q, q.startsWith("I found 2 people called Rahul"))
        assertEquals(2, (ui as MegUi.Asking).options.size)
        done()
        assertTrue("her turn is over, the driver's begins", (ui as MegUi.Listening).answering)
        val s = answer("the second one")
        assertEquals(listOf("tel:+919740044444"), calls)
        assertEquals("Calling Rahul Verma, mobile.", s)
    }

    @Test fun mobileOrOfficeAnsweredInHinglishCallsTheOffice() {
        assertEquals("Mobile or office?", say("call rahul")); done()
        answer("office wala")
        assertEquals(listOf("tel:08041112222"), calls)
    }

    @Test fun neverMindToWhichRahulCallsNobody() {
        PhoneBook.rows = PhoneBook.rows + PhoneBook.Row(4, "Rahul Verma", "+91 97400 44444", Phone.TYPE_MOBILE)
        say("call rahul"); done()
        val s = answer("never mind")
        assertTrue(calls.isEmpty())
        assertEquals("Okay, leaving it.", s)
    }

    @Test fun aBargeInWhileSheAsksWhichNumberCallsNobody() {
        say("call rahul")                                     // "Mobile or office?" being said
        meg.begin()                                           // the driver taps over her
        ears.hear("cancel"); idle()
        assertEquals(MegUi.Idle, ui)
        assertTrue(calls.isEmpty())
    }

    @Test fun callSaidWithAPauseBeforeTheNameStillCalls() {
        sayWithPause("call", "Priya")
        assertEquals(listOf("tel:+919900033333"), calls)
    }

    @Test fun mummyKoWithAPauseThenCallKaroCallsMom() {
        sayWithPause("mummy ko", "call karo")
        assertEquals(listOf("tel:+919845011111"), calls)
    }

    @Test fun tellMomWithAPauseBeforeTheMessageWritesIt() {
        sayWithPause("tell mom", "I'll be late")
        assertEquals(Intent.ACTION_SENDTO, started.single().action)
    }

    @Test fun withoutCallPermissionTheDialerOpensAndSheDoesNotSayCalling() {
        deny(Manifest.permission.CALL_PHONE)
        val s = say("call mom")
        assertTrue(calls.isEmpty())
        val dial = started.single()
        assertEquals(Intent.ACTION_DIAL, dial.action)
        assertEquals("tel:+919845011111", dial.dataString)
        assertFalse(s, s.startsWith("Calling"))
    }

    @Test fun withoutContactsPermissionSheSaysSoNotThatMomIsMissing() {
        deny(Manifest.permission.READ_CONTACTS)
        val s = say("call mom")
        assertTrue(calls.isEmpty())
        assertFalse(s, "couldn't find" in s)
        assertTrue(s, "contacts" in s)
    }

    @Test fun anUnknownNameIsSaidAndNothingIsDialled() {
        val s = say("call zebediah")
        assertTrue(calls.isEmpty())
        assertTrue(started.isEmpty())
        assertEquals("I couldn't find Zebediah in your contacts.", s)
    }

    @Test fun aCallWorksWithTheAppGoneBecauseThePhoneApiNeedsNoScreen() {
        noActivity()
        val s = say("call mom")
        assertEquals(listOf("tel:+919845011111"), calls)
        assertEquals("Calling Mom, mobile.", s)
    }

    @Test fun aCallWithTheAppGoneAndNoCallPermissionIsBlockedAndSaidSo() {
        noActivity()
        deny(Manifest.permission.CALL_PHONE)
        val s = say("call mom")
        assertTrue(calls.isEmpty())
        assertTrue(started.isEmpty())
        assertTrue(s, "background" in s)
    }

    // ---- behind another app, with only her service running ----------------------------------------------------------------------------

    private fun behindMaps() { h.inFront = false; inBackground(); mayComeBack(false); UiStarts.blocked.value = false }

    /** The dialer cannot be opened from there: the phone is asked itself, or she says to dial it by hand. Never "the dialer is open". */
    @Test fun anEmergencyCallBehindAnotherAppGoesThroughThePhoneOrIsSaidToBeTheDrivers() {
        behindMaps()
        say("call 112"); over()
        assertEquals("the phone's own call API, which brings up its dialer", listOf("tel:112"), calls)
        deny(Manifest.permission.CALL_PHONE)
        assertEquals("I can't open the dialer here. Dial 112 on your phone.", say("call 112"))
        assertEquals("nothing more was placed", 1, calls.size)
        assertTrue("Android would have dropped it: $started", started.isEmpty())
    }

    @Test fun anAppBehindAnotherAppIsNotSaidToOpenAndTheAccessIsOffered() {
        behindMaps()
        val s = say("open youtube"); over()
        assertTrue(s, s.startsWith("I can't open YouTube while Cockpit is in the background"))
        assertTrue("$started", started.isEmpty())
        assertTrue("\"Display over other apps\" is offered", UiStarts.blocked.value)
        UiStarts.blocked.value = false
    }

    /** Megandroid2-6: this one never asked, so she named two apps left and right over an unchanged screen. */
    @Test fun twoAppsSideBySideBehindAnotherAppAreNotSaidToOpen() {
        val before = store.flow.value.let { it.splitLeft to it.splitRight }
        behindMaps()
        val s = say("whatsapp and spotify side by side"); over()
        assertTrue(s, s.startsWith("I can't open two apps while Cockpit is in the background"))
        assertTrue("$started", started.isEmpty())
        assertEquals("nor kept as the last pair", before, store.flow.value.let { it.splitLeft to it.splitRight })
        UiStarts.blocked.value = false
    }

    /** The controls: what does let an app behind another one open screens. */
    @Test fun withDisplayOverOtherAppsOrScreenControlOnSheOpensThingsFromBehind() {
        behindMaps(); mayComeBack(true)
        assertEquals("Opening Settings.", say("open settings")); over()
        assertEquals(1, toCockpit.size)
        mayComeBack(false)
        val services = android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        android.provider.Settings.Secure.putString(app.contentResolver, services, app.packageName + "/dev.kuntal.cockpit.source.ScreenService")
        assertEquals("Opening Drive.", say("open drive")); over()
        assertEquals(2, toCockpit.size)
        android.provider.Settings.Secure.putString(app.contentResolver, services, "")
        assertFalse("off again", say("open settings") == "Opening Settings.")
        assertEquals(2, toCockpit.size)
        UiStarts.blocked.value = false
    }

    // ---- messages -------------------------------------------------------------------------------------------------------------------

    @Test fun tellMomOpensTheMessageReadyToSend() {
        val s = say("tell mom I'll be late")
        val sms = started.single()
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("smsto:" + Uri.encode("+91 98450 11111"), sms.dataString)
        assertTrue(sms.getStringExtra("sms_body")!!, "late" in sms.getStringExtra("sms_body")!!)
        assertTrue(s, s.startsWith("Message to Mom is ready") && s.endsWith("Tap send."))
        assertNoChat()
    }

    @Test fun mummyKoMessageKaroOpensTheMessage() {
        say("mummy ko message karo ki main late hoon")
        assertEquals(Intent.ACTION_SENDTO, started.single().action)
    }

    // ---- settings' call findings ----------------------------------------------------------------------------------------------------

    @Test fun textMomAsksWhatToSayThenWritesIt() {
        assertEquals("What should I say to Mom?", say("text mom"))
        assertTrue("she waits for the words", ui is MegUi.Asking)
        done()
        val s = answer("I'm on my way")
        val sms = started.single()
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("I'm on my way.", sms.getStringExtra("sms_body"))
        assertTrue(s, "Mom" in s)
        assertNoChat()
    }

    @Test fun aNumberReadOutInWordsIsDialled() {
        val s = say("call nine eight four five zero one two three four five")
        assertEquals(listOf("tel:9845012345"), calls)
        assertTrue(s, s.startsWith("Calling"))
        over()
        say("call double nine eight eight zero one two three four five")
        assertEquals("tel:9988012345", calls.last())
    }

    @Test fun aPhoneWithNoSimSaysSoAndRingsNobody() {
        shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY, true)
        shadowOf(app.getSystemService(android.telephony.TelephonyManager::class.java)).setSimState(android.telephony.TelephonyManager.SIM_STATE_ABSENT)
        assertEquals("There's no SIM or connected phone to call from.", say("call mom"))
        assertTrue(calls.isEmpty())
        assertTrue(started.isEmpty())
    }

    @Test fun aCallThatNeverRingsIsSaidOnceSheIsFree() {
        say("call mom")
        assertEquals(1, calls.size)
        over()                                                // no call ever starts (the fake phone never rings)
        idle(MegController.CALL_CHECK_MS)
        assertEquals("The call didn't go through. Is your phone connected?", mouth.said.last())
    }

    // ---- music and volume -----------------------------------------------------------------------------------------------------------

    @Test fun playASongAsksYouTubeMusicToPlayIt() {
        val s = askSong("play arijit singh")
        val i = started.single()
        assertEquals(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, i.action)
        assertEquals(TaskSpecs.YOUTUBE_MUSIC, i.`package`)
        assertEquals("arijit singh", i.getStringExtra(android.app.SearchManager.QUERY))
        assertEquals("Finding Arijit Singh on YouTube Music.", s)
    }

    /** A song asked for in silence: she says nothing yet, the caption tells she is finding it. Returns the caption. */
    private fun askSong(words: String): String {
        val n = mouth.said.size
        meg.begin()
        ears.hear(words)
        settle { ui is MegUi.Speaking }
        assertEquals("not a word before it plays", n, mouth.said.size)
        return (ui as MegUi.Speaking).says
    }

    private fun track(title: String, sec: Int, failed: Boolean = false) = dev.kuntal.cockpit.voice.core.PlayingFacts(
        dev.kuntal.cockpit.voice.core.PlayerStatus.Known, title, "Someone", "YouTube Music", playing = true, positionSec = sec, durationSec = 200, failed = failed)

    @Test fun aSongHeardIsItsOwnAnswer() {
        h.takesSearch = true; music(false)
        askSong("play kesariya")
        music(true); idle(500)
        assertEquals("Playing Kesariya.", (ui as MegUi.Speaking).says)
        idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
        idle(30_000)
        assertTrue("${mouth.said}", mouth.said.isEmpty())
    }

    @Test fun aSongThatStaysSilentIsNeverCalledPlaying() {
        music(false)
        askSong("play kesariya"); idle(6_000)
        assertEquals(listOf("Kesariya hasn't started yet. YouTube Music is open."), mouth.said)
        assertEquals("not opened a second time", 1, started.size)
        over(); idle(30_000)
        assertEquals("said once", 1, mouth.said.size)
    }

    @Test fun aSongStillLoadingGetsLonger() {
        h.takesSearch = true; music(false); h.playingNow = track("Kesariya", 0)
        askSong("play kesariya"); idle(8_000)
        assertTrue(mouth.said.isEmpty())
        idle(3_000)
        assertEquals("Kesariya hasn't started yet.", mouth.said.last())
    }

    @Test fun overOtherMusicASongThatDoesNotStartIsSaid() {
        h.takesSearch = true; music(true); h.playingNow = track("Raabta", 60)
        assertEquals("Finding Kesariya on YouTube Music.", say("play kesariya")); over()
        h.playingNow = track("Raabta", 68); idle(7_000)
        assertEquals("YouTube Music didn't start Kesariya.", mouth.said.last())
    }

    @Test fun overOtherMusicASongThatStartsNeedsNoMoreWords() {
        h.takesSearch = true; music(true); h.playingNow = track("Raabta", 60)
        say("play kesariya"); over()
        h.playingNow = track("Kesariya", 1); idle(30_000)
        assertEquals(1, mouth.said.size)
    }

    @Test fun aNewCommandEndsTheLookAtTheSong() {
        h.takesSearch = true; music(true); h.playingNow = track("Raabta", 60)
        say("play kesariya"); over()
        val said = mouth.said.size
        meg.begin(); ears.hear("volume 12")
        settle { (ui as? MegUi.Speaking)?.says == "Volume 12." }          // shown, not spoken: music is on (night M25)
        idle(30_000)
        assertEquals("nothing more about the song: ${mouth.said}", said, mouth.said.size)
    }

    /** The song takes the sound for good while she says "Looking up Home": the route asked for with it goes on. A call still ends it. */
    @Test fun aSongThatCutsHerOffDoesNotDropTheRoute() {
        h.takesSearch = true; music(false); h.map!!.finds = null
        meg.begin(); ears.hear("play jazz and take me to the airport")
        settle { h.map!!.did.isNotEmpty() }
        idle(MegController.MAP_HOLD_MS + 1)
        assertTrue("${mouth.said}", mouth.said.last().startsWith("Looking up"))
        music(true)
        dev.kuntal.cockpit.source.CockpitAudio.of(app).onLost()
        assertTrue(ui != MegUi.Idle)
        assertFalse("${h.map!!.did}", "abandon" in h.map!!.did)
    }

    /** Whether a music app is heard playing (the media usage; her own voice does not count). */
    private fun music(on: Boolean) {
        val media = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build()
        val hers = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).build()
        shadowOf(app.getSystemService(android.media.AudioManager::class.java)).setActivePlaybackConfigurationsFor(listOfNotNull(hers, media.takeIf { on }))
    }

    /** "Display over other apps": Android lets Cockpit come back by itself. */
    private fun mayComeBack(yes: Boolean) = org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(yes)

    private val toCockpit: List<Intent> get() = started.filter { it.component?.className == dev.kuntal.cockpit.MainActivity::class.java.name }

    /** The owner's report: a song must not cover Cockpit or Meg. It plays behind, and Cockpit's own music screen is what is in front. */
    @Test fun aSongEndsOnCockpitsMusicScreenOnceItPlays() {
        mayComeBack(true); music(false)
        askSong("play kesariya"); over()
        assertTrue("nothing plays yet: YouTube Music is still starting it", toCockpit.isEmpty())
        h.inFront = false; music(true); idle(1_500)
        assertEquals("media", h.shown)
        assertEquals(1, toCockpit.size)
        assertTrue(toCockpit.single().flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT != 0)
        idle(30_000)
        assertEquals("once only", 1, toCockpit.size)
    }

    @Test fun onMapsAndMusicTheSongPlaysThereAndTheMapStays() {
        mayComeBack(true); music(false); h.shown = "split"
        askSong("play kesariya"); over()
        h.inFront = false; music(true); idle(1_500)
        assertEquals("split", h.shown)
        assertEquals(1, toCockpit.size)
    }

    @Test fun aSongYouTubeMusicTakesQuietlyOpensNothingButTheMusicScreen() {
        h.takesSearch = true
        assertEquals("Finding Kesariya on YouTube Music.", askSong("play kesariya"))
        assertTrue(started.isEmpty())
        assertEquals("media", h.shown)
    }

    @Test fun aSongSheHandsOverJoinsMediasRecentSearches() {      // night M7
        h.takesSearch = true
        askSong("play kesariya")                    // nothing is spoken until it plays (SongWait)
        assertTrue("${h.songs.items.value}", h.songs.items.value.any { "kesariya" in it.lowercase() })
    }

    @Test fun behindAnotherAppAQuietSongLeavesThatAppInFront() {
        h.takesSearch = true; h.inFront = false
        askSong("play kesariya")
        assertEquals("home", h.shown)
        assertTrue(started.isEmpty())
    }

    @Test fun aSongThatNeverStartsLeavesYouTubeMusicInFrontToShowWhy() {
        mayComeBack(true); music(false)
        askSong("play kesariya"); over()
        h.inFront = false; idle(60_000)
        assertTrue(toCockpit.isEmpty())
    }

    @Test fun anotherAppAskedForMeanwhileIsNotCovered() {
        mayComeBack(true); music(false)
        askSong("play kesariya"); over()
        say("pause"); over()
        h.inFront = false; music(true); idle(30_000)
        assertTrue(toCockpit.isEmpty())
    }

    @Test fun withoutTheRightToComeBackCockpitOffersToAskForIt() {
        mayComeBack(false); music(false); UiStarts.blocked.value = false
        askSong("play kesariya"); over()
        h.inFront = false; music(true); idle(30_000)
        assertTrue(toCockpit.isEmpty())
        assertTrue(UiStarts.blocked.value)
        UiStarts.blocked.value = false
    }

    @Test fun fillersAndHerNameInFrontAreNotPartOfTheSong() {
        askSong("umm hey meg play arijit singh please")
        assertEquals("arijit singh", started.single().getStringExtra(android.app.SearchManager.QUERY))
        assertNoChat()
    }

    @Test fun pauseNextAndGaanaBadloReachThePlayer() {
        assertEquals("Paused.", say("pause")); over()
        assertEquals("Next song.", say("next song")); over()
        say("gaana badlo"); over()
        say("pichla gaana")
        assertEquals(listOf("media Pause", "media Next", "media Next", "media Prev"), h.did)
    }

    @Test fun arijitKeGaaneBajaoPlaysArijit() {
        askSong("arijit ke gaane bajao")
        assertEquals("arijit", started.single().getStringExtra(android.app.SearchManager.QUERY))
        assertNoChat()
    }

    @Test fun nextSongWithNoPlayerSaysSoAndNothingHappens() {
        h.player = false
        val s = say("gaana badlo")
        assertTrue(h.did.isEmpty())
        assertFalse(s, s.startsWith("Agla"))
    }

    @Test fun pauseWithNoPlayerIsNotPaused() {
        h.player = false
        val s = say("pause the music")
        assertTrue(h.did.isEmpty())
        assertEquals("Nothing's playing that I can control. Start your music app first.", s)
    }

    @Test fun volumeAsSaidSetsTheBarAndSaysTheSameNumber() {
        assertEquals("Volume 12.", say("volume 12")); over()
        say("volume kam karo"); over()
        say("volume up please")
        assertEquals(listOf("volume 12", "step -2", "step 2"), h.did)
    }

    @Test fun volumeWithAPauseBeforeTheNumberSetsIt() {
        sayWithPause("volume", "12")
        assertEquals(listOf("volume 12"), h.did)
    }

    @Test fun aVolumeAboveTheScaleIsSetAndSaidAsPercentOfIt() {
        assertEquals("Volume 13.", say("volume 45"))
        assertEquals(13, h.level)
    }

    @Test fun volumeWorksWhileTheAppIsBehindAnotherApp() {
        h.inFront = false
        assertEquals("Volume 20.", say("set volume to 20"))
        assertEquals(20, h.level)
    }

    @Test fun volumeWithTheAppGoneSaysItCannotNotVolume12() {
        noActivity()
        val s = say("volume 12")
        assertFalse(s, "12" in s)
        assertTrue(s, "closed" in s)
    }

    // ---- navigation -----------------------------------------------------------------------------------------------------------------

    @Test fun setDestinationWithTheToDroppedRoutesInTheCockpitMap() {
        val s = say("set destination Indiranagar")
        assertEquals(listOf("route indiranagar"), h.map!!.did)
        assertEquals("split", h.shown)
        assertEquals("Starting navigation to Indiranagar.", s)
        assertTrue("no Google Maps on top of our map", started.isEmpty())
        assertNoChat()
    }

    @Test fun setTheDestinationAsksWhereToThenRoutes() {
        h.shown = "drive"
        assertEquals("Where to?", say("hey meg set the destination"))
        done()
        assertTrue((ui as MegUi.Listening).answering)
        val s = answer("Indiranagar")
        assertEquals(listOf("route indiranagar"), h.map!!.did)
        assertEquals("split", h.shown)
        assertEquals("Starting navigation to Indiranagar.", s)
    }

    @Test fun setTheDestinationToWithAPauseBeforeThePlaceRoutes() {
        sayWithPause("set the destination to", "Indiranagar")
        assertEquals(listOf("route indiranagar"), h.map!!.did)
    }

    @Test fun takeMeToTheAirportFromBehindAnotherAppBringsTheCockpitBack() {
        h.inFront = false
        h.shown = "media"
        say("take me to the airport")
        assertEquals(listOf("route airport"), h.map!!.did)
        assertEquals("split", h.shown)
        assertEquals(MainActivity::class.java.name, started.single().component!!.className)
    }

    @Test fun withNoCockpitMapGoogleMapsNavigates() {
        host = Host(map = null); meg.host = host
        val s = say("navigate to Indiranagar")
        val i = started.single()
        assertEquals(TaskSpecs.GOOGLE_MAPS, i.`package`)
        assertTrue(i.dataString!!, TaskSpecs.startsNavigation(i.dataString!!))
        assertEquals("Starting navigation to Indiranagar.", s)
    }

    /** Google Maps took the route: it keeps guiding behind, and Cockpit comes back over it where it can show Maps' turns itself. */
    @Test fun aRouteInGoogleMapsDoesNotKeepTheScreenWhereCockpitShowsItsTurns() {
        fun after(sight: dev.kuntal.cockpit.voice.core.MapsSight?, byHand: Boolean = false): Pair<List<String?>, String> {
            host = Host(map = null, shown = "home").also { it.sight = sight }; meg.host = host
            seen.clear()
            say("navigate to Indiranagar")
            h.inFront = byHand                                                              // Maps covers Cockpit
            idle(MegEffects.BACK_TO_SPLIT_MS + 500)
            return (started.map { it.component?.className } to h.shown).also { over() }
        }
        val cockpit = MainActivity::class.java.name
        assertEquals("turns can be shown here (newest first)", listOf(cockpit, null) to "split", after(dev.kuntal.cockpit.voice.core.MapsSight.Idle()))
        assertEquals("no access: only Maps shows the way", listOf(null) to "home", after(dev.kuntal.cockpit.voice.core.MapsSight.NoAccess))
        assertEquals("back by hand: the screen is left alone", listOf(null) to "home", after(dev.kuntal.cockpit.voice.core.MapsSight.Idle(), byHand = true))
    }

    @Test fun withTheAppGoneNavigationThatCannotOpenIsSaidSo() {
        noActivity()
        val s = say("navigate to Indiranagar")
        assertTrue(started.isEmpty())
        assertFalse(s, s.startsWith("Starting navigation"))
    }

    @Test fun stopNavigationStopsTheCockpitMap() {
        say("navigate to Indiranagar"); over()
        assertEquals("Navigation stopped.", say("stop navigation"))
        assertEquals(listOf("route indiranagar", "stop"), h.map!!.did)
        assertNull(h.map!!.routing)
    }

    @Test fun aPlaceTheMapCouldNotFindGoesToGoogleMapsAndStopIsNotPretended() {
        say("navigate to Nandi Hills"); over()
        h.map!!.routing = null                                // the open map found nothing: OpenMapsNavigator calls lost()
        meg.notOnMap("nandi hills"); over()
        assertEquals(TaskSpecs.GOOGLE_MAPS, started.single().`package`)
        val s = say("stop navigation")
        assertFalse("Google Maps is still guiding: $s", s == "Navigation stopped.")
        assertTrue(s, "Maps" in s)
    }

    // ---- core's, car's and settings' gaps: said plainly, done by the grammar, never by the chat -----------------------------------------

    @Test fun everyScreenSaidOnItsOwnOpensIt() {
        val cases = mapOf(
            "back to home" to "home", "home screen" to "home", "car status" to "car", "parking sensors" to "parking",
            "maps and music" to "split", "show speed" to "drive", "open settings menu" to "settings", "settings" to "settings",
            "drive screen" to "drive", "show me the car" to "car", "radio chalao" to "radio", "radio pe kuch lagao" to "radio",
        )
        cases.forEach { (phrase, screen) ->
            h.did.clear()
            val s = say(phrase); over()
            assertEquals(phrase, listOf("screen $screen"), h.did)
            assertTrue("$phrase: $s", s.startsWith("Opening") || s.endsWith("khol diya."))      // Hinglish asked, Hinglish answered
        }
        assertTrue("never the chat: $chatted", chatted.isEmpty())
    }

    @Test fun louderSaysTheNewLevelOnTheUnitsScale() {
        h.level = 10
        assertEquals("Volume 12.", say("make it louder")); over()
        assertEquals(12, h.level)
        assertEquals("Volume 10.", say("make it quieter")); over()
        assertEquals("Volume 15.", say("half volume")); over()
        assertEquals(15, h.level)
    }

    @Test fun louderAtTheTopSaysSoAndMovesNothing() {
        h.level = 30
        h.did.clear()
        assertEquals("It's already at full volume.", say("louder")); over()
        assertTrue(h.did.isEmpty())
        h.level = 0
        assertEquals("It's already as low as it goes.", say("volume down")); over()
        assertEquals("Awaaz pehle se sabse kam hai.", say("volume kam karo")); over()
        assertTrue(h.did.isEmpty())
    }

    @Test fun resetTripAsksFirstAndOnlyAYesResetsIt() {
        dev.kuntal.cockpit.data.TripResets.a.set(false)
        assertEquals("Reset the trip meter to zero?", say("reset trip"))
        done()
        answer("no")
        assertFalse("a no resets nothing", dev.kuntal.cockpit.data.TripResets.a.get())
        over()
        say("reset the trip meter"); done()
        assertEquals("Trip meter reset.", answer("haan"))
        assertTrue(dev.kuntal.cockpit.data.TripResets.a.getAndSet(false))
    }

    /**
     * Two levels of sure: a guess from a word or two ("mujhe majestic pahunchna hai") goes to the chat with the network; without, she
     * asks one short question and acts only on a yes. A whole plain command acts either way.
     */
    @Test fun aGuessGoesToTheChatOnlineAndIsAskedOffline() {
        brain.answer = { chatted += it; BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Majestic is busy at this hour."), emptyList()), emptyList()) }
        say("mujhe majestic pahunchna hai"); over()
        assertEquals("online: the chat reads the whole sentence", listOf("mujhe majestic pahunchna hai"), chatted)
        assertTrue("nothing routed by the grammar", h.map!!.did.isEmpty())
        net = false
        assertEquals("Majestic chalein?", say("mujhe majestic pahunchna hai")); done()
        answer("no"); over()
        assertTrue("a no routes nothing", h.map!!.did.isEmpty())
        say("mujhe majestic pahunchna hai"); done()
        answer("yes"); over()
        assertEquals("route majestic", h.map!!.did.last())
        assertEquals(1, chatted.size)
        net = true
        say("navigate to hebbal"); over()
        assertEquals("a plain command acts as always", "route hebbal", h.map!!.did.last())
    }

    /** Online, but the chat does not answer (a weak signal, no credit, an empty reply): the guess is not lost, she asks as she does offline. */
    @Test fun aGuessIsStillAskedAboutWhenTheChatDoesNotAnswer() {
        for (a in listOf(BrainAnswer.Unreachable, BrainAnswer.KeyRefused, BrainAnswer.NoCredit, BrainAnswer.Empty)) {
            h.map!!.did.clear()
            brain.answer = { a }
            assertEquals("$a", "Majestic chalein?", say("mujhe majestic pahunchna hai")); done()
            assertTrue("$a: nothing before the yes", h.map!!.did.isEmpty())
            answer("yes"); over()
            assertEquals("$a", "route majestic", h.map!!.did.last())
        }
    }

    /** The chat may take talk about someone for a request: a change of the route then waits for a yes, whoever is sure. */
    @Test fun whatSomeoneSaidChangesNoRouteWithoutAYesOnlineEither() {
        fun chatSends(act: String) { brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "On it."), listOf(act)), emptyList()) } }
        chatSends("navigate to mysore")
        assertEquals("Navigate to Mysore?", say("papa was in a mood, mom said we should see mysore")); done()
        assertTrue("asked first", h.map!!.did.isEmpty())
        answer("no"); over()
        assertTrue("a no routes nothing", h.map!!.did.isEmpty())
        say("papa was in a mood, mom said we should see mysore"); done()
        answer("yes"); over()
        assertEquals("route mysore", h.map!!.did.last())
        chatSends("navigate to coorg")
        say("i feel like seeing the hills, take us somewhere green like coorg"); over()
        assertEquals("the driver's own wish needs no question", "route coorg", h.map!!.did.last())
    }

    /** The GPS resting in a parked car: "One moment", and what came of it said when the fix comes; closing her saves nothing. */
    @Test fun aPlaceSavedAfterWaitingForAFixIsSaidWhenItComes() {
        val map = h.map!!.apply { slowFix = true }
        assertEquals("One moment, finding where we are.", say("set this as home")); over()
        assertEquals(null, map.places[dev.kuntal.cockpit.data.SavedKind.Home])
        val here = dev.kuntal.cockpit.data.Destination("x", "", dev.kuntal.cockpit.data.LatLon(1.0, 1.0))
        map.answerSave!!(dev.kuntal.cockpit.data.SaveHere.Saved(here)); idle()
        settle { mouth.said.lastOrNull() == "Done, this place is saved as Home." }
        over()
        say("save this place as office"); over()
        map.answerSave!!(dev.kuntal.cockpit.data.SaveHere.Rough(80f)); idle()
        settle { mouth.said.last().startsWith("The location isn't precise enough yet to save Office") }
        over()
        say("save this place as office"); over()
        meg.cancel(); idle()
        assertTrue("closing her drops the wait", map.saveCancelled)
        assertEquals(null, map.places[dev.kuntal.cockpit.data.SavedKind.Work])
    }

    /** qa-voice 72: a stop taken off by its name, or all of them; and 76: recent places forgotten after a yes. */
    @Test fun stopsOffByNameOrAllAndRecentPlacesForgotten() {
        val map = h.map!!.apply { guided = dev.kuntal.cockpit.voice.core.NavSession("Airport", "Airport", listOf("HP Petrol", "Cafe Coffee Day", "SBI ATM")) }
        assertEquals("Okay, Cafe Coffee Day is off the route.", say("drop the coffee stop")); over()
        assertEquals(listOf("HP Petrol", "SBI ATM"), map.guided!!.stops)
        assertEquals("Okay, all 2 stops are off the route.", say("remove all the stops")); over()
        assertEquals(emptyList<String>(), map.guided!!.stops)
        assertEquals("Route mein koi stop nahi hai.", say("petrol pump wala stop hata do")); over()
        meg.navLog.add(dev.kuntal.cockpit.data.NavStart(System.currentTimeMillis(), "hebbal", "Hebbal"))
        val kept = meg.navLog.all().size
        assertEquals("Forget the places you've driven to? Home and Office stay saved.", say("clear my recent places")); done()
        answer("no"); over()
        assertEquals("a no forgets nothing", kept, meg.navLog.all().size)
        say("clear my recent places"); done()
        assertEquals("Done, the places you've driven to are forgotten.", answer("yes")); over()
        assertEquals(0, meg.navLog.all().size)
        assertNoChat()
    }

    /** Round 3, B: "set this as home" saves where the car stands; one saved already is replaced only after a yes. */
    @Test fun setThisAsHomeSavesItAndAsksBeforeReplacing() {
        val map = h.map!!
        assertEquals("Done, this place is saved as Home.", say("set this as home")); over()
        assertEquals(listOf("save Home false"), map.did)
        val office = dev.kuntal.cockpit.data.Destination("Prestige Tech Park", "", dev.kuntal.cockpit.data.LatLon(12.93, 77.69))
        map.places[dev.kuntal.cockpit.data.SavedKind.Work] = office
        assertEquals("Office abhi Prestige Tech Park pe save hai. Ise yahan se badal doon?", say("yahi mera office hai")); done()
        answer("no"); over()
        assertEquals("a no replaces nothing", office, map.places[dev.kuntal.cockpit.data.SavedKind.Work])
        say("save this place as office"); done()
        assertEquals("Done, this place is saved as Office.", answer("yes")); over()
        assertEquals(listOf("save Home false", "save Work true"), map.did)
        map.places.clear(); map.fix = dev.kuntal.cockpit.data.SaveHere.Stale                 // in a basement, nothing saved yet
        assertEquals("Kaafi der se nayi location nahi mili, isliye Ghar save nahi kiya. Khule mein pahunch kar phir boliye.",
            say("isko ghar set karo"))
        assertEquals(null, map.places[dev.kuntal.cockpit.data.SavedKind.Home])
        assertNoChat()
    }

    // ---- team maps' findings: she waits for the map's answer, and says what really happened ----------------------------------------

    @Test fun shePromisesNoRouteBeforeTheMapHasFoundThePlace() {
        h.map!!.finds = false                                 // searched, nothing found
        val s = say("navigate to Nandi Hills")
        assertEquals("I couldn't find Nandi Hills on our map, so Google Maps is taking you there.", s)
        assertFalse(mouth.said.any { it.startsWith("Starting navigation") })
        assertEquals(TaskSpecs.GOOGLE_MAPS, started.single().`package`)
    }

    @Test fun aPlaceFoundWithNoRouteIsNotCalledNotFound() {
        // The router was down while online: the map found Nandi Hills but had no route (team maps' NoRoute).
        h.map!!.finds = false
        h.map!!.why = dev.kuntal.cockpit.voice.core.MapMiss.NoRoute
        val s = say("nandi hills chalo")
        assertEquals("Nandi Hills mil gaya, par abhi route nahi ban paya, isliye Google Maps le chalega.", s)
        assertFalse(s, "nahi mila" in s)
        assertEquals(TaskSpecs.GOOGLE_MAPS, started.single().`package`)
    }

    @Test fun aMapThatFindsItThenHearsStartingNavigation() {
        assertEquals("Starting navigation to Indiranagar.", say("navigate to Indiranagar"))
        assertTrue(started.isEmpty())                         // nothing handed to Google Maps
    }

    @Test fun aSlowMapGetsAHoldingLineAndNeverSilence() {
        h.map!!.finds = null                                  // the look-up never answers
        meg.begin()
        ears.hear("navigate to Nandi Hills")
        settle { h.map!!.did.isNotEmpty() }                   // planned off the main thread, then handed to the map
        idle(MegController.MAP_HOLD_MS + 1)
        assertEquals("Looking up Nandi Hills.", mouth.said.single())
        idle(MegController.MAP_WAIT_MS)
        // no route yet: never "Starting navigation" (team maps, honest navigation); she says so and tells the answer when it comes
        assertEquals("Still looking up the route to Nandi Hills. I'll tell you when it's ready.", mouth.said.last())
        assertFalse(mouth.said.any { it.startsWith("Starting navigation") })
        over()
        h.map!!.unanswered!!(true); idle()
        settle { mouth.said.size >= 3 }
        assertEquals("The route to Nandi Hills is ready. Starting navigation.", mouth.said.last())
    }

    @Test fun aStopOnTheWayGoesToGoogleMapsAndStopNavigationSaysToEndItThere() {
        say("navigate to the airport"); over()
        val s = say("add a stop at petrol pump")
        assertEquals("Added a stop for petrol pump on the way to Airport.", s)
        val maps = started.single()
        assertEquals(TaskSpecs.GOOGLE_MAPS, maps.`package`)
        assertTrue(maps.dataString!!, "waypoints=petrol" in maps.dataString!!)
        over()
        val stop = say("stop navigation")
        assertFalse("Google Maps still guides to the stop: $stop", stop == "Navigation stopped.")
    }

    @Test fun findAPetrolPumpWithNoTripSearchesTheCockpitMap() {
        val s = say("find petrol pump nearby")
        assertEquals(listOf("search petrol pump"), h.map!!.did)
        assertEquals("Looking for petrol pump near you.", s)
    }

    @Test fun navigateAndCallMomInOneBreathDoesBoth() {
        val s = say("navigate to the office and call mom")
        assertEquals(listOf("route office"), h.map!!.did)
        assertEquals(listOf("tel:+919845011111"), calls)
        assertTrue(s, "Office" in s && "Mom" in s)
    }

    // ---- time, notes, the car ---------------------------------------------------------------------------------------------------------

    @Test fun timeAndDateAreSaidAtOnce() {
        assertTrue(say("what's the time").startsWith("It's ")); over()
        assertTrue(say("aaj kya date hai").startsWith("Aaj "))
        assertNoChat()
    }

    @Test fun rememberWhereIParkedThenAskWhereDidIPark() {
        val saved = say("remember I parked on level 3")
        assertTrue(saved, saved.startsWith("Got it") && "level 3" in saved)
        over()
        val s = say("where did I park")
        assertTrue(s, "level 3" in s)
        assertNoChat()
    }

    @Test fun howsTheCarReadsTheCar() {
        val s = say("how's the car")
        assertTrue(s, "23 percent" in s && "140 km" in s)
        assertNoChat()
    }

    /**
     * "How much fuel is left" and "what's my range" are answered on the unit now, one reading each in the numbers the screens show
     * (team car's CarQuery; the chat had no answer offline and could round differently from the Drive tile). What a car question the
     * grammar does not know needs is that the model gets the car's live readings to answer from.
     */
    @Test fun fuelAndRangeQuestionsAreAnsweredFromTheCarsReadings() {
        for (q in listOf("how much fuel is left", "kitna petrol hai", "what's my range")) {
            val s = say(q); over()
            assertNoChat()
            assertTrue(s, s.contains("23 percent") && s.contains("140"))
        }
        say("can I make it to Mysore without filling up"); over()
        assertEquals(23.0, facts.last().car!!.fuelPct!!, 0.0)
        assertEquals(140.0, facts.last().car!!.rangeKm!!, 0.0)
    }

    // ---- the fuel question with and without her chat (meg-daily F1-F6) ----------------------------------------------------------

    private val store get() = dev.kuntal.cockpit.SettingsStore.get(app)

    /** Runs [body] with [change] applied to Settings, and puts them back after. */
    private fun withSettings(change: (dev.kuntal.cockpit.data.Settings) -> dev.kuntal.cockpit.data.Settings, body: () -> Unit) {
        val before = store.flow.value
        store.update(change)
        try { body() } finally { store.update { before } }
    }

    @Test fun airplaneModePetrolKitnaBachaHaiGetsTheRealNumbers() {
        // The chat cannot be reached (setUp's brain): the bare question is the grammar's anyway, short, with the real figures.
        val s = say("umm petrol kitna bacha hai"); over()
        assertNoChat()
        assertEquals("Petrol 23 percent, lagbhag 140 km bacha.", s)
    }

    @Test fun offlineAFollowUpStillGetsTheFuelReading() {
        // "Can I make it to Mysore" needs the model; it cannot be reached, so she says the reading she has rather than "no chat".
        val s = say("can I make it to Mysore without filling up"); over()
        assertEquals(listOf("can I make it to Mysore without filling up"), chatted)
        assertEquals("Fuel 23 percent, about 140 km left.", s)
    }

    @Test fun quickCommandsOnlyAnswersTheFuelFollowUpFromTheReadings() = withSettings({ it.copy(megChat = false) }) {
        val s = say("enough petrol to reach Pune"); over()
        assertNoChat()
        assertEquals("Fuel 23 percent, about 140 km left.", s)
        val other = say("tell me a joke"); over()
        assertTrue(other, other.contains("quick commands"))
    }

    @Test fun onlineKyaPuneTakPahunchJayengeIsTheModelsWithFuelInItsFacts() {
        brain.answer = { chatted += it; BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Haan, 140 km kaafi hai Pune ke liye nahi."), emptyList()), emptyList()) }
        say("kya Pune tak pahunch jayenge"); over()
        assertEquals(listOf("kya Pune tak pahunch jayenge"), chatted)
        assertEquals(23.0, facts.last().car!!.fuelPct!!, 0.0)
        assertTrue(MegHarness.facts(facts.last()), MegHarness.facts(facts.last()).contains("Fuel 23%, about 140 km of range."))
    }

    @Test fun noAdapterFuelKitnaHaiSaysThereIsNoFuelReading() {
        h.carFacts = null
        val s = say("fuel kitna hai"); over()
        assertNoChat()
        assertEquals("Abhi fuel level nahi padh sakti: OBD adapter connected nahi hai.", s)
        h.carFacts = CarFacts(running = true, batteryV = 14.0)
        assertEquals("The car isn't reporting its fuel level right now.", say("how much fuel is left"))
    }

    @Test fun theFuelAnswerFollowsSettingsUnits() = withSettings({ it.copy(speedUnit = dev.kuntal.cockpit.data.SpeedUnit.MPH) }) {
        assertEquals("Fuel 23 percent, about 85 miles left.", say("how much fuel left"))
    }

    @Test fun whatsDueWithNoServiceLogIsNotMadeUp() {
        val s = say("what's due")
        assertNoChat()
        assertFalse(s, "due" in s.lowercase() && Regex("\\d").containsMatchIn(s))
    }

    // ---- screens, cancel ------------------------------------------------------------------------------------------------------------

    @Test fun openSettingsFromEveryScreen() {
        for (from in listOf("home", "drive", "media", "split")) {
            h.shown = from
            assertEquals("Opening Settings.", say("open settings"))
            assertEquals("settings", h.shown)
            over()
        }
        assertTrue(started.isEmpty())
    }

    @Test fun openSettingsFromBehindAnotherAppBringsTheCockpitForward() {
        h.inFront = false
        say("settings kholo")
        assertEquals("settings", h.shown)
        assertEquals(MainActivity::class.java.name, started.single().component!!.className)
    }

    @Test fun openSettingsWhileAndroidKeepsTheCockpitBehindIsNotOpeningSettings() {
        h.inFront = false
        inBackground()
        val s = say("open settings")
        assertEquals("settings", h.shown)                    // there when the driver comes back
        assertTrue(started.isEmpty())
        assertFalse(s, s == "Opening Settings.")
        assertTrue(s, "Settings" in s)
    }

    @Test fun openSettingsWithTheAppGoneAndAndroidBlockingIsNotOpeningSettings() {
        noActivity()
        val s = say("open settings")
        assertFalse(s, s == "Opening Settings.")
    }

    @Test fun cancelEndsTheTurnWithoutAWord() {
        meg.begin()
        ears.hear("cancel"); idle()
        assertEquals(MegUi.Idle, ui)
        assertTrue(mouth.said.isEmpty())
        assertTrue(wake.listening)
    }

    @Test fun aBargeInWhileSheTalksStopsHerAndTakesTheNewCommand() {
        say("what's the time")
        assertTrue(mouth.talking)
        meg.begin()
        assertFalse(mouth.talking)
        answer("volume 8")
        assertEquals(listOf("volume 8"), h.did)
    }

    /**
     * qa-voice v50: the real model sent "turn off chat" for something else, and her chat went off for good with no question. A setting
     * that changes how she listens, talks or what the car shows is asked first when the model, not the driver, asks for it.
     */
    @Test fun theModelCannotSwitchHerChatOffUnasked() {
        val store = dev.kuntal.cockpit.SettingsStore.get(app)
        store.update { it.copy(megChat = true) }
        try {
            brain.answer = { chatted += it; BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Okay."), listOf("turn off chat")), emptyList()) }
            val s = say("i am tired of all your talking")
            assertTrue("she asks first: $s", ui is MegUi.Asking && "You didn't ask for that" in s)
            assertTrue("her chat is still on", store.flow.value.megChat)
            done()
            answer("no")
            assertTrue(store.flow.value.megChat)
        } finally {
            store.update { it.copy(megChat = true) }
        }
    }

    /** A stop on the way, on our own map: her words come from what the map really did (maps' stopNote). */
    @Test fun aStopOnTheWaySaysItsNameAndMinutesOrThePlainTruth() {
        h.map!!.takesStops = true
        say("navigate to nandi hills"); over()
        val shell = dev.kuntal.cockpit.data.Destination("Shell, Hebbal", "", dev.kuntal.cockpit.data.LatLon(13.0, 77.6))
        h.map!!.note = dev.kuntal.cockpit.data.StopNote.Added(shell, 4)
        assertEquals("Added Shell, Hebbal on the way; it adds 4 min.", say("add a petrol pump")); over()
        assertTrue(h.map!!.did.toString(), h.map!!.did.any { it.startsWith("stops") })
        h.map!!.note = dev.kuntal.cockpit.data.StopNote.NotSearched("atm")
        assertEquals("There's no signal to look for atm; the route goes on as it was.", say("add an atm")); over()
        assertTrue("no Google Maps for a stop the map could not look up", started.none { it.`package` == TaskSpecs.GOOGLE_MAPS })
    }

    /** Finding 48: a drive picked by touch on our map is a trip to her too; finding 53: with no stop left she says there is none. */
    @Test fun aDrivePickedByTouchTakesStopsAndSaysWhenThereAreNone() {
        val map = h.map!!.apply { takesStops = true; guided = dev.kuntal.cockpit.voice.core.NavSession("Toit Brewpub", "Toit Brewpub") }
        assertEquals("There's no stop on the route.", say("remove the stop")); over()
        assertTrue(map.did.toString(), map.did.none { it.startsWith("unstop") })
        val pump = dev.kuntal.cockpit.data.Destination("HP Petrol", "", dev.kuntal.cockpit.data.LatLon(12.97, 77.61))
        map.note = dev.kuntal.cockpit.data.StopNote.Added(pump, 3)
        assertEquals("Added HP Petrol on the way; it adds 3 min.", say("add a petrol pump")); over()
        assertEquals(map.did.toString(), listOf("stops [petrol pump]", "route Toit Brewpub"), map.did.take(2))
        map.guided = map.guided!!.copy(stops = listOf("HP Petrol"))                       // the map added it
        assertEquals("Okay, HP Petrol is off the route.", say("remove the stop")); over()
        assertEquals(emptyList<String>(), map.guided!!.stops)
        assertTrue("never Google Maps for our map's own drive", started.none { it.`package` == TaskSpecs.GOOGLE_MAPS })
    }

    // ---- PM item 4: "Say that again" ----

    /** A truck passed while she talked: her words again, word for word, and the volume is not set a second time. */
    @Test fun sayThatAgainRepeatsHerLastWordsWithoutActingTwice() {
        assertEquals("Volume 12.", say("volume 12")); over()
        h.level = 20                                                        // the driver turned it up by hand since
        assertEquals("Volume 12.", say("say that again")); over()
        assertEquals("Volume 12.", say("phir se bolo")); over()
        assertEquals("Volume 12.", say("what did you say"))
        assertEquals(listOf("volume 12"), h.did.filter { it.startsWith("volume") })
        assertEquals(20, h.level)
        assertNoChat()
    }

    /** With nothing said yet she says so, rather than inventing something. */
    @Test fun sayThatAgainWithNothingSaidYet() {
        assertEquals("I haven't said anything yet.", say("say that again"))
    }

    /** An alert she spoke first (a car warning) is repeated too. */
    @Test fun sayThatAgainRepeatsAnAlert() {
        meg.announce("Engine", "Coolant is hot: 112 degrees."); over()
        assertEquals("Coolant is hot: 112 degrees.", say("kya bola"))
    }

    /** While she waits for an answer, she asks the question again, and still takes the answer; it is no extra asking. */
    @Test fun sayThatAgainDuringAQuestionAsksItAgainAndTakesTheAnswer() {
        h.shown = "drive"
        assertEquals("Where to?", say("hey meg set the destination")); done()
        assertEquals("Where to?", answer("say that again")); done()
        assertEquals("Where to?", answer("come again")); done()
        assertEquals("Where to?", answer("sorry what")); done()
        assertTrue((ui as MegUi.Listening).answering)
        assertEquals("Starting navigation to Indiranagar.", answer("Indiranagar"))
        assertEquals(listOf("route indiranagar"), h.map!!.did)
    }

    // ---- The architect's health check (docs/teams/plans/health.md, claude/team-arch), items 4, 5 and 7 ----

    private val toGoogle get() = started.filter { it.`package` == TaskSpecs.GOOGLE_MAPS }

    /** Item 2: closed while the map looks the place up; the map then finds nothing. Google Maps must not open over what is in front. */
    @Test fun cancelledRouteMustNotOpenGoogleMaps() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        meg.cancel(); idle()
        h.map!!.unanswered!!(false); idle(1_000)
        assertTrue("cancelled, yet Google Maps opened", toGoogle.isEmpty())
    }

    /** Item 2: closing ends the look-up itself (abandon, not stop: a route being guided would go on). */
    @Test fun cancelledRouteMustStopTheLookUp() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        meg.cancel(); idle()
        assertTrue("the look-up goes on: ${h.map!!.did}", "abandon" in h.map!!.did)
        assertFalse("a route being guided must not be stopped: ${h.map!!.did}", "stop" in h.map!!.did)
    }

    /** Item 2: a late map answer kept while another turn was open is not the answer to a command ten minutes later. */
    @Test fun aMapNoticeOfAClosedTurnIsNotTheNextAnswer() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        idle(MegController.MAP_WAIT_MS + 1); over()                       // "still looking it up"
        meg.begin(); idle()                                              // a new turn is open when the map answers
        h.map!!.unanswered!!(false); idle()
        meg.cancel(); idle(10 * 60_000L)
        assertEquals("Volume 12.", say("volume 12"))
    }

    /** Item 2, the control: after "still looking it up" the answer still comes, closed turn or not. */
    @Test fun stillLookingUpStillAnswersLater() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        idle(MegController.MAP_WAIT_MS + 1); over()
        assertFalse("abandon" in h.map!!.did)
        h.map!!.unanswered!!(false); idle(1_000)
        assertTrue(mouth.said.toString(), mouth.said.last().contains("Nandi Hills"))
    }

    /** Item 4: a route handed to Maps from the split screen comes back after 6 s, but not over YouTube asked for in between. */
    @Test fun backToSplitDoesNotCoverTheNextThingAsked() {
        mayComeBack(true)
        h.shown = "split"; h.map!!.finds = false
        say("navigate to nandi hills"); over()
        h.inFront = false
        say("play lofi on youtube")
        assertTrue("control: YouTube asked", started.any { it.action == Intent.ACTION_SEARCH })
        assertTrue("control: Cockpit not started yet", toCockpit.isEmpty())
        mouth.finish(); idle(7_000)
        assertTrue("Cockpit covers YouTube", toCockpit.isEmpty())
    }

    /** Item 4, the control: with nothing asked in between, the split screen does come back. */
    @Test fun backToSplitStillComesBackWhenNothingElseWasAsked() {
        mayComeBack(true)
        h.shown = "split"; h.map!!.finds = false
        say("navigate to nandi hills"); over()
        h.inFront = false; idle(7_000)
        assertEquals(1, toCockpit.size)
    }

    /**
     * From Home, she opened the split screen herself, then our map found no way and Google Maps took the trip. Without its notification
     * Cockpit has no turns to show, so Google Maps stays; with it Cockpit comes back.
     */
    @Test fun theSplitScreenSheOpenedForATripOurMapGaveUpDoesNotCoverGoogleMaps() {
        fun after(sight: dev.kuntal.cockpit.voice.core.MapsSight): Int {
            host = Host(shown = "home").also { it.sight = sight; it.map!!.finds = false }; meg.host = host
            started; seen.clear()
            say("navigate to nandi hills"); over()
            assertEquals("control: Google Maps has it, the split screen opened for it", 1 to "split", toGoogle.size to h.shown)
            h.inFront = false; idle(MegEffects.BACK_TO_SPLIT_MS + 1_000)
            return toCockpit.size
        }
        mayComeBack(true)
        assertEquals("only Google Maps shows the way", 0, after(dev.kuntal.cockpit.voice.core.MapsSight.NoAccess))
        assertEquals(1, after(dev.kuntal.cockpit.voice.core.MapsSight.Idle()))
    }

    /**
     * The split screen behind Google Maps is still the one she opened: the next trip our map gives up on, asked for over Google Maps, does
     * not bring it forward either. Once the driver chose the screen, by touch or by voice, it comes back as before.
     */
    @Test fun aSecondTripOurMapGivesUpDoesNotCoverGoogleMapsEither() {
        mayComeBack(true)
        h.sight = dev.kuntal.cockpit.voice.core.MapsSight.NoAccess; h.map!!.finds = false
        fun after(place: String): Int {
            started; seen.clear()
            say("navigate to $place"); over()
            assertEquals("control: Google Maps has it", 1 to "split", toGoogle.size to h.shown)
            h.inFront = false; idle(MegEffects.BACK_TO_SPLIT_MS + 1_000)
            return toCockpit.size
        }
        assertEquals("the first", 0, after("nandi hills"))
        assertEquals("the second, over Google Maps", 0, after("skandagiri"))
        assertEquals("the third", 0, after("nandi hills"))
        meg.effects.openedSplit = false                                                // Home, then the split screen by touch
        assertEquals("chosen by touch", 1, after("skandagiri"))
        h.shown = "home"; h.inFront = true
        assertEquals("hers again", 0, after("nandi hills"))
        say("open maps"); over(); h.shown = "split"                         // the shell's screen for "maps"
        assertEquals("chosen by voice", 1, after("skandagiri"))
    }

    // ---- a call while Google Maps may be guiding ----------------------------------------------------------------------------------

    /** The morning's route was handed over and its end never seen; in the evening a call leaves the phone's call screen, with End. */
    @Test fun aRouteHandedOverLongAgoDoesNotPutGoogleMapsOverTheCallScreen() {
        fun mapOverTheCall(sight: dev.kuntal.cockpit.voice.core.MapsSight): Boolean {
            CallDesk.resetForTest()
            host = Host(map = null, shown = "home").also { it.sight = sight }; meg.host = host
            say("navigate to Indiranagar"); over()
            h.inFront = false; mayComeBack(true)
            idle(10 * 60 * 60_000L)
            say("open youtube"); over()
            val before = calls.size
            say("call mom"); over()
            assertEquals("control: it rang", before + 1, calls.size)
            val now = android.os.SystemClock.elapsedRealtime()
            val up = dev.kuntal.cockpit.data.CallPhase.Active
            CallDesk.map.due(now, up, front = false)
            return CallDesk.map.due(now + dev.kuntal.cockpit.data.CallTrack.SETTLE_MS, up, front = false).also { CallDesk.resetForTest() }
        }
        assertFalse("its notification cannot be read", mapOverTheCall(dev.kuntal.cockpit.voice.core.MapsSight.NoAccess))
        assertFalse("nothing guides", mapOverTheCall(dev.kuntal.cockpit.voice.core.MapsSight.Idle()))
        val live = dev.kuntal.cockpit.voice.core.MapsSight.Live(dev.kuntal.cockpit.data.NavGuide("Turn left"))
        assertTrue("control: it guides now", mapOverTheCall(live))
    }

    private class Sighted(val base: Host) : MegHost by base {
        var sight: dev.kuntal.cockpit.voice.core.MapsSight = dev.kuntal.cockpit.voice.core.MapsSight.Idle()
        override val mapsSight get() = sight
    }

    /** Item 5: after arriving (Maps took its notification down), "stop navigation" does not send the driver to end it in Maps. */
    @Test fun mapsGuidesEndsWhenGoogleMapsEnds() {
        val hh = Sighted(h); meg.host = hh
        h.map!!.finds = false
        say("navigate to nandi hills"); over()
        h.map!!.routing = null
        idle(60_000); Thread.sleep(5)
        hh.sight = dev.kuntal.cockpit.voice.core.MapsSight.Idle(System.currentTimeMillis())
        val st = say("stop navigation")
        assertFalse(st, "End navigation in Maps" in st)
    }

    /** Item 5, the control: Maps still guiding (its notification never ended), she still says to end it there. */
    @Test fun mapsStillGuidingIsStillEndedInMaps() {
        val hh = Sighted(h); meg.host = hh
        h.map!!.finds = false
        say("navigate to nandi hills"); over()
        h.map!!.routing = null
        val st = say("stop navigation")
        assertTrue(st, "Maps" in st)
    }

    /** qa-drive round 2, item 20: a tap on Meg during a call did nothing at all. She says why, on the screen only. */
    @Test fun aTapDuringACallSaysWhyOnTheScreen() {
        val m = MegController(app, MegParts(MegTurnTest.FakeEars(), mouth, wake, seeing, online = { true }, inCall = { true })).also { it.host = h }
        m.begin(); idle()
        val ui = m.ui.value
        assertTrue("$ui", ui is MegUi.Speaking && "during a call" in ui.says)
        assertTrue("nothing aloud during the call: ${mouth.said}", mouth.said.isEmpty())
        idle(MegController.NOT_DURING_CALL_MS + 1)
        assertEquals(MegUi.Idle, m.ui.value)
        m.begin(byVoice = true); idle()
        assertEquals("\"Hey Meg\" during a call stays silent and closed", MegUi.Idle, m.ui.value)
    }

    /** qa-drive round 2, item 21: the microphone refused, and the screen offers it. Android's question when the app can still ask. */
    @Test fun microphoneRefusedTheAppAsks() {
        val hh = object : MegHost by h { var asked = 0; override val askMicrophone: (() -> Boolean) = { asked++; true } }
        meg.host = hh
        meg.begin(); idle(); ears.fail(android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS); idle()
        assertEquals(1, hh.asked)
        assertTrue(mouth.said.toString(), mouth.said.last().contains("Tap Allow"))
        assertTrue("nothing else opened: $started", started.isEmpty())
    }

    /** Item 21: Android will not ask again (or no app in front): Cockpit's page in Android's settings opens, and she says where to look. */
    @Test fun microphoneRefusedForGoodOpensTheSettingsPage() {
        meg.begin(); idle(); ears.fail(android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS); idle()
        val i = started.single()
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, i.action)
        assertEquals(app.packageName, i.data?.schemeSpecificPart)
        assertTrue(mouth.said.toString(), mouth.said.last().contains("page I opened"))
    }

    /** Item 7: a call that rang and was hung up within 8 s went through. */
    @Test fun aShortCallIsNotSaidToHaveFailed() {
        var calling = false
        val m = MegController(app, MegParts(MegTurnTest.FakeEars(), mouth, wake, seeing, online = { true }, inCall = { calling })).also { it.host = h }
        m.inject("call mom"); settle { calls.isNotEmpty() }
        idle(1_000); calling = true; idle(3_000); calling = false
        mouth.finish(); idle(MegController.CALL_CHECK_MS)
        assertFalse(mouth.said.toString(), mouth.said.any { "didn't go through" in it })
    }

    /** Item 7, the control: no call at all is still said not to have gone through. */
    @Test fun aCallThatNeverRangIsStillSaid() {
        val m = MegController(app, MegParts(MegTurnTest.FakeEars(), mouth, wake, seeing, online = { true }, inCall = { false })).also { it.host = h }
        m.inject("call mom"); settle { calls.isNotEmpty() }
        mouth.finish(); idle(MegController.CALL_CHECK_MS + 1_000)
        assertTrue(mouth.said.toString(), mouth.said.any { "didn't go through" in it })
    }

    // ---- a request in several parts that ends in a question, and a command given while the map still looks ----

    private fun twoRahuls() { PhoneBook.rows = PhoneBook.rows + PhoneBook.Row(4, "Rahul Verma", "+91 97400 44444", Phone.TYPE_MOBILE) }

    /** The map answers while she asks "Which Rahul?": the answer's own reply is said, not "Looking up Airport" once more. */
    @Test fun aRouteFoundDuringHerQuestionDoesNotHoldTheAnswersReply() {
        twoRahuls(); h.map!!.finds = null
        val q = say("take me to the airport and call rahul")
        assertTrue(q, "2 people called Rahul" in q)
        h.map!!.unanswered!!(true); idle()
        done()
        assertEquals("Calling Rahul Verma, mobile.", answer("the second one"))
        idle(MegController.MAP_WAIT_MS + 1)
        assertFalse("${mouth.said}", mouth.said.any { "ooking up" in it })
        assertFalse("${h.map!!.did}", "abandon" in h.map!!.did)
    }

    /** The song of the first part is looked at behind the question, and does not take the answer's turn over. */
    @Test fun aSongAskedForBeforeAQuestionIsFollowedBehindIt() {
        twoRahuls(); h.takesSearch = true; music(false)
        say("play kesariya and call rahul"); done()
        assertEquals("Calling Rahul Verma, mobile.", answer("the second one"))
        over(); idle(20_000)
        assertTrue("${mouth.said}", mouth.said.any { it.startsWith("Kesariya hasn't started yet.") })
    }

    @Test fun aFirstPartThatFailedIsSaidBeforeTheQuestion() {
        twoRahuls(); h.player = false
        val q = say("pause the music and call rahul")
        assertTrue(q, q.startsWith("Nothing's playing that I can control.") && "2 people called Rahul" in q)
        assertFalse(q, "Paused" in q)
    }

    /** "Play music" beside a route, and nothing plays: that is not the next command's business. */
    @Test fun aPlayThatDidNotTakeDoesNotOpenYouTubeMusicOverTheNextCommand() {
        music(false)
        say("take me home and play music"); over()
        assertEquals("Opening Settings.", say("open settings"))
        idle(6_000)
        assertFalse("${mouth.said}", mouth.said.any { "Nothing started" in it })
        assertTrue("$started", started.none { it.`package` == TaskSpecs.YOUTUBE_MUSIC || it.component?.packageName == TaskSpecs.YOUTUBE_MUSIC })
    }

    @Test fun aPlayBeforeAQuestionNobodyAnsweredIsOverWithIt() {
        twoRahuls(); music(false)
        say("play music and call rahul"); meg.cancel(); idle()
        assertEquals("Opening Settings.", say("open settings"))
        idle(6_000)
        assertFalse("${mouth.said}", mouth.said.any { "Nothing started" in it })
    }

    private fun lookingUp(words: String) { h.map!!.finds = null; meg.begin(); ears.hear(words); settle { h.map!!.unanswered != null } }

    /** Another command while the map still looks: its reply comes at once, and the route is told when it is there. */
    @Test fun aCommandDuringALookUpNeitherWaitsForItNorEndsIt() {
        lookingUp("take me to the airport"); idle(2_000)
        assertEquals("Volume 12.", say("volume 12")); over()
        assertEquals(MegUi.Idle, ui)
        assertFalse("${h.map!!.did}", "abandon" in h.map!!.did)
        h.map!!.unanswered!!(true); idle()
        assertEquals("The route to Airport is ready. Starting navigation.", mouth.said.last())
    }

    @Test fun aRouteFoundDuringTheNextCommandIsToldAfterItsReply() {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(); h.map!!.unanswered!!(true); idle()
        assertEquals("Volume 12.", answer("volume 12"))
        done()
        assertEquals("The route to Airport is ready. Starting navigation.", mouth.said.last())
    }

    @Test fun aListenThatHeardNothingLeavesTheLookUpGoing() {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(byVoice = true); ears.fail(android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle(1_000)
        assertFalse("${h.map!!.did}", "abandon" in h.map!!.did)
    }

    private val airportReady = "The route to Airport is ready. Starting navigation."

    /** Google Maps came up during a chat answer, which ends with the microphone open and nothing said: she still says why. */
    @Test fun aRouteNotFoundDuringAChatIsToldWhenTheChatEndsInSilence() {
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "It was built in 1537."), emptyList()), emptyList()) }
        lookingUp("take me to the airport"); idle(2_000)
        assertEquals("It was built in 1537.", say("how old is this city then"))
        h.map!!.unanswered!!(false); idle()
        assertEquals(1, toGoogle.size)
        done()
        assertTrue("she listens on: $ui", ears.open)
        ears.fail(android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertTrue("${mouth.said}", "Airport" in mouth.said.last() && "Google Maps" in mouth.said.last())
        over()
        assertEquals(MegUi.Idle, ui)
        assertEquals("told once: ${mouth.said}", 1, mouth.said.count { "Google Maps" in it })
        assertEquals("Volume 12.", say("volume 12"))
    }

    @Test fun aRouteFoundWhileSheListensIsToldWhenNothingIsSaid() {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(byVoice = true); h.map!!.unanswered!!(true); idle()
        ears.fail(android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertEquals(airportReady, mouth.said.last())
    }

    /** Her name on the radio, then talk that is not for her: she drops the talk, not the route. */
    @Test fun aRouteFoundWhileSheHearsTalkNotForHerIsTold() = withSettings({ it.copy(megChat = false) }) {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(byVoice = true); h.map!!.unanswered!!(true); idle()
        ears.hear("and then she told him about it"); idle()
        assertEquals(airportReady, mouth.said.last())
    }

    @Test fun aRouteFoundWhileHerLastWordsStillShowIsTold() {
        lookingUp("take me to the airport"); idle(2_000)
        say("volume 12"); done()
        h.map!!.unanswered!!(true); idle(MegController.LINGER_MS + 1)
        assertEquals(airportReady, mouth.said.last())
    }

    /** "The route is ready. Starting navigation." right after she ended it would be false. */
    @Test fun stopNavigationAlsoEndsTheRouteStillToBeTold() {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(); h.map!!.unanswered!!(true); idle()
        assertEquals("Navigation stopped.", answer("stop navigation"))
        over(); idle(1_000)
        assertEquals("Navigation stopped.", mouth.said.last())
    }

    @Test fun stopNavigationBeforeAQuestionAlsoEndsTheRouteStillToBeTold() {
        twoRahuls(); lookingUp("take me to the airport"); idle(2_000)
        meg.begin(); h.map!!.unanswered!!(true); idle()
        answer("stop navigation and call rahul"); done()
        answer("the second one"); over(); idle(1_000)
        assertFalse("${mouth.said}", airportReady in mouth.said)
    }

    @Test fun cancelSaidDuringALookUpEndsIt() {
        lookingUp("take me to the airport"); idle(2_000)
        meg.begin(); ears.hear("cancel"); idle()
        assertTrue("${h.map!!.did}", "abandon" in h.map!!.did)
        h.map!!.unanswered!!(false); idle(1_000)
        assertTrue("cancelled, yet Google Maps opened", toGoogle.isEmpty())
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
    }
}
