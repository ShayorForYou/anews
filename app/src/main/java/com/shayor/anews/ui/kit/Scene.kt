package com.shayor.anews.ui.kit

import androidx.compose.ui.text.style.LineBreak
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shayor.anews.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How the fox takes it that there is nothing to show, and the [sound] a manga would write beside it. */
enum class Mood(internal val sound: String) {
    /** Something went wrong. */
    Shock("ガーン"),
    /** Nothing is going on. */
    Sleep("すやすや"),
    /** Nothing was found. */
    Look("きょろきょろ"),
    /** Nothing yet, but there could be. */
    Eager("わくわく"),
    /** Silence. */
    Hush("シーン");

    companion object {
        fun of(icon: String) = when (icon) {
            Line.Cloud -> Shock
            Line.Bell, Line.Moon -> Sleep
            Line.Search -> Look
            Line.Library, Line.Save -> Eager
            else -> Hush
        }
    }
}

private val Ink = Color(0xFF1D0B2E)

/**
 * A panel of a manga for pages without content: the fox of the app before speed lines, with a sound written beside it, and [words]
 * in its speech bubble. It jumps in once and then stands still, so that an empty page costs nothing.
 */
@Composable
fun Scene(mood: Mood, words: String, modifier: Modifier = Modifier) {
    val come = remember { Animatable(0f) }
    val look = remember { Animatable(0f) }
    LaunchedEffect(mood) {
        come.snapTo(0f)
        come.animateTo(1f, spring(0.55f, 260f))
        if (mood == Mood.Look) {
            for (to in listOf(-1f, 1f, -1f)) look.animateTo(to, tween(420, 160, Motion.InOut))
            look.animateTo(0.7f, tween(300, 160, Motion.InOut))
        }
    }
    Box(modifier.widthIn(max = 360.dp).fillMaxWidth(), Alignment.TopCenter) {
        Spacer(Modifier.fillMaxWidth().height(204.dp).clearAndSetSemantics { }.panels(mood))
        Box(
            Modifier.padding(top = 18.dp).size(168.dp).clearAndSetSemantics { }.graphicsLayer {
                val t = come.value
                scaleX = 0.6f + 0.4f * t
                scaleY = scaleX
                alpha = (t * 2f).coerceIn(0f, 1f)
                translationY = (1f - t) * 40.dp.toPx()
                rotationZ = when (mood) { Mood.Sleep -> 9f; Mood.Shock -> -5f; Mood.Eager -> 4f; else -> 0f } * t
            },
        ) {
            // The mask fills only the middle of its drawing.
            val whole = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.62f; scaleY = 1.62f }
            Image(painterResource(R.drawable.mark_face), null, whole)
            if (mood == Mood.Look || mood == Mood.Hush) Image(painterResource(R.drawable.mark_eyes), null, whole.graphicsLayer { translationX = look.value * 2.6f.dp.toPx() })
            else Spacer(whole.drawBehind { eyes(mood) })
        }
        // The sound is part of the picture, so it doesn't grow with the reader's text.
        Snug(1f) {
            Box(
                Modifier.align(if (mood == Mood.Sleep || mood == Mood.Hush) Alignment.TopEnd else Alignment.TopStart).padding(start = 20.dp, end = 22.dp, top = 14.dp).clearAndSetSemantics { }
                    .graphicsLayer { rotationZ = -11f; val t = come.value; scaleX = 1.5f - 0.5f * t; scaleY = scaleX; alpha = t.coerceIn(0f, 1f) },
            ) {
                val style = Type.Kana.copy(fontSize = if (mood.sound.length > 4) 25.sp else 34.sp, fontWeight = Type.Title.fontWeight, letterSpacing = 0.sp)
                Label(mood.sound, style = style.copy(drawStyle = Stroke(16f, join = StrokeJoin.Round)), color = Ink)
                Label(mood.sound, style = style, color = Tone.colours.light)
            }
        }
        Bubble(words, Modifier.padding(top = 178.dp))
    }
}

/** What the fox says. It lies over the foot of the panel, with its tail towards the mouth. */
@Composable
private fun Bubble(words: String, modifier: Modifier) {
    Box(
        modifier.padding(horizontal = 20.dp).drawWithCache {
            val r = 24.dp.toPx().coerceAtMost(size.height / 2)
            val tail = 15.dp.toPx()
            val x = size.width / 2
            // One line all round, so that the edge doesn't run between the bubble and its tail.
            val path = Path().apply {
                moveTo(r, 0f)
                lineTo(x - tail * 0.5f, 0f)
                quadraticTo(x + tail * 0.1f, -tail * 0.4f, x + tail * 0.5f, -tail)
                quadraticTo(x + tail * 0.75f, -tail * 0.4f, x + tail * 0.8f, 0f)
                lineTo(size.width - r, 0f)
                arcTo(Rect(size.width - 2 * r, 0f, size.width, 2 * r), -90f, 90f, false)
                lineTo(size.width, size.height - r)
                arcTo(Rect(size.width - 2 * r, size.height - 2 * r, size.width, size.height), 0f, 90f, false)
                lineTo(r, size.height)
                arcTo(Rect(0f, size.height - 2 * r, 2 * r, size.height), 90f, 90f, false)
                lineTo(0f, r)
                arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
                close()
            }
            val edge = Stroke(2.5f.dp.toPx(), join = StrokeJoin.Round)
            onDrawBehind {
                drawPath(path, Tone.Cream)
                drawPath(path, Ink, style = edge)
            }
        }.padding(horizontal = 26.dp, vertical = 14.dp),
    ) { Label(words, Modifier.semantics { heading() }, Type.Section.copy(lineBreak = LineBreak.Heading), Tone.OnCream, TextAlign.Center, lines = 3) }
}

/** The page behind the fox: a large panel, and a narrow one that only carries screentone. */
private fun Modifier.panels(mood: Mood) = drawWithCache {
    val gap = 7.dp.toPx()
    val lean = size.height * LEAN
    val narrow = size.width * 0.2f + lean
    // The two lean alike, so they reach into each other.
    val wide = Rect(0f, 0f, size.width - narrow + lean - gap, size.height)
    val slim = Rect(size.width - narrow, 0f, size.width, size.height)
    val main = Path().apply { slant(wide, 14.dp.toPx()) }
    val side = Path().apply { slant(slim, 14.dp.toPx()) }
    val tone = Screentone(slim, 9.dp.toPx(), slim.width)
    val shade = Screentone(wide, 9.dp.toPx(), wide.width * 0.45f)
    val middle = Offset(size.width / 2, 100.dp.toPx())
    val lines = Path()
    if (mood == Mood.Shock) {
        // Gloom hangs down from the upper edge.
        for (i in 0 until 26) {
            val x = wide.right * i / 25f
            val w = (1.2f + 1.6f * (i * 7 % 5) / 5f).dp.toPx()
            lines.moveTo(x - w, 0f); lines.lineTo(x + w, 0f); lines.lineTo(x, (46 + i * 37 % 74).dp.toPx()); lines.close()
        }
    } else if (mood != Mood.Sleep) {
        val far = size.width
        for (i in 0 until 44) {
            val angle = 2 * PI.toFloat() * (i + 0.35f * sin(i * 5f)) / 44
            val half = 0.012f + 0.02f * (i * 5 % 7) / 7f
            val near = (92 + i * 13 % 26).dp.toPx()
            lines.moveTo(middle.x + cos(angle) * near, middle.y + sin(angle) * near)
            lines.lineTo(middle.x + cos(angle - half) * far, middle.y + sin(angle - half) * far)
            lines.lineTo(middle.x + cos(angle + half) * far, middle.y + sin(angle + half) * far)
            lines.close()
        }
    }
    onDrawBehind {
        val sea = Tone.colours.sea
        val light = Tone.colours.light
        drawPath(main, Brush.verticalGradient(if (mood == Mood.Shock) listOf(lerp(sea[1], Color.Black, 0.4f), sea[0]) else sea))
        clipPath(main) {
            shade.draw(this, light, 0.13f)
            if (mood == Mood.Sleep) {
                drawCircle(light, 27.dp.toPx(), Offset(wide.left + 88.dp.toPx(), 48.dp.toPx()))
                drawCircle(lerp(sea[0], sea[1], 0.2f), 24.dp.toPx(), Offset(wide.left + 99.dp.toPx(), 41.dp.toPx()))
            } else drawPath(lines, if (mood == Mood.Shock) Ink else light, if (mood == Mood.Shock) 0.75f else if (mood == Mood.Hush) 0.14f else 0.34f)
        }
        drawPath(side, Tone.Syrup)
        clipPath(side) { tone.draw(this, Tone.OnSyrup, 0.2f) }
    }
}

/** The eyes on the grid of the mask, which is 108 wide. */
internal fun DrawScope.eyes(mood: Mood, /** Closed for joy, not in sleep. */ glad: Boolean = false) = scale(size.width / 108f, Offset.Zero) {
    val line = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (side in listOf(-1f, 1f)) {
        fun at(x: Float, y: Float) = Offset(54f + side * x, y)
        when (mood) {
            Mood.Sleep if glad -> drawPath(Path().apply { at(5.6f, 57f).let { moveTo(it.x, it.y) }; val high = at(11f, 46.5f); val end = at(17f, 54.6f); quadraticTo(high.x, high.y, end.x, end.y) }, Ink, style = Stroke(2.8f, cap = StrokeCap.Round))
            Mood.Sleep -> drawPath(Path().apply { at(5.6f, 53.4f).let { moveTo(it.x, it.y) }; val low = at(10.4f, 59.4f); val end = at(16.2f, 52f); quadraticTo(low.x, low.y, end.x, end.y) }, Ink, style = line)
            // Shut tight.
            Mood.Shock -> drawPath(Path().apply { at(16f, 50f).let { moveTo(it.x, it.y) }; at(6.6f, 54.4f).let { lineTo(it.x, it.y) }; at(15.6f, 57.6f).let { lineTo(it.x, it.y) } }, Ink, style = line)
            else -> {
                drawCircle(Ink, 5f, at(10.8f, 53.6f))
                drawCircle(Color(0xFFFFC64F), 3.4f, at(10.8f, 54.4f))
                drawCircle(Color.White, 1.7f, Offset(54f + side * 10.8f + 1.5f, 51.8f))
                drawCircle(Color.White, 0.9f, Offset(54f + side * 10.8f - 1.6f, 55.6f))
            }
        }
    }
    if (mood == Mood.Shock) drawPath(Path().apply { moveTo(79f, 31f); quadraticTo(84.5f, 39f, 79f, 41f); quadraticTo(73.5f, 39f, 79f, 31f) }, Color(0xFF9FD8FF))
}
