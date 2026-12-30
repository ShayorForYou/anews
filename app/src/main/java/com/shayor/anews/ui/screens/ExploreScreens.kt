package com.shayor.anews.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.shayor.anews.data.answers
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable

/** A genre, its colour, and the character that stands for it. */
internal class Genre(val name: String, val sign: String, val color: Color)

private val genres = listOf(
    Genre("Action", "戦", Color(0xFFC4523B)), Genre("Romance", "恋", Color(0xFFCB5C82)), Genre("Fantasy", "夢", Color(0xFF6C63B8)), Genre("Comedy", "笑", Color(0xFFC98A20)),
    Genre("Adventure", "旅", Color(0xFFB4582E)), Genre("Drama", "涙", Color(0xFF9A4A86)), Genre("Sci-Fi", "宙", Color(0xFF7A4CC0)), Genre("Slice of Life", "日", Color(0xFFB98A2C)),
    Genre("Mystery", "謎", Color(0xFF5E4F86)), Genre("Supernatural", "霊", Color(0xFF8A5AA8)), Genre("Sports", "技", Color(0xFFCE6E2E)), Genre("Horror", "怖", Color(0xFF7D3540)),
    Genre("Psychological", "心", Color(0xFF6E5580)), Genre("Music", "音", Color(0xFFB06296)), Genre("Mecha", "機", Color(0xFF6C6275)), Genre("Thriller", "影", Color(0xFF4B3F5C)),
)
val genreNames get() = genres.map { it.name }

@Composable
fun ExploreScreen() {
    val model = LocalModel.current
    val front by model.repository.front.collectAsStateWithLifecycle()
    val offline by model.repository.offline.collectAsStateWithLifecycle()
    val season = remember { Season.now() }
    val top = statusBar()
    fun browse(heading: String, wish: Wish) = model.navigator.open(Page.Browse(heading, wish))
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(cacheWindow = Near), PaddingValues(top = top + 10.dp, bottom = barSpace())) {
        item("title") { TabTitle("Explore", back = true) }
        item("search") {
            val place = rememberPlace()
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth().then(place.modifier).pressable("search") { model.navigator.open(Page.Search(), place.bounds) }.height(58.dp).clip(Shapes.Frame).background(Tone.Raised),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(start = 26.dp)) {
                    Label("Find an anime or a manga", style = Type.Head, color = Tone.Ink)
                    Label("By name, in English or Japanese", style = Type.Meta, color = Tone.Muted)
                }
                Box(Modifier.fillMaxHeight().width(84.dp).background(Tone.Syrup, Shapes.Frame), Alignment.Center) { Glyph(Line.Search, size = 22.dp, weight = 2.3f) { Tone.OnSyrup } }
            }
        }
        if (offline && front == null) {
            item("offline") { Empty(Line.Cloud, "The catalogue couldn’t be loaded", "Check your connection and try again.") { Button("Try again") { model.returned() } } }
            return@LazyColumn
        }
        item("genres") {
            val art = remember(front) { front?.let(::artOf).orEmpty() }
            Column(Modifier.padding(bottom = 4.dp)) {
                Heading("Pick a mood")
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(genres.chunked(2), { it[0].name }, { "genres" }) { pair ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { GenrePanel(it, art[it.name], Modifier.width(184.dp)) { from -> model.navigator.open(Page.Browse(it.name, Wish(genre = it.name)), from) } } }
                    }
                }
            }
        }
        shelf("Trending anime", front?.trending) { browse("Trending anime", Wish(kind = Kind.Anime, sort = "TRENDING_DESC")) }
        shelf("Trending manga", front?.manga) { browse("Trending manga", Wish(kind = Kind.Manga, sort = "TRENDING_DESC")) }
        shelf("Coming in ${season.next.name.lowercase()}", front?.next, { start(it) }) { browse(season.next.label, Wish(kind = Kind.Anime, season = season.next)) }
        shelf("Highest rated", front?.top) { browse("Highest rated", Wish(kind = Kind.Anime, sort = "SCORE_DESC")) }
    }
    TopFade(top + 8.dp)
}

private fun LazyListScope.shelf(name: String, titles: List<Title>?, note: (Title) -> String? = { null }, onAll: () -> Unit) = item(name, "shelf") {
    Column(Modifier.padding(top = 14.dp)) {
        Heading(name, action = "See all", onAction = onAll)
        Rail(titles, note = note)
    }
}

/** When something starts, as exactly as it is known. */
fun start(title: Title): String? {
    if (title.year == 0) return null
    if (title.month == 0) return "${title.year}"
    val month = java.time.Month.of(title.month).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)
    return if (title.day == 0) "$month ${title.year}" else "${title.day} $month"
}

/** A cover for each genre, none of them twice. */
internal fun artOf(front: Front): Map<String, Title> {
    val taken = HashSet<Int>()
    val all = (front.top + front.trending + front.season + front.manga + front.next).filter { it.cover != null }
    return genres.mapNotNull { genre -> (all.find { it.id !in taken && it.genres.firstOrNull() == genre.name } ?: all.find { it.id !in taken && genre.name in it.genres })?.let { taken += it.id; genre.name to it } }.toMap()
}

/** All genres as panels in two columns, for a page that has nothing else to show yet. */
@Composable
internal fun GenreWall(front: Front?, modifier: Modifier = Modifier) {
    val model = LocalModel.current
    val art = remember(front) { front?.let(::artOf).orEmpty() }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        genres.take(8).chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { GenrePanel(it, art[it.name], Modifier.weight(1f)) { from -> model.navigator.open(Page.Browse(it.name, Wish(genre = it.name)), from) } } } }
    }
}

/** A genre as a panel of a manga page: its colour, a character from something of that kind, and its sign in large. */
@Composable
internal fun GenrePanel(genre: Genre, art: Title?, modifier: Modifier = Modifier, onOpen: (Rect?) -> Unit) {
    val place = rememberPlace()
    val ground = lerp(genre.color, Color.Black, 0.18f)
    Box(place.modifier.then(modifier).height(82.dp).pressable("open") { onOpen(place.bounds) }.clip(Shapes.Frame).background(ground)) {
        if (art != null) Picture(art.cover, art.color, Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.6f), Cut.Medium)
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val fade = Brush.horizontalGradient(0.4f to ground, 0.62f to ground.copy(alpha = 0.72f), 1f to ground.copy(alpha = 0.1f))
            onDrawBehind { drawRect(fade) }
        })
        Column(Modifier.align(Alignment.CenterStart).padding(start = 24.dp, end = 20.dp)) {
            Label(genre.sign, Modifier.clearAndSetSemantics { }, Type.Hero.copy(localeList = Type.Kana.localeList, letterSpacing = 0.sp), Color.White)
            Label(genre.name, style = Type.Head, color = Color.White)
        }
    }
}

/** What there is to say about a followed title right now. */
internal fun standing(follow: Follow, now: Long): String {
    val title = follow.title
    return when {
        title.nextAt > now -> "Episode ${title.nextEpisode} ${until(title.nextAt, now)}"
        title.kind == Kind.Manga && follow.chapter != null -> "${Chapter.heading(follow.chapter)} · ${ago(follow.chapterAt, now)}"
        else -> title.statusLabel
    }
}

/** Everything the reader follows. It opens on all of it; the shelves, the kind and the order narrow it down. */
@Composable
fun LibraryScreen(active: () -> Boolean, explore: () -> Unit, sort: () -> Unit) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val all by model.repository.follows.collectAsStateWithLifecycle()
    // The first is everything, then the shelves in their order.
    var shelf by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    val of = listOf(null, Kind.Anime, Kind.Manga)[kind]
    val titles = remember(all, kind) { all.orEmpty().values.filter { of == null || it.title.kind == of } }
    val field = rememberTextFieldState()
    val wish = field.text.trim().toString()
    val focus = LocalFocusManager.current
    // Looking for a name goes through the whole list, whatever shelf is open.
    val shown = remember(all, titles, shelf, prefs.order, Clock.hour, wish) {
        val now = Clock.glance
        (if (wish.isNotEmpty()) all.orEmpty().values.filter { it.title.answers(wish) } else titles.filter { shelf == 0 || it.shelf == Shelf.entries[shelf - 1] }).sortedWith(
            when (prefs.order) {
                Order.Changed -> compareByDescending { it.changed }
                Order.Next -> compareBy { if (it.title.nextAt > now) it.title.nextAt else Long.MAX_VALUE }
                Order.Behind -> compareByDescending { it.waiting(now) }
                Order.Name -> compareBy { it.title.name.lowercase() }
                Order.Score -> compareByDescending { it.title.score }
            },
        )
    }
    val next = timed(all) { now -> all.orEmpty().values.filter { it.shelf != Shelf.Done && it.shelf != Shelf.Paused && it.title.nextAt > now }.minByOrNull { it.title.nextAt } }
    val counts = remember(titles) { Shelf.entries.map { one -> titles.count { it.shelf == one } } }
    val top = statusBar()
    val list = rememberLazyListState(cacheWindow = Near)
    val covered = model.navigator.top != null || !active()
    // The keyboard goes as soon as the list is read or left.
    LaunchedEffect(covered, list.isScrollInProgress) { if (covered || list.isScrollInProgress) focus.clearFocus() }
    BackHandler(wish.isNotEmpty() && !covered) { field.clearText(); focus.clearFocus() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val across = ((maxWidth - 24.dp) / 124.dp).toInt().coerceAtLeast(2)
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = top + 10.dp, bottom = dockSpace())) {
            item("title") {
                val left = timed(all) { now -> all.orEmpty().values.sumOf { it.waiting(now) } }
                val total = all?.size ?: 0
                TabTitle("My List", if (all == null) null else (if (total == 1) "1 title" else "$total titles") + if (left > 0) ", $left to catch up on" else "") { IconButton(Line.Plus, "Add a title") { model.navigator.open(Page.Search()) } }
            }
            if (all?.isEmpty() == true) {
                item("first") { Empty(Line.Library, "Your list is empty", "Follow an anime or a manga and it is kept here, with your place in it and its next episode.") { Button("Find something to follow", icon = Line.Explore, onClick = explore) } }
                return@LazyColumn
            }
            item("search") { Field(field, "Search my list", Modifier.padding(horizontal = 14.dp).padding(top = 12.dp).fillMaxWidth()) }
            if (wish.isNotEmpty() && shown.isNotEmpty()) item("found") { Label(if (shown.size == 1) "1 title found" else "${shown.size} titles found", Modifier.padding(start = 24.dp, top = 12.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, Type.Label, Tone.Muted) }
            if (next != null && wish.isEmpty()) item("next") { NextUp(next, active, Modifier.padding(horizontal = 20.dp).padding(top = 14.dp)) }
            if (wish.isEmpty()) item("shelves") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(top = 14.dp), Arrangement.spacedBy(7.dp)) {
                    (listOf("All") + Shelf.entries.map { it.label(of) }).forEachIndexed { i, name ->
                        val count = if (i == 0) titles.size else counts[i - 1]
                        Choice(if (count > 0) "$name  $count" else name, i == shelf, role = Role.Tab) { shelf = i }
                    }
                }
            }
            if (wish.isEmpty()) item("tools") {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Segments(listOf("All", "Anime", "Manga"), kind, Modifier.weight(1f)) { kind = it }
                    IconButton(Line.Data, "Sort by. Now ${prefs.order.label}") { sort() }
                    IconButton(if (prefs.grid) Line.Rows else Line.Grid, if (prefs.grid) "Show as rows" else "Show as covers") { model.change { it.copy(grid = !it.grid) } }
                }
            }
            when {
                all == null -> items(3) { SlotBones(beat = rememberBeat()) }
                shown.isEmpty() && wish.isNotEmpty() -> item("none") { Empty(Line.Search, "Not on your list", "No title of yours matches “$wish”.") { Button("Find it to add", icon = Line.Search) { model.navigator.open(Page.Search()) } } }
                shown.isEmpty() -> item("empty") { Empty(Line.Buzz, "Nothing here", "Open a title on your list to move it to this shelf.") { Button("Show everything") { shelf = 0; kind = 0 } } }
                prefs.grid -> items(shown.chunked(across), { "g${it[0].id}" }, { "covers" }) { row ->
                    Row(Modifier.animateItem().padding(start = 14.dp, end = 14.dp, bottom = 18.dp), Arrangement.spacedBy(10.dp)) {
                        for (follow in row) FollowCover(follow, Modifier.weight(1f))
                        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                else -> items(shown, { it.id }, { "follow" }) { FollowRow(it, of, Modifier.animateItem().padding(horizontal = 14.dp, vertical = 5.dp)) }
            }
        }
    }
    TopFade(top + 8.dp)
}

/** The orders to choose from. */
@Composable
internal fun OrderSheet(open: Boolean, onClose: () -> Unit) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    BottomSheet(Unit.takeIf { open }, { "Sort by" }, onClose) {
        for (one in Order.entries) Setting(one.label, null, Modifier.pressable(role = Role.RadioButton) { model.change { it.copy(order = one) }; onClose() }.semantics { selected = one == prefs.order }, one.ordinal == 0) { Check(one == prefs.order) }
    }
}

/** A followed title as its cover: how far the reader is along the lower edge, and how much waits for them in the corner. */
@Composable
private fun FollowCover(follow: Follow, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val title = follow.title
    val end = if (title.total > 0) title.total else timed(follow) { follow.released(it) }
    val left = timed(follow) { follow.waiting(it) }
    Column(modifier.pressable("open") { model.open(title, place.bounds) }.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(3.dp)) {
        Box(place.modifier.fillMaxWidth().aspectRatio(0.7f).print()) {
            Picture(title.cover, title.color, Modifier.fillMaxSize(), Cut.Medium)
            Spacer(Modifier.fillMaxSize().drawWithCache { val shade = Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xE00D0A12)); onDrawBehind { drawRect(shade) } })
            if (left > 0) Badge("$left new", Modifier.align(Alignment.TopEnd).padding(7.dp), ink = Tone.OnSweep, sweep = true)
            Column(Modifier.align(Alignment.BottomStart).padding(9.dp), Arrangement.spacedBy(5.dp)) {
                Label("${follow.progress}" + if (end > 0) " / $end" else "", style = Type.Tiny, color = Color.White)
                Spacer(Modifier.fillMaxWidth().height(4.dp).drawBehind {
                    val round = CornerRadius(size.height)
                    drawRoundRect(Color.White, cornerRadius = round, alpha = 0.32f)
                    if (end > 0 && follow.progress > 0) drawRoundRect(Tone.sweep(), size = Size(size.width * (follow.progress / end.toFloat()).coerceAtMost(1f), size.height), cornerRadius = round)
                })
            }
        }
        Label(title.name, Modifier.padding(start = 2.dp, top = 5.dp), Type.Head.copy(fontSize = 14.sp), lines = 2)
        Ticking(Modifier.padding(start = 2.dp), text = remember(follow) { { now: Long -> standing(follow, now) } })
    }
}

@Composable
private fun FollowRow(follow: Follow, of: Kind?, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val title = follow.title
    val released = timed(follow) { follow.released(it) }
    val end = if (title.total > 0) title.total else released
    val behind = timed(follow) { follow.waiting(it) }
    val counter = rememberCounter(follow.progress, follow.most(Clock.now) ?: 99_999) { model.setProgress(follow, it) }
    Row(modifier.fillMaxWidth().then(place.modifier).pressable("open") { model.open(title, place.bounds) }.card(Shapes.Row).padding(10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box {
            Picture(title.cover, title.color, Modifier.size(66.dp, 92.dp).clip(Shapes.Thumb))
            if (behind > 0) Badge("$behind new", Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp), ink = Tone.OnSweep, sweep = true)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Label(title.name, style = Type.Head, lines = 2)
            val line = remember(follow, of) {
                { now: Long ->
                    listOfNotNull(
                        title.kind.label.takeIf { of == null },
                        standing(follow, now),
                    ).joinToString(" · ")
                }
            }
            Ticking(text = line)
            Row(Modifier.padding(top = 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Bar(if (end > 0) counter.shown / end.toFloat() else 0f, Modifier.weight(1f))
                Label("${counter.shown}" + if (end > 0) " / $end" else "", style = Type.Meta, color = Tone.Muted)
            }
        }
        if (follow.shelf != Shelf.Done && !title.ahead && (title.total == 0 || follow.progress < title.total)) StepButton(Line.Plus, "One ${title.kind.unit} further", counter, 1)
    }
}
