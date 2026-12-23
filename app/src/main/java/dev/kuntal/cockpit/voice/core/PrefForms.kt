package dev.kuntal.cockpit.voice.core

/**
 * What the chat model is told it may send to change a setting (ActForms' "setting"), written from [PrefTable] and checked against
 * the grammar as it is written: only a phrase that parses back to that very choice is advertised, so the model's list and her
 * grammar cannot drift apart (qa-voice v52: "engine sound on" was offered and did nothing). Rows the build hides are left out.
 */
object PrefForms {
    /** Each shown setting's phrases, one per choice ("clock 24 hour", "turn off chat"); for a run of figures the two ends. */
    val phrases: Map<String, List<String>> by lazy {
        PrefTable.ALL.filter { it.shown() }.associate { spec -> spec.key to choices(spec).mapNotNull { o -> phrase(spec, o) } }
    }

    /** The note after the form: "clock 24 hour|12 hour; motion full|reduced; redline <3000-9000>; ...". */
    val note: String by lazy {
        PrefTable.ALL.filter { it.shown() }.joinToString("; ") { spec ->
            val p = phrases[spec.key].orEmpty()
            if (numeric(spec)) "${p.firstOrNull()?.substringBeforeLast(' ')} <${spec.options.first().id}-${spec.options.last().id}>"
            else p.joinToString(" | ")
        }
    }

    private fun numeric(spec: PrefSpec) = spec.options.size > FEW && spec.options.all { it.id.toIntOrNull() != null }

    private fun choices(spec: PrefSpec): List<PrefOption> = if (numeric(spec)) listOf(spec.options.first(), spec.options.last()) else spec.options

    /** The first of "<name> <word>" / "turn on <name>" that the grammar reads back as this very choice; null when none does. */
    private fun phrase(spec: PrefSpec, o: PrefOption): String? {
        val tries = spec.names.take(NAMES).flatMap { n ->
            val verbs = if (o.id == "on" || o.id == "off") listOf("turn ${o.id} $n", "turn ${o.id} the $n") else emptyList()
            verbs + o.words.map { w -> "$n $w" } + o.words.map { w -> "set $n to $w" }
        }
        return tries.firstOrNull { LocalGrammar.parse(it, Lang.En)?.command == MegCommand.SetPref(spec.key, o.id) }
    }

    private const val FEW = 6
    private const val NAMES = 2
}
