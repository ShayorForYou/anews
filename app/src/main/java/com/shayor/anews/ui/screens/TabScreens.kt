package com.shayor.anews.ui.screens

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateMapOf
import com.shayor.anews.ui.kit.drawAcross
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.data.*
import com.shayor.anews.ui.*
import com.shayor.anews.ui.kit.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** The large name of a tab, with room for a control beside it. With [back], it heads a page that lies over the tabs. */
@Composable
internal fun TabTitle(text: String, note: String? = null, modifier: Modifier = Modifier, back: Boolean = false, trailing: @Composable () -> Unit = {}) {
    val model = LocalModel.current
    Row(modifier.fillMaxWidth().padding(start = if (back) 14.dp else 20.dp, end = 14.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back) Box(Modifier.padding(end = 14.dp)) { IconButton(Line.Back, "Back") { model.navigator.back() } }
        Column(Modifier.weight(1f)) {
            val kana = captionOf(text)
            if (kana != null) Label(kana, Modifier.clearAndSetSemantics { }, Type.Kana.copy(letterSpacing = 0.2f.em), Tone.SyrupText)
            Label(text, Modifier.semantics { heading() }, Type.Title)
            if (note != null) RollingLabel(note, style = Type.Label, color = Tone.Muted)
        }
        trailing()
    }
}

@Composable
fun BuzzScreen() {
    val model = LocalModel.current
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val saved by model.saved.collectAsStateWithLifecycle()
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val names = remember { listOf("All", "Following") + Topic.entries.map { it.label } + "Saved" }
    val last = names.lastIndex
    val clusters = remember(edition?.made, picked, saved) {
        when (picked) {
            0 -> edition?.clusters
            1 -> edition?.clusters?.filter { it.about.isNotEmpty() }
            last -> saved?.map { Cluster(it, listOf(it)) }
            else -> edition?.clusters?.filter { it.lead.topic == Topic.entries[picked - 2] }
        }
    }
    val rows = remember(clusters) { wall(clusters.orEmpty()) }
    val top = statusBar()
    val list = rememberLazyListState(cacheWindow = Near)
    val pinned by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    LaunchedEffect(picked) { list.scrollToItem(0) }
    PullToRefresh({ model.refresh() }, top, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = barSpace())) {
            // The chips below keep room for the clock, so that they can stay under it; the title reaches into that room.
            item("title") { TabTitle("Buzz", modifier = Modifier.layout { measurable, room -> measurable.measure(room).let { layout(it.width, it.height - top.roundToPx()) { it.place(0, 0) } } }.padding(top = top + 10.dp), back = true) { IconButton(Line.Search, "Search the news") { model.navigator.open(Page.Search(news = true)) } } }
            stickyHeader("chips") {
                val ground = animateFloatAsState(if (pinned) 1f else 0f, tween(220), label = "chips")
                Row(
                    Modifier.fillMaxWidth().drawBehind { if (ground.value > 0f) drawAcross(Brush.verticalGradient(0.86f to Tone.Base[1].copy(alpha = 0.97f), 1f to Tone.Base[1].copy(alpha = 0f)), alpha = ground.value) }
                        .padding(top = top + 6.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                    Arrangement.spacedBy(7.dp),
                ) {
                    names.forEachIndexed { i, name -> Choice(name, i == picked, role = Role.Tab) { picked = i } }
                }
            }
            when {
                clusters == null -> items(4) { WallBones(it, Modifier.padding(horizontal = 14.dp, vertical = 5.dp), rememberBeat()) }
                clusters.isEmpty() -> item("empty") {
                    when (picked) {
                        1 -> Empty(Line.Bell, "Nothing about your titles yet", "Stories that mention something you follow are collected here.")
                        last -> Empty(Line.Save, "Nothing saved", "Tap the bookmark on a story to keep it here, also for reading offline.")
                        else -> Empty(Line.Buzz, "No stories here right now", "Pull down to look again.")
                    }
                }
                else -> itemsIndexed(rows, { _, it -> it[0].key }, { _, it -> it.size }) { i, row -> WallRow(row, i, Modifier.animateItem(fadeOutSpec = null).padding(horizontal = 14.dp, vertical = 5.dp)) }
            }
        }
    }
    if (!pinned) TopFade(top + 8.dp)
}

/** The schedule of the coming week, or of whatever days are chosen on the month that unfolds from the title. */
@Composable
fun CalendarScreen() {
    val model = LocalModel.current
    val follows = LocalFollows.current
    val week by model.repository.week.collectAsStateWithLifecycle()
    val offline by model.repository.offline.collectAsStateWithLifecycle()
    val today = remember(Clock.hour) { LocalDate.now() }
    var mine by rememberSaveable { mutableIntStateOf(0) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    // The chosen days, or null for the coming week.
    var chosen by rememberSaveable(stateSaver = SpanSaver) { mutableStateOf<Span?>(null) }
    val span = chosen ?: Span(today, today.plusDays(6))
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(span) { mutableStateOf(false) }
    val looked = remember(span) { mutableStateMapOf<LocalDate, List<Airing>>() }
    LaunchedEffect(span, attempt) {
        if (chosen == null) return@LaunchedEffect
        failed = false
        try {
            model.repository.schedule(span.first, span.last).collect { looked.putAll(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    val coming = remember(week) { week?.groupBy { dayOf(it.at) } }
    fun slots(day: LocalDate): List<Airing>? = (if (chosen == null) coming?.let { it[day].orEmpty() } else looked[day])?.let { all -> if (mine == 0) all else all.filter { it.title.id in follows } }
    val marked = remember(follows) { follows.values.filter { it.title.nextAt > 0 }.mapTo(HashSet()) { dayOf(it.title.nextAt) } }

    Column(Modifier.fillMaxSize().padding(top = statusBar() + 10.dp)) {
        TabTitle("Calendar", if (chosen == null) "The coming week" else span.label()) {
            if (chosen != null) Chip("Today", Modifier.padding(end = 6.dp)) { chosen = null; choosing = false }
            IconButton(if (choosing) Line.Close else Line.Calendar, if (choosing) "Close the month" else "Choose dates", color = if (choosing) Tone.Card else Tone.Syrup, ink = if (choosing) Tone.Ink else Tone.OnSyrup) { choosing = !choosing }
        }
        Unfold(choosing) {
            DatePicker(chosen, today, marked, Modifier.padding(horizontal = 14.dp).padding(top = 12.dp)) { chosen = it; choosing = false }
        }
        Segments(listOf("Everything", "Only mine"), mine, Modifier.padding(horizontal = 14.dp).padding(top = 12.dp).fillMaxWidth()) { mine = it }
        key(span) { Days(span, today, ::slots, failed || chosen == null && week == null && offline) { if (chosen == null) model.returned() else attempt++ } }
    }
}

@Composable
private fun Days(span: Span, today: LocalDate, slots: (LocalDate) -> List<Airing>?, failed: Boolean, onRetry: () -> Unit) {
    val follows = LocalFollows.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val days = remember(span) { span.days }
    val pager = rememberPagerState { days.size }
    if (days.size > 1) DayStrip(days, slots, { pager.currentPage + pager.currentPageOffsetFraction }, pager.targetPage, Modifier.padding(horizontal = 14.dp).padding(top = 10.dp)) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        scope.launch { pager.animateScrollToPage(it, animationSpec = spring(1f, 380f)) }
    }
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
        val day = days[page]
        val shown = slots(day)
        when {
            shown == null && failed -> Bare { Empty(Line.Cloud, "The schedule couldn’t be loaded", "Check your connection and try again.") { Button("Try again", onClick = onRetry) } }
            shown == null -> {
                val beat = rememberBeat()
                Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp, top = 16.dp), Arrangement.spacedBy(10.dp)) { repeat(7) { SlotBones(beat = beat) } }
            }
            shown.isEmpty() -> Bare { Empty(Line.Moon, "A quiet day", "No episodes to show for ${dayName(day, today).let { if (it[0] == 'T' || it[0] == 'Y') it.lowercase() else it }}.") }
            else -> {
                val passed = timed(shown, day == today) { now -> if (day == today) shown.count { it.at <= now } else -1 }
                LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(if (passed > 2) passed else 0), PaddingValues(top = 6.dp, bottom = dockSpace())) {
                    item("day") {
                        Row(Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                            Label(dayName(day, today), Modifier.semantics { heading() }, Type.Lead)
                            Label("${"月火水木金土日"[day.dayOfWeek.value - 1]}曜日", Modifier.clearAndSetSemantics { }, Type.Kana, Tone.SyrupText)
                        }
                    }
                    shown.forEachIndexed { i, slot ->
                        if (i == passed) item("now") { NowLine() }
                        item(slot.key, "slot") { TimeRow(slot, slot.title.id in follows, i < passed) }
                    }
                    if (passed == shown.size) item("now") { NowLine() }
                }
            }
        }
    }
}

/** A day without a list. It scrolls, since on a small screen the bar would cover its foot. */
@Composable
private fun Bare(content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = dockSpace())) { content() }

/** The days side by side, up to seven at once. The mark follows the finger while the pages below are swiped. */
@Composable
private fun DayStrip(days: List<LocalDate>, slots: (LocalDate) -> List<Airing>?, at: () -> Float, selected: Int, modifier: Modifier, onSelect: (Int) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().clip(Shapes.Row).background(Tone.Card).padding(6.dp)) {
        val cell = maxWidth / days.size.coerceAtMost(7)
        val scroll = rememberScrollState()
        val step = with(LocalDensity.current) { cell.toPx() }
        LaunchedEffect(selected) { if (days.size > 7) scroll.animateScrollTo(((selected - 3) * step).toInt().coerceAtLeast(0), spring(1f, 380f)) }
        Row(Modifier.horizontalScroll(scroll, enabled = days.size > 7).drawWithCache { val slip = Path(); onDrawBehind { slip.slant(Rect(at() * step, 0f, (at() + 1) * step, size.height), 9.dp.toPx()); drawPath(slip, Tone.Syrup) } }) {
            days.forEachIndexed { i, day ->
                val count = slots(day)?.size ?: 0
                fun near() = (1f - abs(at() - i)).coerceIn(0f, 1f)
                Column(
                    Modifier.width(cell).pressable(role = Role.Tab) { onSelect(i) }
                        .semantics(mergeDescendants = true) { this.selected = i == selected; contentDescription = "${dayName(day)}, $count episodes" }.padding(vertical = 9.dp),
                    Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
                ) {
                    TintedLabel(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US), Modifier.clearAndSetSemantics { }, Type.Tiny) { lerp(Tone.Muted, Tone.OnSyrup, near()) }
                    TintedLabel("${day.dayOfMonth}", Modifier.clearAndSetSemantics { }, Type.Large) { lerp(Tone.Ink, Tone.OnSyrup, near()) }
                    // As many bubbles as the day is busy.
                    Spacer(Modifier.size(20.dp, 4.dp).drawBehind {
                        val n = when { count == 0 -> 0; count < 5 -> 1; count < 12 -> 2; else -> 3 }
                        val gap = 6.dp.toPx()
                        for (d in 0 until n) drawCircle(lerp(Tone.SyrupLine, Tone.OnSyrup, near()), 1.8.dp.toPx(), Offset(size.width / 2 + (d - (n - 1) / 2f) * gap, size.height / 2))
                    })
                }
            }
        }
    }
}

@Composable
private fun NowLine() {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp).height(26.dp).clearAndSetSemantics { }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Ticking(color = Tone.Cherry) { hourOf(it) }
        Pulse(true) { Tone.Cherry }
        Spacer(Modifier.weight(1f).height(1.5.dp).drawBehind { drawRect(Brush.horizontalGradient(listOf(Tone.Cherry, Color.Transparent))) })
    }
}

@Composable
private fun TimeRow(slot: Airing, followed: Boolean, passed: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 5.dp, bottom = 5.dp).graphicsLayer { alpha = if (passed) 0.62f else 1f }, verticalAlignment = Alignment.CenterVertically) {
        Label(hourOf(slot.at), Modifier.width(66.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.7f)), Type.Meta, Tone.Muted, lines = 2)
        SlotCard(slot, followed, Modifier.weight(1f).card(Shapes.Row).padding(10.dp))
    }
}

@Composable
private fun SlotCard(slot: Airing, followed: Boolean, modifier: Modifier, note: String? = null) {
    val model = LocalModel.current
    val place = rememberPlace()
    Row(place.modifier.pressable("open") { model.open(slot.title, place.bounds) }.then(modifier), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Picture(slot.title.cover, slot.title.color, Modifier.size(48.dp, 66.dp).clip(Shapes.Thumb))
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Label(slot.title.name, style = Type.Label.copy(fontWeight = Type.Head.fontWeight), lines = 2)
            val last = slot.title.episodes > 1 && slot.last == slot.title.episodes
            Label(slot.label + (if (last) " · Finale" else if (slot.episode == 1) " · Premiere" else "") + (note?.let { " · $it" } ?: ""), style = Type.Meta, color = if (last || slot.episode == 1) Tone.SyrupText else Tone.Muted)
        }
        RoundFollow(followed) { model.toggleFollow(slot.title) }
    }
}
