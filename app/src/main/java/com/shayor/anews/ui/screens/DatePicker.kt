package com.shayor.anews.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shayor.anews.data.Span
import com.shayor.anews.ui.dayName
import com.shayor.anews.ui.kit.*
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

val SpanSaver = listSaver<Span?, Long>({ span -> span?.let { listOf(it.first.toEpochDay(), it.last.toEpochDay()) }.orEmpty() }, { if (it.isEmpty()) null else Span(LocalDate.ofEpochDay(it[0]), LocalDate.ofEpochDay(it[1])) })

/** How many months there are to leaf through, before and after this one. */
private const val REACH = 60
private val CELL = 44.dp

/**
 * A month to choose days from. One tap picks a day and a second one stretches it to a range; holding a day and dragging paints
 * the range directly. The band between the two ends flows to its new place, over the ends of the weeks. [marked] days have an
 * episode of something the reader follows.
 */
@Composable
fun DatePicker(chosen: Span?, today: LocalDate, marked: Set<LocalDate>, modifier: Modifier = Modifier, onChoose: (Span) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val week = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val home = remember(today) { YearMonth.from(today) }
    var span by remember(chosen) { mutableStateOf(chosen ?: Span(today, today)) }
    // Set while a single day waits for its other end.
    var open by remember(chosen) { mutableStateOf(chosen == null || chosen.first == chosen.last) }
    val pager = rememberPagerState((REACH + ChronoUnit.MONTHS.between(home, YearMonth.from(span.first)).toInt()).coerceIn(0, 2 * REACH)) { 2 * REACH + 1 }
    val month = home.plusMonths((pager.targetPage - REACH).toLong())
    fun go(to: YearMonth) = scope.launch { pager.animateScrollToPage((REACH + ChronoUnit.MONTHS.between(home, to).toInt()).coerceIn(0, 2 * REACH), animationSpec = spring(1f, 300f)) }
    fun tap(day: LocalDate) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        if (open && day != span.first) {
            span = Span.between(span.first, day)
            open = false
        } else {
            span = Span(day, day)
            open = true
        }
    }
    fun quick(first: LocalDate, last: LocalDate) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        span = Span(first, last)
        open = false
        go(YearMonth.from(first))
    }
    val room = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    Column(modifier.fillMaxWidth().heightIn(max = room * 0.72f).clip(Shapes.Panel).background(Tone.Card).verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { RollingLabel("${month.month.getDisplayName(TextStyle.FULL, Locale.US)} ${month.year}", style = Type.Lead) }
            IconButton(Line.Back, "The month before", color = Tone.Groove) { go(month.minusMonths(1)) }
            IconButton(Line.Next, "The month after", color = Tone.Groove) { go(month.plusMonths(1)) }
        }
        Row(Modifier.padding(horizontal = 12.dp).padding(top = 10.dp).clearAndSetSemantics { }) {
            repeat(7) { Label(week.plus(it.toLong()).getDisplayName(TextStyle.SHORT, Locale.US), Modifier.weight(1f), Type.Tiny, Tone.Muted, TextAlign.Center) }
        }
        HorizontalPager(pager, Modifier.padding(top = 4.dp), beyondViewportPageCount = 0, key = { it }) { page ->
            Month(home.plusMonths((page - REACH).toLong()), week, span, today, marked, ::tap) { from, to ->
                val next = Span.between(from, to)
                if (next != span) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                span = next
                open = false
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(7.dp)) {
            val monday = today.with(TemporalAdjusters.previousOrSame(week))
            val saturday = if (today.dayOfWeek == DayOfWeek.SUNDAY) today.minusDays(1) else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            for ((name, first, last) in listOf(
                Triple("Yesterday", today.minusDays(1), today.minusDays(1)), Triple("Weekend", saturday, saturday.plusDays(1)), Triple("Next week", monday.plusDays(7), monday.plusDays(13)),
                Triple("Last week", monday.minusDays(7), monday.minusDays(1)), Triple("Whole month", month.atDay(1), month.atEndOfMonth()),
            )) Choice(name, span == Span(first, last), role = Role.Button) { quick(first, last) }
        }
        val count = span.days.size
        Label(if (open) "Tap another day for a range, or hold and drag" else if (count == Span.MOST) "A range holds up to ${Span.MOST} days" else span.label(), Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 10.dp), Type.Meta, Tone.Muted, lines = 2)
        Button(if (count == 1) "Show ${dayName(span.first, today).let { if (' ' in it) it else it.lowercase() }}" else "Show $count days", Modifier.padding(horizontal = 14.dp).fillMaxWidth()) { onChoose(span) }
    }
}

@Composable
private fun Month(month: YearMonth, week: DayOfWeek, span: Span, today: LocalDate, marked: Set<LocalDate>, onTap: (LocalDate) -> Unit, onPaint: (LocalDate, LocalDate) -> Unit) {
    // The day in the upper left, often still of the month before.
    val corner = remember(month, week) { month.atDay(1).with(TemporalAdjusters.previousOrSame(week)) }
    val spec = spring<Float>(0.85f, 320f, 0.01f)
    val from = animateFloatAsState(ChronoUnit.DAYS.between(corner, span.first).toFloat(), spec, label = "from")
    val to = animateFloatAsState(ChronoUnit.DAYS.between(corner, span.last).toFloat(), spec, label = "to")
    val haptic = LocalHapticFeedback.current
    val paint by rememberUpdatedState(onPaint)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).pointerInput(corner) {
            fun day(at: Offset): LocalDate = corner.plusDays(((at.y / CELL.toPx()).toInt().coerceIn(0, 5) * 7 + (at.x / (size.width / 7f)).toInt().coerceIn(0, 6)).toLong())
            var start = corner
            detectDragGesturesAfterLongPress(onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                start = day(it)
                paint(start, start)
            }) { change, _ ->
                change.consume()
                paint(start, day(change.position))
            }
        }.drawBehind {
            val w = size.width / 7
            val h = CELL.toPx()
            val r = 19.dp.toPx()
            for (row in 0 until 6) {
                val a = maxOf(from.value, row * 7f)
                val b = minOf(to.value, row * 7f + 6f)
                if (a > row * 7 + 6.5f || b < row * 7 - 0.5f || b < a) continue
                val y = row * h + h / 2 - r
                val x = (a - row * 7 + 0.5f) * w - r
                drawRoundRect(Tone.Pale, Offset(x, y), Size((b - a) * w + 2 * r, 2 * r), CornerRadius(r))
            }
            for (end in floatArrayOf(from.value, to.value)) if (end > -0.5f && end < 41.5f) {
                val row = (end + 0.001f).toInt().coerceIn(0, 41) / 7
                drawCircle(Tone.Syrup, r, Offset(((end - row * 7).coerceIn(0f, 6f) + 0.5f) * w, row * h + h / 2))
            }
        },
    ) {
        repeat(6) { row ->
            Row {
                repeat(7) { column ->
                    val day = corner.plusDays((row * 7 + column).toLong())
                    val inside = YearMonth.from(day) == month
                    val end = day == span.first || day == span.last
                    Box(
                        Modifier.weight(1f).height(CELL).pressable(role = Role.Button) { onTap(day) }.semantics { contentDescription = dayName(day, today); selected = day in span.first..span.last }
                            .drawWithContent {
                                if (day == today && !end) drawCircle(Tone.SyrupLine, 18.dp.toPx(), style = Stroke(1.6f.dp.toPx()))
                                drawContent()
                                if (day in marked) drawCircle(if (end) Tone.OnSyrup else Tone.SyrupLine, 2.dp.toPx(), Offset(size.width / 2, size.height - 8.dp.toPx()))
                            },
                        Alignment.Center,
                    ) { Label("${day.dayOfMonth}", Modifier.clearAndSetSemantics { }, if (end || day == today) Type.Head else Type.Label, if (end) Tone.OnSyrup else if (inside) Tone.Ink else Tone.Faint.copy(alpha = 0.6f)) }
                }
            }
        }
    }
}
