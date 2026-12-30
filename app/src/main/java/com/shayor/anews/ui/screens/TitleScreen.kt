package com.shayor.anews.ui.screens

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.data.*
import com.shayor.anews.ui.*
import com.shayor.anews.ui.kit.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The parts of the page below the head. */
private enum class Leaf(val label: String) { Schedule("Schedule"), About("About"), Cast("Cast"), Related("Related"), News("News") }

/** Everything about one title, under its own art. What the card knew shows at once; the rest joins when it has loaded and the page stands still. */
@Composable
fun TitleScreen(id: Int, card: Title?, entry: Entry, /** Only drawn to see to it that everything is ready; nothing is loaded for it. */ rehearsal: Boolean = false) {
    val model = LocalModel.current
    val follow = LocalFollows.current[id]
    var attempt by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var failed by remember { mutableStateOf(false) }
    // The page is made in steps, one in each frame, so that none of them has to make all of it: the head, what is known of the
    // reader, and once it has loaded the story, the seasons, and what is below the tabs.
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(detail != null) {
        val last = if (detail == null) 1 else 4
        while (step < last) { withFrameNanos { }; step++ }
    }
    LaunchedEffect(attempt) {
        if (rehearsal) return@LaunchedEffect
        failed = false
        model.repository.detail(id).collect { answer ->
            // Whatever arrives while the page is still opening would disturb the movement.
            snapshotFlow { entry.settled }.first { it }
            answer.onSuccess { detail = it }.onFailure { failed = true }
        }
    }
    val title = detail?.title ?: card ?: follow?.title
    var seasons by remember { mutableStateOf<List<Part>>(emptyList()) }
    LaunchedEffect(id) { if (!rehearsal) model.repository.parts(id).collect { found -> snapshotFlow { entry.settled }.first { it }; seasons = found } }
    var run by remember { mutableStateOf(Run()) }
    var arc by remember { mutableStateOf<Arc?>(null) }
    // Asked with what the catalogue says now, since an old card may not know how many episodes there are.
    val whole = detail?.title
    LaunchedEffect(whole) { if (whole != null) model.repository.run(whole).collect { found -> run = found; arc = found.arcs.find { it.from == arc?.from } } }
    val list = rememberLazyListState(cacheWindow = Near)
    val scope = rememberCoroutineScope()
    val under = with(LocalDensity.current) { (statusBar() + 56.dp).roundToPx() }
    // An alert about a chapter leads to that chapter, once all that lies above it is there and it will not be pushed away again.
    if (!rehearsal && model.seeking == id) LaunchedEffect(Unit) {
        try {
            withTimeoutOrNull(8000) { snapshotFlow { entry.settled && (step >= 4 || failed) }.first { it } }
            val known = model.repository.follows.filterNotNull().first()[id]
            val now = detail?.title ?: card ?: known?.title
            if (known?.chapter != null && now != null) {
                withFrameNanos { }
                val above = 2 + listOf(step >= 2 && !detail?.about.isNullOrEmpty(), step >= 3 && run.arcs.isNotEmpty(), step >= 3 && seasons.size > 1, true, now.nextAt > Clock.now).count { it }
                list.animateScrollToItem(above, -under)
            }
        } finally {
            model.seeking = null
        }
    }
    var turned by remember { mutableStateOf<Leaf?>(null) }
    var earlier by remember { mutableStateOf(false) }
    var later by remember { mutableStateOf(false) }
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val stories = remember(title?.id, edition?.made, entry.settled) {
        if (title == null || !entry.settled) emptyList() else Match.names(title).let { names -> edition?.clusters?.filter { c -> Match.mentions(c.lead.title, names) }?.take(10).orEmpty() }
    }

    Box(Modifier.fillMaxSize()) {
        if (title == null) {
            Backdrop()
            if (failed) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Line.Cloud, "This page couldn’t be loaded", "Check your connection and try again.") { Button("Try again") { attempt++ } } }
            else PageBones()
        } else {
            Backdrop()
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = barSpace())) {
                item("head") { Head(title, list) }
                item("act") {
                    Row(Modifier.padding(horizontal = 20.dp).padding(top = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        FollowButton(follow != null, Modifier.weight(1f)) { model.toggleFollow(title) }
                        detail?.trailer?.let { video -> Box(Modifier.pressable { model.launch(watch(video)) }.semantics { contentDescription = "Trailer" }.size(60.dp, 56.dp).blade(false), Alignment.Center) { Glyph(Line.Play, size = 21.dp, weight = 2.4f) } }
                        if (follow != null) Box(Modifier.switch(follow.alerts) { model.change(follow) { it.copy(alerts = !it.alerts) } }.semantics { contentDescription = "Alerts" }.size(60.dp, 56.dp).blade(false), Alignment.Center) { BellGlyph(follow.alerts, size = 21.dp) { if (follow.alerts) Tone.SyrupText else Tone.Muted } }
                    }
                }
                if (step < 1) return@LazyColumn
                val d = detail.takeIf { step >= 4 }
                val about = detail?.about.orEmpty().takeIf { step >= 2 }.orEmpty()
                if (about.isNotEmpty()) item("story") { Story(about) }
                if (step >= 3 && run.arcs.isNotEmpty()) item("arcs") {
                    ArcStrip(run.arcs, arc, follow) { chosen ->
                        arc = chosen
                        turned = Leaf.Schedule
                        // The episodes are further down, so the page goes there. These are the parts that lie above them.
                        val above = 3 + listOf(about.isNotEmpty(), true, seasons.size > 1, title.nextAt > Clock.now, follow?.chapter != null).count { it }
                        if (chosen != null) scope.launch { list.animateScrollToItem(above, -under) }
                    }
                }
                if (step >= 3 && seasons.size > 1) item("seasons") { Seasons(seasons, title.id, if (run.arcs.isEmpty()) "Seasons" else "The whole story") }
                item("yours") { Unfold(follow != null) { val kept = remember { mutableStateOf(follow) }; if (follow != null) kept.value = follow; kept.value?.let { Yours(it) } } }
                if (title.nextAt > Clock.now) item("next") { Next(title) { entry.settled && !entry.closing } }
                if (follow?.chapter != null) item("chapter") { NewestChapter(follow) }
                if (d == null) {
                    if (failed) item("failed") { Empty(Line.Cloud, "The rest couldn’t be loaded", "Check your connection and try again.") { Button("Try again") { attempt++ } } }
                    else item("bones") { RestBones() }
                    return@LazyColumn
                }
                val out = if (title.kind == Kind.Manga) 0 else Follow(title).released(Clock.now)
                val plan = d.airings
                val leaves = listOfNotNull(
                    Leaf.Schedule.takeIf { title.kind == Kind.Anime && title.format != "MOVIE" && (out > 0 || plan.isNotEmpty()) }, Leaf.About, Leaf.Cast.takeIf { d.people.isNotEmpty() }, Leaf.Related.takeIf { d.related.isNotEmpty() || d.similar.isNotEmpty() }, Leaf.News.takeIf { stories.isNotEmpty() },
                )
                val leaf = leaves.find { it == turned } ?: leaves[0]
                item("leaves") { Tabs(leaves.map { it.label }, leaves.indexOf(leaf), Modifier.padding(top = 20.dp, bottom = 6.dp)) { turned = leaves[it] } }
                when (leaf) {
                    Leaf.Schedule -> if (arc != null) season(arc!!, run, d, out, follow) { arc = null } else schedule(title, d, plan, out, follow, earlier, later, { earlier = true }) { later = true }
                    Leaf.About -> {
                        if (title.genres.isNotEmpty()) item("genres") { Genres(title.genres) }
                        if (d.links.isNotEmpty()) item("links") { Places(d.links, title.kind) }
                        item("numbers") { Numbers(d) }
                        d.trailer?.let { video -> item("trailer") { Trailer(video) } }
                    }
                    Leaf.Cast -> items(d.people.chunked(2), { "c${it[0].name}" }, { "people" }) { pair ->
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) { pair.forEach { Portrait(it, Modifier.weight(1f)) }; if (pair.size == 1) Spacer(Modifier.weight(1f)) }
                    }
                    Leaf.Related -> {
                        if (d.related.isNotEmpty()) item("related") {
                            LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(d.related, { it.title.id }) { Poster(it.title, Modifier.width(124.dp), it.relation) } }
                        }
                        if (d.similar.isNotEmpty()) item("similar") { Column(Modifier.padding(top = 18.dp)) { Heading("You may also like"); Rail(d.similar) } }
                    }
                    Leaf.News -> items(stories, { "n${it.key}" }, { "story" }) { StoryRow(it, Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                }
            }
        }
        // The bar takes on a ground of its own once the name has scrolled up to it.
        val bar = with(LocalDensity.current) { (statusBar() + 150.dp).toPx() }
        val past by remember(bar) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > (list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: Int.MAX_VALUE) - bar } }
        val shown = animateFloatAsState(if (past) 1f else 0f, tween(220), label = "bar")
        Row(
            Modifier.fillMaxWidth().drawBehind { if (shown.value > 0f) drawAcross(Brush.verticalGradient(0.76f to Tone.Ground, 1f to Tone.Ground.copy(alpha = 0f)), alpha = shown.value) }
                .padding(start = 14.dp, end = 14.dp, top = statusBar() + 8.dp, bottom = 26.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            IconButton(Line.Back, "Back") { model.navigator.back() }
            Label(title?.name.orEmpty(), Modifier.weight(1f).graphicsLayer { alpha = shown.value; translationY = (1 - shown.value) * 10.dp.toPx() }.clearAndSetSemantics { }, Type.Lead, align = TextAlign.Center)
            if (title != null) IconButton(Line.Share, "Share") { model.share(title) } else Spacer(Modifier.size(46.dp))
        }
    }
}

private fun watch(video: String) = "https://www.youtube.com/watch?v=$video"

/** The banner of the show, its cover as a card leaning in front of it, and the name like its logo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Head(title: Title, list: LazyListState) {
    fun scrolled() = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        Spacer(Modifier.matchParentSize().rays(androidx.compose.ui.BiasAlignment(-0.5f, 0f)) { auraOf(title) })
        if (title.banner != null) Box(Modifier.fillMaxWidth().height(statusBar() + 210.dp).graphicsLayer { translationY = scrolled() * 0.4f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithCache {
            val foot = Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent)
            val clock = Brush.verticalGradient(0f to Tone.Ground.copy(alpha = 0.8f), 0.36f to Tone.Ground.copy(alpha = 0f))
            onDrawWithContent { drawContent(); drawRect(clock); drawRect(foot, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn) }
        }) { Picture(title.banner, title.color, Modifier.fillMaxSize(), Cut.Large) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = statusBar() + if (title.banner != null) 116.dp else 76.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom) {
                Picture(title.cover, title.color, Modifier.size(150.dp, 211.dp).graphicsLayer { rotationZ = -4f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.padding(4.dp).print(5.dp, 22.dp), Cut.Large)
                FlowRow(Modifier.weight(1f).padding(bottom = 6.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(7.dp)) {
                    if (title.score > 0) Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "Score ${title.score} of 100" }.height(34.dp).background(Color(0xFFFFC94D), Shapes.Tag).padding(horizontal = 14.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        Label("${title.score}%", style = Type.Lead, color = Tone.OnCream)
                    }
                    for (fact in listOfNotNull(title.year.takeIf { it > 0 }?.toString(), title.total.takeIf { it > 1 }?.let { "$it ${title.kind.unit}s" } ?: title.formatLabel, title.statusLabel)) Box(Modifier.height(30.dp).background(Tone.Raised, Shapes.Tag).padding(horizontal = 13.dp), Alignment.Center) { Label(fact, style = Type.Label) }
                }
            }
            Logo(title.name, if (title.name.length > 26) Type.Hero else Type.Title.copy(fontSize = 34.sp), Modifier.padding(top = 14.dp).semantics { heading() }, lines = 4)
            val other = if (title.name == title.romaji) title.native else title.romaji
            if (other != null && other != title.name) Label(other, Modifier.padding(start = 5.dp, top = 1.dp), if (other == title.native) Type.Kana.copy(fontSize = 14.sp) else Type.Label, Tone.SyrupText, lines = 2)
        }
    }
}

/** Words side by side, the chosen one marked by a slanted stroke of the brush, which stretches on its way to another. */
@Composable
private fun Tabs(names: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val spots = remember(names) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val (left, wide) = spots[selected] ?: (0f to 0f)
    val lead = animateFloatAsState(left, spring(0.86f, 420f), label = "lead")
    val end = animateFloatAsState(left + wide, spring(0.92f, 260f), label = "end")
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp).drawWithCache {
            val stroke = Path()
            onDrawBehind {
                val a = minOf(lead.value, end.value) + 5.dp.toPx()
                val b = maxOf(lead.value, end.value) - 5.dp.toPx()
                if (b > a) { stroke.slant(Rect(a, 4.dp.toPx(), b, size.height - 4.dp.toPx()), 8.dp.toPx()); drawPath(stroke, Tone.Syrup) }
            }
        },
    ) {
        names.forEachIndexed { i, name ->
            Box(
                Modifier.onPlaced { spots[i] = it.positionInParent().x to it.size.width.toFloat() }.pressable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = i == selected }.heightIn(min = 48.dp).padding(horizontal = 20.dp), Alignment.Center,
            ) {
                Label(name, style = Type.Head, color = if (i == selected) Tone.OnSyrup else Tone.Muted)
            }
        }
    }
}

/** The seasons inside a long show. Choosing one shows its episodes below, and choosing it again shows them all. */
@Composable
private fun ArcStrip(arcs: List<Arc>, chosen: Arc?, follow: Follow?, onChoose: (Arc?) -> Unit) {
    val done = follow?.progress ?: 0
    // It opens at the season the reader is in, or at the newest one for whoever has not begun.
    val here = arcs.indexOfFirst { done < it.to }.let { if (it < 0) arcs.lastIndex else it }
    Column(Modifier.padding(top = 18.dp)) {
        Heading("Seasons")
        LazyRow(state = rememberLazyListState(if (follow == null || done == 0) 0 else (here - 1).coerceAtLeast(0)), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(arcs, { it.from }) { one ->
                val on = one == chosen
                val ink = if (on) Tone.OnSyrup else Tone.Ink
                val seen = (done - one.from + 1).coerceIn(0, one.to - one.from + 1)
                Box(
                    Modifier.pressable(if (on) "show all episodes" else "show its episodes") { onChoose(if (on) null else one) }.semantics(mergeDescendants = true) { selected = on }.size(188.dp, 96.dp).drawWithCache {
                        val slip = Path().apply { slant(Rect(Offset.Zero, size), 12.dp.toPx()) }
                        val part = Path().apply { if (seen > 0) { val w = (size.width - size.height * LEAN) * seen / (one.to - one.from + 1); slant(Rect(0f, size.height - 6.dp.toPx(), w.coerceAtLeast(10.dp.toPx()), size.height), 1.dp.toPx()) } }
                        onDrawBehind {
                            drawPath(slip, if (on) Tone.Syrup else Tone.Raised)
                            if (seen > 0) clipPath(slip) { drawPath(part, if (on) Tone.OnSyrup else Tone.SyrupLine) }
                        }
                    }.padding(start = 28.dp, end = 22.dp),
                    Alignment.CenterStart,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Label(if (one.name == null) (if (one.year > 0 && one.label != "${one.year}") "${one.year}" else "Season") else one.label, style = Type.Tiny, color = if (on) ink.copy(alpha = 0.8f) else Tone.SyrupText)
                        Label(one.name ?: one.label, style = Type.Head, color = ink, lines = 2)
                        Label("${one.from}–${one.to}" + if (one.name != null && one.year > 0) " · ${one.year}" else "", style = Type.Meta, color = ink.copy(alpha = 0.75f))
                    }
                }
            }
        }
    }
}

/** The seasons and films of the whole story in order, each with the way to its own page and how far the reader is in it. */
@Composable
private fun Seasons(parts: List<Part>, here: Int, heading: String) {
    val model = LocalModel.current
    val follows = LocalFollows.current
    val at = parts.indexOfFirst { it.title.id == here }.coerceAtLeast(0)
    Column(Modifier.padding(top = 18.dp)) {
        Heading(heading)
        LazyRow(state = rememberLazyListState((at - 1).coerceAtLeast(0)), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(parts, { it.title.id }) { (title, label) ->
                val place = rememberPlace()
                val current = title.id == here
                val mine = follows[title.id]
                val ground = if (current) Tone.Syrup else Tone.Raised
                val ink = if (current) Tone.OnSyrup else Tone.Ink
                Box(
                    place.modifier.pressable("open", enabled = !current) { model.open(title, place.bounds) }.semantics(mergeDescendants = true) { selected = current }.size(216.dp, 92.dp).clip(Shapes.Frame).background(ground),
                ) {
                    Picture(title.cover, title.color, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(92.dp), Cut.Medium)
                    Spacer(Modifier.fillMaxSize().drawWithCache { val fade = Brush.horizontalGradient(0.57f to ground, 0.8f to ground.copy(alpha = 0.2f), 1f to ground.copy(alpha = 0f)); onDrawBehind { drawRect(fade) } })
                    Column(Modifier.align(Alignment.CenterStart).padding(start = 28.dp).width(118.dp), Arrangement.spacedBy(2.dp)) {
                        Label(label, style = Type.Head, color = ink, lines = 2)
                        Label(listOfNotNull(title.year.takeIf { it > 0 }?.toString() ?: "Coming", if (title.total > 1) "${title.total} ${if (title.kind == Kind.Anime) "ep" else "ch"}" else title.formatLabel).joinToString(" · "), style = Type.Meta, color = ink.copy(alpha = 0.8f))
                        if (mine != null) Label(if (mine.shelf == Shelf.Done) "Finished" else if (mine.progress > 0) "At ${mine.progress}" + (if (title.total > 0) " of ${title.total}" else "") else mine.shelf.label(title.kind), style = Type.Tiny, color = if (current) ink else Tone.SyrupText)
                    }
                }
            }
        }
    }
}

/** The reader's own place in it: shelf, progress, and what to be told about. */
@Composable
private fun Yours(follow: Follow) {
    val model = LocalModel.current
    val kind = follow.title.kind
    val released = follow.released(Clock.now)
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 18.dp).fillMaxWidth().clip(Shapes.Card).card()) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Named("Your progress", Type.Lead, Modifier.padding(start = 4.dp, top = 2.dp))
            Segments(Shelf.entries.map { it.label(kind) }, follow.shelf.ordinal, Modifier.fillMaxWidth()) { model.move(follow, Shelf.entries[it]) }
            Label(timed(follow) { follow.meaning(it) }, Modifier.padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, Type.Label, Tone.Muted, lines = 4)
            ProgressStepper(follow.progress, follow.title.total, released, follow.most(Clock.now) ?: 99_999, kind.unit, Modifier.fillMaxWidth().padding(top = 4.dp), { model.placing = follow }) { model.setProgress(follow, it) }
            if (maxOf(follow.title.total, released) > 24) Label("Hold + or − to go faster, or tap the number to type it.", Modifier.fillMaxWidth(), Type.Meta, Tone.Muted, TextAlign.Center, 2)
        }
        Setting("News about it too", null, Modifier.switch(follow.news) { model.change(follow) { it.copy(news = !it.news) } }) { Toggle(follow.news) }
    }
}

/** A whole row that switches something. */
@Composable
fun Modifier.switch(on: Boolean, onToggle: () -> Unit): Modifier {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    return pressable(role = Role.Switch) {
        haptic.performHapticFeedback(if (on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn)
        onToggle()
    }.semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) }
}

/** How long until the next episode. The line fills over the week before it. */
@Composable
private fun Next(title: Title, active: () -> Boolean) {
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp).fillMaxWidth().card().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Episode ${title.nextEpisode}", Modifier.weight(1f), Type.Head)
            Label("${dayName(dayOf(title.nextAt))}, ${hourOf(title.nextAt)}", style = Type.Label, color = Tone.Muted)
        }
        Countdown(title.nextAt, active, Modifier.padding(top = 6.dp))
        val gone = 1f - ((title.nextAt - Clock.now) / (7f * DAY)).coerceIn(0f, 1f)
        Bar(gone, Modifier.padding(top = 12.dp).fillMaxWidth(), 5.dp)
    }
}

@Composable
private fun NewestChapter(follow: Follow) {
    val model = LocalModel.current
    val url = follow.chapterUrl
    Row(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp).fillMaxWidth().card().padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Label(Chapter.heading(follow.chapter.orEmpty()), style = Type.Section)
            Label("Newest, ${dayName(dayOf(follow.chapterAt))}", style = Type.Label, color = Tone.Muted)
        }
        if (url != null) Button("Read", icon = Line.Open) { model.launch(url) }
    }
}

/** What it is about, as much of it as the reader wants. */
@Composable
private fun Story(text: String) {
    var open by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 16.dp).animateContentSize(spring(0.9f, 320f)).then(if (cut || open) Modifier.pressableFlat(if (open) "show less" else "show all") { open = !open } else Modifier)) {
        BasicText(text, Modifier, Type.Body, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, onTextLayout = { cut = it.hasVisualOverflow }, color = { Tone.Ink })
        if (cut || open) Label(if (open) "Show less" else "Read more", Modifier.padding(top = 5.dp), Type.Label, Tone.SyrupText)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Genres(genres: List<String>) {
    val model = LocalModel.current
    FlowRow(Modifier.padding(horizontal = 20.dp).padding(top = 6.dp), Arrangement.spacedBy(8.dp)) { genres.forEach { genre -> Chip(genre, label = "browse") { model.navigator.open(Page.Browse(genre, Wish(genre = genre))) } } }
}

/** The trailer by its own picture. */
@Composable
private fun Trailer(video: String) {
    val model = LocalModel.current
    Box(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp).pressable("play") { model.launch(watch(video)) }.semantics(mergeDescendants = true) { }.fillMaxWidth().aspectRatio(16 / 9f).clip(Shapes.Card)) {
        Picture("https://i.ytimg.com/vi/$video/hqdefault.jpg", 0, Modifier.fillMaxSize(), Cut.Large, at = Alignment.Center)
        Spacer(Modifier.fillMaxSize().drawWithCache { val shade = Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xC00D0A12)); onDrawBehind { drawRect(shade) } })
        Row(Modifier.align(Alignment.BottomStart).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(Color.White, Shapes.Pill), Alignment.Center) { Glyph(Line.Play, size = 19.dp, weight = 2f) { Tone.OnCream } }
            Label("Watch the trailer", style = Type.Lead, color = Color.White)
        }
    }
}

/** Someone in it, with their name on the picture. */
@Composable
private fun Portrait(person: Person, modifier: Modifier) {
    Box(modifier.semantics(mergeDescendants = true) { }.height(222.dp).clip(Shapes.Row)) {
        Picture(person.image, 0, Modifier.fillMaxSize(), Cut.Medium)
        Spacer(Modifier.fillMaxSize().drawWithCache { val shade = Brush.verticalGradient(0.46f to Color.Transparent, 0.76f to Color(0xB80D0A12), 1f to Color(0xF00D0A12)); onDrawBehind { drawRect(shade) } })
        Column(Modifier.align(Alignment.BottomStart).padding(13.dp)) {
            Label(person.name, style = Type.Lead, color = Color.White, lines = 2)
            Label(person.voice ?: person.role, Modifier.padding(top = 2.dp), Type.Meta, Color(0xFFDDD6E4))
        }
    }
}

/** Where it can be watched or read, each in the colour of the house. */
@Composable
private fun Places(links: List<Link>, kind: Kind) {
    val model = LocalModel.current
    Column(Modifier.padding(top = 26.dp)) {
        Heading(if (links.any { it.streaming }) (if (kind == Kind.Anime) "Where to watch" else "Where to read") else "Official pages")
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(links, { it.url }) { link ->
                val ground = if (link.color == 0) Color(0xFF3A3048) else Color(link.color)
                val ink = if (ground.luminance() > 0.32f) Color(0xFF0A0D16) else Color.White
                Column(
                    Modifier.pressable("open") { model.launch(link.url) }.semantics(mergeDescendants = true) { }.width(150.dp).height(96.dp).background(ground, Shapes.Row).padding(14.dp),
                    Arrangement.SpaceBetween,
                ) {
                    Glyph(if (!link.streaming) Line.Globe else if (kind == Kind.Anime) Line.Play else Line.Book, size = 20.dp, weight = 2f) { ink }
                    Label(link.site, style = Type.Lead, color = ink, lines = 2)
                }
            }
        }
    }
}

/** What the readers make of it, and who made it. */
@Composable
private fun Numbers(detail: Detail) {
    val title = detail.title
    val rated = detail.scores.sum() > 50 && title.score > 0
    val small = listOfNotNull(
        detail.rank?.let { it.substringBefore(' ') to if (it.endsWith("rated")) "best rated" else "most popular" },
        detail.minutes.takeIf { it > 0 }?.let { "$it" to if (it == 1) "minute" else "minutes" + if (title.episodes == 1) "" else " an episode" },
    )
    val facts = remember(detail) {
        listOfNotNull(
            detail.makers.takeIf { it.isNotEmpty() }?.let { (if (title.kind == Kind.Manga) "Publisher" else if (it.size == 1) "Studio" else "Studios") to it.joinToString() },
            detail.source?.let { "Based on" to it },
            (if (title.year > 0) start(title) else null)?.let { (if (title.ahead) "Starts" else "Started") to if (title.day > 0) "$it ${title.year}" else it },
        ) + detail.staff.take(3).map { (name, role) -> role.substringBefore(" (") to name }
    }
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 28.dp), Arrangement.spacedBy(10.dp)) {
        if (rated || small.isNotEmpty()) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
            if (rated) Column(Modifier.weight(1.35f).fillMaxHeight().card().padding(18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Label("${title.score}", style = Type.Count)
                    Label("of 100", Modifier.padding(start = 7.dp, bottom = 9.dp), Type.Label, Tone.Muted)
                }
                Spacer(Modifier.height(14.dp).weight(1f))
                Spread(detail.scores, Tone.SyrupLine, Modifier.fillMaxWidth().height(54.dp))
            }
            if (small.isNotEmpty()) Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                for ((figure, meaning) in small) Column(Modifier.fillMaxWidth().weight(1f).card().padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.Center) {
                    Label(figure, style = Type.Hero)
                    Label(meaning, style = Type.Meta, color = Tone.Muted, lines = 2)
                }
            }
        }
        if (facts.isNotEmpty()) Column(Modifier.card().padding(horizontal = 20.dp, vertical = 6.dp)) {
            facts.forEachIndexed { i, (what, value) ->
                Row(Modifier.fillMaxWidth().drawBehind { if (i > 0) drawLine(Tone.Hair, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(vertical = 12.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(16.dp)) {
                    Label(what, Modifier.weight(0.45f), Type.Label, Tone.Muted, lines = 2)
                    Label(value, Modifier.weight(0.55f), Type.Head, lines = 3, align = TextAlign.End)
                }
            }
        }
    }
}

/** What is still to come below the head: the story, the tabs and the episodes. */
@Composable
private fun RestBones() {
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 20.dp).clearAndSetSemantics { }.shimmer(rememberBeat()), Arrangement.spacedBy(12.dp)) {
        listOf(1f, 0.94f, 0.6f).forEach { Bone(it, 12.dp) }
        Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(18.dp)) { for (wide in listOf(82.dp, 52.dp, 66.dp)) Box(Modifier.size(wide, 16.dp).background(Tone.Well, Shapes.Pill)) }
        repeat(4) {
            Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(126.dp, 72.dp).background(Tone.Well, Shapes.Thumb))
                Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) { Bone(0.8f, 13.dp); Bone(0.45f, 10.dp) }
            }
        }
    }
}

/** The whole page before anything is known, when it is opened from a link. */
@Composable
private fun PageBones() {
    Column(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.2f).shimmer(rememberBeat()).drawBehind { drawRect(Brush.verticalGradient(0.3f to Tone.Well, 1f to Tone.Ground)) }) {
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp), Arrangement.spacedBy(13.dp)) {
                for ((wide, tall) in listOf(0.7f to 34.dp, 0.5f to 13.dp, 1f to 52.dp)) Box(Modifier.fillMaxWidth(wide).height(tall).background(Tone.Raised, Shapes.Pill))
            }
        }
        RestBones()
    }
}
