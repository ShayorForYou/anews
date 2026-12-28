package com.shayor.anews.ui.screens

import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.AppModel
import com.shayor.anews.data.Prefs
import com.shayor.anews.data.Title
import com.shayor.anews.ui.Cut
import com.shayor.anews.ui.LocalModel
import com.shayor.anews.ui.Picture
import com.shayor.anews.ui.kit.*

/** The colours that come with the app, and below them those the reader has made. */
@Composable
internal fun Themes(prefs: Prefs, title: Title?) {
    val model = LocalModel.current
    val now = Tone.colours
    val own = remember(prefs.own) { prefs.own.map { it.colours() } }
    val wide = Modifier.padding(horizontal = 20.dp)
    val art = @Composable { Picture(title?.banner ?: title?.cover, title?.color ?: 0, Modifier.fillMaxSize(), Cut.Large) }
    Column {
        ColourPanels(Colours.all, now, wide.padding(top = 4.dp), art = art)
        if (own.isNotEmpty()) key(own.map { it.id }) { ColourPanels(own, now, wide.padding(top = 8.dp), 92.dp, art) }
        Row(wide.padding(top = 6.dp), Arrangement.spacedBy(4.dp)) {
            prefs.own.find { it.id == now.id }?.let { worn -> Chip("Edit ${worn.name}") { model.styling = worn } }
            if (own.size < Own.MOST) Chip("Make your own") {
                // It begins as the colours in use, so there is something to change.
                val taken = prefs.own.map { it.name }
                val name = generateSequence(1) { it + 1 }.map { if (it == 1) "My theme" else "My theme $it" }.first { it !in taken }
                model.styling = Own("own${System.currentTimeMillis()}", name, now.light.toArgb(), now.sea[0].brightened().let { lerp(it, now.sea[0], 0.5f) }.toArgb(), now.sea[0].toArgb())
            }
        }
    }
}

private enum class Part(val label: String, val of: (Own) -> Int, val with: (Own, Int) -> Own) {
    Accent("Accent", { it.light }, { own, c -> own.copy(light = c) }), Bar("Bar", { it.sea }, { own, c -> own.copy(sea = c) }), Page("Page", { it.room }, { own, c -> own.copy(room = c) })
}

/**
 * Where a theme is made or changed. Only the small view on top follows the finger. The app takes the colours on when they are saved,
 * so nothing on the screen moves or changes while one is being looked for, and leaving the sheet leaves everything as it was.
 */
@Composable
internal fun ThemeSheet(model: AppModel) = BottomSheet(model.styling, { "Your colours" }, { model.styling = null }) { theme ->
    val prefs by model.prefs.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf(theme) }
    var part by remember { mutableStateOf(Part.Accent) }
    // Where each colour lies: across for the hue, down for the shade. Kept as it was set, since a hue cannot be read back from white.
    val spots = remember { mutableStateMapOf(*Part.entries.map { it to spotOf(Color(it.of(theme))) }.toTypedArray()) }
    val field = rememberTextFieldState(theme.name)
    val known = remember { prefs.own.any { it.id == theme.id } }
    fun go(to: Offset) { spots[part] = to; draft = part.with(draft, colourAt(to).toArgb()) }
    val inset = Modifier.padding(horizontal = SIDE)
    Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(12.dp)) {
        Sample({ draft }, inset.fillMaxWidth().height(104.dp).clip(Shapes.Row))
        Row(inset.fillMaxWidth()) {
            for (one in Part.entries) {
                val on = animateFloatAsState(if (one == part) 1f else 0f, tween(160, easing = Motion.Out), label = "on")
                Column(
                    Modifier.weight(1f).pressable(role = Role.RadioButton) { part = one }.semantics(mergeDescendants = true) { selected = one == part }.padding(vertical = 6.dp),
                    Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.size(40.dp).drawBehind {
                        val r = size.minDimension / 2
                        val line = 2.dp.toPx()
                        drawCircle(Tone.Ink, r - line / 2, alpha = on.value, style = Stroke(line))
                        drawCircle(Color(one.of(draft)), r - 4.dp.toPx())
                        drawCircle(Tone.Ink, r - 4.5.dp.toPx(), alpha = 0.2f, style = Stroke(1.dp.toPx()))
                    })
                    TintedLabel(one.label, style = Type.Label) { lerp(Tone.Muted, Tone.Ink, on.value) }
                }
            }
        }
        val spot = { spots.getValue(part) }
        Slide("Hue", { spot().x }, { List(13) { Color.hsv(it * 30f % 360f, 1f, 1f) } }, { colourAt(Offset(spot().x, 0.5f)) }) { x ->
            // On white no hue can be told from another, so looking for one brings its colour out.
            go(Offset(x, spot().y.let { if (it < 0.06f) 0.5f else it }))
        }
        Slide("Shade", { spot().y }, { List(9) { colourAt(Offset(spot().x, it / 8f)) } }, { colourAt(spot()) }) { go(Offset(spot().x, it)) }
        Field(field, "Name", inset.fillMaxWidth().padding(top = 4.dp), Line.Letters, color = Tone.Groove, limit = InputTransformation.maxLength(Own.LONGEST))
        Button("Save", inset.fillMaxWidth()) {
            val made = draft.copy(name = field.text.trim().toString().ifEmpty { theme.name })
            model.change { p -> p.copy(own = if (known) p.own.map { if (it.id == made.id) made else it } else p.own + made, colours = made.id) }
            Tone.colours = made.colours()
            model.styling = null
        }
        if (known) {
            var sure by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.CenterHorizontally).pressable {
                if (!sure) sure = true else {
                    model.change { p -> p.copy(own = p.own.filter { it.id != theme.id }, colours = Colours.Sunset.id) }
                    Tone.colours = Colours.Sunset
                    model.styling = null
                }
            }.heightIn(min = 44.dp).padding(horizontal = 18.dp), Alignment.Center) { Label(if (sure) "Tap again to delete it" else "Delete", style = Type.Label, color = if (sure) Tone.Cherry else Tone.Muted) }
        }
    }
}

/**
 * A thin line of colours with a knob on it. The knob lies exactly on the colour that is chosen, and while a finger covers it, the
 * colour is shown in a drop above. The line keeps the finger to itself, so neither the sheet nor the system moves with it.
 * It takes touches from one side of the screen to the other, or a finger that sets down at the very end of it would mean going back.
 */
@Composable
private fun Slide(name: String, at: () -> Float, line: () -> List<Color>, color: () -> Color, onMove: (Float) -> Unit) {
    val move by rememberUpdatedState(onMove)
    var held by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(if (held) 1f else 0f, tween(140, easing = Motion.Out), label = "lift")
    Spacer(
        Modifier.fillMaxWidth().height(44.dp).systemGestureExclusion().semantics {
            contentDescription = name
            progressBarRangeInfo = ProgressBarRangeInfo(at(), 0f..1f)
            setProgress { move(it.coerceIn(0f, 1f)); true }
        }.pointerInput(Unit) {
            val r = KNOB.toPx() + SIDE.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                fun to(x: Float) = move(((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f))
                down.consume()
                held = true
                try {
                    to(down.position.x)
                    drag(down.id) { it.consume(); to(it.position.x) }
                } finally { held = false }
            }
        }.drawWithCache {
            val knob = KNOB.toPx()
            val r = knob + SIDE.toPx()
            val thick = 14.dp.toPx()
            val inks = Brush.horizontalGradient(line(), r, size.width - r)
            onDrawBehind {
                drawRoundRect(inks, Offset(r - thick / 2, (size.height - thick) / 2), Size(size.width - 2 * r + thick, thick), CornerRadius(thick / 2))
                val middle = Offset(r + at() * (size.width - 2 * r), size.height / 2)
                val t = lift.value
                if (t > 0.01f) {
                    val drop = middle - Offset(0f, 46.dp.toPx() * t)
                    drawCircle(Color.White, 21.dp.toPx() * t, drop)
                    drawCircle(Color.Black, 21.dp.toPx() * t, drop, alpha = 0.22f, style = Stroke(1.dp.toPx()))
                    drawCircle(color(), 18.dp.toPx() * t, drop)
                }
                drawCircle(Color.White, knob, middle)
                drawCircle(Color.Black, knob, middle, alpha = 0.22f, style = Stroke(1.dp.toPx()))
                drawCircle(color(), knob - 4.dp.toPx(), middle)
            }
        },
    )
}

private val KNOB = 14.dp
private val SIDE = 24.dp

/** The app in small: a card in its room, and the bar with its mark. Everything is read while drawing. */
@Composable
private fun Sample(theme: () -> Own, modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val c = theme().colours()
        val room = if (Tone.dark) c.night else c.day
        val u = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val sweep = Brush.horizontalGradient(listOf(lerp(c.bright[2], Color.White, 0.34f), c.bright[2]), 16 * u, w * 0.62f)
        val switch = Path().apply { slant(Rect(w - 68 * u, 24 * u, w - 30 * u, 45 * u), 6 * u) }
        val knob = Path().apply { slant(Rect(w - 51 * u, 27 * u, w - 34 * u, 42 * u), 4 * u) }
        onDrawBehind {
            drawRect(room.base[1])
            drawRoundRect(room.card, Offset(12 * u, 12 * u), Size(w - 24 * u, 44 * u), CornerRadius(8 * u))
            drawRoundRect(room.ink, Offset(24 * u, 23 * u), Size(92 * u, 7 * u), CornerRadius(4 * u))
            drawRoundRect(room.groove, Offset(24 * u, 38 * u), Size(w - 116 * u, 6 * u), CornerRadius(3 * u))
            drawRoundRect(sweep, Offset(24 * u, 38 * u), Size((w - 116 * u) * 0.62f, 6 * u), CornerRadius(3 * u))
            drawPath(switch, c.main)
            drawPath(knob, c.onMain)
            drawRoundRect(c.sea[0], Offset(w / 2 - 62 * u, h - 32 * u), Size(124 * u, 25 * u), CornerRadius(10 * u))
            for (i in 0..2) drawCircle(lerp(Color.White, c.sea[0], 0.28f), 4 * u, Offset(w / 2 + (28 * i - 42) * u, h - 19 * u))
            drawCircle(c.light, 11 * u, Offset(w / 2 + 42 * u, h - 30 * u))
        }
    }.clearAndSetSemantics { })
}

/** The colour of a hue, across, and a shade, from white at 0 over the full colour to dark at 1. */
internal fun colourAt(spot: Offset): Color = Color.hsv((spot.x * 360f).coerceIn(0f, 359.9f), (spot.y * 2).coerceIn(0f, 1f), 1f - 0.75f * ((spot.y - 0.5f) * 2).coerceIn(0f, 1f))

/** Where a colour lies, or the nearest place to it. */
internal fun spotOf(c: Color): Offset {
    val most = maxOf(c.red, c.green, c.blue)
    val least = minOf(c.red, c.green, c.blue)
    val span = most - least
    val hue = when {
        span < 0.001f -> 0f
        most == c.red -> ((c.green - c.blue) / span + 6f) % 6f
        most == c.green -> (c.blue - c.red) / span + 2f
        else -> (c.red - c.green) / span + 4f
    } / 6f
    val full = if (most <= 0f) 0f else span / most
    return Offset(hue, if (most > 0.97f) full / 2 else 0.5f + ((1f - most) / 0.75f).coerceIn(0f, 1f) / 2)
}
