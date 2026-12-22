package dev.kuntal.cockpit

import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.ui.screens.SplitMap
import dev.kuntal.cockpit.ui.shell.Brightness
import dev.kuntal.cockpit.ui.shell.QuickControls
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitAct.RadioKind
import dev.kuntal.cockpit.voice.core.CockpitDid

/** What of the shell Meg can work: CockpitApp's own state, handed over as it is on screen now. Main thread. */
internal interface CockpitShell {
    val brightness: Brightness
    val controls: QuickControls
    /** The night colours are on screen; setting it flips them as the quick panel's tile does. */
    var night: Boolean
    var quick: Boolean
    var standby: Boolean
    val onHome: Boolean
    /** Whether the screen a driver calls [key] is the one showing. */
    fun showing(key: String): Boolean
    val onSplit: Boolean
    /** The card or banner on screen that a tap would take away, or null. */
    val card: Overlay?
    fun dismiss(card: Overlay)
    /** Opens a screen by its name; false when this build has none. */
    fun open(screen: String): Boolean
    /** Opens the unit's own app for [what] ("dashcam", "camera"). */
    fun launch(what: String): Boolean
    var driveView: DriveVariant
    val map: SplitMap
    val records: CockpitRecords
    fun export(trips: List<TripRecord>)
}

/** The trip and fuel logs, as far as Meg changes them. */
internal class CockpitRecords(
    val trips: () -> List<TripRecord>, val deleteTrip: (Long) -> Unit,
    /** The newest fill-up's id, or null. */
    val lastFill: () -> Long?, val deleteFill: (Long) -> Unit,
    /** Every fill-up's id: a yes deletes the one she asked about only while it is still there. */
    val fillIds: () -> List<Long> = { listOfNotNull(lastFill()) },
)

/**
 * Carries out Meg's [CockpitAct]s with the same controls the driver's finger uses, and reports what really happened: "already", "no
 * such app", or that Android opened its own page instead.
 */
internal class CockpitActs(private val shell: CockpitShell) {
    fun run(act: CockpitAct): CockpitDid = when (act) {
        is CockpitAct.Brightness, CockpitAct.BrightnessAuto -> brightness(act)
        is CockpitAct.Night -> changed(shell.night, act.on) { shell.night = it }
        is CockpitAct.Standby -> changed(shell.standby, act.on) { shell.standby = it }
        is CockpitAct.QuickPanel -> changed(shell.quick, act.open) { shell.quick = it }
        is CockpitAct.DriveView -> driveView(act.view)
        is CockpitAct.MapZoom, CockpitAct.MapRecentre, is CockpitAct.MapVoice -> map(act)
        is CockpitAct.ExportTrips, CockpitAct.DeleteLastTrip, CockpitAct.DeleteLastFill, is CockpitAct.DeleteRecord -> records(act)
        is CockpitAct.Camera -> if (shell.launch(act.what)) CockpitDid.Done() else CockpitDid.NotHere
        is CockpitAct.Radio -> radio(act)
        CockpitAct.SystemSettings -> if (shell.controls.openSystem()) CockpitDid.PageOpened else CockpitDid.NotHere
        else -> away(act)
    }

    private fun changed(now: Boolean, want: Boolean, set: (Boolean) -> Unit): CockpitDid =
        if (now == want) CockpitDid.Already else { set(want); CockpitDid.Done() }

    private fun brightness(act: CockpitAct): CockpitDid {
        val b = shell.brightness
        if (act !is CockpitAct.Brightness) { b.auto(); return CockpitDid.Done() }
        val before = b.pct
        b.set(act.level ?: (before + act.step))
        return if (b.pct == before) CockpitDid.Already else CockpitDid.Done(b.pct)
    }

    private fun driveView(name: String): CockpitDid {
        val faces = DriveVariant.entries
        val view = if (name == CockpitAct.NEXT) faces[(shell.driveView.ordinal + 1) % faces.size]
            else faces.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return CockpitDid.NotHere
        if (!shell.open("drive")) return CockpitDid.NotHere
        shell.driveView = view
        return CockpitDid.Done()
    }

    /** The cockpit's own map; a zoom also shows it, so the driver sees what changed. */
    private fun map(act: CockpitAct): CockpitDid {
        val m = shell.map
        if (act is CockpitAct.MapVoice) return changed(!m.voiceMuted.value, act.on) { m.toggleVoice() }
        if (!shell.onSplit && !shell.open("split")) return CockpitDid.NotHere
        if (act !is CockpitAct.MapZoom) { m.camera.follow = true; return CockpitDid.Done() }
        val before = m.camera.zoom
        m.camera.zoomBy(act.by.toDouble())
        return if (m.camera.zoom == before) CockpitDid.Already else CockpitDid.Done()
    }

    private fun records(act: CockpitAct): CockpitDid {
        val r = shell.records
        if (act is CockpitAct.DeleteRecord) return deleted(r, act)
        if (act == CockpitAct.DeleteLastFill) {
            val id = r.lastFill() ?: return CockpitDid.Nothing
            r.deleteFill(id)
            return CockpitDid.Done()
        }
        val trips = r.trips()
        val last = trips.maxByOrNull { it.startMs } ?: return CockpitDid.Nothing
        if (act is CockpitAct.ExportTrips) shell.export(if (act.all) trips else listOf(last)) else r.deleteTrip(last.id)
        return CockpitDid.Done()
    }

    /** The newest fill-up's ([fill]) or trip's id: the one "delete the last ..." asks about. */
    fun last(fill: Boolean): Long? = shell.records.let { r -> if (fill) r.lastFill() else r.trips().maxByOrNull { it.startMs }?.id }

    /** The record she asked about, by its id; gone meanwhile (deleted by touch), nothing else is deleted in its place. */
    private fun deleted(r: CockpitRecords, act: CockpitAct.DeleteRecord): CockpitDid {
        val there = if (act.fill) act.id in r.fillIds() else r.trips().any { it.id == act.id }
        if (!there) return CockpitDid.Nothing
        if (act.fill) r.deleteFill(act.id) else r.deleteTrip(act.id)
        return CockpitDid.Done()
    }

    private fun radio(act: CockpitAct.Radio): CockpitDid {
        val c = shell.controls
        val now = when (act.which) { RadioKind.Wifi -> c.wifiOn(); RadioKind.Bluetooth -> c.btOn(); RadioKind.Hotspot -> null }
        if (act.on != null && act.on == now) return CockpitDid.Already
        // Bluetooth is the only one Android still lets an app switch
        if (act.on != null && act.which == RadioKind.Bluetooth && c.setBluetooth(act.on)) return CockpitDid.Done()
        val opened = when (act.which) { RadioKind.Wifi -> c.openWifi(); RadioKind.Bluetooth -> c.openBluetooth(); RadioKind.Hotspot -> c.openHotspot() }
        return if (opened) CockpitDid.PageOpened else CockpitDid.NotHere
    }

    /** What is open over the screen first (the panel, a card), then the screen itself, as BACK goes. */
    private fun away(act: CockpitAct): CockpitDid {
        val card = shell.card
        val something = shell.quick || card != null || !shell.onHome
        if (act == CockpitAct.Clear) { shell.quick = false; card?.let(shell::dismiss); shell.open("home"); return CockpitDid.Done() }
        return when {
            act is CockpitAct.CloseScreen && !shell.showing(act.screen) -> CockpitDid.Nothing
            act == CockpitAct.Dismiss -> if (card == null) CockpitDid.Nothing else { shell.dismiss(card); CockpitDid.Done() }
            !something -> CockpitDid.Nothing
            shell.quick -> { shell.quick = false; CockpitDid.Done() }
            card != null -> { shell.dismiss(card); CockpitDid.Done() }
            shell.open("home") -> CockpitDid.Done()
            else -> CockpitDid.NotHere
        }
    }
}

/** The package whose sound plays now, or null: what "close YouTube" also has to stop. */
internal fun soundFrom(m: MediaSource?): String? = m?.current()?.takeIf { it.playing }?.pkg
