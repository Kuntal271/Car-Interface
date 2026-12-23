package dev.kuntal.cockpit.perf

import kotlin.math.roundToInt

/**
 * Smoothness you can read on the phone (backlog 19): the last minute of use, as Settings > About shows it. [FrameMeter] hands over the
 * frames of each 5 s report it already makes ([add]: a histogram, once per report, never per frame); idle stretches send nothing,
 * so "the last minute" is a minute of use, not of clock. [read] is taken when About opens, so the page's own frames are never the answer.
 */
object Smoothness {
    const val BIN_MS = 0.1
    const val BINS = 500                 // 0 to 50 ms in 0.1 ms steps; the last bin holds everything slower
    const val TARGET_MS = 8.0            // the owner's figure: what 120 Hz allows
    const val MIN_FRAMES = 300           // fewer and one hiccup is the whole answer
    private const val WINDOWS = 12       // twelve 5 s reports: a minute

    /** One report's frames: their histogram, the screen in front, and whether effects were reduced to keep up. */
    class Window(val bins: IntArray, val screen: String, val reduced: Boolean) {
        val count: Int = bins.sum()
    }

    private val windows = ArrayDeque<Window>()

    /** The meter runs on this device ([FrameMeter.start]). */
    @Volatile var timings = false

    /** The screen's refresh rate, or 0 when unknown. */
    @Volatile var refreshHz = 0f

    @Synchronized fun add(bins: IntArray, screen: String, reduced: Boolean) {
        val w = Window(bins.copyOf(), screen, reduced)
        if (w.count == 0) return                                    // nothing drawn: not use
        windows.addLast(w)
        while (windows.size > WINDOWS) windows.removeFirst()
    }

    @Synchronized fun read(): Report = Report.of(windows.toList(), timings, refreshHz)

    @Synchronized fun clearForTest() { windows.clear(); timings = false; refreshHz = 0f }

    /** What About says. Every figure is from measured frames; with too few, or none, it says so instead. */
    data class Report(
        val frames: Int, val underTarget: Int?, val medianMs: Double?, val p99Ms: Double?, val slowest: String?, val reduced: Boolean,
        val timings: Boolean, val refreshHz: Float,
    ) {
        val enough: Boolean get() = frames >= MIN_FRAMES

        /** "Smooth: 99 of 100 frames under 8 ms", or why there is no figure. */
        fun headline(): String = when {
            !timings -> "This device gives no frame timings, so there is nothing to show"
            frames == 0 -> "No frames measured yet: use the app for a minute, then open About again"
            !enough -> "Too few frames to say ($frames measured, $MIN_FRAMES needed): use the app a little longer"
            else -> (if ((underTarget ?: 0) >= SMOOTH_OF_100) "Smooth" else "Uneven") + ": ${underTarget ?: 0} of 100 frames under ${TARGET_MS.roundToInt()} ms"
        }

        /** Median, 99th percentile, the slowest screen and whether effects were reduced; null without a headline figure. */
        fun detail(): String? {
            if (!enough || medianMs == null || p99Ms == null) return null
            val slow = slowest?.let { ", slowest on $it" }.orEmpty()
            val eased = if (reduced) ". Effects were reduced to keep up" else ". Effects stayed full"
            return "Last minute of use: median ${ms(medianMs)}, 99th percentile ${ms(p99Ms)}$slow$eased"
        }

        /** The limit of this screen, said plainly when it is not 120 Hz. */
        fun limit(): String? {
            if (refreshHz <= 0f) return null
            val hz = refreshHz.roundToInt()
            if (hz >= HZ_120) return null
            return "This screen shows $hz frames a second: it can't show one faster than ${ms(MS_PER_S / hz)}. " +
                "${TARGET_MS.roundToInt()} ms is what 120\u00a0Hz needs; here it is headroom"
        }

        companion object {
            private const val SMOOTH_OF_100 = 99
            private const val MS_PER_S = 1000.0
            private const val HZ_120 = 119
            private const val PCT = 100.0
            private const val P50 = 0.50
            private const val P99 = 0.99

            /** A figure in ms; beyond the scale (the last bin, 50 ms and slower) it says so instead of a number it never measured. */
            private fun ms(v: Double) = if (v.isInfinite()) "over ${(BINS * BIN_MS).roundToInt()} ms" else "%.1f ms".format(java.util.Locale.US, v)

            fun of(ws: List<Window>, timings: Boolean, hz: Float): Report {
                val all = IntArray(BINS).also { a -> ws.forEach { w -> w.bins.forEachIndexed { i, n -> a[i] += n } } }
                val n = all.sum()
                if (n < MIN_FRAMES) return Report(n, null, null, null, null, ws.any { it.reduced }, timings, hz)
                val under = (0 until (TARGET_MS / BIN_MS).roundToInt()).sumOf { all[it] }
                val slowest = ws.filter { it.screen.isNotBlank() }.groupBy { it.screen }
                    .mapValues { (_, list) -> pct(IntArray(BINS).also { a -> list.forEach { w -> w.bins.forEachIndexed { i, c -> a[i] += c } } }, P99) }
                    .maxByOrNull { it.value }?.key
                return Report(n, (PCT * under / n).toInt(), pct(all, P50), pct(all, P99), slowest, ws.any { it.reduced }, timings, hz)
            }

            /**
             * The nearest-rank percentile of a histogram, as the bin's upper edge (never better than measured); in the last bin, which
             * has no upper edge, infinity ("over 50 ms").
             */
            private fun pct(h: IntArray, q: Double): Double {
                val n = h.sum()
                val rank = kotlin.math.ceil(q * n).toInt().coerceAtLeast(1)
                var seen = 0
                h.forEachIndexed { i, c -> seen += c; if (seen >= rank) return if (i == BINS - 1) Double.POSITIVE_INFINITY else (i + 1) * BIN_MS }
                return Double.POSITIVE_INFINITY
            }
        }
    }
}
