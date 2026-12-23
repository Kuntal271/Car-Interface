package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SavedKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Set this as home": the phrases, what never lands there, and her words for each answer of the map (lead's round 3, B). */
class SavePlaceTest {
    private fun parse(s: String) = LocalGrammar.parse(s)?.command

    @Test fun homeAndOfficeByEveryWording() {
        val home = listOf(
            "set this as home", "save this place as home", "set this as my home", "make this my home", "mark this location as home",
            "save my current location as home", "set here as home", "save home here", "set my home to this place", "this is my home",
            "this is my new home", "my home is here", "please set this as home", "set this as home please",
            "isko ghar set karo", "isko ghar set kar do", "yahi mera ghar hai", "ye mera ghar hai", "yahan ghar save karo",
            "is jagah ko ghar bana do", "mera ghar yahi hai", "ghar yahan set karo", "isko mera ghar save kar do",
        )
        val office = listOf(
            "save this place as office", "set this as office", "set this as my work", "this place is my office".replace(" place", ""),
            "yahi mera office hai", "isko office set karo", "office yahan save kar do", "save my office here", "make this my workplace",
            "yahan daftar set karo",
        )
        home.forEach { assertEquals(it, MegCommand.SaveHere(SavedKind.Home), parse(it)) }
        office.forEach { assertEquals(it, MegCommand.SaveHere(SavedKind.Work), parse(it)) }
    }

    /** "Take me home", the launcher's Home and Home's layout keep their meaning. */
    @Test fun neverTheDriveHomeTheHomeScreenOrHomesLayout() {
        listOf(
            "take me home", "go home", "home", "home screen", "open home", "set home", "home le chalo", "ghar chalo", "navigate home",
            "put spotify on home", "reset home", "set this as home screen", "remove this from home", "mera ghar kahan hai",
            "how far is home", "this is my favourite song", "save this", "remember i parked here", "set the destination home",
        ).forEach { s -> assertFalse(s, parse(s) is MegCommand.SaveHere) }
        assertEquals(MegCommand.Navigate("home"), parse("take me home"))
    }

    @Test fun withNothingSavedTheMapSavesIt() {
        val out = Planner.plan(MegCommand.SaveHere(SavedKind.Home), PlanContext(Lang.En, inAppNav = true))
        assertEquals(Outcome.Done(listOf(Effect.SaveHere(SavedKind.Home, false)), "Done, this place is saved as Home."), out)
    }

    /** One saved already: she asks, and only a yes replaces it. */
    @Test fun withOneSavedSheAsksFirst() {
        val ctx = PlanContext(Lang.En, inAppNav = true, saved = { k -> if (k == SavedKind.Work) "Prestige Tech Park" else null })
        val ask = Planner.plan(MegCommand.SaveHere(SavedKind.Work), ctx) as Outcome.Ask
        assertEquals("Office is saved as Prestige Tech Park. Replace it with this place?", ask.says)
        val q = ask.question as Question.Confirm
        assertEquals(MegCommand.SaveHere(SavedKind.Work, replace = true), q.then)
        assertEquals(Outcome.Done(listOf(Effect.SaveHere(SavedKind.Work, true)), "Done, this place is saved as Office."), Planner.plan(q.then, ctx))
        assertTrue(Planner.plan(MegCommand.SaveHere(SavedKind.Home), ctx) is Outcome.Done)
    }

    @Test fun withoutOurMapSheSaysSoAndNothingIsSaved() {
        val out = Planner.plan(MegCommand.SaveHere(SavedKind.Home), PlanContext(Lang.En, inAppNav = false))
        assertTrue("$out", out is Outcome.Say && "Google Maps" in out.says)
    }

    /** Every answer of the map in words; no fix is said as numbers. */
    @Test fun eachAnswerOfTheMapInHerWords() {
        val r = SaveHereReplies(Lang.En)
        val here = Destination("Saved here, 23 Dec", "", LatLon(12.97, 77.6))
        assertNull(r.say(SaveHere.Saved(here), SavedKind.Home))
        assertEquals("Home is already saved as Indiranagar. I haven't changed it.",
            r.say(SaveHere.Taken(Destination("Indiranagar", "", LatLon(12.97, 77.64))), SavedKind.Home))
        listOf(SaveHere.NoFix, SaveHere.Stale, SaveHere.Rough(85f), SaveHere.NotHere).forEach { a ->
            val said = r.say(a, SavedKind.Work)!!
            assertTrue(said, "haven't saved" in said || "can't save" in said || "precise" in said)
            assertFalse("no figures: $said", said.any { it.isDigit() })
        }
        SaveHereReplies(Lang.Hi).say(SaveHere.Rough(85f), SavedKind.Home)!!.let { assertFalse(it, it.any(Char::isDigit)) }
    }

    @Test fun theChatModelHasItsForm() {
        assertEquals("save_here", ActForms.of(MegCommand.SaveHere(SavedKind.Home)))
        assertEquals(listOf(MegCommand.SaveHere(SavedKind.Work)), ActForms.parse(listOf("set this as office")))
    }
}
