package dev.kuntal.cockpit.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.ui.theme.displayFont
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * The size, [size] or less, at which the widest of [figures] is no wider than [room] design px in the look's own lettering: the looks'
 * digits differ in width by half. Give the widest figures there can be, not the one now on show, or the size jumps as it changes. They
 * are measured as drawn, sign and point included: a font without a minus takes another's.
 */
@Composable
internal fun fitSize(size: Int, weight: FontWeight, room: Int, figures: List<String>): Int {
    val style = TextStyle(fontFamily = displayFont(size), fontWeight = weight, fontSize = size.sp, letterSpacing = 0.sp, fontFeatureSettings = Tabular.FEATURES)
    val m = rememberTextMeasurer()
    val d = LocalDensity.current
    return remember(style, d, room, figures) {
        val wide = figures.maxOf { m.measure(Tabular.of(it, style, m, d), style, softWrap = false).size.width } / d.density
        if (wide <= room) size else (size * room / wide).toInt()
    }
}

/**
 * Figures of one width in any font (night review L5). Seven world fonts have no tabular digits, so "tnum" did nothing in them and
 * a speed of 111 stood narrower than 188: the number shuffled sideways as it changed. Here each digit gets the spacing that makes
 * its cell as wide as the widest digit's. A font that is tabular already is left as it is.
 */
internal object Tabular {
    private val widths = ConcurrentHashMap<List<Any?>, FloatArray>()

    /** [text] in [style], its digits each set in a cell as wide as the widest digit. */
    fun of(text: String, style: TextStyle, m: TextMeasurer, d: Density): AnnotatedString {
        val w = widths(style, m, d)
        if (w.max() - w.min() < SAME_PX || text.none { it in '0'..'9' }) return AnnotatedString(text)
        val cell = cell(w)
        val base = baseSp(style)
        return buildAnnotatedString {
            for (c in text) {
                val extra = if (c in '0'..'9') cell - w[c - '0'] else 0f
                if (abs(extra) < SAME_PX) append(c) else withStyle(SpanStyle(letterSpacing = (base + with(d) { extra.toSp().value }).sp)) { append(c) }
            }
        }
    }

    /**
     * The one width every digit is given: the widest of 2 to 9. A round 0 can be far wider (Carter One's is .8 em, its 4 is .66), and
     * a cell that size spread every other number out; the 0 is drawn a little closer to its neighbours instead. The 1 is centred in it.
     */
    fun cell(w: FloatArray): Float = (2..9).maxOf { w[it] }

    /** How wide each of 0 to 9 is in [style], in px: ten in a row measured, so the rounding of one glyph to whole pixels is lost. */
    fun widths(style: TextStyle, m: TextMeasurer, d: Density): FloatArray =
        widths.getOrPut(listOf(style.fontFamily, style.fontWeight, style.fontSize, d.density, d.fontScale)) {
            val plain = style.copy(letterSpacing = 0.sp, fontFeatureSettings = FEATURES)
            FloatArray(DIGITS) { i -> m.measure(i.toString().repeat(RUN), plain, softWrap = false).size.width / RUN.toFloat() }
        }

    private fun baseSp(style: TextStyle): Float {
        val s: TextUnit = style.letterSpacing
        return when {
            !s.isSpecified -> 0f
            s.isSp -> s.value
            else -> s.value * style.fontSize.value                 // em
        }
    }

    /** Tabular digits where the font has them, and no kerning: Bangers drew 47 six px narrower than 11 at 176. */
    const val FEATURES = "\"tnum\", \"kern\" 0"
    private const val DIGITS = 10
    private const val RUN = 10
    private const val SAME_PX = .5f
}
