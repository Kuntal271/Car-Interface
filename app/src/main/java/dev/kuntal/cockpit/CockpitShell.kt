package dev.kuntal.cockpit

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.Lane
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.ShellNav
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.screens.SplitMap
import dev.kuntal.cockpit.ui.shell.AppLauncher
import dev.kuntal.cockpit.ui.shell.Brightness
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.OverlayCtl
import dev.kuntal.cockpit.ui.shell.QuickControls
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.android.showTraffic

/** What of the shell Meg can work: CockpitApp's own state, handed over as it is on screen now. Main thread. */
internal interface CockpitShell {
    val brightness: Brightness
    val controls: QuickControls
    /** The night colours are on screen; setting it flips them as the quick panel's tile does. */
    var night: Boolean
    var quick: Boolean
    var standby: Boolean
    /** The rear view shows and the car is in reverse: nothing may take it away. */
    val reversing: Boolean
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
    /** Google Maps on its traffic layer, centred on the car when its position is known; how the hand-off went. */
    fun showTraffic(): dev.kuntal.cockpit.voice.android.Handoff = dev.kuntal.cockpit.voice.android.Handoff.NoApp
}

/** The trip and fuel logs, as far as Meg changes them. */
internal class CockpitRecords(
    val trips: () -> List<TripRecord>, val deleteTrip: (Long) -> Unit,
    /** The newest fill-up's id, or null. */
    val lastFill: () -> Long?, val deleteFill: (Long) -> Unit,
    /** Every fill-up's id: a yes deletes the one she asked about only while it is still there. */
    val fillIds: () -> List<Long> = { listOfNotNull(lastFill()) },
) {
    /** The newest fill-up's ([fill]) or trip's id: the one "delete the last ..." asks about. */
    fun last(fill: Boolean): Long? = if (fill) lastFill() else trips().maxByOrNull { it.startMs }?.id

    /** The record she asked about, by its id; gone meanwhile (deleted by touch), nothing else is deleted in its place. */
    fun deleted(act: CockpitAct.DeleteRecord): CockpitDid {
        val there = if (act.fill) act.id in fillIds() else trips().any { it.id == act.id }
        if (!there) return CockpitDid.Nothing
        if (act.fill) deleteFill(act.id) else deleteTrip(act.id)
        return CockpitDid.Done()
    }
}

/**
 * Which screen shows and what is open over it: CockpitApp's own state objects (it makes and saves them), shared with Meg's host and
 * hands. Nothing here is a copy, so all of them see and change the same screen, also behind another app where nothing recomposes.
 */
internal class ShellState(
    screen: MutableState<Dest>, quick: MutableState<Boolean>, returnTo: MutableState<Dest>, driveView: MutableState<DriveVariant>,
    settingsPage: MutableState<SettingsPage>, private val pageAsks: MutableIntState, private val reverse: State<Boolean>,
) {
    var screen by screen
    var quick by quick
    /** The screen a tap on the standby clock goes back to. */
    var returnTo by returnTo
    var driveView by driveView
    private var settingsPage by settingsPage
    /** What Meg's last "open ..." really did. */
    var opened = true

    /** When the cockpit was last used, for standby. An array, not a state: a touch must not recompose anything. */
    val touch = longArrayOf(SystemClock.elapsedRealtime())

    /** Any input counts as use: keys and Meg as much as a touch. */
    fun wake() { touch[0] = SystemClock.elapsedRealtime() }
    fun sleep() { returnTo = screen; screen = Dest.Standby; quick = false }
    /** As the Exit button: the rear view stays while in reverse. */
    fun rearViewStays() = screen == Dest.Parking && reverse.value
    /** Settings on [page], also when it is the page asked for last and another one was tapped since. */
    fun askPage(page: SettingsPage) { settingsPage = page; pageAsks.intValue++ }
}

/** What [LiveShell] works beside the shell's state: the panel's controls, the cards over the screen, the map and the records. */
internal class ShellParts(
    val brightness: Brightness, val controls: QuickControls, val night: NightColours, val overlay: OverlayCtl,
    val map: Lazy<SplitMap>, val data: () -> CockpitData, val carData: Boolean,
)

/** The shell on screen, as [CockpitActs] works it: the quick panel's controls, Drive's faces, the map, the logs. */
internal class LiveShell(
    private val ctx: Context, private val shell: ShellState, private val parts: ShellParts,
    private val goTo: (String) -> Boolean, private val export: (List<TripRecord>) -> Unit,
) : CockpitShell {
    override val brightness get() = parts.brightness
    override val controls get() = parts.controls
    override var night: Boolean
        get() = parts.night.now()                               // read when asked: behind another app nothing recomposes
        set(on) { if (on != parts.night.now()) parts.night.toggle() }
    override var quick: Boolean
        get() = shell.quick
        set(on) {
            if (on && shell.screen == Dest.Standby) { shell.wake(); shell.screen = shell.returnTo }       // the panel is not drawn over the clock
            shell.quick = on
        }
    override val reversing get() = shell.rearViewStays()
    override var standby: Boolean
        get() = shell.screen == Dest.Standby
        set(on) { if (on) shell.sleep() else { shell.wake(); shell.screen = shell.returnTo } }
    override val onHome get() = shell.screen == Dest.Home
    override fun showing(key: String) =
        ShellNav.route(key, parts.data().demo, Dest.names(parts.carData)) { false } == ShellNav.Route.Show(shell.screen.name)
    override val onSplit get() = shell.screen == Dest.Split
    override val card get() = parts.overlay.shown.value.lastOrNull { it.lane != Lane.Toast }
    override fun dismiss(card: Overlay) = parts.overlay.dismiss(card)
    override fun open(screen: String): Boolean { shell.wake(); shell.quick = false; return goTo(screen) }
    override fun launch(what: String) = AppLauncher.launch(ctx, what)
    override var driveView: DriveVariant
        get() = shell.driveView
        set(v) { shell.driveView = v }
    override val map get() = parts.map.value
    override val records = CockpitRecords(
        { parts.data().trips.all() }, { parts.data().trips.delete(it) }, { parts.data().fuel.all().maxByOrNull { it.atMs }?.id },
        { parts.data().fuel.delete(it) }, { parts.data().fuel.all().map { it.id } },
    )
    override fun export(trips: List<TripRecord>) = export.invoke(trips)
    // the position Android already has (nothing started, nothing sent): only the URL's centre, which Google Maps opens on
    override fun showTraffic(): dev.kuntal.cockpit.voice.android.Handoff {
        val at = dev.kuntal.cockpit.source.LocationFeed.of(ctx).lastKnown()
        return dev.kuntal.cockpit.voice.android.TaskLauncher(ctx).showTraffic(dev.kuntal.cockpit.data.TrafficView.url(at))
    }
}
