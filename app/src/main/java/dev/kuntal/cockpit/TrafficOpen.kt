package dev.kuntal.cockpit

import android.content.Context
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.TrafficView
import dev.kuntal.cockpit.voice.android.Handoff
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.showTraffic
import dev.kuntal.cockpit.voice.core.CockpitDid

/**
 * The map's "Traffic" button: Google Maps on its traffic layer beside Cockpit ([TaskLauncher.showTraffic]). Returns the notice to show,
 * or null when Google's map opened: then Google's map says everything, and Cockpit adds nothing about the roads.
 */
internal fun openTraffic(ctx: Context, at: LatLon?): String? = trafficNotice(TaskLauncher(ctx).showTraffic(TrafficView.url(at)))

/** What the driver is told when Google's traffic did not open. Never a word about the roads themselves. */
internal fun trafficNotice(h: Handoff): String? = when (h) {
    Handoff.Done, Handoff.NeedsTap -> null
    Handoff.Blocked -> "Android kept Google Maps from opening behind another app"
    Handoff.NoApp, Handoff.NoPhone -> "Google Maps isn't on this unit: traffic comes from Google Maps"
}

/**
 * Meg's "show traffic" (CockpitAct.Traffic(on = true)), for CockpitActs: Google Maps on its traffic layer, beside Cockpit. Our own map's
 * guidance goes on meanwhile (nothing here touches it). Done means Google's map was opened, not that anything is known about the roads:
 * what she says must name Google's traffic and never a jam or a delay. "Hide traffic": Cockpit draws none of its own, so Nothing.
 */
internal fun CockpitShell.traffic(on: Boolean): CockpitDid = if (!on) CockpitDid.Nothing else when (showTraffic()) {
    Handoff.Done, Handoff.NeedsTap -> CockpitDid.Done()
    Handoff.Blocked -> CockpitDid.Blocked
    Handoff.NoApp, Handoff.NoPhone -> CockpitDid.NotHere
}
