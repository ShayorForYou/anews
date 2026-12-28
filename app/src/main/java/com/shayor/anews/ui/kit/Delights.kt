package com.shayor.anews.ui.kit

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RollingLabel(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.Label, color: Color = Tone.Ink) {
    AnimatedContent(
        text, modifier,
        transitionSpec = {
            (slideInVertically(tween(380, easing = Motion.Out)) { it / 2 } + fadeIn(tween(260, 60))) togetherWith (slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(140))) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.Center, label = "rolling",
    ) { Label(it, style = style, color = color) }
}

/** A number whose digits spin like a counter. Widths follow the digits, so spacing stays natural mid-spin. */
@Composable
fun RollingNumber(value: Int, modifier: Modifier = Modifier, style: TextStyle = Type.Count, digits: Int = 1, rolls: Boolean = true, color: () -> Color = { Tone.Ink }) {
    val text = "$value".padStart(digits, '0')
    Row(modifier.clearAndSetSemantics { contentDescription = "$value" }) {
        text.forEachIndexed { i, c ->
            val place = text.length - i // keyed from the right, so units stay units when a digit is added
            key(place) { Digit(c - '0', rolls, style, color) }
        }
    }
}

@Composable
private fun Digit(digit: Int, rolls: Boolean, style: TextStyle, color: () -> Color) {
    val measurer = rememberTextMeasurer(10)
    val glyphs = remember(style, measurer) { List(10) { measurer.measure("$it", style, softWrap = false) } }
    val spin = remember { Animatable(digit.toFloat()) }
    LaunchedEffect(digit) { if (rolls) spin.animateTo(digit.toFloat(), tween(260, easing = Motion.Out)) else spin.snapTo(digit.toFloat()) }
    val height = glyphs[0].size.height
    // Laid out again only when the width really changes, not for each frame of the spin.
    val wide by remember(glyphs) {
        derivedStateOf {
            val v = spin.value.coerceIn(0f, 9f)
            lerp(glyphs[floor(v).toInt()].size.width.toFloat(), glyphs[ceil(v).toInt()].size.width.toFloat(), v - floor(v)).roundToInt()
        }
    }
    Canvas(
        Modifier.clipToBounds().layout { measurable, _ ->
            val p = measurable.measure(Constraints.fixed(wide, height))
            layout(p.width, p.height) { p.place(0, 0) }
        },
    ) {
        val v = spin.value
        for (i in glyphs.indices) {
            val away = i - v
            if (abs(away) < 1f) drawText(glyphs[i], color(), Offset((size.width - glyphs[i].size.width) / 2, away * height * 0.8f), alpha = (1f - abs(away) * 1.15f).coerceIn(0f, 1f))
        }
    }
}

/** The time that is left until [at], in its two or three largest parts. It ticks only while it is on screen. */
@Composable
fun Countdown(at: Long, active: () -> Boolean, modifier: Modifier = Modifier, style: TextStyle = Type.Count, ink: () -> Color = { Tone.Ink }) {
    var left by remember(at) { mutableLongStateOf((at - System.currentTimeMillis()).coerceAtLeast(0)) }
    val live = active()
    LaunchedEffect(at, live) {
        while (live && left > 0) {
            left = (at - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }
    val s = left / 1000
    val days = (s / 86_400).toInt()
    val hours = (s / 3600 % 24).toInt()
    val minutes = (s / 60 % 60).toInt()
    Row(
        modifier.clearAndSetSemantics { contentDescription = if (left == 0L) "Out now" else listOf(days to "days", hours to "hours", minutes to "minutes").filter { it.first > 0 }.joinToString { "${it.first} ${it.second}" } },
        Arrangement.spacedBy(9.dp), Alignment.Bottom,
    ) {
        if (days > 0) Part(days, "d", style, ink, 1)
        Part(hours, "h", style, ink)
        Part(minutes, "m", style, ink)
        if (days == 0) Part((s % 60).toInt(), "s", style, ink)
    }
}

@Composable
private fun Part(value: Int, unit: String, style: TextStyle, ink: () -> Color, digits: Int = 2) {
    Row(verticalAlignment = Alignment.Bottom) {
        RollingNumber(value, style = style, digits = digits, rolls = false, color = ink) // a clock that rolled would keep the screen busy every second
        Label(unit, Modifier.padding(start = 2.dp, bottom = (style.fontSize.value * 0.16f).dp), Type.Head, ink().copy(alpha = 0.8f))
    }
}

@Composable
fun SyrupChip(text: String, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 24.dp).background(Tone.Syrup, Shapes.Tag).padding(horizontal = 9.dp, vertical = 3.dp), Alignment.Center) { RollingLabel(text, style = Type.Meta, color = Tone.OnSyrup) }
}

/** How votes are spread over the scores from one to ten. The bars rise one after the other. */
@Composable
fun Spread(scores: List<Int>, color: Color, modifier: Modifier = Modifier) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(scores) { rise.animateTo(1f, tween(1000, easing = LinearEasing)) }
    val most = remember(scores) { scores.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    Canvas(modifier.semantics { contentDescription = "Most readers gave ${scores.indexOf(scores.maxOrNull()) + 1} of 10" }) {
        val gap = 6.dp.toPx()
        val w = (size.width - gap * (scores.size - 1)) / scores.size
        scores.forEachIndexed { i, n ->
            val t = Motion.Out.transform(((rise.value - i * 0.05f) / 0.5f).coerceIn(0f, 1f))
            val h = (size.height * n / most * t).coerceAtLeast(3.dp.toPx())
            drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(5.dp.toPx()), alpha = 0.3f + 0.7f * n / most)
        }
    }
}

/** Speed lines that burst out of an element, once each time [shots] goes up. */
@Composable
fun Modifier.burst(shots: Int, color: () -> Color): Modifier {
    val shot = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(shots) }
    LaunchedEffect(shots) {
        if (shots != seen) {
            seen = shots
            shot.snapTo(0f)
            shot.animateTo(1f, tween(420, easing = LinearEasing))
        }
    }
    return drawBehind {
        val t = shot.value
        if (t >= 1f) return@drawBehind
        val half = Offset(size.width / 2, size.height / 2)
        val out = Motion.Out.transform(t)
        for (i in 0 until 22) {
            val angle = (i + 0.4f * sin(i * 7f)) * 2 * PI.toFloat() / 22
            val way = Offset(cos(angle), sin(angle))
            val edge = Offset(way.x * half.x, way.y * half.y) + half
            val long = (14 + 24 * abs(sin(i * 3.7f))).dp.toPx()
            drawLine(color(), edge + way * (long * out * 0.8f), edge + way * (long * (0.3f + out)), (1.5f + 2f * abs(sin(i * 5.3f))).dp.toPx() * (1 - t), StrokeCap.Round)
        }
    }
}

/** Puts a title on the list and takes it off. Once on it, speed lines burst from it and it steps back to a quiet ground. */
@Composable
fun FollowButton(followed: Boolean, modifier: Modifier = Modifier, short: Boolean = false, onToggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val on = animateFloatAsState(if (followed) 1f else 0f, tween(240, easing = Motion.Out), label = "on")
    var shots by remember { mutableStateOf(0) }
    Row(
        modifier.burst(shots) { Tone.SyrupLine }.pressable(role = Role.Switch) {
            haptic.performHapticFeedback(if (followed) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
            if (!followed) shots++
            onToggle()
        }.semantics(mergeDescendants = true) { toggleableState = ToggleableState(followed) }.heightIn(min = 52.dp).blade(true) { on.value }.padding(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) { Lettering(if (short) (if (followed) "Added" else "Add") else if (followed) "On my list" else "Add to my list", if (followed) Line.Check else Line.Plus) { if (on.value > 0.5f) Tone.SyrupText else Tone.OnSyrup } }
}

/** Counts episodes or chapters. The bar fills towards [of] and passes a mark at what has been [released]. */
@Composable
fun ProgressStepper(value: Int, of: Int, released: Int, most: Int, unit: String, modifier: Modifier = Modifier, onType: () -> Unit, onChange: (Int) -> Unit) {
    val counter = rememberCounter(value, most, onChange)
    val shown = counter.shown
    val end = if (of > 0) of else maxOf(released, shown, 1)
    val part = animateFloatAsState((shown / end.toFloat()).coerceIn(0f, 1f), Motion.soft(), label = "part")
    Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        StepButton(Line.Minus, "One $unit back", counter, -1)
        Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
            Row(Modifier.pressable("type a number", onClick = onType).heightIn(min = 40.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.Bottom) {
                    RollingNumber(shown, style = Type.Hero, rolls = !counter.held)
                    Label(if (of > 0) " of $of" + (if (most < of) ", $most out" else "") else if (released > 0) " of $released out" else " ${unit}s", Modifier.padding(bottom = 3.dp), Type.Label, Tone.Muted)
                }
                Glyph(Line.Edit, size = 15.dp, weight = 2f) { Tone.SyrupText }
            }
            Spacer(
                Modifier.fillMaxWidth().height(10.dp).drawWithCache {
                    // A gauge like the one of a fighter.
                    val gauge = Path()
                    val sweep = Tone.sweep(0f, size.width)
                    fun DrawScope.fill(to: Float, brush: Brush) { gauge.slant(Rect(0f, 0f, to.coerceAtLeast(size.height * 0.8f), size.height), 2.dp.toPx()); drawPath(gauge, brush) }
                    onDrawBehind {
                        fill(size.width, SolidColor(Tone.Hair))
                        if (released in 1..<end) fill(size.width * released / end, SolidColor(Tone.Hair))
                        if (part.value > 0f) fill(size.width * part.value, sweep)
                    }
                },
            )
        }
        StepButton(Line.Plus, "One $unit further", counter, 1, color = Tone.Syrup, ink = Tone.OnSyrup)
    }
}

/** Lets the shapes of something that is still loading breathe. Only their opacity changes, which costs next to nothing. */
fun Modifier.shimmer(beat: () -> Float): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = 0.72f + 0.28f * sin(beat() * 2 * PI.toFloat())
}

/** Height that opens and closes by layout, so what lies below follows it exactly. */
@Composable
fun Unfold(open: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val at = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) { if (open) at.animateTo(1f, spring(0.86f, 280f, 0.002f)) else at.animateTo(0f, tween(240, easing = Motion.InOut)) }
    val present by remember { derivedStateOf { at.value > 0f } }
    if (!open && !present) return
    Box(
        modifier.clipToBounds().layout { measurable, constraints ->
            val p = measurable.measure(constraints)
            layout(p.width, (p.height * at.value.coerceAtLeast(0f)).roundToInt()) { p.place(0, 0) }
        }.graphicsLayer { alpha = ((at.value - 0.2f) / 0.8f).coerceIn(0f, 1f) },
    ) { content() }
}
