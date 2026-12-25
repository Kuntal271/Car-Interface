package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Whole screen-control runs (ADR-0016) over recorded screens: [ScreenLoop] with [FakeHands], a scripted step brain and a scripted
 * driver. What reaches the hands, what she asks and how each run ends.
 */
class ScreenLoopTest {
    private fun f(name: String) = ScreenFixtures.look(name)

    private val chats = f("whatsapp_chats")
    private val chat = f("whatsapp_chat_rahul")
    private val typed = f("whatsapp_chat_rahul_typed")
    private val sent = f("whatsapp_chat_rahul_sent")
    private val ymHome = f("ytmusic_home")
    private val ymSearch = f("ytmusic_search")
    private val ymResults = f("ytmusic_results")
    private val ymPlaying = f("ytmusic_now_playing")
    private val maps = f("maps_navigating")
    private val settings = f("settings_main")
    private val connected = f("settings_connected")
    private val btOff = f("settings_bluetooth_off")
    private val btOn = f("settings_bluetooth_on")
    private val bank = f("bank_home")
    private val login = f("login_password")
    private val secure = f("secure_app")

    private val names = mapOf(
        "WhatsApp" to "com.whatsapp", "YouTube Music" to "com.google.android.apps.youtube.music", "Maps" to "com.google.android.apps.maps",
        "Settings" to "com.android.settings", "Bank" to "com.example.bank", "Shop" to "com.example.shop",
    )
    private val apps: (String) -> String? = { n -> names[n] ?: n.takeIf { it in names.values } }
    private val appName: (String) -> String = { p -> names.entries.firstOrNull { it.value == p }?.key ?: p }

    private fun loop(
        hands: FakeHands,
        brain: StepBrain,
        driver: ScreenDriver = ScriptDriver(),
        prefs: ScreenPrefs = ScreenPrefs(),
        clock: () -> Long = { 0L },
    ) = ScreenLoop(hands, brain, driver, { prefs }, clock, apps, appName)

    @Before
    fun reset() {
        ScreenRuns.show(null)
        ScreenRuns.takeStop()
    }

    // ---- WhatsApp: reply, with the confirmation gate before Send ----

    private fun whatsApp() = FakeHands(chats)
        .tap(chats, "Rahul", chat)
        .type(chat, typed)
        .tap(typed, "Send", sent)

    /** Opens Rahul's chat, types the message, taps Send, and says done once it shows sent. */
    private fun replyBrain() = ScriptBrain { c ->
        when (c.look) {
            chats -> StepChoice.Act(ScreenAct.Tap(chats.id("Rahul")), "Opening Rahul's chat")
            chat -> StepChoice.Act(ScreenAct.Type(chat.field(), "running late"), "Typing the message")
            typed -> StepChoice.Act(ScreenAct.Tap(typed.id("Send")), "Sending")
            sent -> StepChoice.Done("Sent 'running late' to Rahul.")
            else -> StepChoice.GiveUp("unexpected screen")
        }
    }

    @Test
    fun `WhatsApp reply asks once before Send, and on a yes sends and ends done`() {
        val hands = whatsApp()
        var actsWhenAsked = -1
        val driver = ScriptDriver("haan bhej do").apply { onAsk = { actsWhenAsked = hands.acts.size } }
        val end = loop(hands, replyBrain(), driver).run("reply to Rahul saying running late", "WhatsApp")

        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals(listOf("Send 'running late' to Rahul?" to true), driver.questions)
        assertEquals("asked before Send reached the hands", 2, actsWhenAsked)
        assertEquals(3, hands.acts.size)
        assertTrue(hands.acts.last() is ScreenAct.Tap)
        assertEquals(listOf("tapped Rahul", "typed 'running late' in Message", "tapped Send"), end.did)
        assertEquals("WhatsApp", end.app)
        assertNull("the overlay is cleared once the run ends", ScreenRuns.run.value)
    }

    @Test
    fun `WhatsApp reply declined - Send never reaches the hands`() {
        val hands = whatsApp()
        val driver = ScriptDriver("no")
        val end = loop(hands, replyBrain(), driver).run("reply to Rahul saying running late", "WhatsApp")

        assertEquals(ScreenWhy.DECLINED, end.why)
        assertEquals(1, driver.questions.size)
        assertEquals(2, hands.acts.size)
        assertFalse(hands.said.any { it == "tapped Send" })
        assertEquals(typed, hands.screen)
        assertEquals("Send 'running late' to Rahul?", end.detail)
        assertFalse(ScreenTalk.says(end, Lang.En).contains("Done"))
    }

    @Test
    fun `no answer to the confirmation sends nothing`() {
        val hands = whatsApp()
        val end = loop(hands, replyBrain(), ScriptDriver(null)).run("reply to Rahul saying running late", "WhatsApp")
        assertEquals(ScreenWhy.NO_ANSWER, end.why)
        assertFalse(hands.said.contains("tapped Send"))
    }

    @Test
    fun `Hinglish goal gets a Hinglish confirmation`() {
        val hands = whatsApp()
        val driver = ScriptDriver("haan")
        val end = loop(hands, replyBrain(), driver).run("Rahul ko bolo running late", "WhatsApp")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals("Rahul ko 'running late' bhej doon?", driver.questions.single().first)
    }

    @Test
    fun `typing with the send key in a chat is confirmed too`() {
        val hands = FakeHands(chat).on(chat, sent) { a, _ -> a is ScreenAct.Type && a.submit }
        val brain = ScriptBrain { c ->
            if (c.look == chat) StepChoice.Act(ScreenAct.Type(chat.field(), "running late", submit = true)) else StepChoice.Done("sent")
        }
        val driver = ScriptDriver("yes send it")
        val end = loop(hands, brain, driver).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals("Send 'running late' to Rahul?", driver.questions.single().first)
    }

    @Test
    fun `one message is asked about once, even when it is typed with the send key and then Send is tapped`() {
        // Measured live: the model typed with submit and then tapped Send on the screen that still showed the text.
        val hands = FakeHands(chat).on(chat, typed) { a, _ -> a is ScreenAct.Type }.tap(typed, "Send", sent)
        val brain = ScriptBrain { c ->
            when (c.look) {
                chat -> StepChoice.Act(ScreenAct.Type(chat.field(), "running late", submit = true))
                typed -> StepChoice.Act(ScreenAct.Tap(typed.id("Send")))
                else -> StepChoice.Done("sent")
            }
        }
        val driver = ScriptDriver("yes", "yes")
        val end = loop(hands, brain, driver).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals(listOf("Send 'running late' to Rahul?" to true), driver.questions)
        assertEquals(2, hands.acts.size)
    }

    @Test
    fun `launch opens WhatsApp first when another app is in front`() {
        val hands = whatsApp().launch("com.whatsapp", chats).also { it.screen = settings }
        val end = loop(hands, replyBrain(), ScriptDriver("yes")).run("reply to Rahul saying running late", "WhatsApp")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals(ScreenAct.Launch("com.whatsapp"), hands.acts.first())
        assertEquals("opened WhatsApp", end.did.first())
    }

    // ---- YouTube Music: nothing final ----

    @Test
    fun `YouTube Music search and play ends done with no confirmation`() {
        val hands = FakeHands(ymHome)
            .tap(ymHome, "Search", ymSearch)
            .on(ymSearch, ymResults) { a, _ -> a is ScreenAct.Type && a.submit && a.text == "tum hi ho" }
            .tap(ymResults, "Tum Hi Ho, Song, Arijit Singh, Aashiqui 2, 4:22", ymPlaying)
        val brain = ScriptBrain { c ->
            when (c.look) {
                ymHome -> StepChoice.Act(ScreenAct.Tap(ymHome.id("Search")))
                ymSearch -> StepChoice.Act(ScreenAct.Type(ymSearch.field(), "tum hi ho", submit = true))
                ymResults -> StepChoice.Act(ScreenAct.Tap(ymResults.id("Tum Hi Ho, Song, Arijit Singh, Aashiqui 2, 4:22")))
                ymPlaying -> StepChoice.Done("Playing Tum Hi Ho by Arijit Singh.")
                else -> StepChoice.GiveUp("?")
            }
        }
        val driver = ScriptDriver()
        val end = loop(hands, brain, driver).run("play tum hi ho on YouTube Music", "YouTube Music")
        assertEquals(ScreenWhy.DONE, end.why)
        assertTrue(driver.questions.isEmpty())
        assertEquals(3, hands.acts.size)
        assertEquals(ymPlaying, hands.screen)
        assertEquals(4, end.steps)
    }

    // ---- Google Maps: a question, read with a picture ----

    @Test
    fun `Maps time left is answered from the screen with a picture and no act`() {
        val hands = FakeHands(maps)
        val brain = ScriptBrain { c ->
            assertTrue(ScreenText.render(c.look).contains("18 min"))
            StepChoice.Done("18 minutes left, arriving at 6:42 PM.")
        }
        val end = loop(hands, brain).run("how much time is left")
        assertEquals(ScreenWhy.ANSWERED, end.why)
        assertTrue(hands.acts.isEmpty())
        assertTrue(ScreenText.wantsPicture(maps))
        assertEquals(1, hands.pictures)
        assertNotNull(brain.calls.single().picture)
        assertEquals("18 minutes left, arriving at 6:42 PM.", ScreenTalk.says(end, Lang.En))
    }

    // ---- Settings: Bluetooth on ----

    @Test
    fun `Settings Bluetooth on - tap the switch, the screen shows on, done`() {
        val hands = FakeHands(settings)
            .tap(settings, "Connected devices", connected)
            .tap(connected, "Connection preferences", btOff)
            .on(btOff, btOn) { a, l -> a is ScreenAct.Tap && l.item(a.id)?.kind == ItemKind.SWITCH }
        val brain = ScriptBrain { c ->
            when (c.look) {
                settings -> StepChoice.Act(ScreenAct.Tap(settings.id("Connected devices")))
                connected -> StepChoice.Act(ScreenAct.Tap(connected.id("Connection preferences")))
                btOff -> StepChoice.Act(ScreenAct.Tap(btOff.id("Use Bluetooth", ItemKind.SWITCH)))
                btOn -> StepChoice.Done("Bluetooth is on.")
                else -> StepChoice.GiveUp("?")
            }
        }
        val driver = ScriptDriver()
        val end = loop(hands, brain, driver).run("turn on bluetooth", "Settings")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals(btOn, hands.screen)
        assertTrue(driver.questions.isEmpty())
        assertEquals("tapped Use Bluetooth", end.did.last())
    }

    // ---- Blocked apps ----

    @Test
    fun `a blocked app in front ends BLOCKED with nothing acted and the brain never asked`() {
        val hands = FakeHands(bank)
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Tap(bank.id("Send money"))) }
        val end = loop(hands, brain, prefs = ScreenPrefs(blocked = setOf("com.example.bank"))).run("check my balance")
        assertEquals(ScreenWhy.BLOCKED, end.why)
        assertTrue(hands.acts.isEmpty())
        assertTrue("the blocked screen never goes to the model", brain.calls.isEmpty())
        assertEquals(0, hands.pictures)
    }

    @Test
    fun `the brain launching a blocked app ends BLOCKED and the launch never reaches the hands`() {
        val hands = FakeHands(settings).launch("com.example.bank", bank)
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Launch("Bank")) }
        val end = loop(hands, brain, prefs = ScreenPrefs(blocked = setOf("com.example.bank"))).run("pay the electricity bill")
        assertEquals(ScreenWhy.BLOCKED, end.why)
        assertEquals("Bank", end.app)
        assertTrue(hands.acts.isEmpty())
        assertEquals(settings, hands.screen)
    }

    @Test
    fun `a run in a blocked app ends BLOCKED before any launch`() {
        val hands = FakeHands(settings).launch("com.example.bank", bank)
        val brain = ScriptBrain { StepChoice.Done("?") }
        val end = loop(hands, brain, prefs = ScreenPrefs(blocked = setOf("com.example.bank"))).run("pay the electricity bill", "Bank")
        assertEquals(ScreenWhy.BLOCKED, end.why)
        assertTrue(hands.acts.isEmpty())
        assertTrue(brain.calls.isEmpty())
        assertTrue(ScreenTalk.says(end, Lang.En).contains("Bank"))
    }

    @Test
    fun `hands refusing a blocked app ends BLOCKED`() {
        val hands = FakeHands(settings).apply { fails += ActFail.BLOCKED_APP }
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Tap(settings.id("Apps"))) }
        assertEquals(ScreenWhy.BLOCKED, loop(hands, brain).run("open apps").why)
    }

    // ---- Password fields ----

    @Test
    fun `typing into a password field ends PASSWORD with nothing typed`() {
        val hands = FakeHands(login)
        val pw = login.items.single { it.hidden }.id
        val brain = ScriptBrain { c ->
            assertFalse(ScreenText.render(c.look).contains("hunter"))
            StepChoice.Act(ScreenAct.Type(pw, "hunter2", submit = true))
        }
        val end = loop(hands, brain).run("sign in to Shop")
        assertEquals(ScreenWhy.PASSWORD, end.why)
        assertTrue(hands.acts.isEmpty())
        assertFalse(end.did.any { it.contains("hunter2") })
    }

    @Test
    fun `hands refusing a hidden item ends PASSWORD`() {
        val hands = FakeHands(login).apply { fails += ActFail.HIDDEN_ITEM }
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Tap(login.items.single { it.hidden }.id)) }
        assertEquals(ScreenWhy.PASSWORD, loop(hands, brain).run("sign in to Shop").why)
    }

    // ---- Secure apps ----

    @Test
    fun `a secure app is never pictured, and asking for a picture is noted, not fatal`() {
        val hands = FakeHands(secure)
        val brain = ScriptBrain { c ->
            if (c.notes.isEmpty()) StepChoice.Picture else StepChoice.GiveUp("Cannot see the player.")
        }
        val end = loop(hands, brain).run("skip the intro")
        assertEquals(0, hands.pictures)
        assertEquals(2, brain.calls.size)
        assertTrue(brain.calls.all { it.picture == null })
        assertTrue(brain.calls[1].notes.single().what.contains("No picture"))
        assertEquals(ScreenWhy.GAVE_UP, end.why)
        assertFalse(ScreenText.wantsPicture(secure))
    }

    @Test
    fun `asking for a picture on a normal app sends one with the next look`() {
        val hands = FakeHands(settings)
        val brain = ScriptBrain { c -> if (c.picture == null) StepChoice.Picture else StepChoice.Done("Settings is open.") }
        val end = loop(hands, brain).run("what is on the screen")
        assertEquals(ScreenWhy.ANSWERED, end.why)
        assertEquals(1, hands.pictures)
        assertNull(brain.calls[0].picture)
        assertNotNull(brain.calls[1].picture)
    }

    // ---- The driver touches the screen ----

    @Test
    fun `the driver touching the screen mid-run ends TOUCHED with what was done before`() {
        val hands = whatsApp().apply { touchAfterActs = 2 }
        val end = loop(hands, replyBrain(), ScriptDriver("yes")).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.TOUCHED, end.why)
        assertEquals(listOf("tapped Rahul", "typed 'running late' in Message"), end.did)
        assertEquals(2, hands.acts.size)
        assertTrue(ScreenTalk.says(end, Lang.En).contains("typed 'running late' in Message"))
    }

    // ---- Stop ----

    @Test
    fun `stop asked while the brain thinks ends STOPPED before anything final`() {
        val hands = whatsApp()
        val brain = ScriptBrain { c ->
            if (c.look == chat) ScreenRuns.stop()
            replyBrain().next(c.goal, c.look, c.picture, c.notes)
        }
        val end = loop(hands, brain, ScriptDriver("yes")).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.STOPPED, end.why)
        assertFalse(hands.said.contains("tapped Send"))
        assertFalse("the stop was taken", ScreenRuns.takeStop())
        // The act chosen during the step in which stop was asked is never carried out.
        assertEquals(listOf("tapped Rahul"), end.did)
        assertEquals(1, hands.acts.size)
    }

    @Test
    fun `stop said as the answer to a confirmation ends STOPPED, nothing sent`() {
        for (answer in listOf("stop", "ruko", "bas", "Meg stop", "Meg, stop!", "bas karo")) {
            reset()
            val hands = whatsApp()
            val end = loop(hands, replyBrain(), ScriptDriver(answer)).run("reply to Rahul saying running late")
            assertEquals(answer, ScreenWhy.STOPPED, end.why)
            assertFalse(answer, hands.said.contains("tapped Send"))
        }
    }

    @Test
    fun `the stop button pressed while she asks ends STOPPED even on a yes`() {
        val hands = whatsApp()
        val driver = ScriptDriver("yes").apply { onAsk = { ScreenRuns.stop() } }
        val end = loop(hands, replyBrain(), driver).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.STOPPED, end.why)
        assertFalse(hands.said.contains("tapped Send"))
    }

    @Test
    fun `stop said to her own question ends STOPPED`() {
        val hands = FakeHands(chats)
        val brain = ScriptBrain { StepChoice.Ask("Which Rahul, Rahul Sharma or Rahul K?") }
        val driver = ScriptDriver("ruko")
        val end = loop(hands, brain, driver).run("call Rahul")
        assertEquals(ScreenWhy.STOPPED, end.why)
        assertEquals(false, driver.questions.single().second)
    }

    // ---- Caps and stuck ----

    @Test
    fun `a brain that keeps scrolling on changing screens stops at the step cap`() {
        var page = 0
        val hands = FakeHands(chats).onEach(null, { s ->
            page++
            s.copy(items = s.items.map { if (it.id == 10) it.copy(label = "message $page") else it })
        }) { a, _ -> a is ScreenAct.Scroll }
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN), "Scrolling") }
        val end = loop(hands, brain).run("find the chat with Neha")
        assertEquals(ScreenWhy.STEP_CAP, end.why)
        assertEquals(ScreenLoop.MAX_STEPS, end.steps)
        assertEquals(ScreenLoop.MAX_STEPS, brain.calls.size)
        assertEquals(ScreenLoop.MAX_STEPS, hands.acts.size)
        assertTrue(ScreenTalk.happened(end).contains("after 25 steps"))
    }

    @Test
    fun `taps that change nothing end STUCK after the same screen three times`() {
        val hands = FakeHands(chats)
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Tap(chats.id("New chat"))) }
        val end = loop(hands, brain).run("start a new chat")
        assertEquals(ScreenWhy.STUCK, end.why)
        assertEquals(2, hands.acts.size)
        assertEquals(2, brain.calls.size)
    }

    @Test
    fun `a time cap with an injected clock`() {
        var now = 1_000_000L
        val hands = FakeHands(chats).onEach(null, { s -> s.copy(items = s.items.dropLast(1)) }) { a, _ -> a is ScreenAct.Scroll }
        val brain = ScriptBrain {
            now += 70_000L
            StepChoice.Act(ScreenAct.Scroll(null, ScreenAct.Dir.DOWN))
        }
        val end = loop(hands, brain, clock = { now }).run("find the chat with Neha")
        assertEquals(ScreenWhy.TIME_CAP, end.why)
        assertEquals(3, end.steps)
    }

    // ---- False "done" ----

    @Test
    fun `done while the switch still shows off is doubted, and said again ends NOT_DONE`() {
        val hands = FakeHands(settings).tap(settings, "Connected devices", connected).tap(connected, "Connection preferences", btOff)
        val brain = ScriptBrain { c ->
            when (c.look) {
                settings -> StepChoice.Act(ScreenAct.Tap(settings.id("Connected devices")))
                connected -> StepChoice.Act(ScreenAct.Tap(connected.id("Connection preferences")))
                else -> StepChoice.Done("Bluetooth is now on.")
            }
        }
        val end = loop(hands, brain).run("turn on bluetooth")
        assertEquals(ScreenWhy.NOT_DONE, end.why)
        assertEquals(4, brain.calls.size)
        assertTrue(brain.calls[3].notes.last().what.contains("Use Bluetooth still shows off"))
        assertEquals("Use Bluetooth still shows off.", end.detail)

        val happened = ScreenTalk.happened(end)
        val says = ScreenTalk.says(end, Lang.En)
        for (line in listOf(happened, says, ScreenTalk.says(end, Lang.Hinglish))) {
            for (claim in listOf("Done on", "Done in", "done.", "task is finished", "is now on", "ho gaya")) {
                assertFalse("\"$claim\" in: $line", line.contains(claim))
            }
        }
        assertTrue(happened.contains("NOT done"))
        assertTrue(says.contains("still shows off"))
    }

    @Test
    fun `done with no act for an action goal is doubted`() {
        val hands = FakeHands(btOff)
        val brain = ScriptBrain { StepChoice.Done("Turned Bluetooth on.") }
        val end = loop(hands, brain).run("turn on bluetooth")
        assertEquals(2, brain.calls.size)
        assertTrue(brain.calls[1].notes.single().what.startsWith("You said done"))
        assertEquals(ScreenWhy.NOT_DONE, end.why)
        assertEquals("Nothing has been done on the screen yet.", end.detail)
    }

    @Test
    fun `done while the typed message still sits in the box is doubted`() {
        val hands = FakeHands(chat).type(chat, typed)
        val brain = ScriptBrain { c ->
            if (c.look == chat) StepChoice.Act(ScreenAct.Type(chat.field(), "running late")) else StepChoice.Done("Sent.")
        }
        val end = loop(hands, brain).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.NOT_DONE, end.why)
        assertTrue(end.detail!!.contains("still in the box"))
    }

    // ---- Model, switches and parking ----

    @Test
    fun `the model out of reach ends UNREACHABLE and she says she cannot work the screen now`() {
        val end = loop(FakeHands(chats), ScriptBrain { null }).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.UNREACHABLE, end.why)
        assertTrue(ScreenTalk.says(end, Lang.En).contains("can't work the screen right now"))
        assertTrue(ScreenTalk.says(end, Lang.Hinglish).contains("screen nahi chala sakti"))
        val noKey = ScreenTalk.says(ScreenEnd(ScreenWhy.NO_KEY, "x"), Lang.En)
        assertTrue(noKey.contains("chat key"))
        assertTrue(ScreenTalk.happened(ScreenEnd(ScreenWhy.NO_KEY, "x")).contains("Nothing was done"))
    }

    /** The driver heard nothing of the message already sent, and asked for it again. */
    @Test
    fun `a run broken off after a send says the message went`() {
        fun ended(speed: () -> Double, last: StepChoice?): ScreenEnd {
            val hands = whatsApp().on(sent, chats) { a, _ -> a == ScreenAct.Back }
            val yes = ScriptDriver("yes")
            val driver = object : ScreenDriver by yes { override fun speedKmh() = if (hands.acts.size >= 4) speed() else 0.0 }
            val brain = ScriptBrain { c ->
                when {
                    hands.acts.size >= 4 -> last
                    c.look == sent -> StepChoice.Act(ScreenAct.Back)
                    else -> replyBrain().next(c.goal, c.look, c.picture, c.notes)
                }
            }
            return loop(hands, brain, driver, ScreenPrefs(whileMoving = false)).run("reply to Rahul saying running late, then open Mom's chat")
        }
        val lost = ended({ 0.0 }, null)
        val moving = ended({ 40.0 }, null)
        assertEquals(listOf(ScreenWhy.UNREACHABLE, ScreenWhy.MOVING), listOf(lost.why, moving.why))
        val others = listOf(ScreenWhy.OFF, ScreenWhy.NO_SPEED, ScreenWhy.BLOCKED).map { moving.copy(why = it) }
        for (e in listOf(lost, moving) + others) {
            assertEquals("went back", e.did.last())
            for (line in listOf(ScreenTalk.happened(e), ScreenTalk.says(e, Lang.En), ScreenTalk.says(e, Lang.Hinglish))) assertTrue("${e.why}: $line", "tapped Send" in line)
            assertFalse("Nothing was done" in ScreenTalk.happened(e))
        }
        assertTrue("Nothing was done" in ScreenTalk.happened(ScreenEnd(ScreenWhy.MOVING, "x")))
    }

    @Test
    fun `parked only and moving ends MOVING before any look`() {
        val hands = FakeHands(chats)
        val brain = ScriptBrain { StepChoice.Done("x") }
        val end = loop(hands, brain, ScriptDriver(speed = 30.0), ScreenPrefs(whileMoving = false)).run("what is on the screen")
        assertEquals(ScreenWhy.MOVING, end.why)
        assertEquals(0, hands.looks)
        assertTrue(brain.calls.isEmpty())
    }

    @Test
    fun `parked only at a crawl still runs`() {
        val hands = FakeHands(chats)
        val end = loop(hands, ScriptBrain { StepChoice.Done("Your chats.") }, ScriptDriver(speed = 3.0), ScreenPrefs(whileMoving = false))
            .run("what is on the screen")
        assertEquals(ScreenWhy.ANSWERED, end.why)
    }

    @Test
    fun `moving is allowed by default`() {
        val end = loop(FakeHands(chats), ScriptBrain { StepChoice.Done("Your chats.") }, ScriptDriver(speed = 80.0))
            .run("what is on the screen")
        assertEquals(ScreenWhy.ANSWERED, end.why)
    }

    @Test
    fun `hands not ready or screen control off in settings ends OFF`() {
        val brain = ScriptBrain { StepChoice.Done("x") }
        val notReady = FakeHands(chats).apply { ready = false }
        assertEquals(ScreenWhy.OFF, loop(notReady, brain).run("what is on the screen").why)
        val off = FakeHands(chats)
        assertEquals(ScreenWhy.OFF, loop(off, brain, prefs = ScreenPrefs(on = false)).run("what is on the screen").why)
        assertEquals(0, off.looks)
        assertTrue(brain.calls.isEmpty())
    }

    @Test
    fun `hands reporting OFF mid-run ends OFF`() {
        val hands = FakeHands(chats).apply { fails += ActFail.OFF }
        val brain = ScriptBrain { StepChoice.Act(ScreenAct.Tap(chats.id("Rahul"))) }
        assertEquals(ScreenWhy.OFF, loop(hands, brain).run("open Rahul's chat").why)
    }

    @Test
    fun `an act the app refused is told to the brain and the run goes on`() {
        val hands = whatsApp().apply { fails += ActFail.REFUSED }
        val brain = replyBrain()
        val end = loop(hands, brain, ScriptDriver("yes")).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.DONE, end.why)
        assertEquals("tapped Rahul: failed, the app did not take it.", brain.calls[1].notes.single().what)
        assertEquals(listOf("tapped Rahul", "typed 'running late' in Message", "tapped Send"), end.did)
    }

    @Test
    fun `an id not on the screen is told to the brain`() {
        val hands = FakeHands(chats).tap(chats, "Rahul", chat)
        val brain = ScriptBrain { c ->
            if (c.notes.isEmpty()) StepChoice.Act(ScreenAct.Tap(999)) else StepChoice.GiveUp(c.notes.last().what)
        }
        val end = loop(hands, brain).run("open Rahul's chat")
        assertEquals(ScreenWhy.GAVE_UP, end.why)
        assertEquals("There is no item [999] on this screen.", end.detail)
        assertTrue(hands.acts.isEmpty())
    }

    @Test
    fun `look giving null mid-run ends the run`() {
        val hands = FakeHands(chats).apply { lookNull = true }
        val end = loop(hands, ScriptBrain { StepChoice.Done("x") }).run("what is on the screen")
        assertNotEquals(ScreenWhy.DONE, end.why)
        assertNotEquals(ScreenWhy.ANSWERED, end.why)
    }

    // ---- The overlay ----

    @Test
    fun `the overlay shows the run during a step, asks while confirming, and is cleared after`() {
        val hands = whatsApp()
        val seen = ArrayList<ScreenRun?>()
        val brain = ScriptBrain { c ->
            seen += ScreenRuns.run.value
            replyBrain().next(c.goal, c.look, c.picture, c.notes)
        }
        var asking: ScreenRun? = null
        val driver = ScriptDriver("yes").apply { onAsk = { asking = ScreenRuns.run.value } }
        val end = loop(hands, brain, driver).run("reply to Rahul saying running late")
        assertEquals(ScreenWhy.DONE, end.why)
        assertTrue(seen.all { it != null && !it.asking && it.app == "WhatsApp" })
        assertEquals(listOf(1, 2, 3, 4), seen.map { it!!.step })
        assertEquals(ScreenLoop.MAX_STEPS, seen[0]!!.maxSteps)
        val a = asking!!
        assertTrue(a.asking)
        assertEquals(typed.items.first { it.label == "Send" }.box, a.target)
        assertNull(ScreenRuns.run.value)
    }

    @Test
    fun `the overlay is cleared even when the brain throws`() {
        val brain = ScriptBrain { error("model blew up") }
        try { loop(FakeHands(chats), brain).run("x") } catch (_: IllegalStateException) { /* expected */ }
        assertNull(ScreenRuns.run.value)
    }
}
