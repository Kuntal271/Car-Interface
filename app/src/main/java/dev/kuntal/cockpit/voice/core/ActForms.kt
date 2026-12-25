package dev.kuntal.cockpit.voice.core

/**
 * What the chat model may ask the car to do: every phrase form of her grammar it can use, with one example each. The `act` tool's
 * description is written from this list ([MegHarness.toolAbout]), so the model is told exactly what LocalGrammar parses, and nothing
 * else. A JVM test parses every example and checks it lands on its own form ([of]), and [of] is an exhaustive `when` over
 * [MegCommand]: a new command does not compile until someone decides whether the model may use it.
 */
data class ActForm(
    /** Short name, for the benchmark and the tests ("navigate", "volume_down"). */
    val key: String,
    /** The form as the model is shown it: "navigate to <place>". */
    val form: String,
    /** A phrase of this form the grammar parses: "navigate to Indiranagar". */
    val example: String,
    /** When to use it, shown after the form; kept apart so the model never copies it into the phrase. */
    val note: String = "",
)

object ActForms {
    val ALL: List<ActForm> = listOf(
        ActForm("navigate", "navigate to <place>", "navigate to Indiranagar metro"),
        ActForm("home", "take me home", "take me home"),
        ActForm("add_stop", "add a stop at <place>", "add a stop at Starbucks", "only while navigating"),
        ActForm("remove_stop", "remove the next stop | remove the last stop | remove the <name> stop | remove all stops", "remove the next stop",
            "only while navigating"),
        ActForm("forget_recents", "forget my recent places", "forget my recent places", "the places driven to; she asks first; Home and Office stay"),
        ActForm("save_here", "set this as home | set this as office", "set this as home",
            "saves where the car stands now on Cockpit's map; she asks before replacing one saved"),
        ActForm("stop_nav", "stop navigation", "stop navigation"),
        ActForm("find_nearby", "find <thing> nearby", "find petrol pump nearby", "petrol, ATM, food, chai, coffee, pharmacy, parking..."),
        ActForm("play", "play <song, artist, album, genre or mood>", "play old Kishore Kumar songs"),
        ActForm("play_like", "play more like this | play more by this artist | play this album", "play more like this", "from what plays now"),
        ActForm("youtube", "play <video> on youtube", "play cricket highlights on youtube"),
        ActForm("pause", "pause", "pause"),
        ActForm("resume", "resume", "resume"),
        ActForm("next", "next song", "next song"),
        ActForm("previous", "previous song", "previous song"),
        ActForm("seek", "forward <n> seconds | back <n> seconds", "forward 30 seconds"),
        ActForm("shuffle", "shuffle on | shuffle off", "shuffle on"),
        ActForm("like", "like this song", "like this song"),
        ActForm("volume_set", "volume <0-100> percent", "volume 40 percent"),
        ActForm("volume_up", "volume up", "volume up"),
        ActForm("volume_down", "volume down", "volume down"),
        ActForm("mute", "mute | unmute", "mute"),
        ActForm("call", "call <contact name or number>", "call Rahul"),
        ActForm("message", "message <contact name> saying <text> | whatsapp <contact name> saying <text>", "message Rahul saying running ten minutes late",
            "writes the text; the driver taps Send"),
        ActForm("remember", "remember <fact>", "remember the locker code is 4417", "keeps a note; for a time, use remind"),
        ActForm("remind", "remind me in <n> minutes to <thing> | remind me at <time> to <thing> | remind me tomorrow at <time> to <thing> | " +
            "what are my reminders | cancel the <thing> reminder",
            "remind me in 20 minutes to call Rahul", "said at that time, while the app runs; keep the day and the time as said (sava paanch is 5:15); " +
                "add AM for a morning (subah) and PM for an afternoon, evening or night (shaam, raat); neither said: the bare hour"),
        ActForm("recall", "what do you remember | what do you remember about <thing> | where did i park", "what do you remember"),
        ActForm("forget", "forget <thing> | forget that", "forget the locker code"),
        ActForm("open", "open <" + Screens.SYNONYMS.keys.filter { it != "split" }.joinToString("|") + ">", "open trips"),
        ActForm("split", "open maps and music", "open maps and music"),
        ActForm("settings_page", "open <" + SettingsPhrases.PAGES.values.joinToString("|") { it.first() } + ">", "open wake phrases",
            "the Settings page itself; nothing is changed"),
        ActForm("theme", "switch to <theme name> theme", "switch to Midnight theme", "only a theme Settings offers; on a miss she names close ones"),
        ActForm("theme_night", "use <theme name> at night | raat ko <theme name> lagao", "use Midnight at night",
            "the look after sunset; by day the theme stays"),
        ActForm("theme_step", "next theme | previous theme | random theme | which theme is on", "next theme"),
        ActForm("find_picture", "find a <subject> wallpaper", "find a mountains wallpaper", "a picture search; the driver shares one to Cockpit"),
        ActForm("app", "open <installed app name>", "open WhatsApp", "any app on the unit by its name, Google Maps too"),
        ActForm("close", "close <app or screen name> | close this app | close everything", "close YouTube",
            "takes it off the screen and stops its sound; not car windows or doors"),
        ActForm("back", "go back", "go back", "one step back, in Cockpit or in the app in front"),
        ActForm("brightness", "brightness <5-100> | brightness up | brightness down | auto brightness", "brightness 40"),
        ActForm("night", "night mode on | night mode off", "night mode on", "the colours on screen now"),
        ActForm("standby", "turn off the screen | turn on the screen", "turn off the screen", "the dark standby clock"),
        ActForm("panel", "open quick panel | close quick panel", "open quick panel"),
        ActForm("drive_view", "show cluster view | show boost view | show cruise view", "show boost view", "Drive's faces"),
        ActForm("map", "zoom in | zoom out | recentre the map | turn off voice guidance | turn on voice guidance | show traffic | hide traffic | " +
            "save this map area", "zoom in", "Cockpit's own map"),
        ActForm("trips_data", "export my trips | export my last trip | delete my last trip | delete the last fill up", "export my trips",
            "she asks before deleting"),
        ActForm("camera", "open dash cam | show rear camera", "open dash cam"),
        ActForm("radio", "turn <wifi|bluetooth|hotspot> <on|off> | open <wifi|bluetooth|hotspot> settings | open android settings", "turn wifi on"),
        ActForm("dismiss", "close the warning", "close the warning", "the notice or card on screen now"),
        ActForm("screen_control", "turn screen control on | turn screen control off | use apps while driving | don't use apps while driving",
            "turn off screen control", "her own reading and use of other apps"),
        ActForm("screen_block", "block <app> | unblock <app> | which apps are blocked", "block PhonePe", "apps she never reads or touches"),
        // ---- team meg: every setting and Home's layout ----
        ActForm("setting", "<setting> <choice> | turn <setting> on | turn <setting> off", "switch to miles",
            "only these settings and choices, each as written: " + PrefForms.note),
        ActForm("setting_ask", "what is <setting> set to | is <setting> on", "what is the clock set to", "the setting as it is now"),
        ActForm("home_layout", "put <app or Home item> on home | remove <item> from home | replace <item> with <item> on home | reset home",
            "put WhatsApp on home", "Home has 3 tiles, 5 shortcuts, 2 readings: what goes on takes a slot"),
        ActForm("car", "check the car", "check the car", "reads fuel, range, coolant, battery and fault codes; no tyre data"),
        ActForm("mileage", "what is my mileage", "what is my mileage"),
        ActForm("service", "when is my next service", "when is my next service"),
        ActForm("drive", "how was my driving", "how was my driving"),
        ActForm("last_drive", "how long was my last drive | how long was my drive to <home|work> | from <home|work>", "how long was my drive to work",
            "the latest trip with that end, from the trip log"),
        ActForm("reset_trip", "reset the trip meter", "reset the trip meter", "asks the driver to confirm first"),
        ActForm("log_fuel", "log <litres> litres for <rupees> rupees | log <rupees> rupees of petrol", "log 30 litres for 3200 rupees"),
        ActForm("serviced", "<oil change|tyre rotation|...> done", "oil change done", "records a service item as done today"),
        ActForm("read_screen", "read the screen", "read the screen",
            "one look at the app in front (WhatsApp, Maps, any app); you then answer from what it shows"),
        ActForm("screen_task", "on screen: <task> | in <app name>: <task>", "in WhatsApp: reply to Rahul saying running late",
            "operates another app by tapping and typing, in the driver's words; she asks before anything final; slow, so only when no other form does it"),
    )

    /**
     * The form a parsed command belongs to; null for what the model must never send (cancel, yes/no, a pick, several at once).
     * The first `when` is exhaustive, so a new kind of command does not compile until it is placed here.
     */
    fun of(c: MegCommand): String? = when (c) {
        is MegCommand.Navigate, is MegCommand.AddStop, MegCommand.StopNavigation, is MegCommand.FindNearby, is MegCommand.RemoveStop,
        is MegCommand.SaveHere, is MegCommand.ForgetRecents -> route(c)
        is MegCommand.PlayMusic, is MegCommand.PlayOnYouTube, is MegCommand.Media, is MegCommand.Control, is MegCommand.Volume,
        is MegCommand.Mute, is MusicAsk -> music(c)
        is MegCommand.Call, is MegCommand.Message, is WhatsAppSay, is MessageTo -> if (c is MegCommand.Call) "call" else "message"
        is MegCommand.Remember, is MegCommand.Recall, is MegCommand.Forget, WalkToCar, is MegCommand.SetReminder, MegCommand.Reminders,
        is MegCommand.CancelReminder, is MegCommand.SnoozeReminder -> notes(c)
        is MegCommand.OpenScreen, is MegCommand.Split, is MegCommand.ShowApp -> screen(c)
        is MegCommand.OpenSettings -> "settings_page"
        is MegCommand.SetTheme -> themeForm(c)
        is MegCommand.OpenApp -> "app"
        is MegCommand.Close, is MegCommand.Cockpit -> cockpitForm(c)
        is MegCommand.ScreenSwitch, is MegCommand.ScreenBlock, MegCommand.ScreenBlockedList, MegCommand.ReadScreen,
        is MegCommand.ScreenTask, is MegCommand.SetPref, is MegCommand.AskPref, is MegCommand.EditHome,
        is MegCommand.StepPref, is StepTheme, is FindPicture -> apps(c)
        MegCommand.CarHealth, is MegCommand.CarQuery, MegCommand.FuelReport, MegCommand.ServiceReport, MegCommand.DriveReport, is MegCommand.LogFuel,
        is FuelPaid, is MegCommand.ResetTrip, is MegCommand.LastDrive,
        is MegCommand.MarkServiced, is MarkServicedOn -> car(c)
        is MegCommand.Multi, MegCommand.Identity, is MegCommand.Clock, MegCommand.Cancel, MegCommand.Yes, MegCommand.No, is MegCommand.Pick,
        MegCommand.SayAgain, MegCommand.AskDestination, is HelpAsk, is MegCommand.TripAsk, is MegCommand.MediaQuery, is MegCommand.Loose -> null
    }

    /** Other apps: screen control's settings (team settings) and Meg reading or working the app in front (team meg). */
    private fun apps(c: MegCommand) = when (c) {
        is MegCommand.ScreenSwitch -> "screen_control"
        MegCommand.ReadScreen -> "read_screen"
        is MegCommand.ScreenTask -> "screen_task"
        is MegCommand.SetPref, is MegCommand.StepPref -> "setting"
        is MegCommand.AskPref -> "setting_ask"
        is MegCommand.EditHome -> "home_layout"
        is StepTheme -> "theme_step"
        is FindPicture -> "find_picture"
        else -> "screen_block"
    }

    private fun route(c: MegCommand) = when (c) {
        is MegCommand.Navigate -> if (c.query == "home") "home" else "navigate"
        is MegCommand.AddStop -> "add_stop"
        is MegCommand.RemoveStop -> "remove_stop"
        is MegCommand.SaveHere -> "save_here"
        is MegCommand.ForgetRecents -> "forget_recents"
        is MegCommand.FindNearby -> "find_nearby"
        else -> "stop_nav"
    }

    private fun music(c: MegCommand) = when (c) {
        is MegCommand.PlayMusic, is PlayWith -> "play"
        is PlayLike -> "play_like"
        is MegCommand.PlayOnYouTube -> "youtube"
        is MegCommand.Media -> media(c.op)
        is MegCommand.Control -> control(c.ctl)
        is MegCommand.Volume -> if (c.level != null) "volume_set" else if (c.step > 0) "volume_up" else "volume_down"
        else -> "mute"
    }

    private fun screen(c: MegCommand) = when ((c as? MegCommand.OpenScreen)?.screen) {
        "home" -> "home"
        "split" -> "split"
        else -> if (c is MegCommand.Split) "split" else "open"
    }

    // "walk there" is offered after "where did I park": the recall form
    private fun notes(c: MegCommand) = when (c) {
        is MegCommand.Remember -> "remember"
        is MegCommand.Recall, WalkToCar -> "recall"
        is MegCommand.Forget -> "forget"
        else -> "remind"
    }

    private fun car(c: MegCommand) = when (c) {
        MegCommand.CarHealth, is MegCommand.CarQuery -> "car"
        MegCommand.FuelReport -> "mileage"
        MegCommand.ServiceReport -> "service"
        MegCommand.DriveReport -> "drive"
        is MegCommand.LastDrive -> "last_drive"
        is MegCommand.LogFuel, is FuelPaid -> "log_fuel"
        is MegCommand.ResetTrip -> "reset_trip"
        else -> "serviced"
    }

    private fun media(op: MediaOp) = when (op) { MediaOp.Play -> "resume"; MediaOp.Pause -> "pause"; MediaOp.Next -> "next"; MediaOp.Prev -> "previous" }

    private fun control(ctl: MediaCtl) = when (ctl) {
        is MediaCtl.SeekBy, MediaCtl.Restart -> "seek"
        is MediaCtl.Shuffle, is MediaCtl.Repeat -> "shuffle"
        is MediaCtl.Like -> "like"
    }

    /**
     * What the model sent, as commands the planner can carry out: each phrase parsed by the grammar like anything the driver says,
     * and dropped when it is not one of [ALL]'s forms (a cancel, a yes) or not a command at all. Two commands glued into one phrase
     * ("navigate to the airport and play jazz") are the driver's own way of saying several at once, so they count as two.
     */
    fun parse(phrases: List<String>, heard: String = ""): List<MegCommand> = phrases
        .mapNotNull { p -> LocalGrammar.parse(p, Lang.En)?.command }
        // the chat read the whole sentence: a phrase it sends is meant, though the grammar alone would only guess ([MegCommand.Loose])
        .map { if (it is MegCommand.Loose) it.guess else it }
        .flatMap { if (it is MegCommand.Multi) it.parts else listOf(it) }
        .filter { of(it) != null }
        .map { ChatAsks.mark(it, heard) }       // what the driver must agree to first (guard G-06, G-07); [heard]: their words
}

/** The form of closing something ([MegCommand.Close]) or of one of the cockpit's own controls ([MegCommand.Cockpit]). */
private fun cockpitForm(c: MegCommand): String =
    if (c is MegCommand.Cockpit) form(c.act) else if ((c as? MegCommand.Close)?.what == CloseWhat.Back) "back" else "close"

private fun form(a: CockpitAct) = when (a) {
    is CockpitAct.Brightness, CockpitAct.BrightnessAuto -> "brightness"
    is CockpitAct.Night -> "night"
    is CockpitAct.Standby -> "standby"
    is CockpitAct.QuickPanel -> "panel"
    is CockpitAct.DriveView -> "drive_view"
    is CockpitAct.MapZoom, CockpitAct.MapRecentre, CockpitAct.MapWhole, is CockpitAct.MapVoice, CockpitAct.KeepArea, is CockpitAct.Traffic -> "map"
    is CockpitAct.ExportTrips, CockpitAct.DeleteLastTrip, CockpitAct.DeleteLastFill, is CockpitAct.DeleteRecord -> "trips_data"
    is CockpitAct.Camera -> "camera"
    is CockpitAct.Radio, CockpitAct.SystemSettings -> "radio"
    CockpitAct.Dismiss, CockpitAct.Back, CockpitAct.Clear, is CockpitAct.CloseScreen -> "dismiss"
}

private fun themeForm(c: MegCommand.SetTheme) = if (c.night) "theme_night" else "theme"
