package dev.kuntal.cockpit.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The map's offline store, behind an interface: MapLibre's OfflineManager on a device (source/OfflineMaps.kt), a fake in tests.
 * Callbacks may come on any thread. One area is one download per look (day and night), each within OpenFreeMap's rule.
 */
interface OfflineStore {
    /** Every kept area, with its progress. */
    fun list(done: (List<OfflineArea>) -> Unit)
    /** Starts keeping [b] as [name]; [update] is called as it goes, and once with the area when it is created. */
    fun keep(b: AreaBounds, name: String, savedMs: Long, mobileOk: Boolean, update: (OfflineArea) -> Unit)
    /** Goes on with an area that was stopped (a restart, a lost connection); [useMobile]: the driver now allows it on mobile data, kept with it. */
    fun resume(id: Long, useMobile: Boolean = false, update: (OfflineArea) -> Unit)
    fun pause(id: Long)
    fun delete(id: Long, done: () -> Unit)
}

/** What the unit can tell about its connection and its storage. */
interface OfflineDevice {
    /** Online on mobile data (metered); false on Wi-Fi or offline. */
    val metered: Boolean
    val online: Boolean
    val freeBytes: Long
}

/** What a tap on "Keep this area" comes to. */
sealed interface KeepAsk {
    /** Asked first: the size, and a yes starts it. [mobile]: on mobile data, said in the question. */
    data class Confirm(val bounds: AreaBounds, val estimate: AreaEstimate, val says: String, val mobile: Boolean) : KeepAsk
    data class Refused(val says: String) : KeepAsk
}

/**
 * The rules of keeping areas, apart from the map engine: every download is started by the driver, told its size first, refused when
 * too large or with no room, asked about on mobile data; downloads stopped by a restart go on by themselves on Wi-Fi (on mobile data
 * only when the driver said yes for that area). The list is [areas].
 */
class OfflineKeeper(private val store: OfflineStore, private val device: OfflineDevice, private val now: () -> Long) {
    private val all = MutableStateFlow<List<OfflineArea>>(emptyList())
    val areas: StateFlow<List<OfflineArea>> = all

    /**
     * Told true when a download is running or waiting for a connection, false when none is: the device's connection is watched only
     * then ([connectionChanged] on every change), so a Wi-Fi-only download never goes on over mobile data, and nothing is held otherwise.
     */
    var watch: (Boolean) -> Unit = {}
    private var watching = false

    /** Whether any area needs the connection watched: downloading, waiting for one, or paused for Wi-Fi. */
    val needsWatch: Boolean get() = all.value.any { it.state == AreaState.Downloading || it.state == AreaState.Waiting || it.state == AreaState.Paused }

    /** The list from the store, and every stopped download picked up again where the connection allows. Once at start. */
    fun start() = store.list { list ->
        set(list)
        list.filter { it.state != AreaState.Done && it.state != AreaState.TooBig && it.state != AreaState.Downloading }
            .forEach { a -> if (!device.metered || a.mobileOk) store.resume(a.id, update = ::updated) else updated(a.copy(state = AreaState.Paused)) }
    }

    /** The first step of "Keep this area": what to ask the driver, or why not. */
    fun ask(b: AreaBounds?): KeepAsk {
        val c = b?.let(OfflineAreas::check) ?: AreaCheck.NoArea
        if (b == null || c !is AreaCheck.Fits) return KeepAsk.Refused(OfflineWords.says(c))
        val need = c.estimate.bytes * LOOKS
        return when {
            !device.online -> KeepAsk.Refused("There's no connection now: keep the area when there is one, best on Wi-Fi.")
            device.freeBytes < need + ROOM_LEFT -> KeepAsk.Refused(OfflineWords.noRoom(need, device.freeBytes))
            device.metered -> KeepAsk.Confirm(b, c.estimate, OfflineWords.mobileAsk(c.estimate), mobile = true)
            else -> KeepAsk.Confirm(b, c.estimate, OfflineWords.says(c), mobile = false)
        }
    }

    /** The driver said yes to [c]: the download starts. */
    fun keep(c: KeepAsk.Confirm, name: String) = store.keep(c.bounds, name, now(), c.mobile, ::updated)

    /**
     * Goes on with a stopped area. On mobile data an area the driver did not allow on it is not resumed: false, and the screen asks
     * ([useMobile] true once the driver said yes there; the area may then use mobile data from now on).
     */
    fun resume(id: Long, useMobile: Boolean = false): Boolean {
        val a = all.value.firstOrNull { it.id == id }
        val notAllowed = a != null && !allowed(a)
        if (notAllowed && !useMobile) return false
        if (notAllowed && a != null) updated(a.copy(mobileOk = true))
        store.resume(id, notAllowed, ::updated)
        return true
    }

    fun pause(id: Long) { store.pause(id); all.value.firstOrNull { it.id == id }?.let { updated(it.copy(state = AreaState.Paused)) } }

    fun delete(id: Long) = store.delete(id) { set(all.value.filterNot { it.id == id }) }

    /** The device moved to mobile data: downloads the driver did not allow on it wait for Wi-Fi. */
    fun connectionChanged() {
        val list = all.value
        for (a in list) {
            val running = a.state == AreaState.Downloading || a.state == AreaState.Waiting
            if (running && !allowed(a)) pause(a.id)
            else if (a.state == AreaState.Paused && allowed(a) && device.online) store.resume(a.id, update = ::updated)
        }
    }

    /** The connection now may carry [a]: Wi-Fi, or mobile data the driver allowed for it. */
    private fun allowed(a: OfflineArea) = !device.metered || a.mobileOk

    private fun updated(a: OfflineArea) = synchronized(this) {
        val list = all.value
        // a yes to mobile data holds: the store's reports may still carry the answer the area began with
        val now = if (list.any { it.id == a.id && it.mobileOk }) a.copy(mobileOk = true) else a
        set(if (list.any { it.id == a.id }) list.map { if (it.id == a.id) now else it } else list + a)
    }

    private fun set(list: List<OfflineArea>) {
        all.value = list
        val need = needsWatch
        if (need != watching) { watching = need; watch(need) }
    }

    companion object {
        /** Day and night: two downloads per area. */
        const val LOOKS = 2
        /** Left free on the unit after a download, so the system does not run out of room for everything else. */
        const val ROOM_LEFT = 200L * 1024 * 1024
    }
}

/**
 * Where the screens find the keeper without knowing the map engine: the map's side sets [shown] and [open] (source/OfflineMaps.kt);
 * a test sets a keeper on a fake store. [keeper] is null where the map cannot run.
 */
object OfflineHub {
    /** The map's area on screen now; null with no map showing. */
    @Volatile var shown: () -> AreaBounds? = { null }
    /** Starts the keeper on the device's store; null where it cannot run. */
    @Volatile var open: () -> OfflineKeeper? = { null }
        set(v) { synchronized(this) { field = v; tried = false } }
    @Volatile private var made: OfflineKeeper? = null
    private var tried = false

    /** The keeper, started on first use; tried once per [open] (a device without the map engine is not asked again each frame). */
    fun keeper(): OfflineKeeper? = made ?: synchronized(this) { made ?: if (tried) null else open().also { made = it; tried = true } }

    /** For tests, and when the process's map engine is replaced. */
    fun set(k: OfflineKeeper?) = synchronized(this) { made = k; tried = k == null }
}
