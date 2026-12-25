package dev.kuntal.cockpit.monkey

import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.ServiceDates
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/** The service date picker, worked at random: what it shows is what is stored, and never a date it should not offer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ServiceDatePickerTest : DailyBase() {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L

    private fun HomeDriver.steppers(): List<Pair<Float, Float>> {
        val out = mutableListOf<Pair<Float, Float>>()
        fun walk(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Decrease" || it == "Increase" } == true) out += n.boundsInWindow.center.let { it.x to it.y }
            n.children.forEach(::walk)
        }
        fun find(v: android.view.View) { if (v is RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode) else if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i)) }
        find(m.activity.window.decorView)
        return out.distinct().sortedWith(compareBy({ it.second }, { it.first }))
    }

    @Test fun whatThePickerShowsIsWhatIsStored() {
        settings { it.copy(demoData = false) }
        val r = Random(seed)
        val zone = ZoneId.systemDefault()
        val d = drive("Diagnostics")
        d.tapAt(866f, 140f)
        ServiceItems.ALL.forEach { item ->
            val name = ServiceItems.name(item)
            if (!d.has("Under the bonnet")) d.tapAt(866f, 140f)
            d.tap(if (item in ServiceItems.ENGINE) "Under the bonnet" else "Papers and wheels")
            repeat(2) {
                assertTrue("the notice of the last save is gone", d.waitReal(NOTICE_MS) { dev.kuntal.cockpit.DebugHooks.notice == null })      // it lies over a row
                d.tap(name)
                assertTrue("the picker of $name: ${d.texts()}", d.waitFor { d.has("Save") && d.has("Cancel") })
                repeat(r.nextInt(5, 40)) { d.steppers().randomOrNull(r)?.let { (x, y) -> d.m.tapPx(x, y); d.settle(30) } }
                d.settle()
                val shown = LocalDate.parse(d.texts().single { DATE_WORDS.matches(it) }, DATE)
                val range = ServiceDates.range(item, LocalDate.now(zone))
                assertTrue("$name offers $shown, outside $range", shown in range)
                d.tap("Save")
                val rec = CockpitCore.get(app).service.all().single { it.item == item }
                val day = Instant.ofEpochMilli(if (ServiceDates.byExpiry(item)) rec.untilMs!! else rec.doneMs).atZone(zone).toLocalDate()
                assertEquals("$name, seed $seed", shown, day)
                assertTrue("back on the list", d.waitFor { !d.has("Save") })
            }
        }
    }

    private companion object {
        const val NOTICE_MS = 6_000L
        val DATE_WORDS = Regex("\\d{1,2} [A-Z][a-z]+ \\d{4}")
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
    }
}
