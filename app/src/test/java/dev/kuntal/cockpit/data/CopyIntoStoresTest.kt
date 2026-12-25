package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.Memory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executor

/** A copy brought into each store: one write for all of it, and this unit's own records never pushed out by it. And what it may set. */
class CopyIntoStoresTest {
    @get:Rule val tmp = TemporaryFolder()

    private var writes = 0
    private val counting = Executor { writes++; it.run() }
    private fun file(name: String) = File(tmp.root, name)

    private fun trip(id: Long, chart: Boolean = true) = TripRecord(id, id * HOUR, id * HOUR + 600_000, 12.5, 30.0, 80.0, null, 1.1,
        if (chart) listOf(TripPoint(30.0, null)) else emptyList(), emptyList())

    // ---- trips, fill-ups, service --------------------------------------------------------------------------------------------------

    @Test fun threeHundredTripsAreOneWriteAndOneChange() {
        val copy = (1L..300L).map { trip(it) }.shuffled(kotlin.random.Random(1))
        val store = FileTripStore(file("trips.tsv"), writer = counting)
        store.all()
        val before = StoreChanges.changes.value
        assertEquals(300, store.addAll(copy))
        assertEquals("writes", 1, writes)
        assertEquals("the screens told", 1, StoreChanges.changes.value - before)
        val oneByOne = FileTripStore(file("one.tsv"))
        copy.sortedByDescending { it.startMs }.forEach(oneByOne::add)
        // (one at a time, the last one added kept its chart until the next)
        assertEquals(TripCharts.thin(oneByOne.all()), store.all())
        assertEquals("charts on the newest", (300L downTo 101L).toList(), store.all().filter { it.points.isNotEmpty() }.map { it.id })
        assertEquals("a restart reads the same", store.all(), FileTripStore(file("trips.tsv")).all())
        assertEquals("nothing new: nothing written", 0 to 1, store.addAll(copy) to writes)
    }

    @Test fun aFullTripHistoryKeepsItsOwnAndTakesOnlyWhatFits() {
        val store = FileTripStore(file("trips.tsv"), maxTrips = 5)
        listOf(1L, 2L, 3L, 4L).forEach { store.add(trip(it)) }
        assertEquals(1, store.addAll(listOf(trip(90), trip(91), trip(2))))
        assertEquals(listOf(91L, 4L, 3L, 2L, 1L), store.all().map { it.id })
    }

    @Test fun fillUpsAndServiceAreOneWriteEach() {
        val fuel = FileFuelLog(file("fuel.tsv"), counting)
        fuel.add(FuelFill(1, 1, 30.0)); writes = 0
        assertEquals(FileFuelLog.MAX_FILLS - 1, fuel.addAll((2L..600L).map { FuelFill(it, it, 20.0) }))
        assertEquals(1, writes)
        assertTrue("its own stays", fuel.all().any { it.id == 1L })
        val service = FileServiceLog(file("service.tsv"), counting)
        service.put(ServiceRecord("oil", 500)); service.put(ServiceRecord("tyres", 500)); writes = 0
        assertEquals(2, service.bringIn(listOf(ServiceRecord("oil", 900), ServiceRecord("tyres", 100), ServiceRecord("brakes", 50))))
        assertEquals(1, writes)
        assertEquals(mapOf("oil" to 900L, "tyres" to 500L, "brakes" to 50L), service.all().associate { it.item to it.doneMs })
    }

    // ---- notes and navigations -----------------------------------------------------------------------------------------------------

    private fun notes(who: String, n: Int, from: Long) = (1..n).map { Memo(it.toLong(), from + it * MINUTE, "$who$it holds $who${it}thing") }

    @Test fun thirtyOwnNotesAllStayAndTheTwentyNewestOfTheCopyJoinThem() {
        val store = FileMemoStore(file("notes.tsv"), counting)
        val own = notes("own", 30, from = 0)
        own.forEach { store.add(it.text, it.atMs) }
        writes = 0
        val copy = notes("phone", 30, from = 100 * MINUTE).reversed()               // newest first, and newer than the unit's own
        assertEquals(20, store.addAll(copy))
        assertEquals(1, writes)
        val texts = store.all().map { it.text }
        assertEquals("its own, first", own.map { it.text }.reversed(), texts.take(30))
        assertEquals("then the copy's newest", copy.take(20).map { it.text }, texts.drop(30))
        assertEquals("the same after a restart", store.all(), FileMemoStore(file("notes.tsv")).all())
        assertEquals(Memory.MAX, store.all().map { it.id }.toSet().size)
        assertEquals("twice adds nothing", 0, store.addAll(copy))
        store.add("one more said now", 500 * MINUTE)
        assertEquals("the first to go is the copy's oldest", texts.dropLast(1), store.all().map { it.text }.drop(1))
    }

    @Test fun aRestoredListKeepsItsOrderSoTheNextNoteDropsTheOldest() {
        val copy = notes("phone", Memory.MAX, from = 0).reversed()
        val store = FileMemoStore(file("notes.tsv"))
        assertEquals(Memory.MAX, store.addAll(copy))
        store.add("one more said now", 500 * MINUTE)
        assertEquals(listOf("one more said now") + copy.dropLast(1).map { it.text }, store.all().map { it.text })
    }

    @Test fun aNewerNoteOnASubjectTakesTheOlderOnesPlaceEvenInAFullList() {
        val store = FileMemoStore(file("notes.tsv"))
        store.add("the locker code is 42", 5 * MINUTE)
        store.add("i parked on level 3", 900 * MINUTE)
        notes("own", Memory.MAX - 2, from = 10 * MINUTE).forEach { store.add(it.text, it.atMs) }
        val copy = listOf(Memo(3, 800 * MINUTE, "i parked at b2"), Memo(2, 700 * MINUTE, "the locker code is 57"), Memo(1, MINUTE, "gym on monday"))
        assertEquals(1, store.addAll(copy))
        val texts = store.all().map { it.text }
        assertTrue("$texts", "the locker code is 57" in texts && "the locker code is 42" !in texts)
        assertTrue("today's parking stands", "i parked on level 3" in texts && "i parked at b2" !in texts)
        assertEquals(Memory.MAX, texts.size)
    }

    @Test fun aLogOfNavigationsKeepsItsOwnAndTakesTheNewestThatFit() {
        val log = FileNavLog(file("nav.tsv"), counting)
        val own = (1..390).map { NavStart(1_000L * HOUR + it * HOUR, "own $it", "Own $it") }
        own.forEach(log::add); writes = 0
        assertEquals(10, log.addAll((1..100).map { NavStart(it * HOUR, "old $it", "Old $it") }))
        assertEquals(1, writes)
        assertEquals("newest last, its own all there", own, log.all().drop(10))
        assertEquals((91..100).map { "old $it" }, log.all().take(10).map { it.destination })
        assertEquals(log.all(), FileNavLog(file("nav.tsv")).all())
    }

    // ---- the settings ----------------------------------------------------------------------------------------------------------------

    private fun after(mine: Settings, schema: Int, vararg kv: Pair<String, String>) =
        CopyMerge.settings(mine, Settings().toMap() + mapOf("schema" to "$schema") + kv)

    @Test fun aVoiceNobodyPickedInAnOldCopyIsNotTaken() {
        val leda = Settings(megVoice = "leda"); val kavya = Settings(megVoice = "kavya")
        assertEquals("leda", after(leda, 5, "voice" to CloudVoices.OLD_DEFAULT).megVoice)
        assertEquals("kavya", after(kavya, 5, "voice" to CloudVoices.OLD_DEFAULT).megVoice)
        assertEquals("a voice this build has not got", "kavya", after(kavya, 3, "voice" to "saavi").megVoice)
        assertEquals("picked", "priya", after(kavya, 6, "voice" to "priya").megVoice)
        assertEquals("picked, whatever the age", "english", after(kavya, 5, "voice" to "english").megVoice)
        assertEquals("phone", after(kavya, 5, "voice" to CloudVoices.PHONE).megVoice)
    }

    @Test fun theOldDefaultLookInAnOldCopyIsNotTaken() {
        val mine = Settings(theme = ThemeId.Midnight)
        assertEquals(ThemeId.Midnight, after(mine, 4, "theme" to "Ford").theme)
        assertEquals(ThemeId.Ford, after(mine, 5, "theme" to "Ford").theme)
        assertEquals(ThemeId.Ford, after(mine, 6, "theme" to "Ford").theme)
        assertEquals(ThemeId.Dial, after(mine, 4, "theme" to "Dial").theme)
    }

    @Test fun aCallShortcutStaysOnTheUnitItsContactIsOn() {
        val mine = Settings(home = HomeLayout().withLink(1, "call:5"))
        val got = after(mine, 6, "homeLinks" to "GoHome,call:57,GoWork,call:58,Settings").home.links
        assertEquals("the unit's own in the second and fourth place", listOf("GoHome", "call:5", "GoWork", mine.home.links[3], "Settings"), got)
        // the unit shows Sound where the copy has a call, and the copy shows Sound somewhere else: still five different ones
        val twice = after(Settings(), 6, "homeLinks" to "Sound,GoHome,GoWork,call:58,Settings").home.links
        assertEquals("$twice", 5, twice.toSet().size)
        assertTrue("$twice", twice.none { it.startsWith(HomeLayout.CALL) })
    }

    // ---- reading a file --------------------------------------------------------------------------------------------------------------

    /** [head], then the letter a for ever: a film, or a file whose length its app does not tell. */
    private class Endless(private val head: String) : InputStream() {
        var given = 0L
        override fun read(): Int = (if (given < head.length) head[given.toInt()].code else 'a'.code).also { given++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int { for (i in 0 until len) b[off + i] = read().toByte(); return len }
    }

    @Test fun aFileThatIsNoCopyIsRefusedByItsFirstBytes() {
        val film = Endless("ftypisom")
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Foreign), CopyFormat.read(film))
        assertTrue("${film.given} bytes read", film.given < 100)
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Foreign), CopyFormat.read("".byteInputStream()))
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.Foreign), CopyFormat.read("cockpit".byteInputStream()))
    }

    @Test fun aFileWithTheRightStartAndNoEndIsReadNoFurtherThanTheLimit() {
        val max = 1_000_000L
        val f = Endless("cockpit-copy 1\n")
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.TooBig), CopyFormat.read(f, max))
        assertTrue("${f.given} bytes read", f.given < 2 * max)
    }

    @Test fun aGoodCopyReadsTheSameFromAStreamThatGivesAByteAtATime() {
        val sections = linkedMapOf("notes" to listOf("राहुल, लॉकर ४२", "plain"))
        val bytes = CopyFormat.write("x", sections).toByteArray()
        val slow = object : InputStream() {
            var i = 0
            override fun read(): Int = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = read().let { if (it < 0) -1 else { b[off] = it.toByte(); 1 } }
        }
        assertEquals(sections, (CopyFormat.read(slow, bytes.size.toLong()) as CopyFormat.Read.Ok).sections)
        assertEquals(CopyFormat.Read.Bad(CopyFormat.Why.TooBig), CopyFormat.read(bytes.inputStream(), bytes.size - 1L))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 3_600_000L
    }
}
