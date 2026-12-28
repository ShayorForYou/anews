package com.shayor.anews.ui.kit

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.key
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.max

enum class ThemeMode(val label: String) {
    Light("Light"), Dark("Dark"), Auto("Automatic");

    val next get() = entries[(ordinal + 1) % entries.size]

    fun isDark(system: Boolean) = this == Dark || this == Auto && system

    companion object {
        /** As the system says until the reader chooses something else. */
        fun of(saved: String?) = entries.find { it.name == saved } ?: Auto
    }
}

@Stable
private class ThemeState(val look: (ThemeMode, Offset) -> Unit, val paint: (Colours, Offset) -> Unit)

private val LocalTheme = staticCompositionLocalOf { ThemeState({ _, _ -> }) { _, _ -> } }

/**
 * Lets another look, or other colours, spread over the app in a growing circle. The old look is kept as a picture on top and cut
 * away, so the screen underneath is the real one from the first frame.
 */
@Composable
fun ThemeHost(onLook: (ThemeMode) -> Unit, onPaint: (Colours) -> Unit, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val spread = remember { Animatable(0f) }
    var recording by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hole = remember { Path() }

    val theme = remember {
        fun spread(at: Offset, wait: Boolean, change: () -> Unit) {
            if (!recording && before == null) scope.launch {
                try {
                    recording = true
                    repeat(2) { withFrameNanos { } } // one frame to notice the flag, one to fill the layer
                    val picture = layer.toImageBitmap()
                    spread.snapTo(0f)
                    origin = at
                    before = picture
                    recording = false
                    val was = Tone.dark to Tone.colours
                    change()
                    // Only the system knows whether it is dark right now, and it answers a moment later.
                    if (wait) withTimeoutOrNull(150) { snapshotFlow { Tone.dark }.first { it != was.first } }
                    if (Tone.dark to Tone.colours == was) return@launch // nothing to spread; the button shows the change
                    spread.animateTo(1f, tween(760, easing = Motion.InOut))
                } finally {
                    recording = false
                    before = null
                }
            }
        }
        ThemeState({ mode, at -> spread(at, mode == ThemeMode.Auto) { onLook(mode) } }, { colours, at -> spread(at, false) { onPaint(colours) } })
    }
    CompositionLocalProvider(LocalTheme provides theme) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                if (recording) {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                } else drawContent()
                before?.let { picture ->
                    val reach = hypot(max(origin.x, size.width - origin.x), max(origin.y, size.height - origin.y))
                    hole.reset()
                    hole.addOval(Rect(origin, reach * spread.value))
                    clipPath(hole, ClipOp.Difference) { drawImage(picture) }
                }
            },
        ) { content() }
    }
}

/** Light, dark, or as the phone has it. The new look spreads from where it was chosen. */
@Composable
fun LookPicker(now: ThemeMode, modifier: Modifier = Modifier) {
    val theme = LocalTheme.current
    var at by remember { mutableStateOf(Rect.Zero) }
    Segments(ThemeMode.entries.map { it.label }, now.ordinal, modifier.onGloballyPositioned { at = it.boundsInRoot() }, Role.RadioButton) { i ->
        if (i != now.ordinal) theme.look(ThemeMode.entries[i], Offset(at.left + at.width * (i + 0.5f) / ThemeMode.entries.size, at.center.y))
    }
}

private val SPINE = 40.dp

/**
 * One picture cut into panels, each printed in the colours it stands for. The chosen panel lies open with its name; the others
 * are closed to their spines.
 */
@Composable
fun ColourPanels(options: List<Colours>, now: Colours, modifier: Modifier = Modifier, height: Dp = 188.dp, art: @Composable () -> Unit) {
    val theme = LocalTheme.current
    val open = options.map { key(it.id) { animateFloatAsState(if (it.id == now.id) 1f else 0f, spring(0.8f, 240f, 0.001f), label = "open") } }
    // Where the panel [i] begins and how wide it is, on a strip of that width.
    fun Density.panel(i: Int, width: Float): Pair<Float, Float> {
        val gap = 6.dp.toPx()
        val spine = minOf(SPINE.toPx(), (width - gap * open.lastIndex) / (open.size + 1.5f))
        val spare = width - gap * open.lastIndex - spine * open.size
        // With none of them open, they share what is left.
        val shut = (1f - open.sumOf { it.value.coerceAtLeast(0f).toDouble() }.toFloat()).coerceAtLeast(0f) / open.size
        val sum = open.sumOf { it.value.coerceAtLeast(0f).toDouble() + shut }.toFloat()
        fun wide(n: Int) = spine + spare * (open[n].value.coerceAtLeast(0f) + shut) / sum
        var x = 0f
        for (n in 0 until i) x += wide(n) + gap
        return x to wide(i)
    }
    // How far a name lies flat: when its panel is open, or when there are so few that each is wide enough anyway.
    fun flat(i: Int) = (open[i].value + if (open.size <= 2) (1f - open.sumOf { it.value.toDouble() }.toFloat()).coerceAtLeast(0f) else 0f).coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(height)) {
        // Kept as a picture of its own, so that scrolling past costs nothing.
        Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val path = Path()
            // In black and white, with the black lifted so that it takes colour too.
            val grey = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix(FloatArray(20).also { m -> for (r in 0..2) { m[r * 5] = 0.18f; m[r * 5 + 1] = 0.5f; m[r * 5 + 2] = 0.07f; m[r * 5 + 4] = 92f }; m[18] = 1f })) }
            val inks = options.map { Brush.verticalGradient(it.bright) }
            val foot = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0x99000000))
            val line = 2.dp.toPx()
            onDrawWithContent {
                for (i in inks.indices) {
                    val (x, wide) = panel(i, size.width)
                    val at = Offset(x, 0f)
                    val part = Size(wide, size.height)
                    val corner = CornerRadius(20.dp.toPx())
                    path.rewind()
                    path.addRoundRect(RoundRect(Rect(at, part), corner))
                    clipPath(path) {
                        drawIntoCanvas { canvas ->
                            canvas.saveLayer(Rect(at, part), grey)
                            this@onDrawWithContent.drawContent()
                            canvas.restore()
                        }
                        drawRect(inks[i], at, part, blendMode = BlendMode.Multiply)
                        drawRect(foot, at, part)
                        // The name on a spine stands in the middle, so the whole of it is dimmed.
                        drawRect(Color.Black, at, part, alpha = 0.3f * (1f - open[i].value.coerceIn(0f, 1f)))
                    }
                    val t = open[i].value.coerceIn(0f, 1f)
                    if (t > 0f) drawRoundRect(Tone.Ink, at + Offset(line / 2, line / 2), Size(wide - line, size.height - line), corner, alpha = t, style = Stroke(line))
                }
            }
        }) { art() }
        Layout({
            options.forEachIndexed { i, one ->
                var center by remember { mutableStateOf(Offset.Zero) }
                Box(
                    Modifier.onGloballyPositioned { center = it.boundsInRoot().center }.pressable(role = Role.RadioButton) { if (one.id != now.id) theme.paint(one, center) }
                        .semantics(mergeDescendants = true) { selected = one.id == now.id; contentDescription = one.name },
                ) {
                    Snug(1.2f) {
                        Label(one.name, Modifier.clearAndSetSemantics { }.align(Alignment.Center).wrapContentSize(unbounded = true).widthIn(max = height - 16.dp).graphicsLayer { rotationZ = -90f; alpha = 1f - (flat(i) * 2.5f).coerceIn(0f, 1f) }, Type.Head, Color.White)
                        Label(one.name, Modifier.clearAndSetSemantics { }.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 12.dp).wrapContentSize(Alignment.BottomStart, unbounded = true).graphicsLayer { alpha = (flat(i) * 2f - 1f).coerceIn(0f, 1f) }, Type.Section, Color.White)
                    }
                }
            }
        }, Modifier.matchParentSize()) { panes, space ->
            val spots = panes.indices.map { panel(it, space.maxWidth.toFloat()) }
            val placed = panes.mapIndexed { i, pane -> pane.measure(Constraints.fixed(spots[i].second.toInt().coerceAtLeast(0), space.maxHeight)) }
            layout(space.maxWidth, space.maxHeight) { placed.forEachIndexed { i, pane -> pane.place(spots[i].first.toInt(), 0) } }
        }
    }
}

/** Lets other colours spread over the app from a place on the screen. */
@Composable
fun rememberPaint(): (Colours, Offset) -> Unit = LocalTheme.current.paint
