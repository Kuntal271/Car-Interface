package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.CockpitAct.RadioKind

/** What she says once the cockpit did (or could not do) what was asked: always from [CockpitDid], never in advance. */
class CockpitReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /** The yes she needs before something that cannot be undone. */
    fun ask(act: CockpitAct) = if (act == CockpitAct.DeleteLastTrip) t("Delete your last trip for good?", "Pichli trip hamesha ke liye delete kar doon?")
        else t("Delete the last fill-up from the fuel log?", "Fuel log se pichla fill-up delete kar doon?")

    fun say(act: CockpitAct, did: CockpitDid): String = when {
        act is CockpitAct.DeleteRecord -> RecordReplies(lang).say(act.fill, did)
        act is CockpitAct.Traffic -> TrafficReplies(lang).say(act.on, did)
        act == CockpitAct.KeepArea -> OfflineReplies(lang).said(did)
        else -> when (did) {
            is CockpitDid.Done -> done(act, did.value)
            CockpitDid.Already -> already(act)
            CockpitDid.PageOpened -> page(act)
            CockpitDid.Nothing -> nothing(act)
            CockpitDid.NotHere -> notHere(act)
            CockpitDid.Blocked -> Replies(lang).blocked(t("that", "woh"))
            CockpitDid.InReverse -> inReverse(lang)
        }
    }


    private fun done(act: CockpitAct, value: Int?): String = when (act) {
        is CockpitAct.Brightness -> t("Brightness $value percent.", "Brightness $value percent.")
        CockpitAct.BrightnessAuto -> t("Brightness is Android's again.", "Brightness ab Android khud sambhalega.")
        is CockpitAct.Night -> if (act.on) t("Night colours on.", "Night colours laga diye.") else t("Day colours it is.", "Din wale colours laga diye.")
        is CockpitAct.Standby -> if (act.on) t("Screen's resting. Touch it or call me.", "Screen aaram pe hai. Touch kijiye ya mujhe bulaiye.")
            else t("And we're back.", "Lo, screen wapas.")
        is CockpitAct.QuickPanel -> if (act.open) t("Here's the panel.", "Yeh raha panel.") else t("Closed.", "Band kar diya.")
        is CockpitAct.Radio -> radio(act)
        CockpitAct.Dismiss -> t("Cleared.", "Hata diya.")
        CockpitAct.Back -> t("Going back.", "Peeche ja rahi hoon.")
        CockpitAct.Clear -> t("All clear.", "Sab saaf.")
        else -> driving(act)
    }

    private fun driving(act: CockpitAct): String = when (act) {
        is CockpitAct.DriveView -> t("Here's the ${view(act)} view.", "Yeh raha ${view(act)} view.")
        is CockpitAct.MapZoom -> if (act.by > 0) t("Zoomed in.", "Map bada kar diya.") else t("Zoomed out.", "Map chhota kar diya.")
        CockpitAct.MapRecentre -> t("The map's back on you.", "Map wapas aap pe hai.")
        CockpitAct.MapWhole -> t(
            "Here's the whole route. The map follows you again in a moment.", "Yeh raha poora rasta. Thodi der mein map phir aap ke saath.",
        )
        is CockpitAct.MapVoice -> if (act.on) t("I'll speak the turns.", "Turns bol ke bataungi.") else t("No more spoken turns.", "Turns ab chup.")
        is CockpitAct.ExportTrips -> t("Choose where to save it.", "Kahan save karna hai, chuniye.")
        CockpitAct.DeleteLastTrip -> t("Deleted your last trip.", "Pichli trip delete kar di.")
        CockpitAct.DeleteLastFill -> t("Removed that fill-up.", "Woh fill-up hata diya.")
        is CockpitAct.Camera -> if (act.what == "dashcam") t("Opening the dash cam.", "Dash cam khol rahi hoon.") else t("Opening the camera.",
            "Camera khol rahi hoon.")
        else -> t("Done.", "Ho gaya.")
    }

    private fun already(act: CockpitAct): String = when (act) {
        is CockpitAct.Brightness -> if (act.step > 0) t("It's already as bright as it goes.", "Brightness pehle se full hai.")
            else if (act.step < 0) t("It's already as dim as it goes.", "Brightness pehle se sabse kam hai.")
            else t("It's already at that.", "Pehle se utni hi hai.")
        is CockpitAct.Night -> if (act.on) t("The night colours are already on.", "Night colours pehle se lage hain.")
            else t("The day colours are already on.", "Din wale colours pehle se lage hain.")
        is CockpitAct.MapZoom -> if (act.by > 0) t("That's as close as the map goes.", "Map isse zyada zoom nahi hota.")
            else t("That's as far out as the map goes.", "Map isse chhota nahi hota.")
        is CockpitAct.Radio -> t("${name(act.which)} is already ${if (act.on == true) "on" else "off"}.",
            "${name(act.which)} pehle se ${if (act.on == true) "chalu" else "band"} hai.")
        is CockpitAct.QuickPanel -> if (act.open) t("The panel's already open.", "Panel pehle se khula hai.") else t("The panel isn't open.",
            "Panel khula nahi hai.")
        else -> t("It already is.", "Pehle se hai.")
    }

    private fun page(act: CockpitAct): String = when (act) {
        is CockpitAct.Radio -> if (act.on == null) t("Here's the ${name(act.which)} page.", "Yeh raha ${name(act.which)} ka page.")
            else t("Android won't let me switch ${name(act.which)} myself. Here's its page, one tap does it.",
                "${name(act.which)} Android mujhe badalne nahi deta. Page khol diya, ek tap kijiye.")
        else -> t("Here are Android's settings.", "Android ki settings khol di.")
    }

    private fun nothing(act: CockpitAct): String = when (act) {
        is CockpitAct.ExportTrips, CockpitAct.DeleteLastTrip -> t("There are no trips recorded yet.", "Abhi koi trip record nahi hui.")
        CockpitAct.DeleteLastFill -> t("There's no fill-up in the log.", "Log mein koi fill-up nahi hai.")
        CockpitAct.Dismiss -> t("There's nothing on screen to clear.", "Screen pe hatane ko kuch nahi hai.")
        CockpitAct.Back -> t("This is Home, there's nothing behind it.", "Yeh Home hai, iske peeche kuch nahi.")
        CockpitAct.MapWhole -> t("There's no route on the map to show.", "Map pe abhi koi route nahi hai.")
        else -> t("There's nothing to do that to.", "Aisa kuch nahi hai.")
    }

    private fun notHere(act: CockpitAct): String = when (act) {
        is CockpitAct.DriveView -> t("That view needs the car's data, which this version doesn't read; the map and music are on the split screen.",
            "Us view ko gaadi ka data chahiye, jo is version mein nahi hai; map aur music split screen pe hain.")
        is CockpitAct.Camera -> t("There's no ${if (act.what == "dashcam") "dash cam" else "camera"} app on this unit; " +
            "say \"open\" and an app's name for any other.",
            "Is unit pe ${if (act.what == "dashcam") "dash cam" else "camera"} app nahi hai; koi aur app naam se khulwa lijiye.")
        CockpitAct.SystemSettings, is CockpitAct.Radio -> t("This unit has no page for that; Cockpit's own Settings are one \"open settings\" away.",
            "Is unit pe uska page nahi hai; Cockpit ki Settings \"settings kholo\" se khulti hain.")
        else -> t("That isn't on this unit; Cockpit's brightness, night colours, map and music are all yours by voice.",
            "Yeh is unit pe nahi hai; brightness, night colours, map aur music sab bol ke chalte hain.")
    }

    private fun radio(act: CockpitAct.Radio) = if (act.on == true) t("Turning ${name(act.which)} on.", "${name(act.which)} chalu kar rahi hoon.")
        else t("Turning ${name(act.which)} off.", "${name(act.which)} band kar rahi hoon.")

}

/** Asked to take the rear view away while the car reverses. */
internal fun inReverse(lang: Lang) =
    if (lang == Lang.En) "You're in reverse, so the rear view stays." else "Gaadi reverse mein hai, isliye rear view rahega."

private fun name(k: RadioKind) = when (k) { RadioKind.Wifi -> "Wi-Fi"; RadioKind.Bluetooth -> "Bluetooth"; RadioKind.Hotspot -> "the hotspot" }

/** What she says about closing things. */
class CloseReplies(val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /** [label] is off the screen, its sound stopped when it was playing ([paused]). */
    fun closed(label: String?, paused: Boolean) = when {
        label == null -> t("Closed. Back in Cockpit.", "Band kar diya. Wapas Cockpit mein.")
        paused -> t("Closed $label and stopped its sound.", "$label band kar diya, awaaz bhi.")
        else -> t("Closed $label.", "$label band kar diya.")
    }
    /** Google Maps goes on guiding from behind: only its own screen ends a route she could not end. */
    fun stillGuiding(label: String) = t("$label is off the screen, but it's still guiding. End the route in Maps to stop it.",
        "$label screen se hat gaya, par raasta abhi chal raha hai. Band karne ke liye Maps mein route end kijiye.")
    /** The same where Cockpit cannot see whether Maps still guides the route it was given. */
    fun mayStillGuide(label: String) = t("$label is off the screen. If it's still guiding, end the route there.",
        "$label screen se hat gaya. Agar raasta abhi chal raha hai, toh wahin end kijiye.")
    fun everything() = t("All clear, back on Home.", "Sab band, wapas Home pe.")
    fun screenClosed() = t("Closed. Back on Home.", "Band kar diya. Home pe aa gaye.")
    fun notShowing() = t("That isn't what's on screen now.", "Woh abhi screen pe nahi hai.")
    fun nothingOpen() = t("Nothing's open over Cockpit.", "Cockpit ke upar kuch khula nahi hai.")
    fun cockpitStays() = t("I'm your home screen, so I stay. Say screen off if you want it dark.",
        "Main hi home screen hoon, isliye band nahi hoti. Andhera chahiye toh screen off boliye.")
    /** Android keeps Cockpit behind the app: nothing left the screen. */
    fun cannot(label: String?) = t(
        "Android won't let me come over ${label ?: "that app"}. Press Home, and allow Display over other apps for Cockpit so I can next time.",
        "Android mujhe ${label ?: "us app"} ke upar aane nahi deta. Home dabaiye, aur Cockpit ko Display over other apps allow kijiye.",
    )
}

private fun view(a: CockpitAct.DriveView) = if (a.view == CockpitAct.NEXT) "next" else a.view

/** The trip or fill-up she asked about, deleted by its id once the driver said yes (team meg, [CockpitAct.DeleteRecord]). */
internal class RecordReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun say(fill: Boolean, did: CockpitDid): String = when {
        did is CockpitDid.Done -> if (fill) t("Removed that fill-up.", "Woh fill-up hata diya.") else t("Deleted that trip.", "Woh trip delete kar di.")
        // deleted by touch meanwhile: nothing else goes in its place
        fill -> t("That fill-up is already gone.", "Woh fill-up pehle hi hat chuka hai.")
        else -> t("That trip is already gone.", "Woh trip pehle hi delete ho chuki hai.")
    }
}

/**
 * Traffic is Google Maps' own view beside Cockpit (team home, TrafficOpen); our map has no jam data, so no word of hers claims a jam
 * or a delay.
 */
internal class TrafficReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun say(on: Boolean, did: CockpitDid): String = when {
        did == CockpitDid.NotHere -> t("I couldn't open Google Maps' traffic. Check that Google Maps is on this unit.",
            "Google Maps ka traffic nahi khul paya. Dekhiye ki Google Maps is unit pe hai.")
        did == CockpitDid.Blocked -> Replies(lang).blocked("Google Maps")
        on && did is CockpitDid.Done -> t("Here's Google Maps' traffic, beside the map.", "Yeh raha Google Maps ka traffic, map ke saath.")
        else -> t("Our map shows no traffic of its own. Close Google Maps to hide it.",
            "Humara map apna traffic nahi dikhata. Chhupane ke liye Google Maps band kar dijiye.")
    }
}
