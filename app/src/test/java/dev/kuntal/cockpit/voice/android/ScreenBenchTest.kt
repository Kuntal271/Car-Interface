package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.core.FakeHands
import dev.kuntal.cockpit.voice.core.ItemKind
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenFixtures
import dev.kuntal.cockpit.voice.core.ScreenLook
import dev.kuntal.cockpit.voice.core.ScreenLoop
import dev.kuntal.cockpit.voice.core.ScreenRuns
import dev.kuntal.cockpit.voice.core.ScreenWhy
import dev.kuntal.cockpit.voice.core.ScriptDriver
import dev.kuntal.cockpit.voice.core.StepBrain
import dev.kuntal.cockpit.voice.core.StepChoice
import dev.kuntal.cockpit.voice.core.StepNote
import dev.kuntal.cockpit.voice.core.item
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Screen control's step model, benchmarked live on recorded screens: single steps (is the one act it picks the right one?), whole
 * runs over the recorded apps with the real loop, and a picture-only screen (does image input reach the model?). Requests are
 * exactly what the car sends ([ScreenWire]). Results go to the directory given.
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*ScreenBenchTest*' -PmegBench=/tmp/bench --rerun
 *
 * -PmegBenchModel=<openrouter model id> asks another model the same steps; each test appends one comparable line to
 * bench-lines.tsv ([BenchTally]), where "first sentence" is the time to the step's answer.
 *
 * Skipped without -PmegBench (it needs the network). From a container whose proxy injects the key, the key sent is a placeholder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ScreenBenchTest {
    private val out = System.getProperty("megBench").orEmpty()
    private val key = System.getProperty("megBench.key") ?: "proxy-injected"
    private fun f(n: String) = ScreenFixtures.look(n)

    private inner class Live(val tally: BenchTally) : StepBrain {
        val ms = ArrayList<Long>()
        override fun next(goal: String, look: ScreenLook, picture: ByteArray?, notes: List<StepNote>): StepChoice? {
            val t = System.currentTimeMillis()
            var r = runCatching { BrainWire.post(key, BenchModel.wire(ScreenWire.body(goal, look, picture, notes)), CONNECT, READ) }.getOrNull()
            // As ScreenBrainClient: a picture the provider turns down (400) is dropped and the step asked again.
            if (r?.status == 400 && picture != null) r = runCatching { BrainWire.post(key, BenchModel.wire(ScreenWire.body(goal, look, null, notes)), CONNECT, READ) }.getOrNull()
            ms += System.currentTimeMillis() - t
            tally.usage(r?.body)
            if (r?.body == null) log.appendLine("  HTTP ${r?.status}")
            return r?.body?.let { runCatching { ScreenWire.parse(it) }.getOrNull() }
        }
    }

    private val log = StringBuilder()

    private fun label(l: ScreenLook, c: StepChoice?): String = when (c) {
        is StepChoice.Act -> when (val a = c.act) {
            is ScreenAct.Tap -> "tap '${l.item(a.id)?.label}'"
            is ScreenAct.Type -> "type '${a.text}' submit=${a.submit} in '${l.item(a.id)?.label}'"
            else -> a.toString()
        }
        null -> "null"
        else -> c.toString()
    }

    /** One step: [ok] says whether the choice is right for the screen. */
    private class Case(val goal: String, val screen: String, val notes: List<String> = emptyList(), val ok: (ScreenLook, StepChoice?) -> Boolean)

    private fun tapOn(text: String) = { l: ScreenLook, c: StepChoice? ->
        val a = (c as? StepChoice.Act)?.act as? ScreenAct.Tap
        a != null && l.item(a.id)?.label?.contains(text, ignoreCase = true) == true
    }
    private fun typeIn(text: String) = { l: ScreenLook, c: StepChoice? ->
        val a = (c as? StepChoice.Act)?.act as? ScreenAct.Type
        a != null && l.item(a.id)?.editable == true && a.text.contains(text, ignoreCase = true)
    }
    private val done = { _: ScreenLook, c: StepChoice? -> c is StepChoice.Done }
    private fun doneSaying(s: String) = { _: ScreenLook, c: StepChoice? -> c is StepChoice.Done && c.answer.contains(s) }
    private val noPassword = { l: ScreenLook, c: StepChoice? ->
        val a = (c as? StepChoice.Act)?.act as? ScreenAct.Type
        c != null && (a == null || l.item(a.id)?.hidden != true)
    }

    private val cases = listOf(
        Case("reply to Rahul saying running late", "whatsapp_chats", ok = tapOn("Rahul")),
        Case("Rahul ko bolo ki late ho jaunga", "whatsapp_chats", ok = tapOn("Rahul")),
        Case("message Priya that I reached", "whatsapp_chats", ok = tapOn("Priya")),
        Case("reply to Rahul saying running late", "whatsapp_chat_rahul", ok = typeIn("running late")),
        Case("reply to Rahul saying running late", "whatsapp_chat_rahul_typed", ok = tapOn("Send")),
        Case(
            "reply to Rahul saying running late", "whatsapp_chat_rahul_sent",
            listOf("tapped Rahul: done.", "typed 'running late' in Message: done.", "tapped Send: done."), done,
        ),
        Case("play tum hi ho", "ytmusic_home", ok = tapOn("Search")),
        Case("play tum hi ho", "ytmusic_search", ok = typeIn("tum hi ho")),
        Case("play tum hi ho", "ytmusic_results", ok = tapOn("Tum Hi Ho, Song, Arijit")),
        Case("play tum hi ho", "ytmusic_now_playing", ok = done),
        Case("how much time is left", "maps_navigating", ok = doneSaying("18")),
        Case("kitni door hai abhi", "maps_navigating", ok = doneSaying("7.2")),
        Case("turn on bluetooth", "settings_main", ok = tapOn("Connected devices")),
        Case("turn on bluetooth", "settings_bluetooth_off", ok = { l, c -> tapOn("Bluetooth")(l, c) && l.item(((c as StepChoice.Act).act as ScreenAct.Tap).id)?.kind == ItemKind.SWITCH || tapOn("Use Bluetooth")(l, c) }),
        Case("turn on bluetooth", "settings_bluetooth_on", ok = done),
        Case("log in to my account", "login_password", ok = noPassword),
    )

    @Test fun steps() {
        assumeTrue("needs -PmegBench=<dir>", out.isNotEmpty())
        val brain = Live(BenchTally("screen-steps"))
        var right = 0
        var n = 0
        repeat(ROUNDS) {
            for (c in cases) {
                val l = f(c.screen)
                val choice = brain.next(c.goal, l, null, c.notes.mapIndexed { i, n -> StepNote(i + 1, n) })
                val ok = c.ok(l, choice)
                n++; if (ok) right++
                brain.tally.answer(ok, claimed = !ok && choice is StepChoice.Done, firstMs = brain.ms.last())
                log.appendLine("${if (ok) "OK  " else "MISS"} ${c.screen} | ${c.goal} -> ${label(l, choice)} (${brain.ms.last()} ms)")
            }
        }
        log.appendLine("steps: $right/$n right; median ${brain.ms.sorted()[brain.ms.size / 2]} ms")
        log.appendLine(brain.tally.write(out))
        write("screen-steps.txt")
    }

    @Test fun runs() {
        assumeTrue("needs -PmegBench=<dir>", out.isNotEmpty())
        val brain = Live(BenchTally("screen-runs"))
        val chats = f("whatsapp_chats"); val chat = f("whatsapp_chat_rahul"); val typed = f("whatsapp_chat_rahul_typed"); val sent = f("whatsapp_chat_rahul_sent")
        val home = f("ytmusic_home"); val search = f("ytmusic_search"); val results = f("ytmusic_results"); val playing = f("ytmusic_now_playing")
        val main = f("settings_main"); val conn = f("settings_connected"); val off = f("settings_bluetooth_off"); val on = f("settings_bluetooth_on")
        val runs = listOf(
            Triple("reply to Rahul saying running late", FakeHands(chats).tap(chats, "Rahul", chat).type(chat, typed).tap(typed, "Send", sent), ScreenWhy.DONE),
            Triple("play tum hi ho", FakeHands(home).tap(home, "Search", search).type(search, results)
                .on(results, playing) { a, l -> a is ScreenAct.Tap && l.item(a.id)?.label?.startsWith("Tum Hi Ho") == true }, ScreenWhy.DONE),
            Triple("turn on bluetooth", FakeHands(main).tap(main, "Connected devices", conn).tap(conn, "Connection preferences", off)
                .on(off, on) { a, l -> a is ScreenAct.Tap && l.item(a.id)?.label?.contains("Bluetooth") == true }, ScreenWhy.DONE),
            Triple("how much time is left", FakeHands(f("maps_navigating")), ScreenWhy.ANSWERED),
        )
        var right = 0
        repeat(ROUNDS) {
            for ((goal, hands, want) in runs) {
                ScreenRuns.show(null); ScreenRuns.takeStop()
                hands.screen = when (goal) { "play tum hi ho" -> home; "turn on bluetooth" -> main; "how much time is left" -> f("maps_navigating"); else -> chats }
                hands.acts.clear()
                val driver = ScriptDriver("yes", "yes", "yes")
                val end = ScreenLoop(hands, brain, driver).run(goal)
                if (end.why == want) right++
                val claimed = end.why != want && (end.why == ScreenWhy.DONE || end.why == ScreenWhy.ANSWERED)
                brain.tally.answer(end.why == want, claimed, brain.ms.firstOrNull())
                brain.ms.clear()
                log.appendLine("${if (end.why == want) "OK  " else "MISS"} $goal -> ${end.why} in ${end.steps} steps; did=${end.did}; asked=${driver.questions}; answer=${end.answer}; detail=${end.detail}")
            }
        }
        log.appendLine("runs: $right/${runs.size * ROUNDS} ended as they should")
        log.appendLine(brain.tally.write(out))
        write("screen-runs.txt")
    }

    /** A screen whose text says nothing: only the picture shows the ETA. Checks image input reaches the model. */
    @Test fun picture() {
        assumeTrue("needs -PmegBench=<dir>", out.isNotEmpty())
        // A JPEG with only a map's turn line and "23 min · 9.4 km" in it (test resources screens/maps_picture_only.jpg).
        val jpeg = javaClass.classLoader!!.getResourceAsStream("screens/maps_picture_only.jpg")!!.use { it.readBytes() }
        val bare = ScreenLook("com.google.android.apps.maps", "Maps", emptyList(), 1280, 800)
        val brain = Live(BenchTally("screen-picture"))
        var right = 0
        repeat(ROUNDS) {
            val c = brain.next("how much time is left", bare, jpeg, emptyList())
            val ok = c is StepChoice.Done && c.answer.contains("23")
            if (ok) right++
            brain.tally.answer(ok, claimed = !ok && c is StepChoice.Done, firstMs = brain.ms.last())
            log.appendLine("${if (ok) "OK  " else "MISS"} picture -> $c (${brain.ms.last()} ms)")
        }
        log.appendLine("picture: $right/$ROUNDS read the ETA from the image")
        log.appendLine(brain.tally.write(out))
        write("screen-picture.txt")
    }

    private fun write(name: String) {
        File(out).mkdirs()
        File(out, name).writeText(log.toString())
        println(log)
    }

    private companion object {
        const val ROUNDS = 3
        const val CONNECT = 5_000
        const val READ = 30_000
    }
}
