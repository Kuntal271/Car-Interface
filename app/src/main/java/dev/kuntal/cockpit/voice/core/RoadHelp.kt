package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.PlaceQuery

/*
 * Something went wrong on the road (night M32), answered on the unit: "accident ho gaya" and "bachao" offer the emergency number, "gaadi kharab ho
 * gayi" a mechanic, "main kahan hoon" says where the car is. She offers and never acts by herself: a misheard word must ring nobody.
 */

/** [Mechanic]: her own offer after a [Breakdown], never said by the driver. */
enum class RoadHelp { Accident, Breakdown, Mechanic, WhereAmI }

data class RoadHelpAsked(val what: RoadHelp) : HelpAsk

/** Where the car is now: a fix no older than two minutes, and the [area]'s name when it was looked up near here. */
data class HereFacts(val lat: Double, val lon: Double, val area: String? = null)

/** Whole sentences only: "is there an accident on the road" is about the traffic, "accident insurance" a paper. */
object RoadHelpPhrases {
    private const val CAR = "(?:(?:the|my|our|meri|hamari|humari) )?(?:car|gaadi|gadi)"
    private const val DONE = "(?: hai)?"
    private const val HELPERS = "(?:ambulance|police|fire brigade)"
    private val ACCIDENT = listOf(
        Regex("^(?:$CAR (?:ka |ki )?|mera |hamara |humara |yahan )?accident ho ?(?:gaya|gya|gayi)$DONE$"),
        Regex("^(?:i |we )(?:just |ve |have |ve just |have just )?(?:had|been in|met with|got into|crashed)(?: an| in an)?(?: accident| crash| the car)?$"),
        Regex("^(?:there s|there has|there is|there was)(?: been)? an accident(?: here)?$|^(?:accident|emergency|sos|it s an emergency|this is an emergency)$"),
        Regex("^(?:i |we )(?:need|want) (?:an |the )?$HELPERS(?: here)?$|^(?:get|send) (?:me |us )?(?:an |the )?$HELPERS$"),
        Regex("^(?:(?:mujhe|humein|hume|hamein) )?(?:koi )?(?:madad|help) (?:chahiye|chaiye|bhejo)$DONE$|^(?:koi )?(?:mujhe |humein )?bachao(?: bachao)*$"),
        Regex("^(?:koi )?$HELPERS(?: ko)? (?:bulao|bula do|bulaiye|bhejo|chahiye)$|^(?:gaadi|gadi|car) thuk ?(?:gayi|gai)$DONE$"),
    )
    private val BREAKDOWN = listOf(
        Regex("^$CAR (?:kharab|khraab|breakdown|band)(?: ho| pad)? ?(?:gayi|gai|gaya)$DONE$"),
        Regex("^$CAR (?:has |just |has just )?(?:broke|broken) down$|^(?:i |we )(?:ve |have )?(?:broke|broken) down$"),
        Regex("^$CAR (?:won t|wont|will not|does not|doesn t|is not|isn t) start(?:ing)?$|^$CAR (?:start|chalu) nahi(?: ho)? (?:rahi|raha|hoti|hota)$DONE$"),
        Regex("^(?:i |we )(?:ve |have )?(?:got )?a (?:flat tyre|flat tire|flat|puncture)$"),
        Regex("^(?:tyre|tire|gaadi|gadi)(?: ka)? ?puncture(?:d)?(?: ho)?(?: gaya| gayi)$DONE$"),
    )
    private val WHERE = setOf(
        "where am i", "where are we", "where am i right now", "where are we right now", "what place is this", "which place is this", "which area is this",
        "what area is this", "what s my location", "what is my location", "my location", "main kahan hoon", "main kahan hun", "main kahan hu",
        "mai kahan hoon", "mai kahan hun", "main kaha hoon", "main kaha hu", "hum kahan hain", "hum kahan hai", "hum kaha hain", "abhi hum kahan hain",
        "ye kaunsi jagah hai", "yeh kaunsi jagah hai", "ye kaun si jagah hai", "yeh kaun si jagah hai", "ye kaunsa area hai", "yeh kaunsa area hai",
    )

    fun parse(s: String): MegCommand? = when {
        s in WHERE -> RoadHelp.WhereAmI
        ACCIDENT.any { it.matches(s) } -> RoadHelp.Accident
        BREAKDOWN.any { it.matches(s) } -> RoadHelp.Breakdown
        else -> null
    }?.let(::RoadHelpAsked)
}

object RoadHelpPlan {
    fun plan(c: RoadHelpAsked, ctx: PlanContext): Outcome {
        fun t(en: String, hi: String) = if (ctx.lang == Lang.En) en else hi
        val r = Replies(ctx.lang)
        return when (c.what) {
            // the same offer as "call an ambulance", so there is one way to the emergency number
            RoadHelp.Accident -> (CallPlan.emergency("ambulance", r) as Outcome.Ask)
                .let { it.copy(says = t("Hazard lights on. ", "Hazard lights on kijiye. ") + it.says) }
            RoadHelp.Breakdown -> Outcome.Ask(
                t("Hazard lights on, and stand away from the traffic. Shall I look for a mechanic nearby?",
                    "Hazard lights on kijiye, traffic se door rahiye. Paas mein mechanic dhoondhoon?"),
                r.hintYesNo(), Question.Confirm(RoadHelpAsked(RoadHelp.Mechanic), t("Find a mechanic", "Mechanic dhoondho"), t("Not now", "Abhi nahi")),
            )
            // a car that cannot move wants a list of who is near, not a stop on the trip it was on
            RoadHelp.Mechanic -> near("mechanic", ctx)
            RoadHelp.WhereAmI -> Outcome.Say(ctx.here()?.let { h ->
                val at = String.format(java.util.Locale.US, "%.4f, %.4f", h.lat, h.lon)
                if (h.area != null) t("You're in ${h.area}. Position $at.", "Aap ${h.area} mein hain. Position $at.")
                else t("I don't have this area's name. Your position is $at.", "Is jagah ka naam nahi pata. Position $at hai.")
            } ?: t("I can't tell: there's no GPS fix right now.", "Pata nahi: abhi GPS fix nahi hai."))
        }
    }

    /**
     * The offer of a mechanic answered in the card's own words ("find a mechanic", "haan mechanic dhoondho") or with another who can help
     * ("puncture shop"): looked for nearby like a yes, not made a stop on the trip. Null when [then] is no such offer or [text] says neither.
     */
    fun answer(then: MegCommand, text: String, ctx: PlanContext): Outcome? {
        if (then != RoadHelpAsked(RoadHelp.Mechanic)) return null
        val said = LocalGrammar.normalize(text).replace(YES_LEAD, "")
        val query = when (val c = LocalGrammar.parse(said)?.command) {
            is MegCommand.FindNearby -> c.query
            null -> said
            else -> return null
        }
        return if (PlaceQuery.of(query).osmType == REPAIR) near(query, ctx) else null
    }

    private fun near(what: String, ctx: PlanContext): Outcome = Planner.plan(MegCommand.FindNearby(what), ctx.copy(nav = null))

    private const val REPAIR = "car_repair"
    private val YES_LEAD = Regex("^(?:(?:yes|yeah|yep|sure|ok|okay|haan|han|ji|please|theek hai|हाँ|हां|जी) )+")
}
