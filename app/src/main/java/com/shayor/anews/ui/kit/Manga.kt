package com.shayor.anews.ui.kit

import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The look of the app is that of the menus of an anime game: round, glossy pieces that stand up from the page and go down when they
 * are pressed, covers in a white frame like cards to collect, and lettering like the logo of a show. What is chosen shines.
 */

/** Pieces stand upright. What is laid out along a leaning edge asks for this, and gets none. */
const val LEAN = 0f

/** Makes this path a round piece in [box]. Low ones become pills. */
internal fun Path.slant(box: Rect, corner: Float) {
    rewind()
    addRoundRect(RoundRect(box, CornerRadius(minOf(corner * ROUND, box.height / 2, box.width / 2).coerceAtLeast(0f))))
}

private const val ROUND = 2.4f

/** The same as a shape. */
class Slant(private val corner: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(Rect(Offset.Zero, size), CornerRadius(minOf(with(density) { corner.toPx() } * ROUND, size.minDimension / 2))))
}

/**
 * Lines that rush out from [center], as behind the hero of a manga. They thin out towards the foot, so that the page takes over without
 * an edge. The lines are painted once at a third of their size and only tinted after that.
 */
internal fun Modifier.rays(center: Alignment, color: () -> Color): Modifier = drawWithCache {
    val small = IntSize((size.width / 3).toInt().coerceAtLeast(1), (size.height / 3).toInt().coerceAtLeast(1))
    val from = center.align(IntSize.Zero, small, layoutDirection)
    val lines = beams.getOrPut(listOf(small, from)) {
        ImageBitmap(small.width, small.height, ImageBitmapConfig.Alpha8).also { picture ->
            val far = (small.width + small.height).toFloat()
            val path = Path()
            val count = 22
            for (i in 0 until count) {
                val a = 2 * PI.toFloat() * i / count + (i * 7 % 5) * 0.02f
                val w = PI.toFloat() / count * (0.5f + 0.12f * (i * 3 % 5))
                path.moveTo(from.x.toFloat(), from.y.toFloat())
                path.lineTo(from.x + cos(a - w) * far, from.y + sin(a - w) * far)
                path.lineTo(from.x + cos(a + w) * far, from.y + sin(a + w) * far)
                path.close()
            }
            Canvas(picture).drawPath(path, Paint().apply { Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black, 1f to Color.Transparent, endY = small.height.toFloat()).applyTo(Size(small.width.toFloat(), small.height.toFloat()), this, 1f) })
        }
    }
    val whole = IntSize(size.width.toInt(), size.height.toInt())
    var last = Color.Unspecified
    var ground: Brush? = null
    var light: ColorFilter? = null
    onDrawBehind {
        val tint = color()
        if (tint != last) {
            last = tint
            ground = Brush.verticalGradient(0f to tint, 0.45f to tint, 1f to tint.copy(alpha = 0f))
            light = ColorFilter.tint(lerp(tint, Color.White, if (Tone.dark) 0.13f else 0.4f))
        }
        drawRect(ground!!)
        drawImage(lines, IntOffset.Zero, small, IntOffset.Zero, whole, colorFilter = light)
    }
}

/** The lines for the few sizes there are. */
private val beams = object : LinkedHashMap<List<Any>, ImageBitmap>(4, 0.75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Any>, ImageBitmap>?) = size > 6 }

/** A cover as a card to collect: in a white frame, a little raised. */
internal fun Modifier.print(line: Dp = 3.dp, round: Dp = 16.dp): Modifier = drawWithCache {
    val r = CornerRadius(round.toPx())
    val drop = 2.5f.dp.toPx()
    onDrawBehind {
        drawRoundRect(Tone.Shade, Offset(0f, drop), size, r, alpha = 0.22f)
        drawRoundRect(Tone.Cream, cornerRadius = r)
    }
}.padding(line).clip(RoundedCornerShape(round - line))

/**
 * Screentone: rows of dots that grow towards the right edge of [box]. They are painted into a small picture once, and every piece of
 * the same size shares it. With [lean] the rows keep to the edge of a slanted panel by themselves, and nothing has to be clipped. Drawn one by one, the dots of a page full of panels would be a hundred shapes in every frame.
 */
class Screentone(private val box: Rect, private val step: Float, private val reach: Float, private val lean: Float = 0f) {
    private val wide = reach.coerceAtMost(box.width).roundToInt().coerceAtLeast(1)
    private val tall = box.height.roundToInt().coerceAtLeast(1)
    private val picture = painted.getOrPut(listOf(wide.toFloat(), tall.toFloat(), step, lean)) {
        ImageBitmap(wide, tall, ImageBitmapConfig.Alpha8).also { picture ->
            val canvas = Canvas(picture)
            val paint = Paint()
            val columns = (wide / step).toInt().coerceIn(1, 40)
            for (c in 0 until columns) {
                val x = wide - (columns - c - 0.5f) * step
                var y = if (c % 2 == 0) step * 0.25f else step * 0.75f
                while (y < tall + step / 2) {
                    val dot = step * 0.43f * (c + 1) / columns
                    if (lean == 0f || (y > dot && y < tall - dot)) canvas.drawCircle(Offset(x - lean * y / tall - if (lean > 0f) step * 0.4f else 0f, y), dot, paint)
                    y += step
                }
            }
        }
    }
    private var tint: Pair<Color, ColorFilter>? = null

    fun draw(on: DrawScope, color: Color, alpha: Float) {
        val filter = tint?.takeIf { it.first == color }?.second ?: ColorFilter.tint(color).also { tint = color to it }
        on.drawImage(picture, Offset(box.right - wide, box.top), alpha, colorFilter = filter)
    }

    private companion object {
        /** Only used while drawing, which happens on one thread. A few sizes make up the whole app. */
        val painted = object : LinkedHashMap<List<Float>, ImageBitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Float>, ImageBitmap>?) = size > 24
        }
    }
}

/** The ground of a tick: an empty cut at 0, filled at 1. */
internal fun Modifier.notch(at: () -> Float, inset: Dp = 0.dp, full: () -> Color = { Tone.Syrup }, rest: () -> Color = { Tone.Faint }): Modifier = drawWithCache {
    val line = 1.5f.dp.toPx()
    val off = inset.toPx() + line / 2
    val slip = Path().apply { slant(Rect(off, off, size.width - off, size.height - off), 6.dp.toPx()) }
    val edge = Stroke(line)
    onDrawBehind {
        val t = at().coerceIn(0f, 1f)
        if (t < 1f) drawPath(slip, rest(), 0.6f * (1f - t), edge)
        if (t > 0f) drawPath(slip, full(), t)
    }
}

/** How far a piece stands up from the page. */
internal val LIP = 4.dp

/** The side of a piece in [color], below its face. */
internal fun lipOf(color: Color) = lerp(color, Color.Black, if (Tone.dark) 0.42f else if (color.luminance() > 0.7f) 0.16f else 0.34f)

/**
 * What is pressed to act: a glossy piece that stands on its own side. A [strong] one has the main colour. As [on] goes to one it is
 * done, and the colour of a quiet one runs over it from the left.
 */
fun Modifier.blade(strong: Boolean, on: () -> Float = { 0f }): Modifier = drawWithCache {
    val tall = size.height - LIP.toPx()
    val r = CornerRadius(minOf(tall / 2, 26.dp.toPx()))
    val face = Size(size.width, tall)
    val part = Path()
    val main = Tone.Syrup
    val shine = Brush.verticalGradient(listOf(Tone.Shine, main), 0f, tall)
    val round = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, face), r)) }
    onDrawBehind {
        val t = on().coerceIn(0f, 1f)
        val lit = strong && t < 1f
        drawRoundRect(lipOf(if (lit) main else Tone.Raised), Offset(0f, size.height - tall), face, r)
        if (lit) drawRoundRect(shine, size = face, cornerRadius = r) else drawRoundRect(Tone.Raised, size = face, cornerRadius = r)
        if (strong && t > 0f && t < 1f) {
            part.rewind(); part.addRect(Rect(0f, 0f, size.width * t, tall))
            clipPath(part) { drawPath(round, Tone.Raised) }
        }
    }
}.padding(bottom = LIP)

private val captions = mapOf(
    "Add to my list" to "リストに追加", "Add" to "追加", "On my list" to "登録済み", "Added" to "登録済み", "Details" to "くわしく", "Try again" to "もう一度", "Read" to "読む", "Show everything" to "すべて見る",
    "Find something to follow" to "さがしに行く", "Keep it" to "残す", "Take it off" to "外す", "Home" to "ホーム", "Seasons" to "シーズン", "The whole story" to "全作品", "Your progress" to "進み具合", "Schedule" to "放送", "About" to "作品", "Cast" to "声優", "Related" to "関連", "News" to "ニュース",
    "Continue" to "続きから", "My list" to "マイリスト", "My List" to "マイリスト", "On today" to "今日の放送", "Top right now" to "人気", "This season" to "今期アニメ", "The buzz" to "話題", "Buzz" to "話題",
    "Explore" to "さがす", "Calendar" to "放送予定", "Settings" to "設定", "Updates" to "お知らせ", "Trending anime" to "人気アニメ", "Trending manga" to "人気マンガ", "Highest rated" to "高評価", "You may also like" to "おすすめ",
    "Trending now" to "人気", "Pick a mood" to "ジャンル", "You looked for" to "検索履歴", "Where to watch" to "配信", "Where to read" to "読む", "Keep reading" to "次に読む",
    "Announced" to "発表", "Trailers" to "予告", "Manga" to "漫画", "Reviews" to "感想", "Culture" to "文化",
)

/** The Japanese caption that goes with a heading, where there is one. It is only ornament, and never read out. */
fun captionOf(text: String): String? = captions[text] ?: when {
    text.startsWith("Coming in ") -> "来期アニメ"
    text.startsWith("Winter ") -> "冬アニメ"
    text.startsWith("Spring ") -> "春アニメ"
    text.startsWith("Summer ") -> "夏アニメ"
    text.startsWith("Fall ") -> "秋アニメ"
    else -> null
}
