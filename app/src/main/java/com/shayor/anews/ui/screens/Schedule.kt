package com.shayor.anews.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shayor.anews.data.Airing
import com.shayor.anews.data.Arc
import com.shayor.anews.data.Run
import com.shayor.anews.data.Detail
import com.shayor.anews.data.Follow
import com.shayor.anews.data.Title
import com.shayor.anews.data.dayOf
import com.shayor.anews.ui.*
import com.shayor.anews.ui.kit.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** An episode in the schedule. [at] is 0 when only the [day] is known, and there may be neither. */
internal data class Slot(val episode: Int, val at: Long, val day: LocalDate?)

/** Puts the known dates in order, from the first episode on where only a few are missing. The first one aired on the day the show began. */
internal fun slots(airings: List<Airing>, start: LocalDate?, day: (Long) -> LocalDate): List<Slot> {
    val known = airings.associateBy { it.episode }
    val first = known.keys.minOrNull() ?: return emptyList()
    return ((if (first <= 7) 1 else first)..known.keys.max()).map { n -> known[n]?.let { Slot(n, it.at, day(it.at)) } ?: Slot(n, 0, if (n == 1) start else null) }
}

private val month = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val full = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.US)

/** How many are shown before and after the one that matters, until the reader asks for all. */
private const val BEFORE = 3
private const val AFTER = 7

/**
 * When every episode aired or will air, along a thread. It opens at the next broadcast, or where the reader is in a show that has
 * ended. What has been watched colours the thread.
 */
internal fun LazyListScope.schedule(title: Title, detail: Detail, airings: List<Airing>, out: Int, follow: Follow?, earlier: Boolean, later: Boolean, onEarlier: () -> Unit, onLater: () -> Unit) {
    val start = runCatching { LocalDate.of(title.year, title.month, title.day) }.getOrNull()
    val all = slots(airings, start, { dayOf(it) })
    if (all.isEmpty()) {
        item("undated") { Undated(title, start, detail.ended, out) }
        return
    }
    val next = all.indexOfFirst { it.at > Clock.now }
    val focus = if (next >= 0) next else all.indexOfFirst { it.episode == (follow?.progress ?: 0) + 1 }.coerceAtLeast(0)
    val from = if (earlier) 0 else (focus - BEFORE).coerceAtLeast(0).let { if (it <= 2) 0 else it }
    val to = if (later) all.lastIndex else (focus + AFTER).coerceAtMost(all.lastIndex).let { if (all.lastIndex - it <= 2) all.lastIndex else it }
    if (from > 0) item("earlier") { Button("$from earlier episodes", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), strong = false, onClick = onEarlier) }
    else if (all[0].episode > 1) item("before") { Label("Episodes 1 to ${all[0].episode - 1} aired before ${all[0].day?.let(full::format) ?: "that"}", Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp), Type.Label, Tone.Muted, lines = 3) }
    // A new month is written above its first day. One without a date belongs to the month before it.
    var last: String? = null
    val rows = all.subList(from, to + 1).map { slot -> val name = slot.day?.let(month::format); Pair(slot, name?.takeIf { it != last }).also { if (name != null) last = name } }
    items(rows, { "e${it.first.episode}" }, { if (it.second == null) "slot" else "month" }) { (slot, heading) ->
        Column(Modifier.animateItem()) {
            if (heading != null) Label(heading, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }, Type.Lead)
            Broadcast(slot, detail.names[slot.episode], next >= 0 && slot.episode == all[next].episode, slot.episode <= out, follow, slot.episode == all[0].episode, slot.episode == all.last().episode)
        }
    }
    if (to < all.lastIndex) item("later") { Button("${all.lastIndex - to} more episodes", Modifier.padding(horizontal = 20.dp).padding(top = 12.dp).fillMaxWidth(), strong = false, onClick = onLater) }
    item("zone") {
        val open = title.episodes - all.last().episode
        Label((if (open > 0) "$open more without a date yet. " else "") + "These are the broadcast times in Japan, shown in your time zone.", Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), Type.Meta, Tone.Muted, lines = 4)
    }
}

/** The episodes of one season inside a long show, with the way to mark all of it at once. */
internal fun LazyListScope.season(arc: Arc, run: Run, detail: Detail, out: Int, follow: Follow?, onAll: () -> Unit) {
    item("season") {
        val model = LocalModel.current
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
            Label(listOfNotNull(arc.label, arc.name).joinToString(": "), Modifier.semantics { heading() }, Type.Section, lines = 2)
            Label("Episodes ${arc.from} to ${arc.to}", style = Type.Label, color = Tone.Muted)
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(4.dp)) {
                if (follow != null && follow.progress < arc.to) Chip("Watched up to ${arc.to}") { model.setProgress(follow, arc.to) }
                Chip("All episodes", onClick = onAll)
            }
        }
    }
    val exact = detail.airings.associate { it.episode to it.at }
    items((arc.from..arc.to).toList(), { "a$it" }, { "slot" }) { n ->
        val at = exact[n] ?: run.dates[n] ?: 0L
        Broadcast(Slot(n, at, if (at > 0) dayOf(at) else null), detail.names[n] ?: run.names[n], false, n <= out, follow, n == arc.from, n == arc.to, dated = true)
    }
}

/** A knot in the thread: a cut like all else, small enough to be read as a point. */
private fun DrawScope.knot(x: Float, y: Float, r: Float, color: Color, style: DrawStyle = Fill) =
    drawPath(Path().apply { slant(Rect(x - r, y - r, x + r, y + r), r * 0.4f) }, color, style = style)

/** The day, the thread with its knot, and what is on. The next one lies on a card with the time that is left. */
@Composable
private fun Broadcast(slot: Slot, name: String?, next: Boolean, out: Boolean, follow: Follow?, first: Boolean, last: Boolean, /** Shows the full date in place of the hour, for what aired long ago. */ dated: Boolean = false) {
    val model = LocalModel.current
    val seen = follow != null && follow.progress >= slot.episode
    val on = animateFloatAsState(if (seen) 1f else 0f, Motion.soft(), label = "seen")
    val quiet = if (out || next) Tone.Ink else Tone.Muted
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).then(if (next) Modifier.padding(vertical = 3.dp).card(Shapes.Row) else Modifier).drawBehind {
            val x = 76.dp.toPx()
            val y = size.height / 2
            val line = 2.dp.toPx()
            val t = on.value.coerceIn(0f, 1f)
            val thread = lerp(Tone.Hair, Tone.SyrupLine, t)
            if (!first) drawLine(thread, Offset(x, 0f), Offset(x, y - 9.dp.toPx()), line)
            if (!last) drawLine(thread, Offset(x, y + 9.dp.toPx()), Offset(x, size.height), line)
            when {
                next -> { knot(x, y, 9.dp.toPx(), Tone.Syrup.copy(alpha = 0.32f)); knot(x, y, 5.5f.dp.toPx(), Tone.Syrup) }
                out -> knot(x, y, 5.dp.toPx(), lerp(Tone.Faint, Tone.SyrupLine, t))
                else -> knot(x, y, 4.5f.dp.toPx(), Tone.Faint, Stroke(1.6f.dp.toPx()))
            }
        }.heightIn(min = 70.dp).padding(start = 8.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(50.dp).then(if (slot.day != null) Modifier.semantics { contentDescription = full.format(slot.day) } else Modifier.clearAndSetSemantics { }), horizontalAlignment = Alignment.CenterHorizontally) {
                Snug(1.2f) {
                    if (slot.day != null) Label(weekday.format(slot.day), style = Type.Meta, color = Tone.Muted)
                    Label(slot.day?.dayOfMonth?.toString() ?: "–", style = Type.Section, color = if (slot.day == null) Tone.Faint else quiet)
                }
            }
            Column(Modifier.weight(1f).padding(start = 40.dp, end = 8.dp), Arrangement.spacedBy(1.dp)) {
                Label(if (dated) (name ?: "Episode ${slot.episode}") else if (slot.at > 0) hourOf(slot.at) else if (slot.day != null) "First broadcast" else "Date not known", lines = if (dated) 2 else 1, style = Type.Large, color = if (slot.at > 0 || dated) quiet else Tone.Muted)
                Label(if (dated) listOfNotNull("Episode ${slot.episode}".takeIf { name != null }, slot.day?.let(full::format)).joinToString(" · ") else "Episode ${slot.episode}" + if (name != null) ", $name" else "", style = Type.Meta, color = Tone.Muted, lines = 2)
                Label("第${slot.episode}話", Modifier.clearAndSetSemantics { }, Type.Kana.copy(fontSize = 11.sp), if (out || next) Tone.SyrupText else Tone.Faint)
            }
        }
        if (out) {
            if (follow != null) Box(
                Modifier.size(48.dp).pressable(role = Role.Checkbox) { model.setProgress(follow, if (seen) slot.episode - 1 else slot.episode) }
                    .semantics { contentDescription = "Episode ${slot.episode} watched"; toggleableState = ToggleableState(seen) }
                    .notch({ on.value }, 10.dp),
                Alignment.Center,
            ) { Glyph(Line.Check, size = 15.dp, weight = 2.6f) { lerp(Tone.Faint, Tone.OnSyrup, on.value.coerceIn(0f, 1f)) } }
        } else if (slot.at > 0) {
            if (next) Box(Modifier.padding(end = 10.dp).background(Tone.Syrup, Shapes.Tag).padding(horizontal = 13.dp, vertical = 6.dp)) { Ticking(color = Tone.OnSyrup, text = remember(slot.at) { { until(slot.at, it) } }) }
            else Ticking(Modifier.padding(end = 14.dp), text = remember(slot.at) { { until(slot.at, it) } })
        }
    }
}

/** For shows from before dates were kept for each episode: when they ran. */
@Composable
private fun Undated(title: Title, start: LocalDate?, end: LocalDate?, out: Int) {
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp).fillMaxWidth().card().padding(20.dp), Arrangement.spacedBy(16.dp)) {
        if (start != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Label("First aired", style = Type.Meta, color = Tone.Muted); Label(full.format(start), style = Type.Head, lines = 2) }
            if (end != null && end != start) {
                Spacer(Modifier.padding(horizontal = 14.dp).size(36.dp, 10.dp).drawBehind {
                    val y = size.height / 2
                    drawLine(Tone.sweep(0f, size.width), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                    drawCircle(Tone.colours.bright[0], 4.dp.toPx(), Offset(4.dp.toPx(), y)); drawCircle(Tone.colours.bright[2], 4.dp.toPx(), Offset(size.width - 4.dp.toPx(), y))
                })
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) { Label("Last aired", style = Type.Meta, color = Tone.Muted); Label(full.format(end), style = Type.Head, align = TextAlign.End, lines = 2) }
            }
        }
        Label((if (out == 1) "One episode. " else "$out episodes. ") + "There are no dates for ${if (out == 1) "it" else "single episodes"} on AniList.", style = Type.Label, color = Tone.Muted, lines = 3)
    }
}
