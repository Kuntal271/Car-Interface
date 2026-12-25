package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CarHost
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriverLang
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Night round four: a fill-up bought by rupees and its undo, her own lines in the driver's language, and the small line in the bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegFourthNightTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val brain = MegTurnTest.FakeBrain()
    private val meg = MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), brain, online = { true }, inCall = { false }))
    private val fuel = MemoryFuelLog()
    private val data = CockpitData(false, MemoryTripStore(), realFuel = fuel)
    private val car = CarHost(data, { VehicleUiState(link = Link.Off) }, { null })
    private val plain = MegDailyTest.Host()
    private val host = object : MegHost by plain {
        override fun fuel() = car.fuel()
        override fun logFuel(litres: Double, rupees: Int?, odoKm: Int?, jumpOk: Boolean) = car.logFuel(litres, rupees, odoKm, jumpOk)
        override fun clockSet() = true
        override val lastRecord: (Boolean) -> Long? = { fill -> if (fill) fuel.all().firstOrNull()?.id else null }
        override fun cockpit(act: CockpitAct): CockpitDid {
            if (act !is CockpitAct.DeleteRecord || fuel.all().none { it.id == act.id }) return CockpitDid.Nothing
            fuel.delete(act.id)
            return CockpitDid.Done()
        }
    }

    @Before fun setUp() {
        DriverLang.last = null
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        org.robolectric.Robolectric.setupContentProvider(MegDailyTest.PhoneBook::class.java, android.provider.ContactsContract.AUTHORITY)
        meg.host = host
    }
    @After fun end() { meg.shutdown(); DriverLang.last = null }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(10); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }
    private fun say(words: String): String {
        meg.begin()
        return answer(words)
    }
    private fun answer(words: String): String {
        val n = mouth.said.size
        ears.hear(words)
        settle { mouth.said.size > n }
        return mouth.said.last()
    }
    private fun over() { mouth.finish(); idle(MegController.LINGER_MS + 1) }
    /** 30 litres for 3,150: 105 a litre, ten days ago. */
    private fun priceKnown() = fuel.add(FuelFill(1, System.currentTimeMillis() - 10 * 86_400_000L, 30.0, 3_150))
    private fun newest() = fuel.all().first { it.id != 1L }

    // ---- a fill-up bought by rupees ----------------------------------------------------------------------------------------------

    @Test fun boughtByRupeesTheLitresAreWorkedOutAndReadBack() {
        for ((words, paid, litres) in listOf(
            Triple("2000 ka petrol", 2_000, 19.0), Triple("do hazaar ka petrol dalwaya", 2_000, 19.0),
            Triple("tank full karwaya, 1800 lage", 1_800, 17.1), Triple("filled up for 2000", 2_000, 19.0),
        )) {
            fuel.all().forEach { fuel.delete(it.id) }; priceKnown()
            val says = say(words); over()
            assertEquals(words, paid, newest().rupees)
            assertEquals(words, litres, newest().litres, 0.051)
            assertTrue("$words -> $says", "%,d".format(paid) in says && "105" in says && "undo" in says.lowercase())
            assertEquals("$words -> $says", words != "filled up for 2000", "rupaye" in says)
        }
    }

    @Test fun litresStayLitres() {
        priceKnown()
        val says = say("bees litre petrol dalwaya")
        assertEquals(20.0, newest().litres, 0.0)
        assertEquals("no price was said", null, newest().rupees)
        assertTrue(says, "litre log" in says)
    }

    @Test fun withNoPriceYetSheAsksTheLitresAndNeverGuesses() {
        val asks = say("2000 ka petrol dalwaya")
        assertTrue(asks, "litre" in asks && meg.ui.value is MegUi.Asking)
        assertTrue(fuel.all().isEmpty())
        mouth.finish(); idle()
        answer("unnis litre")
        assertEquals(19.0 to 2_000, fuel.all().single().let { it.litres to it.rupees })
    }

    @Test fun wishesPricesAndQuestionsAreNoFillUp() {
        priceKnown()
        for (s in listOf("2000 ka petrol daal do", "2000 ka petrol dalwana hai", "petrol 105 rupees a litre", "how much petrol for 2000 rupees",
            "find petrol", "is mahine 6000 ka petrol dalwaya", "Rahul ne 2000 ka petrol dalwaya", "petrol for 200 km")) {
            meg.begin(); ears.hear(s); idle(200); Thread.sleep(60); idle(200)
            assertEquals(s, listOf(1L), fuel.all().map { it.id })
            meg.cancel(); idle()
        }
    }

    @Test fun undoneByVoiceForThirtySecondsAndNotAfter() {
        priceKnown()
        say("2000 ka petrol"); over()
        assertTrue(say("nahi, galat").let { "hata diya" in it }); over()
        assertEquals(listOf(1L), fuel.all().map { it.id })
        say("filled 30 litres for 3200"); over()
        assertEquals("Removed that fill-up.", say("undo that")); over()
        assertEquals(listOf(1L), fuel.all().map { it.id })
        say("filled 30 litres for 3200"); over(); idle(31_000)
        say("undo that"); over()
        assertEquals("too late: the fill stays", 2, fuel.all().size)
    }

    // ---- M12: her own lines in the driver's language ------------------------------------------------------------------------------

    @Test fun aCallThatNeverStartedIsToldInHinglish() {
        MegDailyTest.PhoneBook.rows = listOf(MegDailyTest.PhoneBook.Row(1, "Mom", "+91 98450 11111", 2))
        ContactsReader.forget()
        say("mom ko call karo"); over(); idle(MegController.CALL_CHECK_MS + 1_000)
        assertEquals("Call nahi laga. Phone connected hai?", mouth.said.last())
    }

    @Test fun didNotCatchThatFollowsTheDriver() {
        DriverLang.last = Lang.Hinglish
        meg.begin(); ears.fail(android.speech.SpeechRecognizer.ERROR_NO_MATCH); idle()
        val hi = mouth.said.last()
        assertEquals(dev.kuntal.cockpit.voice.core.Replies(Lang.Hinglish).didntCatch(), hi)
    }

    // ---- the small line -----------------------------------------------------------------------------------------------------------

    private fun small() = (meg.ui.value as MegUi.Speaking).let { it.light && it.alert == null }

    @Test fun whatNobodyAskedForIsTheSmallLine() {
        meg.setChat(true); assertTrue("chat on", small()); over()
        meg.pickVoice("phone"); assertTrue("a voice picked", small()); over()
        meg.notOnMap("Timbuktu"); assertTrue("not on the map", small()); over()
    }

    @Test fun alertsAndAnswersKeepTheBand() {
        meg.announce("Engine hot", "The engine is running hot."); assertFalse(small()); over()
        say("volume 12"); assertFalse(small())
    }
}
