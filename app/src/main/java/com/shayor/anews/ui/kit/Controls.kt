package com.shayor.anews.ui.kit

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pressing sinks an element a little. It is a single draw node, made only once a finger or the keyboard touches it, so rows
 * in a long list pay nothing for it.
 */
private object Sink : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = SinkNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

private class SinkNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val depth = Animatable(0f)
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> coroutineScope.launch { depth.animateTo(1f, tween(110)) }
                    is PressInteraction.Release, is PressInteraction.Cancel -> coroutineScope.launch { depth.animateTo(0f, Motion.lively()) }
                    is FocusInteraction.Focus -> { focused = true; invalidateDraw() }
                    is FocusInteraction.Unfocus -> { focused = false; invalidateDraw() }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        // The same few pixels for a small button and a wide card.
        val by = 1f - depth.value * (7.dp.toPx() / size.maxDimension).coerceAtMost(0.1f)
        if (by == 1f) drawContent() else scale(by) { this@draw.drawContent() }
        if (focused) drawRoundRect(Tone.Ink, cornerRadius = CornerRadius(20.dp.toPx().coerceAtMost(size.minDimension / 2)), style = Stroke(2.dp.toPx()))
    }
}

fun Modifier.pressable(label: String? = null, role: Role = Role.Button, enabled: Boolean = true, touch: MutableInteractionSource? = null, onClick: () -> Unit): Modifier =
    clickable(interactionSource = touch, indication = Sink, enabled = enabled, onClickLabel = label, role = role, onClick = onClick)

/** For something as large as the screen, which must not sink when it is touched. */
fun Modifier.pressableFlat(label: String, onClick: () -> Unit): Modifier = clickable(interactionSource = null, indication = null, onClickLabel = label, onClick = onClick)

@Composable
fun IconButton(icon: String, description: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, ink: Color = Color.Unspecified, shape: Shape = Shapes.Control, touch: MutableInteractionSource? = null, onClick: () -> Unit) {
    val surface = Modifier.background(if (color == Color.Unspecified) Tone.Raised else color, shape)
    Box(modifier.size(46.dp).pressable(touch = touch, onClick = onClick).semantics { contentDescription = description }.then(surface), Alignment.Center) { Glyph(icon, size = 20.dp) { if (ink == Color.Unspecified) Tone.Ink else ink } }
}

/** Something to do, on a [blade]. */
@Composable
fun Button(text: String, modifier: Modifier = Modifier, icon: String? = null, strong: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.pressable(enabled = enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.heightIn(min = 52.dp).blade(strong).padding(start = 22.dp, end = 22.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) { Lettering(text, icon) { if (strong) Tone.OnSyrup else Tone.Ink } }
}

/** What stands on a blade: an icon and the words. */
@Composable
internal fun Lettering(text: String, icon: String?, ink: () -> Color) {
    if (icon != null) Glyph(icon, size = 19.dp, weight = 2.6f, color = ink)
    TintedLabel(text, Modifier, Type.Lead.copy(fontSize = 15.sp), ink)
}

/** Every chip is drawn this tall, inside a taller area that can be touched. Rows of chips therefore need no gap between them. */
private val CHIP = 36.dp
private val TOUCH = 48.dp

/** A short action or a word. For things that can be on or off there is [Choice]. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, icon: String? = null, label: String? = null, /** For chips that lie on a card. */ sunk: Boolean = false, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(modifier.pressable(label) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onClick() }.heightIn(min = TOUCH), Alignment.Center) {
        Row(
            Modifier.heightIn(min = CHIP).then(if (sunk) Modifier.background(Tone.Groove, Shapes.Slip) else Modifier.card(Shapes.Slip)).padding(start = 18.dp, end = if (icon == null) 18.dp else 12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Label(text, Modifier.weight(1f, fill = false), Type.Label)
            if (icon != null) Box(Modifier.size(24.dp).background(Tone.Hair, Shapes.Pill), Alignment.Center) { Glyph(icon, size = 12.dp, weight = 2.4f) { Tone.Muted } }
        }
    }
}

/**
 * Something to switch on or off among others. Switched on, the main colour strikes across it from the left. One number drives all of it while drawing, so nothing is composed or laid out on the way, and it can turn
 * round at any moment.
 */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, role: Role = Role.Checkbox, onClick: () -> Unit) {
    val on = animateFloatAsState(if (selected) 1f else 0f, spring(0.9f, 420f, 0.002f), label = "on")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.pressable(role = role) { haptic.performHapticFeedback(if (selected) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); onClick() }
            .semantics { if (role == Role.Checkbox) toggleableState = ToggleableState(selected) else this.selected = selected }.heightIn(min = TOUCH),
        Alignment.Center,
    ) {
        Box(
            Modifier.heightIn(min = CHIP).drawWithCache {
                val slip = Path().apply { slant(Rect(Offset.Zero, size), 9.dp.toPx()) }
                val part = Path()
                val lean = size.height * LEAN
                onDrawBehind {
                    val t = on.value.coerceIn(0f, 1f)
                    val low = LIP.toPx() * 0.75f
                    // The chosen one is pressed in, the others stand up.
                    if (t < 1f) { translate(top = low) { drawPath(slip, lipOf(Tone.Raised)) }; drawPath(slip, Tone.Raised) }
                    translate(top = low * t) {
                    if (t >= 1f) drawPath(slip, Tone.Syrup) else if (t > 0f) {
                        part.slant(Rect(0f, 0f, lean * 2 + (size.width - lean * 2) * t, size.height), 9.dp.toPx())
                        drawPath(part, Tone.Syrup, alpha = (t * 3f).coerceAtMost(1f))
                    }
                    }
                }
            }.padding(horizontal = 20.dp),
            Alignment.Center,
        ) { TintedLabel(text, Modifier.graphicsLayer { translationY = LIP.toPx() * 0.75f * on.value }, Type.Label) { lerp(Tone.Ink, Tone.OnSyrup, on.value.coerceIn(0f, 1f)) } }
    }
}

/** Fills [path] with the first [part] of a tick around [center], in units of [u]. */
internal fun tick(path: Path, center: Offset, part: Float, u: Float) {
    val first = (part / 0.35f).coerceAtMost(1f)
    val second = ((part - 0.35f) / 0.65f).coerceAtLeast(0f)
    path.rewind()
    path.moveTo(center.x - 4.8f * u, center.y + 0.3f * u)
    path.lineTo(center.x + (-4.8f + 3.3f * first) * u, center.y + (0.3f + 3.3f * first) * u)
    if (second > 0f) path.lineTo(center.x + (-1.5f + 6.3f * second) * u, center.y + (3.6f - 7f * second) * u)
}

/** Lets a group of things rise into place one after the other, the first time they are seen. */
@Composable
fun rememberArrival(): (Int) -> Modifier {
    val at = remember { Animatable(0f) }
    LaunchedEffect(Unit) { at.animateTo(1f, tween(1000, 120, LinearEasing)) }
    return remember {
        { i ->
            Modifier.graphicsLayer {
                val t = Motion.Out.transform(((at.value - i * 0.045f) / 0.5f).coerceIn(0f, 1f))
                alpha = t
                translationY = (1 - t) * 22.dp.toPx()
            }
        }
    }
}

/** The knob runs ahead and its tail follows, so it stretches on its way; the track warms up behind it. */
@Composable
fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val at = animateFloatAsState(if (on) 1f else 0f, spring(0.82f, 560f), label = "at")
    val stretch = animateFloatAsState(if (on) 1f else 0f, spring(1f, 300f), label = "stretch")
    // The knob is a glossy bead that stretches on its way.
    Spacer(modifier.size(56.dp, 32.dp).drawWithCache {
        val r = 12.dp.toPx()
        val gap = 4.dp.toPx()
        val round = CornerRadius(size.height / 2)
        onDrawBehind {
            val t = at.value.coerceIn(0f, 1f)
            val run = size.width - 2 * r - 2 * gap
            val from = gap + run * minOf(at.value, stretch.value)
            val to = gap + run * maxOf(at.value, stretch.value) + 2 * r
            drawRoundRect(lerp(lerp(Tone.Groove, Tone.Ink, 0.22f), Tone.Syrup, t), cornerRadius = round)
            drawRoundRect(Color.Black, Offset(from, gap + 1.5f.dp.toPx()), Size(to - from, 2 * r), CornerRadius(r), alpha = 0.18f)
            drawRoundRect(Tone.Cream, Offset(from, gap), Size(to - from, 2 * r), CornerRadius(r))
        }
    })
}

/** Keeps text of a place that cannot grow from growing past [most] times its size. */
@Composable
fun Snug(most: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(most)), content = content)
}

/** One of a few. The thumb stretches in the direction it travels. */
@Composable
fun Segments(options: List<String>, selected: Int, modifier: Modifier = Modifier, role: Role = Role.Tab, onSelect: (Int) -> Unit) {
    val lead = animateFloatAsState(selected.toFloat(), spring(0.8f, 560f), label = "lead")
    val trail = animateFloatAsState(selected.toFloat(), spring(0.92f, 230f), label = "trail")
    val haptic = LocalHapticFeedback.current
    // The words share one row, so they grow only as far as they fit.
    Snug(1.12f) { Row(
        modifier.height(46.dp).background(Tone.Card, Shapes.Slip).padding(horizontal = 4.dp, vertical = 4.dp).drawWithCache {
            val thumb = Path()
            // Slips lean into each other, so each is as much wider than its share as it leans.
            val lean = size.height * LEAN
            val cell = (size.width - lean) / options.size
            onDrawBehind {
                val from = minOf(lead.value, trail.value)
                val to = maxOf(lead.value, trail.value) + 1
                thumb.slant(Rect(from * cell, 0f, to * cell + lean, size.height), 7.dp.toPx())
                drawPath(thumb, Tone.Syrup)
            }
        }.padding(horizontal = 5.dp),
    ) {
        options.forEachIndexed { i, option ->
            Box(
                Modifier.weight(1f).fillMaxHeight().pressable(role = role) { if (i != selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(i) }.semantics { this.selected = i == selected },
                Alignment.Center,
            ) { Label(option, style = if (i == selected) Type.Label.copy(fontWeight = Type.Head.fontWeight) else Type.Label, color = if (i == selected) Tone.OnSyrup else Tone.Muted, align = TextAlign.Center) }
        }
    } }
}

@Composable
fun Field(
    state: TextFieldState, hint: String, modifier: Modifier = Modifier, icon: String = Line.Search, autoFocus: Boolean = false, web: Boolean = false, color: Color = Tone.Raised, limit: InputTransformation? = null, shape: Shape = Shapes.Slip, onDone: () -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    if (autoFocus) LaunchedEffect(Unit) {
        delay(380) // the page finishes opening before the keyboard comes in
        requester.requestFocus()
    }
    Row(modifier.height(50.dp).background(color, shape).padding(start = 22.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, size = 20.dp) { Tone.Muted }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), Alignment.CenterStart) {
            if (state.text.isEmpty()) Label(hint, color = Tone.Faint)
            BasicTextField(
                state, Modifier.fillMaxWidth().focusRequester(requester).semantics { contentDescription = hint }, inputTransformation = limit, lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = Type.Body.copy(color = Tone.Ink), cursorBrush = SolidColor(Tone.Ink),
                keyboardOptions = KeyboardOptions(imeAction = if (web) ImeAction.Go else ImeAction.Search, autoCorrectEnabled = false, keyboardType = if (web) KeyboardType.Uri else KeyboardType.Text),
                onKeyboardAction = { focus.clearFocus(); onDone() },
            )
        }
        if (state.text.isNotEmpty()) Box(Modifier.size(44.dp).pressable { state.clearText() }.semantics { contentDescription = "Clear" }, Alignment.Center) { Glyph(Line.Close, size = 17.dp) { Tone.Muted } }
    }
}

/** Whether the tab this belongs to is in front. What moves without end rests while it isn't. */
val LocalShown = compositionLocalOf { true }

/** A dot that keeps sending out a ring while [active]. */
@Composable
fun Pulse(active: Boolean, modifier: Modifier = Modifier, color: () -> Color) {
    if (!active || !LocalShown.current) {
        Canvas(modifier.size(18.dp)) { drawCircle(color(), 4.dp.toPx()) }
        return
    }
    val wave = rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    Canvas(modifier.size(18.dp)) {
        val t = Motion.Out.transform(wave.value)
        drawCircle(color(), (4 + 5 * t).dp.toPx(), alpha = (1 - t) * 0.6f)
        drawCircle(color(), 4.dp.toPx())
    }
}

/** A page or a part of one without content: the fox says what is the matter, and below it stands what can be done. */
@Composable
fun Empty(icon: String, title: String, note: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Scene(Mood.of(icon), title)
        Label(note, Modifier.padding(top = 12.dp).widthIn(max = 300.dp), color = Tone.Muted, align = TextAlign.Center, lines = 5)
        if (action != null) Box(Modifier.padding(top = 14.dp)) { action() }
    }
}

/** A bar in the place of text that is still loading. */
@Composable
fun Bone(width: Float, height: Dp = 15.dp, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth(width).height(height).background(Tone.Well, Shapes.Pill))
