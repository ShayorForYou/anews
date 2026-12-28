package com.shayor.anews.ui.kit

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.shayor.anews.R

/** The room a set of colours is shown in: its ground, what lies on it, and the words. */
internal class Palette(
    val ink: Color, val onInk: Color, val muted: Color, val faint: Color, val hair: Color,
    val raised: Color, val card: Color, val well: Color, val groove: Color, val shade: Color, val base: List<Color>,
)

/** A dark room of [ground], in which everything takes a little of [tint]. */
private fun night(sea: Color, light: Color): Palette {
    val low = lerp(sea, Color.Black, 0.34f)
    fun up(t: Float) = lerp(low, light, t)
    val muted = lerp(light, Color(0xFFC4C0CC), 0.6f)
    return Palette(
        ink = lerp(Color.White, light, 0.05f), onInk = low, muted = muted, faint = lerp(muted, low, 0.16f), hair = Color(0x24FFFFFF),
        raised = up(0.17f), card = up(0.085f), well = up(0.14f), groove = up(0.15f), shade = Color.Black, base = listOf(lerp(low, sea.brightened(), 0.2f), low, low),
    )
}

/** The same room by day. */
private fun day(dark: Color, light: Color): Palette {
    fun paper(t: Float) = lerp(Color.White, light, t)
    return Palette(
        ink = dark, onInk = paper(0.05f), muted = lerp(dark, light, 0.36f), faint = lerp(dark, light, 0.42f), hair = dark.copy(alpha = 0.12f),
        raised = Color.White, card = Color.White, well = paper(0.34f), groove = paper(0.3f), shade = dark, base = listOf(paper(0.62f), paper(0.3f), paper(0.3f)),
    )
}

/**
 * A set of colours for the whole app, in a room of its own. [deep] is a sweep of three that carries white words, [bright] one that
 * glows on the dark and carries dark ones. [main] is for what is switched on, with [onMain] on top of it. The bar at the foot is a
 * [sea] in one colour, from its crest down, with the [light] floating on it.
 */
@Immutable
class Colours internal constructor(
    val id: String, val name: String, val deep: List<Color>, val bright: List<Color>, val sea: List<Color>, val light: Color,
    internal val night: Palette, internal val day: Palette,
    val main: Color = deep[1], val onMain: Color = Color.White, val text: Color = deep[1], val glow: Color = lerp(bright[1], Color.White, 0.34f),
    internal val rim: Boolean = false, private val own: Own? = null,
) {
    /** The deep colour [t] of the way along the sweep. */
    fun at(t: Float): Color = if (t < 0.5f) lerp(deep[0], deep[1], t.coerceAtLeast(0f) * 2) else lerp(deep[1], deep[2], (t.coerceAtMost(1f) - 0.5f) * 2)

    override fun equals(other: Any?) = other is Colours && other.id == id && other.own == own
    override fun hashCode() = id.hashCode()

    companion object {
        private fun three(a: Long, b: Long, c: Long) = listOf(Color(a), Color(b), Color(c))
        private fun two(a: Long, b: Long) = listOf(Color(a), Color(b))

        /** Lamplight over the blue of the evening. */
        val Lantern = Colours(
            "Lantern", "Lantern", three(0xFF2F5286, 0xFF48566B, 0xFF7E5818), three(0xFF93B8EA, 0xFFD8D0BF, 0xFFEDBE68), two(0xFF294B80, 0xFF13213B), Color(0xFFF2C673),
            night(Color(0xFF1B2658), Color(0xFFB9CBF6)), day(Color(0xFF131B3C), Color(0xFFBCD6FA)),
            main = Color(0xFFFFC44D), onMain = Color(0xFF2A1A02), text = Color(0xFF7A5009), glow = Color(0xFFFFCF6B), rim = true,
        )
        val Sunset = Colours(
            "Sunset", "Sunset", three(0xFFBC4736, 0xFFB02F5A, 0xFF762A6C), three(0xFFFFB07C, 0xFFFF8076, 0xFFEE6A9B), two(0xFF9C2C5E, 0xFF43194B), Color(0xFFFFA983),
            night(Color(0xFF43194B), Color(0xFFDDB8D8)), day(Color(0xFF22131F), Color(0xFFDDB8D8)),
        )
        val Sakura = Colours(
            "Sakura", "Sakura", three(0xFFB04A66, 0xFFA23F6C, 0xFF7C3A6E), three(0xFFFFCDD2, 0xFFFBA6BF, 0xFFE592BE), two(0xFF984068, 0xFF4B2141), Color(0xFFFFCBD6),
            night(Color(0xFF4B2141), Color(0xFFEFBFD0)), day(Color(0xFF26141E), Color(0xFFEFBFD0)),
        )
        val Ember = Colours(
            "Ember", "Ember", three(0xFF94590F, 0xFFA2461B, 0xFF842A20), three(0xFFFFD083, 0xFFFFA65A, 0xFFF0764E), two(0xFF8C3A1B, 0xFF431811), Color(0xFFFFC26E),
            night(Color(0xFF431811), Color(0xFFE4C3A4)), day(Color(0xFF241710), Color(0xFFE4C3A4)),
        )
        val Violet = Colours(
            "Violet", "Violet", three(0xFF4B43A6, 0xFF663BAA, 0xFF7E3795), three(0xFFAFA8FF, 0xFFC297FA, 0xFFE09BE6), two(0xFF553AA0, 0xFF241A52), Color(0xFFD3BBFF),
            night(Color(0xFF2B2068), Color(0xFFBDB4EE)), day(Color(0xFF191430), Color(0xFFBDB4EE)),
        )
        val Mono = Colours(
            "Mono", "Mono", three(0xFF5E5E64, 0xFF45454A, 0xFF2F2F33), three(0xFFF2F2F4, 0xFFCBCBD0, 0xFFA2A2A9), two(0xFF3C3C42, 0xFF1D1D21), Color(0xFFF4F4F6),
            night(Color(0xFF1D1D21), Color(0xFFD6D6DC)), day(Color(0xFF151517), Color(0xFFCFCFD6)),
        )
        val all = listOf(Lantern, Sunset, Sakura, Ember, Violet, Mono)

        fun find(id: String, own: List<Own>) = all.find { it.id == id } ?: own.find { it.id == id }?.colours() ?: Sunset
    }
}

/** A theme the reader has made: a name and three colours, from which all others are worked out so that words stay readable. */
@Immutable
data class Own(val id: String, val name: String, val light: Int, val sea: Int, val room: Int) {
    fun colours(): Colours {
        val lamp = Color(light)
        val water = Color(sea)
        val walls = Color(room)
        val middle = lerp(lamp, water, 0.5f)
        val pale = lamp.luminance() > 0.34f // too light for white words, so it carries dark ones
        return Colours(
            id, name, listOf(lamp.deepened(), middle.deepened(), water.deepened()), listOf(lamp.brightened(), middle.brightened(), water.brightened()),
            water.deepened().let { listOf(it, lerp(it, Color.Black, 0.52f)) }, lamp.brightened(),
            night(lerp(water.deepened(), Color.Black, 0.45f), lerp(walls, Color.White, 0.55f)), day(lerp(Color(0xFF111113), walls, 0.12f), lerp(walls, Color.White, 0.5f)),
            main = if (pale) lamp else lamp.deepened(), onMain = if (pale) Color(0xFF0D0B10) else Color.White, text = lamp.deepened(), glow = lerp(lamp.brightened(), Color.White, 0.2f), own = this,
        )
    }

    companion object { const val MOST = 5; const val LONGEST = 16 }
}

/** As dark as it has to be for white words, and no darker. */
internal fun Color.deepened(): Color {
    var t = 0f
    while (t < 1f && lerp(this, Color.Black, t).luminance() > 0.155f) t += 0.03f
    return lerp(this, Color.Black, t)
}

/** As light as it has to be to glow in the dark and carry dark words. */
internal fun Color.brightened(): Color {
    var t = 0f
    while (t < 1f && lerp(this, Color.White, t).luminance() < 0.36f) t += 0.03f
    return lerp(this, Color.White, t)
}

/** Reading a colour while drawing is enough to follow a change of theme. */
object Tone {
    var dark by mutableStateOf(false)
    var colours by mutableStateOf(Colours.Sunset)
    private val now get() = if (dark) colours.night else colours.day

    val Ink get() = now.ink
    /** Text and icons on top of [Ink]. */
    val OnInk get() = now.onInk
    val Muted get() = now.muted
    val Faint get() = now.faint
    val Hair get() = now.hair
    /** Switched on, or the reader's own. */
    val Syrup get() = colours.main
    /** Text and icons on top of [Syrup]. */
    val OnSyrup get() = colours.onMain
    /** Text and icons on top of the deep sweep. */
    val OnDeep = Color.White
    /** Text and icons on top of [Cream], which stays light in both themes. */
    val OnCream = Color(0xFF1B1422)
    /** The upper edge of a glossy piece in [Syrup]. */
    val Shine get() = if (colours.rim) lerp(colours.main, Color.White, 0.1f) else lerp(colours.main, colours.bright[1], 0.12f)
    /** The stroke under a heading. */
    val Marker get() = if (dark && !colours.rim) colours.bright[1] else if (dark) colours.main else if (colours.rim) colours.main else colours.bright[2]
    val SyrupLine get() = if (dark) (if (colours.rim) colours.main else colours.bright[1]) else colours.text
    val SyrupText get() = if (dark) colours.glow else colours.text
    /** New, or gone wrong. */
    val Cherry get() = if (dark) colours.bright[0] else colours.deep[0]
    val OnCherry get() = if (dark) OnSweep else Color.White
    val Cream = Color(0xFFFFFCFE)
    /** Text and icons on top of the bright [sweep]. */
    val OnSweep = Color(0xFF1D0412)
    /** A small mark or a word to press on top of [Ink]. */
    val Spark get() = if (dark) colours.deep[1] else lerp(colours.bright[1], Color.White, 0.34f)
    /** Solid pieces that lie on a card. */
    val Raised get() = now.raised
    val Card get() = now.card
    /** The place of something that is still loading. */
    val Well get() = now.well
    /** What the thumb of a row of choices slides in. */
    val Groove get() = now.groove
    val Ground get() = now.base[1]
    /** A tint of the chosen colours, light enough by day and dark enough by night to read on. */
    val Pale get() = if (dark) lerp(now.card, colours.deep[1], 0.42f) else lerp(Color.White, colours.bright[1], 0.26f)
    val Fill get() = if (dark) lerp(now.card, colours.deep[1], 0.72f) else lerp(Color.White, colours.bright[1], 0.46f)
    /** The ground of the bar at the foot, which takes a little of the second colour. */
    val Bar get() = lerp(now.card, colours.sea[0], if (dark) 0.2f else 0.05f)
    internal val Shade get() = now.shade
    internal val Base get() = now.base

    /** From pale to full in the last of the bright colours: for what is new or under way. */
    fun sweep(startX: Float = 0f, endX: Float = Float.POSITIVE_INFINITY): Brush = Brush.horizontalGradient(listOf(lerp(colours.bright[2], Color.White, 0.34f), colours.bright[2]), startX, endX)
}

/** Newsreader is cut for each size; this is the sturdy drawing meant for running text. */
private fun newsreader(weight: Int) =
    Font(R.font.newsreader, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", 16f)))

/** Rounded letters for all that is read. */
val Sans = FontFamily(Font(R.font.mplus_medium, FontWeight(500)), Font(R.font.mplus_bold, FontWeight(700)), Font(R.font.mplus_extrabold, FontWeight(800)))
/** Fat brush letters, as in the logo of a show, for names and headings. */
val Pop = FontFamily(Font(R.font.mochiy, FontWeight(800)))
/** For the text of articles, if the reader likes. */
val Serif = FontFamily(newsreader(400), newsreader(500), newsreader(600))

private fun type(size: Float, weight: Int, line: Float, tracking: Float = 0f, breaks: LineBreak = LineBreak.Simple, family: FontFamily = Sans) = TextStyle(
    fontFamily = family, fontSize = size.sp, fontWeight = FontWeight(weight), letterSpacing = tracking.em, lineHeight = line.em, lineBreak = breaks,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** Sizes and weights only. Colour is added where the text is drawn, so it can follow the theme. */
object Type {
    val Count = type(40f, 800, 1.15f, -0.01f, family = Pop)
    val Title = type(31f, 800, 1.18f, 0f, LineBreak.Heading, Pop)
    val Hero = type(23f, 800, 1.24f, 0f, LineBreak.Heading, Pop)
    val Section = type(19f, 800, 1.25f, family = Pop)
    val Lead = type(16f, 800, 1.3f, 0f, LineBreak.Heading, Pop)
    val Head = type(15f, 800, 1.32f)
    val Large = type(16f, 800, 1.35f)
    val Body = type(15f, 500, 1.55f)
    val Label = type(14f, 700, 1.32f)
    val Meta = type(12.8f, 700, 1.32f)
    val Tiny = type(12f, 800, 1.2f)
    /** Japanese captions. The language is named, so that the characters take their Japanese forms. */
    val Kana = type(12f, 700, 1.2f, 0.04f).copy(localeList = LocaleList("ja"))
}

object Motion {
    /** Fast start, long soft landing. For everything that enters. */
    val Out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val InOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    fun <T> settle() = spring<T>(dampingRatio = 1f, stiffness = 340f)
    fun <T> soft() = spring<T>(dampingRatio = 0.86f, stiffness = 260f)
    fun <T> lively() = spring<T>(dampingRatio = 0.6f, stiffness = 440f)
}

/** Everything is round: cards and pictures a good deal, what is low altogether. */
object Shapes {
    val Hero = RoundedCornerShape(24.dp)
    val Photo = RoundedCornerShape(18.dp)
    val Poster = RoundedCornerShape(16.dp)
    val Thumb = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(26.dp)
    val Row = RoundedCornerShape(22.dp)
    /** A picture inside the frame of a [Card]. */
    val Inset = RoundedCornerShape(23.5.dp)
    val Panel = RoundedCornerShape(26.dp)
    val Bar = RoundedCornerShape(26.dp)
    val Tag = RoundedCornerShape(percent = 50)
    /** Chips, tabs, and other things to choose from. */
    val Slip = Slant(12.dp)
    val Stroke = RoundedCornerShape(percent = 50)
    /** Panels with a picture. */
    val Frame = Slant(12.dp)
    val Pill = RoundedCornerShape(percent = 50)
    /** Buttons that hold an icon. */
    val Control = RoundedCornerShape(percent = 50)
}

@Composable
fun Label(
    text: String, modifier: Modifier = Modifier, style: TextStyle = Type.Body, color: Color = Tone.Ink, align: TextAlign = TextAlign.Start, lines: Int = 1, least: Int = 1,
) = BasicText(text, modifier, style.copy(textAlign = align), maxLines = lines, minLines = least, overflow = TextOverflow.Ellipsis, color = { color })

/** For colours that animate: they are read while drawing, so the text is never laid out again. */
@Composable
fun TintedLabel(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.Body, color: ColorProducer) =
    BasicText(text, modifier, style, maxLines = 1, softWrap = false, color = color)

/** A name like the logo of a show: white letters in a fat edge of the main colour, readable on any picture. */
@Composable
fun Logo(text: String, style: TextStyle, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, lines: Int = 2) {
    val wide = with(androidx.compose.ui.platform.LocalDensity.current) { 7.dp.toPx() }
    androidx.compose.foundation.layout.Box(modifier.baked().padding(5.dp)) {
        val edge = androidx.compose.ui.graphics.drawscope.Stroke(wide, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        BasicText(text, Modifier.clearAndSetSemantics { }, style.copy(textAlign = align, drawStyle = edge), maxLines = lines, overflow = TextOverflow.Ellipsis, color = { if (Tone.colours.rim) Tone.colours.deep[0] else Tone.colours.deep[1] })
        BasicText(text, Modifier, style.copy(textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis, color = { Tone.Cream })
    }
}
