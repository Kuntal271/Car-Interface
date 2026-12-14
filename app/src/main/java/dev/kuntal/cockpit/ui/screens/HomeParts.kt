package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.HomeVital
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.shell.Dest

/** What each Home tile, shortcut and reading looks like and does (Settings > Home chooses which ones are shown). */
object HomeParts {
    fun tileIcon(t: HomeTile): Ic = when (t) {
        HomeTile.Maps -> Ic.Nav
        HomeTile.Radio -> Ic.Radio
        HomeTile.Climate -> Ic.Snow
        HomeTile.Service -> Ic.Calendar
        HomeTile.Mileage -> Ic.Fuel
        HomeTile.LastTrip -> Ic.Route
        HomeTile.SideBySide -> Ic.Split
        HomeTile.DriveScore -> Ic.Gauge
    }

    fun tileLabel(t: HomeTile): String = if (t == HomeTile.Radio) "Radio \u00B7 FM" else t.label

    fun tileAction(t: HomeTile): HomeAction = when (t) {
        HomeTile.Maps -> HomeAction.Launch("maps")
        HomeTile.Radio -> HomeAction.Launch("radio")
        HomeTile.Climate -> HomeAction.Go(Dest.Car)
        HomeTile.Service -> HomeAction.Go(Dest.Diagnostics)
        HomeTile.Mileage, HomeTile.LastTrip, HomeTile.DriveScore -> HomeAction.Go(Dest.Trips)
        HomeTile.SideBySide -> HomeAction.Split
    }

    fun linkIcon(l: HomeLink): Ic = when (l) {
        HomeLink.Trips -> Ic.Route
        HomeLink.Parking -> Ic.Park
        HomeLink.Diagnose -> Ic.Pulse
        HomeLink.Sound -> Ic.Eq
        HomeLink.DashCam -> Ic.Camera
        HomeLink.Car -> Ic.Car
        HomeLink.Media -> Ic.Music
        HomeLink.Drive -> Ic.Gauge
        HomeLink.Apps -> Ic.Grid
        HomeLink.Settings -> Ic.Sliders
        HomeLink.SideBySide -> Ic.Split
        HomeLink.Phone -> Ic.Phone
    }

    fun linkAction(l: HomeLink): HomeAction = when (l) {
        HomeLink.Trips -> HomeAction.Go(Dest.Trips)
        HomeLink.Parking -> HomeAction.Go(Dest.Parking)
        HomeLink.Diagnose -> HomeAction.Go(Dest.Diagnostics)
        HomeLink.Sound -> HomeAction.Go(Dest.Sound)
        HomeLink.DashCam -> HomeAction.Launch("camera")
        HomeLink.Car -> HomeAction.Go(Dest.Car)
        HomeLink.Media -> HomeAction.Go(Dest.Media)
        HomeLink.Drive -> HomeAction.Go(Dest.Drive)
        HomeLink.Apps -> HomeAction.Go(Dest.Apps)
        HomeLink.Settings -> HomeAction.Go(Dest.Settings)
        HomeLink.SideBySide -> HomeAction.Split
        HomeLink.Phone -> HomeAction.Go(Dest.Phone)
    }

    fun vitalIcon(v: HomeVital): Ic = when (v) {
        HomeVital.Coolant, HomeVital.Oil -> Ic.Thermo
        HomeVital.EngineLoad -> Ic.Pulse
        HomeVital.Battery -> Ic.Batt
        HomeVital.Intake -> Ic.Fan
        HomeVital.Outside -> Ic.Sun
    }
}
