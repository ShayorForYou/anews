package com.shayor.anews.ui.screens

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
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.shayor.anews.Finder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** A grid of covers that asks for more before its end is reached. */
@Composable
private fun Covers(finder: Finder, modifier: Modifier = Modifier, top: Dp = 6.dp, header: (@Composable () -> Unit)? = null, empty: @Composable () -> Unit) {
    val grid = rememberLazyGridState()
    LaunchedEffect(grid, finder) {
        snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > finder.found.size - 12 && finder.asked && !finder.failed }.collect { if (it) finder.load() }
    }
    val beat = rememberBeat()
    LazyVerticalGrid(
        GridCells.Adaptive(106.dp), modifier.fillMaxSize(), grid, PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = barSpace()),
        verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (header != null) item("header", { GridItemSpan(maxLineSpan) }) { header() }
        if (!finder.asked && finder.loading) items(12, contentType = { "bones" }) { PosterBones(Modifier, beat) }
        else {
            items(finder.found, { it.id }, contentType = { "poster" }) { Poster(it, Modifier.animateItem()) }
            if (finder.found.isEmpty() && finder.asked) item("empty", { GridItemSpan(maxLineSpan) }) { empty() }
        }
        if (finder.failed) item("failed", { GridItemSpan(maxLineSpan) }) { Empty(Line.Cloud, "The catalogue couldn’t be reached", "Check your connection and try again.") { Button("Try again") { finder.load() } } }
    }
}

/** The place of news among what can be searched. */
private const val NEWS = 3

@Composable
fun SearchScreen(news: Boolean = false) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val front by model.repository.front.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val finder = remember { Finder(model.repository, scope) }
    val field = rememberTextFieldState()
    var kind by remember { mutableIntStateOf(if (news) NEWS else 0) }
    var stories by remember { mutableStateOf<List<Story>?>(null) }
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        snapshotFlow { field.text.toString().trim() to kind }.collectLatest { (text, of) ->
            if (text.length < 2) { stories = null; return@collectLatest finder.clear() }
            if (of == NEWS) {
                delay(120) // they are on the phone, so there is hardly anything to wait for
                stories = model.repository.search(text)
                return@collectLatest
            }
            delay(380) // while the reader is still typing, nothing is asked
            finder.look(Wish(text, listOf(null, Kind.Anime, Kind.Manga)[of]))
        }
    }
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.padding(start = 14.dp, end = 14.dp, top = statusBar() + 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                IconButton(Line.Back, "Back") { model.navigator.back() }
                Field(field, if (kind == NEWS) "News of the last weeks" else "Anime or manga", Modifier.weight(1f), autoFocus = true) { model.remember(field.text.toString()) }
            }
            Segments(listOf("Titles", "Anime", "Manga", "News"), kind, Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth()) { kind = it }
            if (field.text.trim().length < 2) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = barSpace())) {
                if (prefs.searches.isNotEmpty()) item("past") {
                    Column {
                        Heading("You looked for", action = "Clear") { model.change { it.copy(searches = emptyList()) } }
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { prefs.searches.forEach { word -> Chip(word) { field.setTextAndPlaceCursorAtEnd(word) } } }
                    }
                }
                val hot = if (kind == NEWS) emptyList() else front?.let { if (kind == 2) it.manga else if (kind == 1) it.trending else it.trending.take(3) + it.manga.take(3) }.orEmpty().distinctBy { it.id }.take(6)
                if (hot.isNotEmpty()) item("hot") { Heading("Trending now", Modifier.padding(top = 6.dp)) }
                itemsIndexed(hot, { _, it -> it.id }, { _, _ -> "hot" }) { i, title -> HotRow(i + 1, title, Modifier.animateItem()) }
                if (kind == NEWS) {
                    val top = edition?.top.orEmpty().take(6)
                    if (top.isNotEmpty()) item("top") { Heading("Top stories", Modifier.padding(top = 6.dp)) }
                    items(top, { it.key }, { "story" }) { StoryRow(it, Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                } else item("moods") {
                    Column(Modifier.padding(top = 14.dp)) {
                        Heading("Pick a mood")
                        GenreWall(front, Modifier.padding(horizontal = 14.dp))
                    }
                }
            } else if (kind == NEWS) {
                val found = stories
                if (found != null) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = barSpace())) {
                    if (found.isEmpty()) item("none") { Empty(Line.Search, "No story with that", "The last three weeks from your outlets are searched. Try fewer words.") }
                    items(found, { it.id }, { "story" }) { StoryRow(it, edition?.cluster(it.id)?.sources ?: listOf(it.source), Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                }
            } else Covers(finder) { Empty(Line.Search, "Nothing found", "Try fewer letters, or the name in another language.") }
        }
    }
    DisposableEffect(Unit) { onDispose { if (finder.found.isNotEmpty() || !stories.isNullOrEmpty()) model.remember(field.text.toString()) } }
}

/** A title everyone is after right now, behind its place. */
@Composable
private fun HotRow(rank: Int, title: Title, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    Row(modifier.fillMaxWidth().then(place.modifier).pressable("open") { model.open(title, place.bounds) }.padding(horizontal = 20.dp, vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Label("$rank", Modifier.width(26.dp), Type.Hero, if (rank <= 3) Tone.SyrupText else Tone.Faint, androidx.compose.ui.text.style.TextAlign.Center)
        Picture(title.cover, title.color, Modifier.size(92.dp, 58.dp).clip(Shapes.Frame), Cut.Medium)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Label(title.name, style = Type.Head)
            Label((listOf(title.kind.label) + title.genres.take(2)).joinToString(" · "), style = Type.Meta, color = Tone.Muted)
        }
    }
}

@Composable
fun BrowseScreen(heading: String, wish: Wish) {
    val model = LocalModel.current
    val scope = rememberCoroutineScope()
    val finder = remember { Finder(model.repository, scope) }
    var kind by remember { mutableStateOf(wish.kind) }
    var season by remember { mutableStateOf(wish.season) }
    var genre by remember { mutableStateOf(wish.genre) }
    var sort by remember { mutableStateOf(wish.sort) }
    LaunchedEffect(kind, season, genre, sort) { finder.look(wish.copy(kind = kind, season = season, genre = genre, sort = sort)) }
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Column(Modifier.fillMaxSize()) {
            PageBar(season?.label ?: if (wish.genre != null) genre ?: heading else heading) {
                season?.let { now ->
                    IconButton(Line.Back, "The season before") { season = now.previous }
                    IconButton(Line.Next, "The season after") { season = now.next }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(7.dp)) {
                if (wish.kind == null) Kind.entries.forEach { k -> Choice(k.label, kind == k) { kind = if (kind == k) null else k } }
                if (wish.genre == null) genreNames.forEach { name -> Choice(name, genre == name) { genre = if (genre == name) null else name } }
                else listOf("POPULARITY_DESC" to "Popular", "TRENDING_DESC" to "Trending", "SCORE_DESC" to "Best rated", "START_DATE_DESC" to "Newest").forEach { (key, name) -> Choice(name, sort == key, role = Role.Tab) { sort = key } }
            }
            Covers(finder) { Empty(Line.Search, "Nothing fits all of that", "Take away one of the filters.") }
        }
    }
}

/** Everything the reader has been told about. */
@Composable
fun InboxScreen() {
    val model = LocalModel.current
    val events by model.repository.events.collectAsStateWithLifecycle()
    // What was new stays marked while the page is open.
    val fresh = remember { events.filter { !it.seen }.mapTo(HashSet()) { it.key } }
    LaunchedEffect(events.size) { delay(600); model.repository.seen() }
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = barSpace())) {
            item("bar") { PageBar("Updates") }
            if (events.isEmpty()) item("empty") { Empty(Line.Bell, "All quiet", "New episodes, chapters and news about the titles you follow show up here.") }
            events.groupBy { dayOf(it.time) }.forEach { (day, of) ->
                item("d$day") { Label(dayName(day), Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }, Type.Label, Tone.Muted) }
                items(of, { it.key }, { "event" }) { event ->
                    val place = rememberPlace()
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().then(place.modifier).pressable("open") { model.open(event, place.bounds) }.card(Shapes.Row).padding(10.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        Picture(event.image, 0, Modifier.size(52.dp, 70.dp).clip(Shapes.Thumb), Cut.Medium)
                        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                            Label(event.heading, style = Type.Meta, color = Tone.SyrupText)
                            Label(event.text, style = Type.Label.copy(fontWeight = Type.Head.fontWeight), lines = 3)
                            Label(hourOf(event.time), style = Type.Meta, color = Tone.Muted)
                        }
                        if (event.key in fresh) Box(Modifier.padding(end = 6.dp).size(10.dp).background(Tone.Cherry, Shapes.Pill).semantics { contentDescription = "New" })
                    }
                }
            }
        }
    }
}

/** What the daily summary told of, each thing leading on to its own page. */
@Composable
fun TodayScreen(digest: Digest) {
    val model = LocalModel.current
    val follows = LocalFollows.current
    val stories by produceState<List<Story>?>(null, digest) { value = digest.stories.mapNotNull { model.repository.story(it) } }
    val episodes = digest.episodes.mapNotNull { (id, number) -> follows[id]?.let { it.title to number } }
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = barSpace())) {
            item("bar") { PageBar("Today") }
            if (episodes.isNotEmpty()) item("episodes") { Heading("Your episodes") }
            items(episodes, { "e${it.first.id}" }, { "episode" }) { (title, number) ->
                val place = rememberPlace()
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().then(place.modifier).pressable("open") { model.open(title, place.bounds) }.card(Shapes.Row).padding(10.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Picture(title.cover, title.color, Modifier.size(52.dp, 70.dp).clip(Shapes.Thumb), Cut.Medium)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                        Label(title.name, style = Type.Head, lines = 2)
                        Label(if (title.nextEpisode == number && title.nextAt > Clock.now) "Episode $number at ${hourOf(title.nextAt)}" else "Episode $number is out", style = Type.Meta, color = Tone.Muted)
                    }
                }
            }
            val news = stories.orEmpty()
            if (news.isNotEmpty()) item("news") { Heading("Top stories", Modifier.padding(top = 10.dp)) }
            items(news, { "s${it.id}" }, { "story" }) { StoryRow(it, listOf(it.source), Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
            if (stories != null && news.isEmpty() && episodes.isEmpty()) item("empty") { Empty(Line.Bell, "Nothing left from this summary", "Its stories are no longer on your phone.") }
            item("all") { Button("All the news", Modifier.padding(horizontal = 22.dp, vertical = 18.dp).fillMaxWidth(), strong = false) { model.navigator.open(Page.Buzz) } }
        }
    }
}

/** Whether alerts can be shown, looked up again each time the reader comes back from the system's settings. */
@Composable
internal fun rememberAllowed(check: (android.content.Context) -> Boolean): Boolean {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(check(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = check(context)
        onPauseOrDispose { }
    }
    return allowed
}

/** The first start: what the app is for, and a few titles to begin with. */
@Composable
fun WelcomeScreen() {
    val model = LocalModel.current
    val front by model.repository.front.collectAsStateWithLifecycle()
    val offline by model.repository.offline.collectAsStateWithLifecycle()
    val picked = remember { mutableStateMapOf<Int, Title>() }
    val context = LocalContext.current
    val arrive = rememberArrival()
    fun finish() {
        val titles = picked.values.toList()
        model.start(titles)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }
    val offered = remember(front) { front?.let { f -> (0 until 16).flatMap { i -> listOfNotNull(f.trending.getOrNull(i), f.manga.getOrNull(i), f.season.getOrNull(i)) }.distinctBy { it.id }.take(36) } }
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        val beat = rememberBeat()
        LazyVerticalGrid(
            GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = statusBar() + 34.dp, bottom = barSpace() + 90.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("intro", { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
                    Mark(arrive(0), 92.dp, front == null && !offline)
                    Label("Never miss an episode, a chapter or the news", Modifier.padding(top = 14.dp).then(arrive(2)).semantics { heading() }, Type.Title, lines = 4)
                    Label("Pick what you’re into. You’ll hear about it the moment something happens.", arrive(4), color = Tone.Muted, lines = 3)
                }
            }
            if (offered == null) {
                if (offline) item("offline", { GridItemSpan(maxLineSpan) }) { Empty(Line.Cloud, "You’re offline", "You can also start now and pick titles later.") { Button("Try again", strong = false) { model.returned() } } }
                else items(12) { PosterBones(Modifier, beat) }
            } else itemsIndexed(offered, { _, it -> it.id }) { i, title -> Pick(title, title.id in picked, arrive(6 + i.coerceAtMost(8))) { if (picked.remove(title.id) == null) picked[title.id] = title } }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp), Alignment.Center) {
            Row(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                Button(if (picked.isEmpty()) "Start without picking" else if (picked.size == 1) "Follow 1 title" else "Follow ${picked.size} titles", Modifier.weight(1f)) {
                    val missing = Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled()
                    if (missing) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else finish()
                }
            }
        }
    }
}

/** A cover to choose. Chosen, it sinks into a frame and a tick is drawn on it. */
@Composable
private fun Pick(title: Title, chosen: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val on = animateFloatAsState(if (chosen) 1f else 0f, Motion.lively(), label = "on")
    var shots by remember { mutableIntStateOf(0) }
    Column(modifier.pressable(role = Role.Checkbox) { if (!chosen) shots++; onToggle() }.semantics(mergeDescendants = true) { toggleableState = androidx.compose.ui.state.ToggleableState(chosen) }, Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).drawBehind { if (on.value > 0.01f) drawRoundRect(Tone.SyrupLine, cornerRadius = CornerRadius(20.dp.toPx()), alpha = on.value.coerceIn(0f, 1f)) }) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = 1f - 0.07f * on.value; scaleY = 1f - 0.05f * on.value }.print()) {
                Picture(title.cover, title.color, Modifier.fillMaxSize(), Cut.Medium)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(10.dp).graphicsLayer { scaleX = on.value.coerceAtLeast(0f); scaleY = scaleX }.size(32.dp).burst(shots) { Tone.Syrup }.background(Tone.Syrup, Shapes.Tag), Alignment.Center,
            ) { Glyph(Line.Check, size = 18.dp, weight = 2.4f) { Tone.OnSyrup } }
        }
        Label(title.name, Modifier.padding(start = 2.dp), Type.Meta, lines = 2)
    }
}
