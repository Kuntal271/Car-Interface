package dev.kuntal.cockpit.voice.core

/** What a button that spends money costs, as far as the screen says (night M51): never a guess. */
object ScreenCost {
    /**
     * What pressing [pressed] costs, as she says it ("486 rupees"): the amount on the button itself, else the one the screen marks as
     * the total. [Cost.Unclear] when the screen shows amounts and marks none, or marks two different ones; null when it shows none.
     */
    fun of(pressed: List<ScreenItem>, look: ScreenLook): Cost? {
        val own = pressed.flatMap { p -> amounts(p.label) }.distinct()
        if (own.isNotEmpty()) return one(own)
        for (marks in listOf(GRAND, TOTAL)) {
            val found = look.items.filter { i -> !i.hidden && marks.containsMatchIn(i.label) && !PART_TOTAL.containsMatchIn(i.label) }
                .flatMap { t -> amounts(t.label).ifEmpty { beside(t, look) } }.distinct()
            if (found.isNotEmpty()) return one(found)
        }
        return Cost.Unclear.takeIf { look.items.any { i -> amounts(i.label).isNotEmpty() } }
    }

    sealed interface Cost {
        data class Of(val amount: String) : Cost
        data object Unclear : Cost
    }

    private fun one(sums: List<String>): Cost = sums.singleOrNull()?.let { Cost.Of(it) } ?: Cost.Unclear

    /** The amount on the same line as [t]: the nearest item to its right with one. */
    private fun beside(t: ScreenItem, look: ScreenLook): List<String> = look.items
        .filter { i -> i.id != t.id && i.box.centerY in t.box.top..t.box.bottom && i.box.left >= t.box.left && amounts(i.label).isNotEmpty() }
        .minByOrNull { it.box.left }?.let { i -> amounts(i.label) }.orEmpty()

    private fun amounts(label: String): List<String> = AMOUNT.findAll(label).map { m -> m.groupValues[1].trimEnd(',').removeSuffix(".00") }.toList()

    /** Words that spend money: she says how much, when the screen does. */
    val SPENDS = Regex("(?i)(?<!\\p{L})(pay|buy|order|checkout|purchase|book|recharge|donate|transfer|subscribe|request ride|kharido|भुगतान|खरीदें)(?!\\p{L})")
    private val AMOUNT = Regex("(?i)${ScreenGate.MONEY}")
    private val GRAND = Regex("(?i)\\b(grand total|to pay|total payable|amount payable|you pay|order total)\\b")
    private val TOTAL = Regex("(?i)\\b(total|amount|fare)\\b")
    private val PART_TOTAL = Regex("(?i)\\b(item total|sub ?total|items total|total savings|total saved|you saved)\\b")
}
