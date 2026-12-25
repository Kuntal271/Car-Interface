package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fake of MapLibre's offline store: records what was asked of it, and the test plays the downloads' progress. */
class FakeOfflineStore(start: List<OfflineArea> = emptyList()) : OfflineStore {
    val areas = start.toMutableList()
    val did = mutableListOf<String>()
    private var update: (OfflineArea) -> Unit = {}
    override fun list(done: (List<OfflineArea>) -> Unit) = done(areas.toList())
    override fun keep(b: AreaBounds, name: String, savedMs: Long, mobileOk: Boolean, update: (OfflineArea) -> Unit) {
        did += "keep $name mobile=$mobileOk"
        this.update = update
        update(OfflineArea(savedMs, name, savedMs, 0, 0, 100, AreaState.Downloading, mobileOk).also { areas += it })
    }
    override fun resume(id: Long, useMobile: Boolean, update: (OfflineArea) -> Unit) {
        did += "resume $id" + if (useMobile) " on mobile" else ""; this.update = update
        areas.firstOrNull { it.id == id }?.let { update(it.copy(state = AreaState.Downloading)) }
    }
    override fun pause(id: Long) { did += "pause $id" }
    override fun delete(id: Long, done: () -> Unit) { did += "delete $id"; areas.removeAll { it.id == id }; done() }
    /** The download moved on: [done] of 100, [bytes] kept. */
    fun progress(a: OfflineArea) = update(a)
}

class FakeOfflineDevice(override var metered: Boolean = false, override var online: Boolean = true, override var freeBytes: Long = 8L shl 30) :
    OfflineDevice

/** The rules of keeping map areas, with fakes for the map engine and the device (backlog 17). */
class OfflineKeeperTest {
    private val city = OfflineAreas.square(12.97, 77.59, 30.0)          // Bengaluru, a city view
    private val store = FakeOfflineStore()
    private val device = FakeOfflineDevice()
    private val keeper = OfflineKeeper(store, device) { 1_766_400_000_000L }

    @Test fun `on Wi-Fi the size is said first, and a yes starts the download`() {
        val a = keeper.ask(city) as KeepAsk.Confirm
        assertTrue(a.says, a.says.startsWith("Keep this area for use without signal? About ") && a.says.contains(" MB"))
        assertTrue("nothing started by the question", store.did.isEmpty())
        keeper.keep(a, "Area of 23 Dec, 14:05")
        assertEquals(listOf("keep Area of 23 Dec, 14:05 mobile=false"), store.did)
        assertEquals(AreaState.Downloading, keeper.areas.value.single().state)
    }

    @Test fun `progress shows in the list and the area is done`() {
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        val a = keeper.areas.value.single()
        store.progress(a.copy(done = 42, bytes = 9L shl 20))
        assertEquals("Keeping: 42%, 9 MB", OfflineWords.line(keeper.areas.value.single()))
        store.progress(a.copy(done = 100, bytes = 21L shl 20, state = AreaState.Done))
        assertEquals("21 MB", OfflineWords.line(keeper.areas.value.single()))
    }

    @Test fun `on mobile data she asks first, and the yes is kept with the area`() {
        device.metered = true
        val a = keeper.ask(city) as KeepAsk.Confirm
        assertTrue(a.says, a.says.startsWith("You're on mobile data. Download about "))
        keeper.keep(a, "A")
        assertEquals(listOf("keep A mobile=true"), store.did)
    }

    @Test fun `too large, no connection, no room and no map are refused in words`() {
        val big = keeper.ask(OfflineAreas.square(12.97, 77.59, 400.0)) as KeepAsk.Refused
        assertTrue(big.says, big.says.startsWith("This area is too large to keep in one go") && Regex("up to about (\\d+) by \\1 km fits here").containsMatchIn(big.says))
        device.online = false
        assertTrue((keeper.ask(city) as KeepAsk.Refused).says.startsWith("There's no connection now"))
        device.online = true; device.freeBytes = 50L shl 20
        val room = keeper.ask(city) as KeepAsk.Refused
        assertTrue(room.says, room.says.startsWith("Not enough space: this needs about ") && room.says.endsWith("50 MB is free."))
        assertEquals("There is no map on screen to keep yet.", (keeper.ask(null) as KeepAsk.Refused).says)
        assertTrue("nothing downloaded", store.did.isEmpty())
    }

    @Test fun `after a restart a stopped download goes on by itself on Wi-Fi, and on mobile data only if it was allowed there`() {
        val paused = OfflineArea(1, "A", 1, 5L shl 20, 30, 100, AreaState.Paused)
        val failed = OfflineArea(2, "B", 2, 1L shl 20, 10, 100, AreaState.Failed, mobileOk = true)
        val done = OfflineArea(3, "C", 3, 20L shl 20, 100, 100, AreaState.Done)
        val s = FakeOfflineStore(listOf(paused, failed, done))
        device.metered = true
        OfflineKeeper(s, device) { 0L }.also { k ->
            k.start()
            assertEquals(listOf("resume 2"), s.did)
            assertEquals(AreaState.Paused, k.areas.value.first { it.id == 1L }.state)
            device.metered = false
            k.connectionChanged()
            assertTrue(s.did.toString(), "resume 1" in s.did)
        }
    }

    @Test fun `moving to mobile data pauses a download the driver allowed only on Wi-Fi`() {
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        device.metered = true
        keeper.connectionChanged()
        assertEquals(AreaState.Paused, keeper.areas.value.single().state)
        assertTrue("pause" in store.did.last())
    }

    @Test fun `delete takes the area off the list and out of the store`() {
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        val id = keeper.areas.value.single().id
        keeper.delete(id)
        assertTrue(keeper.areas.value.isEmpty())
        assertTrue(store.areas.isEmpty())
    }

    @Test fun `a full disk and the size limit are said in words`() {
        val a = OfflineArea(1, "A", 1, 3L shl 20, 12, 100, AreaState.FullDisk)
        assertEquals("Stopped: the storage is full at 12%", OfflineWords.line(a))
        assertEquals("Stopped at the 50 MB limit: 12% kept", OfflineWords.line(a.copy(state = AreaState.TooBig)))
        assertEquals("Waiting for a connection: 12%", OfflineWords.line(a.copy(state = AreaState.Waiting)))
    }

    @Test fun `Wi-Fi then mobile data then Wi-Fi - a Wi-Fi-only download pauses and goes on, and a metered hotspot counts as mobile`() {
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        val id = keeper.areas.value.single().id
        device.metered = true; keeper.connectionChanged()                // the car left the house's Wi-Fi
        assertEquals(AreaState.Paused, keeper.areas.value.single().state)
        device.metered = false; keeper.connectionChanged()               // back on Wi-Fi
        assertEquals(AreaState.Downloading, keeper.areas.value.single().state)
        assertTrue(store.did.toString(), store.did.containsAll(listOf("pause $id", "resume $id")))
        // a phone's hotspot is Wi-Fi that Android marks metered: the same as mobile data
        device.metered = true; keeper.connectionChanged()
        assertEquals(AreaState.Paused, keeper.areas.value.single().state)
    }

    @Test fun `a download allowed on mobile data goes on there`() {
        device.metered = true
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        keeper.connectionChanged()
        assertEquals(AreaState.Downloading, keeper.areas.value.single().state)
        assertTrue(store.did.none { it.startsWith("pause") })
    }

    @Test fun `the connection is watched only while something downloads, waits or is paused`() {
        val told = mutableListOf<Boolean>()
        keeper.watch = { told += it }
        keeper.keep(keeper.ask(city) as KeepAsk.Confirm, "A")
        val a = keeper.areas.value.single()
        store.progress(a.copy(done = 50))
        store.progress(a.copy(done = 100, state = AreaState.Done))
        assertEquals(listOf(true, false), told)
        keeper.delete(a.id)
        assertEquals("nothing more", listOf(true, false), told)
    }

    /** "Use data": the store's next report still carries the first answer, and the download just allowed paused itself again. */
    @Test fun `a yes to mobile data in Settings holds through the store's reports`() {
        val a = OfflineArea(1, "A", 1, 5L shl 20, 30, 100, AreaState.Paused, mobileOk = false)
        val s = FakeOfflineStore(listOf(a))
        device.metered = true
        val k = OfflineKeeper(s, device) { 0L }.also { it.start() }
        assertEquals("asked first", false, k.resume(1))
        assertTrue(k.resume(1, useMobile = true))
        assertEquals("kept with the area, for the next start", listOf("resume 1 on mobile"), s.did)
        s.progress(a.copy(done = 40, state = AreaState.Downloading))
        k.connectionChanged()
        assertEquals(AreaState.Downloading, k.areas.value.single().state)
        assertTrue(s.did.toString(), s.did.none { it.startsWith("pause") })
    }
}
