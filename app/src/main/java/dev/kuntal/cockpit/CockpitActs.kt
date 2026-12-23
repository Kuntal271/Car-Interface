package dev.kuntal.cockpit

import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitAct.RadioKind
import dev.kuntal.cockpit.voice.core.CockpitDid

/**
 * Carries out Meg's [CockpitAct]s with the same controls the driver's finger uses, and reports what really happened: "already", "no
 * such app", or that Android opened its own page instead.
 */
internal class CockpitActs(private val shell: CockpitShell) {
    /** See [CockpitRecords.last]. */
    val lastRecord: (Boolean) -> Long? = { shell.records.last(it) }

    /** "Keep this area": the map's area on screen, asked about; with no map on screen she says to open it (backlog 17). */
    val keepArea: () -> dev.kuntal.cockpit.data.KeepAsk? = { OfflineVoice.ask(shell.onSplit) }

    fun run(act: CockpitAct): CockpitDid = if (shell.reversing && act.leavesScreen) reversing(act) else work(act)

    /** BACK and "close everything" still close what is open over the rear view; the view itself stays. */
    private fun reversing(act: CockpitAct): CockpitDid {
        val card = shell.card
        val over = shell.quick || card != null
        if (!over || (act != CockpitAct.Back && act != CockpitAct.Clear)) return CockpitDid.InReverse
        shell.quick = false
        card?.let(shell::dismiss)
        return CockpitDid.Done()
    }

    private fun work(act: CockpitAct): CockpitDid = when (act) {
        is CockpitAct.Brightness, CockpitAct.BrightnessAuto -> brightness(act)
        is CockpitAct.Night -> changed(shell.night, act.on) { shell.night = it }
        is CockpitAct.Standby -> changed(shell.standby, act.on) { shell.standby = it }
        is CockpitAct.QuickPanel -> changed(shell.quick, act.open) { shell.quick = it }
        is CockpitAct.DriveView -> driveView(act.view)
        is CockpitAct.MapZoom, CockpitAct.MapRecentre, CockpitAct.MapWhole, is CockpitAct.MapVoice, CockpitAct.KeepArea -> map(act)
        is CockpitAct.ExportTrips, CockpitAct.DeleteLastTrip, CockpitAct.DeleteLastFill, is CockpitAct.DeleteRecord -> records(act)
        is CockpitAct.Camera -> shell.launched(act)
        is CockpitAct.Traffic -> shell.traffic(act.on)          // Google Maps' own traffic layer, beside Cockpit (TrafficOpen.kt)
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
        // the area on screen kept by the offline maps (backlog 17), without starting the map for it; the spoken turns switched
        if (act == CockpitAct.KeepArea || act is CockpitAct.MapVoice) {
            return if (act !is CockpitAct.MapVoice) OfflineVoice.keep(shell.onSplit)
                else shell.map.let { m -> changed(!m.voiceMuted.value, act.on) { m.toggleVoice() } }
        }
        val m = shell.map
        if (!shell.onSplit && !shell.open("split")) return CockpitDid.NotHere
        if (act !is CockpitAct.MapZoom) return when {
            act != CockpitAct.MapWhole -> { m.camera.followAgain(); CockpitDid.Done() }
            m.camera.showWhole(m.nav.state.value) -> CockpitDid.Done()
            else -> CockpitDid.Nothing                    // no route: nothing to show
        }
        val before = m.camera.zoom
        m.camera.zoomBy(act.by.toDouble())
        return if (m.camera.zoom == before) CockpitDid.Already else CockpitDid.Done()
    }

    private fun records(act: CockpitAct): CockpitDid {
        val r = shell.records
        if (act is CockpitAct.DeleteRecord) return r.deleted(act)
        if (act == CockpitAct.DeleteLastFill) return r.lastFill()?.let { r.deleteFill(it); CockpitDid.Done() } ?: CockpitDid.Nothing
        val trips = r.trips()
        val last = trips.maxByOrNull { it.startMs } ?: return CockpitDid.Nothing
        if (act is CockpitAct.ExportTrips) shell.export(if (act.all) trips else listOf(last)) else r.deleteTrip(last.id)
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

/** The unit's camera app; nothing yet for traffic or a kept area (team maps builds them). */
private fun CockpitShell.launched(act: CockpitAct): CockpitDid = if (act is CockpitAct.Camera && launch(act.what)) CockpitDid.Done() else CockpitDid.NotHere
