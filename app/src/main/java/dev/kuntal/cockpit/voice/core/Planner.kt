package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TempUnit

/** Something Meg does to the app or hands to another app. voice/android carries these out. */
sealed interface Effect {
    data class OpenScreen(val screen: String) : Effect
    data class SetVolume(val level: Int) : Effect
    data class StepVolume(val step: Int) : Effect
    /** The real mute where the unit has one; unmuting restores the level from before. */
    data class Mute(val on: Boolean) : Effect
    data class Media(val op: MediaOp) : Effect
    /**
     * Open a URL in a given app ([pkg]) or whichever handles it: Google Maps navigation and nearby searches. When the cockpit has
     * its own map (the host's navigator), it takes the route ([nav]) or the search ([nearby]) instead, and the URL is only the
     * fallback.
     */
    data class OpenUrl(
        val url: String, val pkg: String? = null, val fallback: String? = null,
        val nav: NavSession? = null, val nearby: String? = null,
    ) : Effect
    /** The trip meter back to zero (the same request as the Trip screen's reset). */
    data object ResetTrip : Effect
    /** End the route in the cockpit's own map (Google Maps' cannot be ended from outside: then she says so instead). */
    data object EndNavigation : Effect
    /** A stop off the cockpit's own route ([MegNavigator.removeStop]); her words say what came of it. */
    data class RemoveStop(val next: Boolean, val index: Int? = null, val all: Boolean = false) : Effect
    /** The places driven to forgotten: Meg's log and the map's recent list (Settings > Maps' "Forget recent places"). */
    data object ForgetRecents : Effect
    /** Where the car stands saved as [kind] on the cockpit's own map ([MegNavigator.saveHere]); her words say what came of it. */
    data class SaveHere(val kind: dev.kuntal.cockpit.data.SavedKind, val replace: Boolean) : Effect
    /** A reminder kept by the app (MegReminders) and said at [atMs]. */
    data class Remind(val atMs: Long, val text: String?, val lang: Lang = Lang.En) : Effect
    data class Unremind(val ids: List<Long>) : Effect
    data class Call(val number: String) : Effect
    data class PlayFromSearch(val query: String, val pkg: String) : Effect
    /** Seek, restart, shuffle, repeat or like on the player that is playing now. */
    data class Control(val ctl: MediaCtl) : Effect
    data class YouTubeSearch(val query: String) : Effect
    data class ShowApp(val pkg: String) : Effect
    data class LogFuel(val litres: Double, val rupees: Int?, val odoKm: Int?, val jumpOk: Boolean = false) : Effect
    data class MarkServiced(val item: String) : Effect
    /** The launcher decides what she says (which apps, or why not), so the planned reply is empty. */
    data class Split(val left: String?, val right: String?) : Effect
    /** Keep a note; it replaces older notes on the same subject. */
    data class Remember(val text: String) : Effect
    data class Forget(val ids: Set<Long>) : Effect
    /** Open the text message to [number], written and ready to send. */
    data class Message(val number: String, val body: String) : Effect
    /** An installed app, in front (in its window when it is a music app and the owner wants one). */
    data class OpenApp(val pkg: String, val label: String) : Effect
    /** The theme called [name]; the cockpit says whether there is one. */
    data class SetTheme(val name: String, val night: Boolean = false) : Effect
    // ---- team meg: a setting and Home's layout, applied to the stored settings and read back (voice/android/PrefEffects.kt) ----
    data class SetPref(val key: String, val option: String) : Effect
    data class SetHome(val layout: dev.kuntal.cockpit.data.HomeLayout) : Effect
    /** Screen control's settings (ADR-0016): the cockpit changes them and says what they now are. */
    data class ScreenSwitch(val on: Boolean?, val whileMoving: Boolean?) : Effect
    /** [pkg] null: no app by that name, which is said after the build has been checked. */
    data class ScreenBlock(val pkg: String?, val label: String, val block: Boolean) : Effect
    data object ScreenBlockedList : Effect
    /** One of the cockpit's own controls; she says what came of it. */
    data class Cockpit(val act: CockpitAct) : Effect
    /** Take [what] off the screen; [pkg] and [label] when it is an app the unit has. */
    data class Close(val what: CloseWhat, val pkg: String? = null, val label: String? = null) : Effect
}

/** A choice or yes/no Meg asks about, answered by voice. */
sealed interface Question {
    val options: List<Option> get() = emptyList()
    /**
     * Which contact: to call (the number of [type] when one was said), or to send [message] to when it is not null. All that match: the
     * cards show the first three, and any of them can be named.
     */
    data class PickContact(
        val contacts: List<Contact>, val message: String? = null, val whatsApp: Boolean = false, val type: NumberType? = null,
    ) : Question {
        // Two contacts with the same name ("Rahul", "Rahul") are told apart by their number, not only "Mobile" twice.
        override val options get() = contacts.take(3).let { shown ->
            shown.map { c ->
                val first = c.numbers.first()
                val twin = shown.count { it.name.equals(c.name, ignoreCase = true) } > 1
                Option(c.name, if (twin) "${first.type.label()} · ${PhoneFormat.pretty(first.number)}" else first.type.label())
            }
        }
    }
    data class PickNumber(val contact: Contact) : Question {
        override val options get() = contact.byType().take(3).map { Option(it.type.label(), PhoneFormat.pretty(it.number)) }
    }
    /** "What should I say to Mom?": the answer is the text of the message to [contact]. */
    data class WriteMessage(val contact: Contact, val whatsApp: Boolean = false) : Question

    /** "Where to?": the answer is a place to navigate to (the split screen's Set destination asks it). */
    data object Destination : Question
    /** "Remind me to call Rahul" with no time: "When?", and the answer is the time. */
    data class ReminderWhen(val text: String?, val day: SaidDay? = null) : Question

    /** "2,000 ka petrol" with no price known yet: "How many litres?". */
    data class FuelLitres(val paid: FuelPaid) : Question

    /** "Cancel the reminder" with several set: which of [open] ([ReminderPlan.pick]). [zone]: the clock its cards show. */
    data class PickReminder(val open: List<Reminder>, val zone: String) : Question {
        override val options get() = open.take(3).map { r ->
            ReminderReplies(Lang.En).clock(r.atMs, zone).let { at -> if (r.text == null) Option(at, "") else Option(r.text, at) }
        }
    }

    /** Which of the stops [stops] (place in the row, name) "remove the petrol pump stop" meant ([StopPick]). */
    data class PickStop(val stops: List<Pair<Int, String>>) : Question {
        override val options get() = stops.take(3).map { Option(it.second, "") }
    }

    /** "What can you do?": [phrases] to say or touch ([HelpPlan]). */
    data class Try(val phrases: List<String>) : Question {
        override val options get() = phrases.map { p -> Option(p.replaceFirstChar { it.uppercase() }, "") }
    }

    /** Yes or no; yes carries out [then]. */
    data class Confirm(val then: MegCommand, val yes: String, val no: String) : Question {
        override val options get() = listOf(Option("Yes", yes), Option("No", no))
    }

    /** A screen-control run asks the driver ([ScreenLoop]): a yes before a final act ([yesNo]), or a choice it cannot make. */
    data class ScreenAsk(val yesNo: Boolean, val about: String) : Question {
        override val options get() = if (yesNo) listOf(Option("Yes", "Go ahead"), Option("No", "Leave it")) else emptyList()
    }
}

data class Option(val title: String, val detail: String)

sealed interface Outcome {
    /** Do [effects], say [says]. [nav] is the navigation session after this turn (unchanged when null and [clearNav] is false). */
    data class Done(val effects: List<Effect>, val says: String, val nav: NavSession? = null, val clearNav: Boolean = false) : Outcome
    /**
     * Ask [question]. [before]: effects of the earlier parts of a several-part request, carried out first; [after]: its later parts,
     * carried out once the question is answered. [nav]: the navigation session the earlier parts left.
     */
    data class Ask(
        val says: String, val hint: String, val question: Question,
        val before: List<Effect> = emptyList(), val after: List<MegCommand> = emptyList(), val nav: NavSession? = null,
    ) : Outcome
    data class Say(val says: String) : Outcome
    /**
     * Not the grammar's to answer after all: a "what's the ..." with no note about it, a bare "yes" with no question asked. With her
     * chat on, the model answers (it knows far more); without it she says [fallback].
     */
    data class Pass(val fallback: String) : Outcome
    data object Close : Outcome
}

/** What the planner needs to know about the world. [contacts] is read only when a call is asked for. */
data class PlanContext(
    val lang: Lang,
    val contacts: () -> List<Contact> = { emptyList() },
    val nav: NavSession? = null,
    val musicApp: String = TaskSpecs.YOUTUBE_MUSIC,
    /** The unit's own volume scale: Meg sets and says the same number the volume bar shows. */
    val volumeMax: Int = MAX_VOLUME_DEFAULT,
    /** The car's readings and the fuel log, read only when asked about ("how's the car", "what's my mileage"); null = unavailable. */
    val car: () -> CarFacts? = { null },
    val fuel: () -> FuelFacts? = { null },
    val service: () -> List<ServiceLine>? = { null },
    val drive: () -> DriveFacts? = { null },
    /** Meg's notes and the time now, read only when a note is asked about. */
    val memos: () -> List<Memo> = { emptyList() },
    val nowMs: () -> Long = { 0L },
    /** The unit's time zone, for "what's the time". */
    val zone: String = ClockReplies.DEFAULT_ZONE,
    /** False when the app may not read the phone book: a name then cannot be looked up, and she says why. */
    val contactsAllowed: Boolean = true,
    /** The unit's volume now, on its own scale; null when the host cannot tell. */
    val volumeLevel: Int? = null,
    /** The music is muted: [volumeLevel] is then the level before the mute, and "quieter" leaves it muted. */
    val volumeMuted: Boolean = false,
    /** The cockpit has its own map that routes in the app (the host's navigator): a stopped route really stops. */
    val inAppNav: Boolean = false,
    /** The units the screens show, for what she says about the car. */
    /** Where the car was left when the last recorded trip ended (data/Parking.kt); null when there is no spot. */
    val parked: () -> ParkedFacts? = { null },
    /** Where the car is now, read only when asked ("main kahan hoon"); null without a fresh fix. */
    val here: () -> HereFacts? = { null },
    val temp: TempUnit = TempUnit.C,
    val dist: SpeedUnit = SpeedUnit.KMH,
    val press: PressureUnit = PressureUnit.BAR,
    /** The launchable apps, read only when an app is asked for by name ("open WhatsApp"). */
    val apps: () -> List<dev.kuntal.cockpit.data.AppEntry> = { emptyList() },
    /** The themes on offer, by name; read only when a name asked for is no app. */
    val themes: () -> List<String> = { emptyList() },
    /** The route a map is guiding right now (the cockpit's own, else Google Maps'), read only when the trip is asked about. */
    val maps: () -> MapsSight = { MapsSight.NoListener },
    /** What the player plays, read only when asked about ("what's playing", "what's next"); null = no player known. */
    val playing: () -> PlayingFacts? = { null },
    /** False in Cockpit Lite, the build that never reads the car (Settings.carData). */
    val carData: Boolean = true,
    /** The stored settings now, read only for a setting or Home's layout asked about or changed by voice; null when unknown. */
    val settings: () -> dev.kuntal.cockpit.data.Settings? = { null },
    /** The newest fill-up's ([fill]) or trip's id, or null: "delete my last trip" asks about this one (team meg). */
    val lastRecord: (fill: Boolean) -> Long? = { null },
    /** "Keep this area": the question for the map's area on screen, or why not; null where there is no map engine (backlog 17). */
    val keepArea: () -> dev.kuntal.cockpit.data.KeepAsk? = { null },
    /** The reminders kept now, said ones included (for "10 minute baad phir"). */
    val reminders: () -> List<Reminder> = { emptyList() },
    /** The name of the place the map has saved as a kind now, or null: "set this as home" asks before replacing it. */
    val saved: (dev.kuntal.cockpit.data.SavedKind) -> String? = { null },
    /** The latest trip ending at the first kind (or starting at the second), both null: the latest of all; null when none. */
    val lastDrive: (dev.kuntal.cockpit.data.SavedKind?, dev.kuntal.cockpit.data.SavedKind?) -> DriveTrip? = { _, _ -> null },
)

const val MAX_VOLUME_DEFAULT = 30

/**
 * Turns an understood command into effects and one short reply, or a question (docs/VOICE.md 3.5, 4.7). Pure: every flow, from
 * "Aarav ko call karo" with two Aaravs to "raste mein petrol pump" with no trip running, is a JVM test.
 */
object Planner {
    /** At most this many answer cards: three fit across the screen and are easy to say ("first", "second", "third"). */
    internal const val MAX_CHOICES = 3

    fun plan(cmd: MegCommand, ctx: PlanContext): Outcome {
        ChatAsks.ask(cmd, ctx)?.let { return it }       // the chat model's command the driver did not say: asked first
        val r = Replies(ctx.lang)
        return when (cmd) {
            is MegCommand.OpenScreen -> Outcome.Done(listOf(Effect.OpenScreen(cmd.screen)), r.opened(cmd.screen))
            is MegCommand.Volume -> VolumePlan.plan(cmd, ctx, r)
            is MegCommand.Mute -> Outcome.Done(listOf(Effect.Mute(cmd.on)), if (cmd.on) r.muted() else r.unmuted())
            is MegCommand.Media -> Outcome.Done(listOf(Effect.Media(cmd.op)), r.media(cmd.op))
            is MegCommand.Navigate -> {
                val nav = NavSession(cmd.query, titleCase(cmd.query))
                Outcome.Done(listOf(navigateEffect(nav)), r.navigating(nav.label), nav = nav)
            }
            // A route Google Maps is guiding that she did not start is a trip all the same: "no trip running" would be false.
            is MegCommand.SetReminder -> ReminderPlan.set(cmd, ctx)
            MegCommand.Reminders, is MegCommand.CancelReminder, is MegCommand.SnoozeReminder -> ReminderPlan.kept(cmd, ctx)
            is MegCommand.SaveHere -> SavePlacePlan.plan(cmd, ctx)
            is MegCommand.RemoveStop -> ctx.nav?.let { StopPick(ctx.lang).remove(it, cmd) } ?: Outcome.Say(r.noTrip())
            is MegCommand.ForgetRecents -> StopPick(ctx.lang).forgetRecents(cmd)
            is MegCommand.Loose -> LooseAsk(ctx.lang).plan(cmd.guess, plan(cmd.guess, ctx), ctx.nav?.stops.orEmpty())
            is MegCommand.AddStop -> ctx.nav?.let { addStop(it, cmd.query, r) }
                ?: Outcome.Say(TripReplies(ctx.lang).notMine(ctx.maps()) ?: r.noTrip())
            MegCommand.AskDestination -> Outcome.Ask(r.whereTo(), r.hintWhereTo(), Question.Destination)
            // On a trip, "find a petrol pump" is a stop on the way; otherwise Maps lists the nearest ones and the driver picks.
            is MegCommand.FindNearby -> ctx.nav?.let { addStop(it, cmd.query, r) } ?: Outcome.Done(
                listOf(Effect.OpenUrl(TaskSpecs.mapsSearchNearby(cmd.query), TaskSpecs.GOOGLE_MAPS, TaskSpecs.geoSearch(cmd.query), nearby = cmd.query)),
                if (ctx.inAppNav) r.searchingNearbyHere(cmd.query) else r.searchingNearby(cmd.query),
            )
            // 4.7: with the cockpit's own map the route really ends. With Google Maps no public API lets a launcher end its navigation,
            // so she goes Home and says Maps still has to be told. Meg cannot see a trip started in Maps by hand either: no "no trip".
            MegCommand.StopNavigation -> if (ctx.inAppNav) Outcome.Done(listOf(Effect.EndNavigation), r.navEnded(), clearNav = true)
                else Outcome.Done(listOf(Effect.OpenScreen("home")), r.navStopped(), clearNav = true)
            is MegCommand.Call -> call(cmd.name, ctx, r)
            is HelpAsk -> HelpPlan.any(cmd, ctx)
            is MusicAsk -> MusicPlan.plan(cmd, ctx)
            is MegCommand.PlayMusic -> Outcome.Done(listOf(Effect.PlayFromSearch(cmd.query, ctx.musicApp)), r.findingSong(titleCase(cmd.query)))
            is MegCommand.Control -> Outcome.Done(listOf(Effect.Control(cmd.ctl)), r.control(cmd.ctl))
            is MegCommand.PlayOnYouTube -> Outcome.Done(listOf(Effect.YouTubeSearch(cmd.query)), r.youTubeSearch(titleCase(cmd.query)))
            is MegCommand.ShowApp -> Outcome.Done(listOf(Effect.ShowApp(cmd.pkg)), SettingsReplies(ctx.lang).showing(cmd, r))
            is MegCommand.LogFuel, is FuelPaid -> FuelPaidReplies(ctx.lang).log(cmd, ctx)
            MegCommand.FuelReport -> Outcome.Say(CarReplies(ctx.lang).fuelReport(ctx.fuel()))
            MegCommand.CarHealth -> Outcome.Say(CarReplies(ctx.lang, ctx.temp, ctx.dist, ctx.press, ctx.carData).health(ctx.car()))
            is MegCommand.CarQuery -> Outcome.Say(CarReplies(ctx.lang, ctx.temp, ctx.dist, ctx.press, ctx.carData).topic(cmd.topic, ctx.car()))
            is MegCommand.Split -> if (SplitPhrases.native(cmd.left, cmd.right)) {
                Outcome.Done(listOf(Effect.OpenScreen("split")), SplitReplies(ctx.lang).native())
            } else {
                Outcome.Done(listOf(Effect.Split(cmd.left, cmd.right)), "")
            }
            MegCommand.ServiceReport -> Outcome.Say(ServiceReplies(ctx.lang).report(ctx.service()))
            MegCommand.DriveReport -> Outcome.Say(DriveReplies(ctx.lang, ctx.carData).report(ctx.drive()))
            is MegCommand.LastDrive -> DriveTripReplies(ctx.lang, ctx.dist).plan(cmd, ctx)
            // Who she is is hers to say in her own words when the chat is there; the plain line is for when it is not.
            MegCommand.Identity -> Outcome.Pass(IdentityPhrases.reply(ctx.lang))
            is MegCommand.TripAsk -> TripPlan.plan(cmd.what, ctx)
            is MegCommand.ResetTrip -> if (cmd.confirmed) Outcome.Done(listOf(Effect.ResetTrip), r.tripReset())
                else Outcome.Ask(r.resetTripAsk(), r.hintYesNo(), Question.Confirm(MegCommand.ResetTrip(confirmed = true), "Reset", "Keep it"))
            is MegCommand.Clock -> Outcome.Say(ClockReplies(ctx.lang).say(cmd.date, ctx.nowMs(), ctx.zone))
            is MegCommand.MediaQuery -> Outcome.Say(MediaReplies(ctx.lang).answer(cmd.ask, ctx.playing()))
            is MarkServicedOn -> ServiceDateTalk.plan(cmd, ctx)
            is MegCommand.MarkServiced -> Outcome.Done(
                listOf(Effect.MarkServiced(cmd.item)),
                ServiceReplies(ctx.lang).marked(cmd.item, ServiceItems.everyKm(cmd.item), ServiceItems.everyMonths(cmd.item)),
            )
            is MegCommand.Remember -> Outcome.Done(
                listOf(Effect.Remember(cmd.text)), MemoryReplies(ctx.lang).saved(cmd.text, Memory.replaced(ctx.memos(), cmd.text).isNotEmpty()),
            )
            is MegCommand.Recall -> ParkingTalk.recall(cmd, ctx) ?: Compound.recall(cmd, ctx, r)
            is MegCommand.Forget -> ParkingTalk.forget(cmd, ctx) ?: Compound.forget(cmd, ctx)
            WalkToCar -> ParkingTalk.walk(ctx)
            is MegCommand.Message, is WhatsAppSay -> Compound.message(cmd, ctx, r)
            is MegCommand.Multi -> Compound.multi(cmd.parts, ctx)
            is MegCommand.OpenSettings, is MegCommand.SetTheme, is MegCommand.OpenApp, is MegCommand.ScreenSwitch, is MegCommand.ScreenBlock,
            MegCommand.ScreenBlockedList, is StepTheme, is FindPicture -> SettingsPlan.plan(cmd, ctx) ?: Outcome.Close
            is MegCommand.Cockpit -> CockpitPlan.act(cmd, ctx)
            is MegCommand.Close -> CockpitPlan.close(cmd.what, ctx)
            // ---- team meg: every setting and Home's layout, worked out from the stored settings (PrefPlan, HomePlan) ----
            is MegCommand.SetPref -> PrefPlan.nearest(cmd, PrefPlan.plan(cmd.key, cmd.option, ctx.settings(), ctx.lang), ctx.lang)
            is MegCommand.AskPref -> PrefPlan.ask(cmd.key, ctx.settings(), ctx.lang)
            is MegCommand.StepPref -> PrefPlan.step(cmd.key, cmd.by, ctx.settings(), ctx.lang)
            is MegCommand.EditHome -> HomePlan.plan(cmd, ctx.settings()?.home, ctx.carData, if (cmd.op == HomeOp.Reset) emptyList() else ctx.apps(), ctx.lang)
            MegCommand.Cancel, MegCommand.No -> Outcome.Close
            // Her last words live in the controller, which answers this before planning; here (a chat's own act) there is nothing to add.
            MegCommand.SayAgain -> Outcome.Pass(r.notSure())
            // "Yes", "the second one" with no question asked: most likely an answer to something she said in the chat.
            MegCommand.Yes, is MegCommand.Pick -> Outcome.Pass(r.notSure())
            // Screen control runs outside the planner (MegScreen); planned, there is no screen to work.
            MegCommand.ReadScreen, is MegCommand.ScreenTask -> Outcome.Say(ScreenTalk.says(ScreenEnd(ScreenWhy.OFF, ""), ctx.lang))
        }
    }

    private fun addStop(nav: NavSession, query: String, r: Replies): Outcome {
        if (nav.stops.size >= NavSession.MAX_STOPS) return Outcome.Say(r.tooManyStops(NavSession.MAX_STOPS))
        val next = nav.withStop(query)
        return Outcome.Done(listOf(navigateEffect(next)), r.stopAdded(query, nav.label), nav = next)
    }

    /**
     * The driver's answer to [q]: an ordinal, yes/no, or a name from the options. A new command instead of an answer ("next song"
     * while she asks "mobile or office?") is carried out, rather than asking the same question again.
     */
    fun answer(q: Question, text: String, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        val a = LocalGrammar.parseAnswer(text)
        if (Answers.turnsDown(q, a, text)) return Outcome.Say(r.okayLeftIt())
        return when (q) {
            is Question.PickContact -> pickContact(q, a, text, ctx, r)
            is Question.PickNumber -> pickNumber(q, a, text, ctx, r)
            Question.Destination -> Compound.destination(text, ctx, r)
            is Question.ReminderWhen -> ReminderPlan.answer(q, text, ctx)
            is Question.PickReminder -> ReminderPlan.pick(q, a, text, ctx)
            is Question.FuelLitres -> FuelPaidReplies(ctx.lang).answer(q, text, ctx)
            is Question.WriteMessage -> Compound.text(q.contact, MessageText.body(text), ctx, q.whatsApp)
            // The run that asked takes the answer itself (MegScreen); planned, it is no command.
            is Question.ScreenAsk -> Outcome.Pass(r.notSure())
            is Question.PickStop, is Question.Confirm, is Question.Try -> chosen(q, a, text, ctx, r)
        }
    }

    /** A yes or no ([Question.Confirm]), or which stop ([Question.PickStop]); a command of its own instead is planned as one. */
    private fun chosen(q: Question, a: MegCommand?, text: String, ctx: PlanContext, r: Replies): Outcome {
        if (q is Question.Try) return HelpPlan.answer(q, a, text, ctx)
        if (q is Question.PickStop) {
            return StopPick(ctx.lang).answer(q, a, text, ctx.nav) ?: newCommand(a, text, ctx) ?: Outcome.Ask(r.whichOne(), r.hintPick(), q)
        }
        val c = q as Question.Confirm
        return when {
            a == MegCommand.Yes || (a as? MegCommand.Pick)?.index == 0 -> plan(c.then, ctx)
            (a as? MegCommand.Pick)?.index == 1 -> Outcome.Say(RoutineReplies(ctx.lang).okay())
            else -> (if (a == null) RoadHelpPlan.answer(c.then, text, ctx) ?: Instead.of(c.then, text, ctx)?.let { plan(it, ctx) } else null)
                ?: newCommand(a, text, ctx)
                ?: Outcome.Ask(RoutineReplies(ctx.lang).yesOrNo(), r.hintYesNo(), c)
        }
    }

    private fun pickContact(q: Question.PickContact, a: MegCommand?, text: String, ctx: PlanContext, r: Replies): Outcome {
        // "the third", "the last one" point at a card; a name may be anyone's who matched, shown or not
        val shown = q.contacts.take(MAX_CHOICES)
        val pick = (a as? MegCommand.Pick)?.index?.let { shown.getOrNull(it) }
            ?: Answers.choice(shown.size, text) { s -> ContactMatch.match(s, q.contacts).singleOrNull()?.let(q.contacts::indexOf) }
                ?.let { q.contacts[it] }
            ?: ContactMatch.match(text, q.contacts).singleOrNull()
            ?: return newCommand(a, text, ctx) ?: Outcome.Ask(r.whichOne(), r.hintPick(), q)
        return if (q.message != null) Compound.text(pick, q.message, ctx, q.whatsApp) else dial(pick, r, q.type)
    }

    private fun pickNumber(q: Question.PickNumber, a: MegCommand?, text: String, ctx: PlanContext, r: Replies): Outcome {
        val nums = q.contact.byType()
        val num = (a as? MegCommand.Pick)?.index?.let { nums.getOrNull(it) }
            ?: SpokenNumberType.of(text)?.let { t -> q.contact.numbers.firstOrNull { it.type == t } }
            ?: Answers.choice(nums.size, text) { s -> nums.indices.firstOrNull { nums[it].type == SpokenNumberType.of(s) } }
                ?.let { nums[it] }
            ?: return newCommand(a, text, ctx) ?: Outcome.Ask(r.whichNumber(q.contact), r.hintNumber(q.contact), q)
        return Outcome.Done(listOf(Effect.Call(num.number)), r.calling(q.contact.name, num.type))
    }

    /** Not an answer at all but a command of its own, planned as a fresh turn; null when it is neither (then she asks again). */
    internal fun newCommand(a: MegCommand?, text: String, ctx: PlanContext): Outcome? =
        if (a != null) null else (LocalGrammar.parse(text) ?: Answers.afterLead(text)?.let { LocalGrammar.parse(it) })
            ?.let { plan(it.command, ctx.copy(lang = it.lang)) }

    private fun call(name: String, ctx: PlanContext, r: Replies): Outcome {
        // "call 98450 12345": a number said aloud is dialled, not looked up as a contact called "98450 12345".
        // "call nine eight four five ...": the same, read out in words.
        val digits = SpokenDigits.of(name)
        if (digits != null) return Outcome.Done(listOf(Effect.Call(digits)), r.callingNumber(PhoneFormat.pretty(digits)))
        // Without the permission the phone book reads empty: "I couldn't find Mom" would send the driver looking for a contact that is there.
        if (!ctx.contactsAllowed) return CallPlan.emergency(name, r) ?: Outcome.Say(r.noContactsAccess())
        val book = ctx.contacts()
        // "call Rahul mobile", "Rahul ko office pe": the kind of number said after the name, with the small words dropped. The whole
        // phrase is tried first, so a contact saved as "Ravi Office" is still found by its name.
        val (said, whole) = CallPlan.lookUp(name, book)
        val typed = if (whole.isEmpty()) SpokenNumberType.after(said) else null
        val found = typed?.let { ContactMatch.match(it.first, book) } ?: whole
        val asked = typed?.first ?: said
        return when {
            found.isEmpty() -> CallPlan.emergency(asked, r) ?: Outcome.Say(r.noContact(titleCase(asked)))
            found.size > 1 -> CallPlan.which(Question.PickContact(found, type = typed?.second), asked, r)
            // A near miss ("Raul" for Rahul, "Amit" for Ankit) rang the wrong person: she asks first, and a yes calls that contact.
            !ContactMatch.sure(asked, found[0]) -> CallPlan.confirm(found[0], typed?.second, r)
            else -> dial(found[0], r, typed?.second)
        }
    }

    /** Calls [c]: the number of [type] when one was said and the contact has it, the only kind it has, or asks which. */
    private fun dial(c: Contact, r: Replies, type: NumberType? = null): Outcome {
        val n = type?.let { t -> c.numbers.firstOrNull { it.type == t } }
            ?: c.numbers.takeIf { ns -> ns.map { it.type }.distinct().size <= 1 }?.first()
            ?: return Outcome.Ask(r.whichNumber(c), r.hintNumber(c), Question.PickNumber(c))
        return Outcome.Done(listOf(Effect.Call(n.number)), r.calling(c.name, n.type))
    }


    fun titleCase(s: String) = s.trim().split(' ').filter { it.isNotEmpty() }
        .joinToString(" ") { w -> if (w in ACRONYMS) w.uppercase() else w.replaceFirstChar { it.uppercase() } }
    private val ACRONYMS = setOf("atm", "hp", "mg", "itc", "ub", "hsr", "btm", "jp", "iit", "iim", "hdfc", "icici", "sbi")
}

/**
 * The kind of number named in an answer to "mobile or office?". "Mobile nahi, office" and "not the mobile, the office" name the
 * office: a type word with a no right after it (or a not before it) is the one not wanted, and of the rest the last one said wins,
 * as a driver who corrects themselves says the right one last. Whole words only: "network" is not "work".
 */
object SpokenNumberType {
    fun of(text: String): NumberType? {
        val w = text.lowercase().replace(NOT_A_LETTER, " ").trim().split(' ')
        return WORDS.flatMap { (type, names) -> names.flatMap { name -> wanted(w, name.split(' ')).map { it to type } } }
            .maxByOrNull { it.first }?.second
    }

    /**
     * "rahul mobile", "rahul ko office pe", "mom on her mobile", "rahul s work": the name and the kind of number said after it (the
     * recogniser drops "on his"). Null when no kind ends the phrase or nothing is left of the name.
     */
    fun after(name: String): Pair<String, NumberType>? {
        val w = name.lowercase().replace(NOT_A_LETTER, " ").trim().split(' ').toMutableList()
        while (w.size > 1 && w.last() in TAIL) w.removeAt(w.lastIndex)
        val type = WORDS.entries.firstOrNull { (_, names) -> w.last() in names }?.key ?: return null
        w.removeAt(w.lastIndex)
        while (w.isNotEmpty() && w.last() in LINK) w.removeAt(w.lastIndex)
        // "the office", "a mobile": an article is nobody's name
        return w.joinToString(" ").takeIf { it.isNotEmpty() && it !in ARTICLES }?.let { it to type }
    }

    private val ARTICLES = setOf("the", "a", "an")
    private val TAIL = setOf("pe", "par", "number", "wala", "phone", "पे", "पर")
    private val LINK = setOf("on", "at", "his", "her", "their", "s", "ko", "ke", "ka", "ki", "को", "के", "का")

    /** Where [name] is said in [w] and not turned down. */
    private fun wanted(w: List<String>, name: List<String>): List<Int> =
        w.indices.filter { i -> w.subList(i, minOf(w.size, i + name.size)) == name && !negated(w, i, i + name.size) }

    /** "mobile nahi", "mobile wala nahi", "not mobile", "not the mobile". */
    private fun negated(w: List<String>, start: Int, end: Int): Boolean {
        val after = w.drop(end).dropWhile { it in FILLER }.firstOrNull()
        val before = w.take(start).dropLastWhile { it in FILLER }.lastOrNull()
        return after in AFTER_NO || before in BEFORE_NO
    }

    private val NOT_A_LETTER = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private val FILLER = setOf("the", "a", "that", "one", "wala", "wali", "wale", "number", "pe", "par")
    private val AFTER_NO = setOf("nahi", "nahin", "not", "mat", "नहीं", "नही")
    /** Only "not": "no, the office" and "office nahi, mobile" put their no before the one that is wanted. */
    private val BEFORE_NO = setOf("not")
    private val WORDS = mapOf(
        NumberType.Mobile to listOf("mobile", "cell", "personal", "मोबाइल"),
        NumberType.Work to listOf("work", "office", "ofis", "ऑफिस", "दफ्तर"),
        NumberType.Home to listOf("home", "ghar", "landline", "घर"),
        NumberType.Other to listOf("other", "doosra number", "दूसरा"),
    )
}

/** One number per type, in the order stored (the first mobile, the first office...). */
private fun navigateEffect(nav: NavSession) =
    Effect.OpenUrl(nav.url(), TaskSpecs.GOOGLE_MAPS, fallback = TaskSpecs.googleNavigation(nav.destination), nav = nav)

fun Contact.byType(): List<PhoneNumber> = numbers.distinctBy { it.type }

fun NumberType.label() = when (this) { NumberType.Mobile -> "Mobile"; NumberType.Work -> "Office"; NumberType.Home -> "Home"; NumberType.Other -> "Other" }
