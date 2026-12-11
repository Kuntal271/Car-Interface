package dev.kuntal.cockpit.voice.core

/** Something Meg does to the app or hands to another app. voice/android carries these out. */
sealed interface Effect {
    data class OpenScreen(val screen: String) : Effect
    data class SetVolume(val level: Int) : Effect
    data class StepVolume(val step: Int) : Effect
    data class Media(val op: MediaOp) : Effect
    /** Open a URL in a given app ([pkg]) or whichever handles it: used for Maps navigation. */
    data class OpenUrl(val url: String, val pkg: String? = null, val fallback: String? = null) : Effect
    data class Call(val number: String) : Effect
    data class PlayFromSearch(val query: String, val pkg: String) : Effect
    data object StopNavigation : Effect
}

/** A choice or yes/no Meg asks about, answered by voice. */
sealed interface Question {
    val options: List<Option> get() = emptyList()
    data class PickContact(val contacts: List<Contact>) : Question {
        override val options get() = contacts.take(3).map { Option(it.name, it.numbers.first().type.label()) }
    }
    data class PickNumber(val contact: Contact) : Question {
        override val options get() = contact.byType().take(3).map { Option(it.type.label(), PhoneFormat.pretty(it.number)) }
    }
}

data class Option(val title: String, val detail: String)

sealed interface Outcome {
    /** Do [effects], say [says]. [nav] is the navigation session after this turn (unchanged when null and [clearNav] is false). */
    data class Done(val effects: List<Effect>, val says: String, val nav: NavSession? = null, val clearNav: Boolean = false) : Outcome
    data class Ask(val says: String, val hint: String, val question: Question) : Outcome
    data class Say(val says: String) : Outcome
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
)

const val MAX_VOLUME_DEFAULT = 30

/**
 * Turns an understood command into effects and one short reply, or a question (docs/VOICE.md 3.5, 4.7). Pure: every flow, from
 * "Aarav ko call karo" with two Aaravs to "raste mein petrol pump" with no trip running, is a JVM test.
 */
object Planner {
    /** At most this many answer cards: three fit across the screen and are easy to say ("first", "second", "third"). */
    private const val MAX_CHOICES = 3

    fun plan(cmd: MegCommand, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        return when (cmd) {
            is MegCommand.OpenScreen -> Outcome.Done(listOf(Effect.OpenScreen(cmd.screen)), r.opened(cmd.screen))
            is MegCommand.Volume -> if (cmd.level != null) {
                val v = cmd.level.coerceIn(0, ctx.volumeMax)
                Outcome.Done(listOf(Effect.SetVolume(v)), if (v == 0) r.muted() else r.volume(v))
            } else Outcome.Done(listOf(Effect.StepVolume(cmd.step)), if (cmd.step > 0) r.louder() else r.quieter())
            is MegCommand.Media -> Outcome.Done(listOf(Effect.Media(cmd.op)), r.media(cmd.op))
            is MegCommand.Navigate -> {
                val nav = NavSession(cmd.query, titleCase(cmd.query))
                Outcome.Done(listOf(navigateEffect(nav)), r.navigating(nav.label), nav = nav)
            }
            is MegCommand.AddStop -> {
                val nav = ctx.nav ?: return Outcome.Say(r.noTrip())
                val next = nav.withStop(cmd.query)
                Outcome.Done(listOf(navigateEffect(next)), r.stopAdded(cmd.query, nav.label), nav = next)
            }
            MegCommand.StopNavigation -> if (ctx.nav == null) Outcome.Say(r.noTrip())
                else Outcome.Done(listOf(Effect.StopNavigation, Effect.OpenScreen("home")), r.navStopped(), clearNav = true)   // 4.7: clears it, back to Home
            is MegCommand.Call -> call(cmd.name, ctx, r)
            is MegCommand.PlayMusic -> Outcome.Done(listOf(Effect.PlayFromSearch(cmd.query, ctx.musicApp)), r.playing(titleCase(cmd.query)))
            MegCommand.Cancel, MegCommand.No -> Outcome.Close
            MegCommand.Yes, is MegCommand.Pick -> Outcome.Say(r.notSure())
        }
    }

    /**
     * The driver's answer to [q]: an ordinal, yes/no, or a name from the options. A new command instead of an answer ("next song"
     * while she asks "mobile or office?") is carried out, rather than asking the same question again.
     */
    fun answer(q: Question, text: String, ctx: PlanContext): Outcome {
        val r = Replies(ctx.lang)
        val a = LocalGrammar.parseAnswer(text)
        if (a == MegCommand.Cancel || a == MegCommand.No) return Outcome.Say(r.okayLeftIt())
        return when (q) {
            is Question.PickContact -> {
                val pick = (a as? MegCommand.Pick)?.index?.let { q.contacts.getOrNull(it) }
                    ?: ContactMatch.match(text, q.contacts).singleOrNull()
                    ?: return newCommand(a, text, ctx) ?: Outcome.Ask(r.whichOne(), r.hintPick(), q)
                dial(pick, r)
            }
            is Question.PickNumber -> {
                val n = text.lowercase()
                val num = (a as? MegCommand.Pick)?.index?.let { q.contact.byType().getOrNull(it) }
                    ?: q.contact.numbers.firstOrNull { p -> TYPE_WORDS[p.type].orEmpty().any { it in n } }
                    ?: return newCommand(a, text, ctx) ?: Outcome.Ask(r.whichNumber(q.contact), r.hintNumber(q.contact), q)
                Outcome.Done(listOf(Effect.Call(num.number)), r.calling(q.contact.name, num.type))
            }
        }
    }

    /** Not an answer at all but a command of its own, planned as a fresh turn; null when it is neither (then she asks again). */
    private fun newCommand(a: MegCommand?, text: String, ctx: PlanContext): Outcome? =
        if (a != null) null else LocalGrammar.parse(text)?.let { plan(it.command, ctx.copy(lang = it.lang)) }

    private fun call(name: String, ctx: PlanContext, r: Replies): Outcome {
        val found = ContactMatch.match(name, ctx.contacts())
        return when {
            found.isEmpty() -> Outcome.Say(r.noContact(titleCase(name)))
            found.size > 1 -> Question.PickContact(found.take(MAX_CHOICES)).let {
                Outcome.Ask(r.severalContacts(found.size.coerceAtMost(MAX_CHOICES), titleCase(name)), r.hintPick(), it)
            }
            else -> dial(found[0], r)
        }
    }

    private fun dial(c: Contact, r: Replies): Outcome =
        if (c.numbers.map { it.type }.distinct().size <= 1) Outcome.Done(listOf(Effect.Call(c.numbers[0].number)), r.calling(c.name, c.numbers[0].type))
        else Outcome.Ask(r.whichNumber(c), r.hintNumber(c), Question.PickNumber(c))

    private fun navigateEffect(nav: NavSession) = Effect.OpenUrl(nav.url(), TaskSpecs.GOOGLE_MAPS, fallback = TaskSpecs.googleNavigation(nav.destination))

    fun titleCase(s: String) = s.trim().split(' ').filter { it.isNotEmpty() }
        .joinToString(" ") { w -> if (w in ACRONYMS) w.uppercase() else w.replaceFirstChar { it.uppercase() } }
    private val ACRONYMS = setOf("atm", "hp", "mg", "itc", "ub", "hsr", "btm", "jp", "iit", "iim")

    private val TYPE_WORDS = mapOf(
        NumberType.Mobile to listOf("mobile", "cell", "personal", "मोबाइल"),
        NumberType.Work to listOf("work", "office", "ofis", "ऑफिस", "दफ्तर"),
        NumberType.Home to listOf("home", "ghar", "landline", "घर"),
        NumberType.Other to listOf("other", "doosra number", "दूसरा"),
    )
}

/** One number per type, in the order stored (the first mobile, the first office...). */
fun Contact.byType(): List<PhoneNumber> = numbers.distinctBy { it.type }

fun NumberType.label() = when (this) { NumberType.Mobile -> "Mobile"; NumberType.Work -> "Office"; NumberType.Home -> "Home"; NumberType.Other -> "Other" }
