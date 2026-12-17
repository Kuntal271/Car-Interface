package dev.kuntal.cockpit.voice.core

/**
 * A [ScreenLook] as the step model reads it: one compact line per item, `[id] kind "label" = value (tap, type, scroll)`, kept within
 * a budget with the items on screen and the ones she can act on first. A password field shows only that it is one: its label and
 * value never leave the unit. Whether a picture should go with the text ([wantsPicture]) is decided here too.
 */
object ScreenText {
    /** About 1,500 tokens: a busy screen's tree fits, a feed of hundreds of posts is cut. */
    const val BUDGET = 6_000
    /** Fewer labelled items than this and the tree says too little: a picture goes with it. */
    const val FEW_LABELS = 5
    private const val MAX_LABEL = 80
    private const val BIG_PART = 0.35

    /** Apps whose screen is mostly a picture: a map, a video. */
    private val PICTURE_APPS = setOf(
        "com.google.android.apps.maps", "com.google.android.youtube", "com.waze", "in.mapmyindia.maps", "com.netflix.mediaclient",
    )

    fun render(look: ScreenLook, budget: Int = BUDGET): String {
        val head = "App: ${look.app} (${look.pkg}), screen ${look.width}x${look.height}" +
            (if (look.secure) ", no picture allowed" else "") + "\n"
        val lines = look.items.associateWith { line(it, look) }
        // The most useful first (on screen and actionable or labelled), then the rest, until the budget is used; shown in screen order.
        val ranked = look.items.sortedBy { rank(it, look) }
        val kept = HashSet<ScreenItem>()
        var used = head.length
        for (i in ranked) {
            val n = lines.getValue(i).length + 1
            if (used + n > budget) break
            kept += i; used += n
        }
        val left = look.items.size - kept.size
        return head + look.items.filter { it in kept }.joinToString("\n") { lines.getValue(it) } +
            (if (left > 0) "\n($left more items not shown)" else "") + (if (look.items.isEmpty()) "(nothing readable on screen)" else "")
    }

    fun line(i: ScreenItem, look: ScreenLook? = null): String {
        if (i.hidden) return "[${i.id}] ${kind(i)} (password field: never read or typed into)"
        val label = i.label.replace('\n', ' ').trim().let { if (it.length > MAX_LABEL) it.take(MAX_LABEL) + "..." else it }
        val marks = listOfNotNull(
            "tap".takeIf { i.clickable }, "type".takeIf { i.editable }, "scroll".takeIf { i.scrollable }, "selected".takeIf { i.selected },
        )
        return buildString {
            append('[').append(i.id).append("] ").append(kind(i))
            if (label.isNotEmpty()) append(" \"").append(label.replace("\"", "'")).append('"')
            i.value?.takeIf { it.isNotEmpty() && it != i.label }?.let { append(" = \"").append(it.take(MAX_LABEL).replace("\"", "'")).append('"') }
            if (marks.isNotEmpty()) append(" (").append(marks.joinToString(", ")).append(')')
            if (look != null && !onScreen(i.box, look)) append(" [off screen]")
        }
    }

    /**
     * Whether a picture should go with the text: the tree says too little (few labelled items), most of the screen is one picture
     * (a map, a video), or the app is one of those. Never for an app that forbids screenshots.
     */
    fun wantsPicture(look: ScreenLook): Boolean {
        if (look.secure) return false
        val labelled = look.items.count { !it.hidden && it.label.isNotBlank() }
        val area = (look.width.toLong() * look.height).coerceAtLeast(1)
        val big = look.items.any { (it.kind == ItemKind.IMAGE || it.kind == ItemKind.OTHER) && part(it.box, area) > BIG_PART }
        return labelled < FEW_LABELS || look.pkg in PICTURE_APPS || big
    }

    /** One signature per screen, for the stuck check: the app and every item's kind, label and value, in order. */
    fun signature(look: ScreenLook): String = look.pkg + "|" + look.items.joinToString("|") { "${it.kind}:${it.label}:${it.value}:${it.selected}" }

    private fun part(b: Box, area: Long): Double = if (b.empty) 0.0 else (b.right - b.left).toLong() * (b.bottom - b.top) / area.toDouble()

    private fun rank(i: ScreenItem, look: ScreenLook): Int {
        val on = onScreen(i.box, look)
        val useful = i.clickable || i.editable || i.scrollable || i.label.isNotBlank() || i.hidden
        return (if (on) 0 else 2) + (if (useful) 0 else 1)
    }

    private fun onScreen(b: Box, look: ScreenLook) = !b.empty && b.right > 0 && b.bottom > 0 && b.left < look.width && b.top < look.height

    private fun kind(i: ScreenItem) = i.kind.name.lowercase()
}
