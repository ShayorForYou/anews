package com.shayor.anews.ui.kit

import kotlinx.coroutines.delay
import com.shayor.anews.R
import androidx.compose.animation.core.spring
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Line icons on a 24 grid. */
object Line {
    const val Home = "M4.500 11L12 4.500L19.500 11M6.500 9.500V17.500a2 2 0 0 0 2 2H15.500a2 2 0 0 0 2-2V9.500M12 15.500V19.500"
    const val News = "M5 5.500H16V17a2 2 0 0 0 2 2H7a2 2 0 0 1-2-2V5.500M16 9.500H19V17a1.500 1.500 0 0 1-1.500 2M8 9H13M8 12.500H13"
    const val Buzz = "M9.500 5a5.500 5.500 0 1 0 0 11a5.500 5.500 0 1 0 0-11M17.500 13.500a2.700 2.700 0 1 0 0 5.400a2.700 2.700 0 1 0 0-5.400M18 5.500a1.600 1.600 0 1 0 0 3.200a1.600 1.600 0 1 0 0-3.200M6.800 10.500a2.700 2.700 0 0 1 2.700-2.700"
    const val Calendar = "M7 6H17a2.500 2.500 0 0 1 2.500 2.500V17a2.500 2.500 0 0 1-2.500 2.500H7A2.500 2.500 0 0 1 4.500 17V8.500A2.500 2.500 0 0 1 7 6M8.500 4V7.500M15.500 4V7.500M4.500 11H19.500"
    const val Explore = "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16M15.500 8.500L13.500 13.500L8.500 15.500L10.500 10.500Z"
    const val Library = "M5.500 5H8.500V19H5.500ZM8.500 7H12V19H8.500ZM13.200 7.800L16.400 6.900L19.500 18L16.300 18.900Z"
    const val Save = "M8 4.500h8a1.500 1.500 0 0 1 1.500 1.500V19.500L12 15.500L6.500 19.500V6a1.500 1.500 0 0 1 1.500-1.500"
    const val Search = "M10.800 5a5.800 5.800 0 1 0 0 11.600a5.800 5.800 0 1 0 0-11.600M15 15L19.500 19.500"
    const val Settings = "M4.500 8H12.500M17.500 8H19.500M15 5.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5M4.500 16H6.500M11.500 16H19.500M9 13.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5"
    const val Back = "M14.500 5.500L8 12L14.500 18.500"
    const val Next = "M9.500 5.500L16 12L9.500 18.500"
    const val Play = "M9 6.500L18 12L9 17.500V6.500"
    const val Close = "M6.500 6.500L17.500 17.500M17.500 6.500L6.500 17.500"
    const val Share = "M12 14.500V4M8 7.500L12 3.700L16 7.500M7.500 11H6.500a1.500 1.500 0 0 0-1.500 1.500V18.500a1.500 1.500 0 0 0 1.500 1.500H17.500a1.500 1.500 0 0 0 1.500-1.500V12.500a1.500 1.500 0 0 0-1.500-1.500H16.500"
    const val Letters = "M3.500 18L8.500 6L13.500 18M5.200 14H11.800M20.500 12.500V18M20.500 15.250a2.750 2.750 0 1 0-5.500 0a2.750 2.750 0 1 0 5.500 0"
    const val Open = "M13.500 4.500H19.500V10.500M19.500 4.500L11.500 12.500M17.500 14V18a1.500 1.500 0 0 1-1.500 1.500H6a1.500 1.500 0 0 1-1.500-1.500V8A1.500 1.500 0 0 1 6 6.500H10"
    const val Plus = "M12 5.500V18.500M5.500 12H18.500"
    const val Minus = "M5.500 12H18.500"
    const val Check = "M5.500 12.500L10 17L18.500 7.500"
    const val Bell = "M6.500 16.500V11a5.500 5.500 0 0 1 11 0v5.500M4.500 16.500H19.500M10 19.500H14"
    const val Clock = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M12 8V12L14.500 14"
    const val Cloud = "M5 5L19 19M8.500 8.200A5 5 0 0 0 7.500 18H16M10.800 7.200a5 5 0 0 1 6.300 3.900a3.500 3.500 0 0 1 2.200 5.200"
    const val Book = "M12 7C10 5.500 7 5.200 4.500 5.500V17.500C7 17.200 10 17.500 12 19C14 17.500 17 17.200 19.500 17.500V5.500C17 5.200 14 5.500 12 7V19"
    const val Sun = "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8M12 3V5M12 19V21M3 12H5M19 12H21M5.600 5.600L7 7M17 17L18.400 18.400M18.400 5.600L17 7M7 17L5.600 18.400"
    const val Moon = "M19 14.200A7.600 7.600 0 1 1 9.800 5a6 6 0 0 0 9.200 9.200"
    const val Globe = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M4.500 12H19.500M12 4.500c-4.300 4.500-4.300 10.500 0 15M12 4.500c4.300 4.500 4.300 10.500 0 15"
    const val Data = "M8.500 5V18.500M5 15L8.500 18.500L12 15M15.500 19V5.500M12 9L15.500 5.500L19 9"
    const val File = "M13.500 4H8A2 2 0 0 0 6 6V18A2 2 0 0 0 8 20H16A2 2 0 0 0 18 18V8.500ZM13.500 4V8.500H18"
    const val Link = "M10 14L14 10M9 11L6.700 13.300A2.800 2.800 0 0 0 10.700 17.300L13 15M11 9L13.300 6.700A2.800 2.800 0 0 1 17.300 10.700L15 13"
    const val Import = "M12 4.500V14M8 10.500L12 14.500L16 10.500M5 15.500V17a2.500 2.500 0 0 0 2.500 2.500H16.500A2.500 2.500 0 0 0 19 17V15.500"
    const val Screen = "M6.500 6H17.500a2 2 0 0 1 2 2V14.500a2 2 0 0 1-2 2H6.500a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2M9 19.500H15"
    const val Spark = "M12 4.500V8M12 16V19.500M4.500 12H8M16 12H19.500M6.700 6.700L9.200 9.200M14.800 14.800L17.300 17.300M17.300 6.700L14.800 9.200M9.200 14.800L6.700 17.300"
    const val Grid = "M5 5H10.500V10.500H5ZM13.500 5H19V10.500H13.500ZM5 13.500H10.500V19H5ZM13.500 13.500H19V19H13.500Z"
    const val Rows = "M5 6.500H19M5 12H19M5 17.500H19"
    const val Edit = "M5 19L6 14.800L15.800 5L19 8.200L9.200 18L5 19M13.500 7.300L16.700 10.500"
    const val Star = "M12 4.500L14.300 9.300L19.500 10L15.700 13.600L16.700 18.800L12 16.300L7.300 18.800L8.300 13.600L4.500 10L9.700 9.300Z"
}

private val parsed = HashMap<String, Path>()

/** Only used while composing, which happens on one thread. */
private fun pathOf(data: String): Path = parsed.getOrPut(data) { PathParser().parsePathString(data).toPath() }

@Composable
fun Glyph(data: String, modifier: Modifier = Modifier, size: Dp = 22.dp, weight: Float = 1.9f, filled: Boolean = false, color: () -> Color = { Tone.Ink }) {
    val path = remember(data) { pathOf(data) }
    val stroke = remember(weight) { Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, Offset.Zero) {
            if (filled) drawPath(path, color())
            drawPath(path, color(), style = stroke)
        }
    }
}

/** A bookmark that fills from the bottom when it is set. */
@Composable
fun SaveGlyph(saved: Boolean, modifier: Modifier = Modifier, size: Dp = 22.dp, color: () -> Color = { Tone.Ink }) {
    val path = remember { pathOf(Line.Save) }
    val stroke = remember { Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val fill = animateFloatAsState(if (saved) 1f else 0f, Motion.lively(), label = "fill")
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, Offset.Zero) {
            val t = fill.value
            scale(1f + 0.18f * sin(t.coerceIn(0f, 1f) * PI.toFloat()), Offset(12f, 12f)) {
                if (t > 0f) drawContext.canvas.run {
                    save()
                    clipRect(0f, 20f - 16f * t, 24f, 24f)
                    drawPath(path, Tone.Syrup)
                    restore()
                }
                drawPath(path, color(), style = stroke)
            }
        }
    }
}

/** A bell that swings when it is switched on. Switched off, a line is drawn through it. */
@Composable
fun BellGlyph(on: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp, color: () -> Color = { Tone.Ink }) {
    val path = remember { pathOf(Line.Bell) }
    val stroke = remember { Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val swing = remember { Animatable(0f) }
    val cut = animateFloatAsState(if (on) 0f else 1f, tween(280, easing = Motion.InOut), label = "cut")
    var before by remember { mutableIntStateOf(if (on) 1 else 0) }
    LaunchedEffect(on) {
        if (on && before == 0) {
            swing.snapTo(1f)
            swing.animateTo(0f, tween(900))
        }
        before = if (on) 1 else 0
    }
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, Offset.Zero) {
            val s = swing.value
            rotate(sin(s * 5 * PI.toFloat()) * 20f * s, Offset(12f, 5f)) { drawPath(path, color(), style = stroke) }
            val c = cut.value
            if (c > 0f) drawLine(color(), Offset(5f, 5f), Offset(5f + 14f * c, 5f + 14f * c), 1.6f, StrokeCap.Round)
        }
    }
}

/** The sign of the app: a fox mask before a rising moon. Its eyes open when it appears, and blink while [busy]. */
@Composable
fun Mark(modifier: Modifier = Modifier, size: Dp = 40.dp, busy: Boolean = false) {
    val lid = remember { Animatable(0.05f) }
    val working by rememberUpdatedState(busy)
    LaunchedEffect(Unit) { delay(180); lid.animateTo(1f, spring(0.62f, 260f)) }
    LaunchedEffect(busy) {
        while (working) {
            delay(1100)
            lid.animateTo(0.05f, tween(90))
            lid.animateTo(1f, spring(0.7f, 420f))
        }
    }
    // The drawings reach beyond the circle, as the launcher wants them.
    val whole = Modifier.requiredSize(size * 1.5f)
    Box(modifier.size(size).clip(Shapes.Pill).clearAndSetSemantics { }, Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), null, whole)
        Image(painterResource(R.drawable.mark_face), null, whole)
        Image(painterResource(R.drawable.mark_eyes), null, whole.graphicsLayer { transformOrigin = TransformOrigin(0.5f, 0.522f); scaleY = lid.value })
    }
}

/** The dot on whatever is new. [shown] lets it grow. */
fun DrawScope.dot(at: Offset, radius: Float, shown: Float = 1f) {
    if (shown > 0.01f) drawCircle(Tone.Cherry, radius * shown, at)
}
