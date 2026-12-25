package dev.kuntal.cockpit.ui.theme

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontFamily

/**
 * What a look changes besides its colours (docs/DESIGN.md, Skins). Every part may be left out: a look without [art] still has its own
 * [shape] and [backdrop], drawn in code. Shared components ask the palette for its skin; no screen knows a look by name.
 */
@Immutable
class Skin(
    val name: String,                                    // the word beside the emblem on Home
    val shape: SkinShape? = null,                        // how cards, keys and bars are made; null = flat with rounded corners
    val backdrop: Backdrop? = null,                      // drawn in code behind every screen
    val font: FontFamily? = null,                        // lettering for big words and numbers only (displayFont)
    val wide: Boolean = false,                           // its letters are wide: long titles beside a picture are set smaller
    @RawRes val icons: Int? = null,                      // its own icon family, filled shapes on a 24 grid
    val art: SkinArt? = null,                            // its drawings
    val scene: SceneArt? = null,                         // a picture that fills Home, in place of its cards
    val night: (() -> Palette)? = null,                  // the look after dark, for one that is light by day; null = its own colours, dimmed
    val scenery: Float = if (scene != null) .2f else .4f,          // how strong its picture stands behind the other screens; labels lie on it
) {
    /** Something is drawn behind every screen, out to the display's edges: the status bar and the dock lie on it and have no ground of their own. */
    val behind: Boolean get() = backdrop != null || art != null || scene != null

    /** The drawings that fill the screen the moment the look is put on: they are ready before its colours change. */
    internal val first: List<Int> get() = scene?.let { listOfNotNull(it.back, it.fore, art?.scenery?.border) }
        ?: art?.let { listOfNotNull(it.scenery.scene, it.scenery.tone, it.scenery.border) }.orEmpty()

    /** Every drawing of this look: while it is on they are kept, those of other looks only for a while (SkinArtCache). */
    internal val drawings: Set<Int> by lazy { (first + art?.all.orEmpty()).toSet() }
}

/** A look's drawings, as resource ids. The sources are in art/<theme>; what each one is for is in docs/DESIGN.md. */
@Immutable
class SkinArt(
    @DrawableRes val emblem: Int, val figures: Figures, val boot: Boot, val gauge: Gauge, val scenery: Scenery,
    val badges: Badges, val companion: Companion,
) {
    internal val all: List<Int> get() = listOfNotNull(
        emblem, figures.hero, figures.wide, figures.standby, boot.before, boot.after, gauge.face, gauge.needle,
        scenery.scene, scenery.tone, scenery.corner, scenery.border, badges.heat, badges.battery, badges.fuel, badges.route, badges.phone, badges.camera,
        companion.idle, companion.listen, companion.think, companion.talk,
    )

    /** The main figure (Home), a second, wilder picture (Media) and a quiet one (standby); [framed]: standby has its own edge all round. */
    @Immutable class Figures(val hero: Int, val wide: Int, val standby: Int, val framed: Boolean = false, val moon: Moon? = null)

    /** Where the full moon of the standby picture is, on its 620 x 720 drawing, and the [night] round it: its dark side is laid over it. */
    @Immutable class Moon(val x: Float, val y: Float, val r: Float, val night: Color)

    /** Start-up's before and after: a sealed letter, an open one. */
    @Immutable class Boot(val before: Int, val after: Int)
    /** [needleLen]: how long the needle is on the 700 px face; a long one covers the numeral it passes. */
    @Immutable class Gauge(val face: Int, val needle: Int, val needleLen: Float = 170f)

    /** Which corners of a big card carry the ornament. It is drawn for the top left and mirrored into the others. */
    enum class Corners(internal val sides: List<Pair<Float, Float>>) {
        TopLeft(listOf(1f to 1f)), TopRight(listOf(-1f to 1f)), All(listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f))
    }

    /** Along the bottom of every screen, falling from its top right corner, in the corners of big cards ([at]), and
     *  the repeating strip under the status bar. */
    @Immutable class Scenery(val scene: Int, val tone: Int, val corner: Int? = null, val border: Int? = null, val at: Corners = Corners.TopLeft)

    /** The six things a label may show as a small picture instead of an icon. */
    @Immutable class Badges(val heat: Int, val battery: Int, val fuel: Int, val route: Int, val phone: Int, val camera: Int)

    /** Meg in this world, by what she is doing; [scale] makes up for the margin round the drawing. */
    @Immutable class Companion(val idle: Int, val listen: Int, val think: Int, val talk: Int, val scale: Float = 1f)
}

/** How a look makes its surfaces. Each function works out its paths once per size and returns what to draw. */
interface SkinShape {
    fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit
    fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit

    /** The part of a bar from [a] to [b] px; [lit] is false for the empty rest. [path] is the caller's, reused every frame. */
    fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean)

    /** The outline a picture is cut to. */
    fun CacheDrawScope.page(): Path
}

fun interface Backdrop {
    fun CacheDrawScope.behind(p: Palette): DrawScope.() -> Unit
}
