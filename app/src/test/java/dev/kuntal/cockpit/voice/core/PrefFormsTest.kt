package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings the chat model is told about are the ones her grammar takes, choice by choice (qa-voice v52). */
class PrefFormsTest {
    @Test fun everyShownChoiceIsAdvertisedInAFormThatParses() {
        val missing = PrefTable.ALL.filter { it.shown() }.flatMap { spec ->
            val n = PrefForms.phrases[spec.key].orEmpty().size
            val want = if (spec.options.size > 6 && spec.options.all { it.id.toIntOrNull() != null }) 2 else spec.options.size
            if (n == want) emptyList() else listOf("${spec.key}: $n of $want choices advertised (${PrefForms.phrases[spec.key]})")
        }
        assertEquals(missing.joinToString("\n"), 0, missing.size)
    }

    @Test fun everyAdvertisedPhraseParsesToItsSetting() {
        PrefForms.phrases.forEach { (key, ps) ->
            ps.forEach { p -> assertTrue("$p", (LocalGrammar.parse(p, Lang.En)?.command as? MegCommand.SetPref)?.key == key) }
        }
        assertTrue(ActForms.ALL.first { it.key == "setting" }.note.contains("engine sound"))
    }

    /** Backlog 7 built the speed and break reminders (Built.DRIVING): their rows are offered now, as every built row is. */
    @Test fun builtRowsAreOffered() {
        assertTrue(PrefForms.note, "break reminder" in PrefForms.note && "speed reminder" in PrefForms.note)
    }

    /** Every fixed choice of every form, split at "|", lands on its own form: what the model is told, she does. */
    @Test fun everyFixedAlternativeOfEveryFormParses() {
        val bad = ActForms.ALL.flatMap { f ->
            f.form.split(" | ").filter { '<' !in it }.mapNotNull { alt ->
                val c = LocalGrammar.parse(alt, Lang.En)?.command
                val k = c?.let { ActForms.of(if (it is MegCommand.Multi) it.parts.first() else it) }
                if (k == f.key) null else "${f.key}: \"$alt\" -> $c ($k)"
            }
        }
        assertEquals(bad.joinToString("\n"), 0, bad.size)
    }
}
