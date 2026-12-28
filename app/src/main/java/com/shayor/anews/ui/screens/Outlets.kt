package com.shayor.anews.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import com.shayor.anews.ui.Named
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shayor.anews.data.Prefs
import com.shayor.anews.data.Source
import com.shayor.anews.data.Sources
import com.shayor.anews.ui.LocalModel
import com.shayor.anews.ui.kit.*

/**
 * Every outlet at once, to switch on and off. Searching draws the ones that match together: they glide to their new places
 * while the others shrink away, and the panel closes around them.
 */
@Composable
internal fun Outlets(prefs: Prefs, modifier: Modifier = Modifier, onSearch: () -> Unit) {
    val model = LocalModel.current
    val field = rememberTextFieldState()
    val wish = field.text.trim().toString()
    val hits = remember(wish) { Sources.all.filter { wish.isEmpty() || it.name.contains(wish, true) || it.mark.contains(wish, true) || it.note.contains(wish, true) } }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Named("News from", Type.Section, Modifier.weight(1f))
            RollingLabel("${prefs.sources.size} of ${Sources.all.size}", style = Type.Label, color = Tone.Muted)
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp).fillMaxWidth().card(Shapes.Panel).padding(12.dp)) {
            Field(field, "Find a source", Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onSearch() }, color = Tone.Groove)
            Box(Modifier.padding(top = 14.dp)) {
                Wall(hits) { source, shown -> Outlet(source, prefs.isOn(source), shown) { model.change { it.copy(switched = it.switched + (source.id to !it.isOn(source))) } } }
                if (hits.isEmpty()) Label("No source matches “$wish”", Modifier.align(Alignment.Center).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, Type.Label, Tone.Muted, TextAlign.Center, 2)
            }
        }
    }
}

/** Lays out all outlets in rows, those among [hits] one after the other. Whatever has to move does so while it is placed. */
@Composable
private fun Wall(hits: List<Source>, cell: @Composable (Source, Boolean) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns = (maxWidth / (80.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.3f))).toInt().coerceIn(3, 7)
    val rows = animateFloatAsState(((hits.size + columns - 1) / columns).coerceAtLeast(1).toFloat(), spring(0.9f, 300f, 0.002f), label = "rows")
    val arrive = rememberArrival()
    val spots = Sources.all.map { source ->
        val i = hits.indexOf(source)
        val last = remember { intArrayOf(0) }
        if (i >= 0) last[0] = i // one that leaves does so from where it was
        val glide = spring(0.82f, 280f, 0.002f)
        Triple(
            animateFloatAsState((last[0] % columns).toFloat(), glide, label = "column"), animateFloatAsState((last[0] / columns).toFloat(), glide, label = "row"),
            animateFloatAsState(if (i >= 0) 1f else 0f, if (i >= 0) spring(0.68f, 340f) else tween(180), label = "size"),
        )
    }
    Layout({ Sources.all.forEachIndexed { i, source -> Box(arrive(i)) { cell(source, source in hits) } } }) { cells, space ->
        val wide = space.maxWidth / columns
        val placed = cells.map { it.measure(Constraints.fixedWidth(wide)) }
        val tall = placed.maxOf { it.height }
        layout(space.maxWidth, (tall * rows.value).toInt()) {
            placed.forEachIndexed { i, one ->
                val (x, y, size) = spots[i]
                if (size.value > 0.01f) one.placeWithLayer(0, 0) {
                    translationX = x.value * wide
                    translationY = y.value * tall
                    scaleX = 0.5f + 0.5f * size.value
                    scaleY = scaleX
                    alpha = size.value.coerceIn(0f, 1f)
                }
            }
        }
    }
}

/** One outlet by its initials. Switched on, its colour runs in from the left and a tick lands on its corner. */
@Composable
private fun Outlet(source: Source, on: Boolean, shown: Boolean, onToggle: () -> Unit) {
    val lit = animateFloatAsState(if (on) 1f else 0f, spring(0.72f, 260f, 0.002f), label = "lit")
    Column(
        (if (shown) Modifier.switch(on, onToggle) else Modifier.clearAndSetSemantics { }).semantics(mergeDescendants = true) { }.fillMaxWidth().padding(vertical = 6.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(66.dp, 54.dp).drawWithCache {
            val slip = Path().apply { slant(Rect(Offset.Zero, size), 10.dp.toPx()) }
            val part = Path()
            val lean = size.height * LEAN
            onDrawBehind {
                val t = lit.value.coerceIn(0f, 1f)
                if (t < 1f) drawPath(slip, Tone.Groove)
                if (t >= 1f) drawPath(slip, Color(source.color)) else if (t > 0f) {
                    part.slant(Rect(0f, 0f, lean * 2 + (size.width - lean * 2) * t, size.height), 10.dp.toPx())
                    drawPath(part, Color(source.color), alpha = (t * 3f).coerceAtMost(1f))
                }
            }
        }, Alignment.Center) {
            Snug(1f) { TintedLabel(source.mark, Modifier.clearAndSetSemantics { }, Type.Head.copy(fontSize = (if (source.mark.length > 2) 14 else 17).sp, letterSpacing = 0.sp)) { lerp(Tone.Muted, Color.White, lit.value.coerceIn(0f, 1f)) } }
            Box(Modifier.align(Alignment.BottomEnd).graphicsLayer { scaleX = lit.value; scaleY = lit.value }.size(24.dp, 20.dp).background(Tone.Syrup, Shapes.Tag), Alignment.Center) {
                Glyph(Line.Check, size = 11.dp, weight = 3f) { Tone.OnSyrup }
            }
        }
        Snug(1.3f) { Label(source.name, Modifier.padding(horizontal = 3.dp), Type.Tiny.copy(fontWeight = Type.Label.fontWeight), if (on) Tone.Ink else Tone.Muted, TextAlign.Center, 2, 2) }
    }
}
