package com.shayor.anews.ui.screens

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.STAGED
import com.shayor.anews.data.*
import com.shayor.anews.ui.*
import com.shayor.anews.ui.kit.*
import java.time.LocalDate

@Composable
fun HomeScreen(active: () -> Boolean, go: (Int) -> Unit) {
    val model = LocalModel.current
    val follows = LocalFollows.current
    val front by model.repository.front.collectAsStateWithLifecycle()
    val week by model.repository.week.collectAsStateWithLifecycle()
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val offline by model.repository.offline.collectAsStateWithLifecycle()
    val hour = Clock.hour
    val next = timed(follows) { now -> follows.values.filter { it.shelf != Shelf.Done && it.shelf != Shelf.Paused && it.title.nextAt > now }.minByOrNull { it.title.nextAt } }
    val mine = remember(follows, hour) {
        follows.values.filter { it.shelf == Shelf.Current }.sortedWith(compareByDescending<Follow> { it.waiting(Clock.glance) > 0 }.thenByDescending { if (it.title.kind == Kind.Manga) it.chapterAt else it.changed })
    }
    val today = remember(week, hour, follows.keys) { week?.filter { dayOf(it.at) == LocalDate.now() && it.at > Clock.glance - HOUR }?.sortedBy { it.title.id !in follows }?.take(16) }
    // What is said about the reader’s own titles comes first.
    val buzz = remember(edition?.made) { edition?.run { (clusters.filter { it.about.isNotEmpty() }.take(4) + top).distinctBy { it.key }.take(10) }.orEmpty() }
    // Chosen once for each turn, so that nothing changes places under the reader when newer figures arrive.
    val turn = model.turn
    val chosen = remember(turn, front == null) { front?.stage(turn, STAGED) }
    val staged = remember(chosen, front) { chosen?.map { one -> front?.run { season.find { it.id == one.id } ?: trending.find { it.id == one.id } } ?: one } }
    val rest = remember(chosen, front) { front?.rest(turn, chosen.orEmpty()) }
    val top = statusBar()
    val list = rememberLazyListState(cacheWindow = Near)

    PullToRefresh({ model.refresh() }, top, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = dockSpace())) {
            // Without a connection and nothing kept from before, what would only go on loading is left out.
            val bare = offline && front == null
            if (bare) item("offline") {
                Empty(Line.Cloud, "You’re offline", "Your list still works. The rest comes back with your connection.", Modifier.padding(top = top + 64.dp)) { Button("Try again") { model.returned() } }
            } else item("stage") {
                Box {
                    key(turn) { Stage(staged) }
                    if (offline) Kept(Modifier.padding(start = 14.dp, top = top + 14.dp))
                }
            }
            if (follows.isNotEmpty()) item("mine") {
                Column(Modifier.padding(top = 18.dp)) {
                    Heading(if (mine.isEmpty()) "My list" else "Continue", action = if (follows.size == 1) "1 title" else "${follows.size} titles") { go(2) }
                    val row = rememberLazyListState()
                    LaunchedEffect(mine.firstOrNull()?.id) { row.scrollToItem(0) }
                    LazyRow(state = row, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(mine.ifEmpty { follows.values.sortedByDescending { it.changed } }.take(12), { it.id }) { ContinueCard(it, Modifier.animateItem()) } }
                }
            }
            if (today?.isEmpty() != true && !(bare && today == null)) item("today") {
                Column {
                    val shows = remember(week, today) { week?.count { dayOf(it.at) == LocalDate.now() } }
                    Heading("On today", action = if (shows == null) "Calendar" else "$shows shows") { go(1) }
                    OnAir(today) { go(1) }
                }
            }
            if (next != null) item("next") { NextUp(next, active, Modifier.padding(horizontal = 20.dp).padding(top = 22.dp)) }
            if (!bare) item("trending") {
                Column(Modifier.padding(top = 18.dp)) {
                    Heading("Top right now", action = "More") { model.navigator.open(Page.Browse("Trending anime", Wish(kind = Kind.Anime, sort = "TRENDING_DESC"))) }
                    Ranks(front?.trending?.take(10))
                }
            }
            if (!bare) item("season") {
                Column(Modifier.padding(top = 18.dp)) {
                    val season = remember { Season.now() }
                    Heading("This season", action = "See all") { model.navigator.open(Page.Browse(season.label, Wish(kind = Kind.Anime, season = season))) }
                    key(turn) { Rail(rest) }
                }
            }
            if (buzz.isNotEmpty()) item("buzz") {
                Column(Modifier.padding(top = 18.dp)) {
                    Heading("The buzz", action = "All of it") { model.navigator.open(Page.Buzz) }
                    BuzzRail(buzz)
                }
            }
        }
    }
    TopFade(top + 6.dp)
    Ways(Modifier.padding(top = top + 4.dp))
}

/** Says that there is no connection, and how old what is shown is. */
@Composable
private fun Kept(modifier: Modifier) {
    val at by LocalModel.current.repository.frontAt.collectAsStateWithLifecycle()
    val age = timed(at) { now -> ago(at, now) }
    Badge(if (at == 0L) "Offline" else if (age == "now") "Offline, saved just now" else if (age.last().isLetter() && ' ' !in age) "Offline, saved $age ago" else "Offline, saved $age", modifier)
}

/** What is on this season as cards fanned out on the lines of a manga hero, in the colour of the one in front. */
@Composable
private fun Stage(titles: List<Title>?) {
    val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.run { DpSize(width.toDp(), height.toDp()) } }
    val height = min(screen.width * 1.56f, screen.height * 0.72f)
    Box(Modifier.fillMaxWidth().height(height)) {
        if (titles.isNullOrEmpty()) Box(Modifier.fillMaxSize().then(if (titles == null) Modifier.shimmer(rememberBeat()) else Modifier)) {
            if (titles == null) Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).clearAndSetSemantics { }, Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(210.dp, 300.dp).background(Tone.Raised, Shapes.Poster))
                for ((wide, tall) in listOf(0.66f to 32.dp, 0.88f to 50.dp)) Box(Modifier.fillMaxWidth(wide).height(tall).background(Tone.Raised, Shapes.Pill))
            }
        }
        else {
            val pager = rememberPagerState { titles.size }
            Spacer(Modifier.fillMaxSize().rays(BiasAlignment(0f, -0.2f)) {
                val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, titles.lastIndex.toFloat())
                val from = at.toInt()
                lerp(auraOf(titles[from]), auraOf(titles[minOf(from + 1, titles.lastIndex)]), at - from)
            })
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { titles[it].id }) { page ->
                Act(titles[page]) { (pager.currentPage - page) + pager.currentPageOffsetFraction }
            }
            // One mark for each title. The one in front is drawn out into a line.
            Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size((titles.size * 14 + 12).dp, 7.dp).drawBehind {
                val at = pager.currentPage + pager.currentPageOffsetFraction
                var x = 0f
                for (i in titles.indices) {
                    val near = (1f - kotlin.math.abs(at - i)).coerceIn(0f, 1f)
                    val wide = (7 + 13 * near).dp.toPx()
                    drawRoundRect(lerp(Tone.Faint, Tone.SyrupLine, near), Offset(x, 0f), Size(wide, size.height), CornerRadius(size.height / 2))
                    x += wide + 7.dp.toPx()
                }
            })
        }
    }
}

/** The colour that a title spreads around itself: that of its cover, deep by night and light by day. */
internal fun auraOf(title: Title): Color {
    val own = if (title.color != 0) Color(title.color).copy(alpha = 1f) else Tone.colours.deep[1]
    return if (Tone.dark) lerp(own.deepened(), Tone.Ground, 0.12f) else lerp(own.brightened(), Color.White, 0.3f)
}

/** One title on the stage, as a card with its name below. [away] is how far it is from the middle, in pages; the next ones look in from the sides. */
@Composable
private fun Act(title: Title, away: () -> Float) {
    val model = LocalModel.current
    val place = rememberPlace()
    val followed = LocalFollows.current[title.id] != null
    Column(Modifier.fillMaxSize().padding(top = statusBar() + 22.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).graphicsLayer {
            val far = away()
            val t = kotlin.math.abs(far).coerceAtMost(1f)
            translationX = far * 86.dp.toPx() + far * size.width * 0.12f
            rotationZ = -3f * (1f - t) - far * 9f
            scaleX = 1f - 0.14f * t
            scaleY = scaleX
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        }.padding(horizontal = 6.dp).padding(top = 4.dp, bottom = 14.dp).pressable("open") { model.open(title, place.bounds) }) {
            Picture(title.cover, title.color, place.modifier.fillMaxHeight().aspectRatio(0.7f, matchHeightConstraintsFirst = true).print(5.dp, 24.dp), Cut.Large)
            Box(Modifier.align(Alignment.BottomCenter).offset(y = 10.dp).background(Tone.Cream, Shapes.Pill).padding(horizontal = 14.dp, vertical = 5.dp)) {
                Ticking(color = Tone.OnCream, text = remember(title) { { now: Long -> if (title.nextAt > now) "Episode ${title.nextEpisode} ${until(title.nextAt, now)}" else title.genres.take(2).joinToString(" · ").ifEmpty { title.statusLabel } } })
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 3.dp).graphicsLayer { alpha = 1f - kotlin.math.abs(away() * 1.6f).coerceIn(0f, 1f) },
            Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
        ) {
            Logo(title.name, if (title.name.length > 26) Type.Hero else Type.Title, Modifier.padding(horizontal = 6.dp), androidx.compose.ui.text.style.TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val short = LocalDensity.current.fontScale > 1.2f
                FollowButton(followed, Modifier.weight(1.35f), short) { model.toggleFollow(title) }
                Button("Details", Modifier.weight(1f), strong = followed) { model.open(title, place.bounds) }
            }
        }
    }
}

/** Lets a picture go over into the page: a little dark on top for the clock, and the ground itself below. */
internal fun Modifier.dissolve(from: Float = 0.42f) = drawWithCache {
    val ground = Tone.Ground
    val clear = ground.copy(alpha = 0f)
    // The art ends a little above the foot, and by then nothing of it may be left.
    val gone = minOf(from + (1f - from) * 0.8f, 1f - 50.dp.toPx() / size.height).coerceAtLeast(0.3f)
    val start = minOf(from, gone * 0.6f)
    val shade = Brush.verticalGradient(0f to ground.copy(alpha = 0.55f), minOf(0.2f, start) to clear, start to clear, start + (gone - start) * 0.65f to ground.copy(alpha = 0.86f), gone to ground)
    // On a wide screen the page is narrower than the window, so the art goes over at its sides too.
    val sides = if (size.width >= 600.dp.toPx()) Brush.horizontalGradient(0f to ground, 0.16f to clear, 0.84f to clear, 1f to ground) else null
    onDrawBehind {
        drawRect(shade)
        if (sides != null) drawRect(sides)
    }
}

/** The ten that everyone is watching, each beside its place. */
@Composable
private fun Ranks(titles: List<Title>?) {
    if (titles == null) return Rail(null)
    val model = LocalModel.current
    LazyRow(contentPadding = PaddingValues(start = 14.dp, end = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(titles, { _, it -> it.id }) { i, title ->
            val place = rememberPlace()
            Box(Modifier.width(if (i < 9) 164.dp else 204.dp).height(172.dp).pressable("open") { model.open(title, place.bounds) }.semantics { contentDescription = "${i + 1}, ${title.name}" }) {
                // The figure stands behind the cover, only as an outline.
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                    Label("${i + 1}", Modifier.align(Alignment.BottomStart).offset(y = 14.dp).clearAndSetSemantics { }, Figure, Tone.SyrupLine)
                }
                Picture(title.cover, title.color, place.modifier.align(Alignment.TopEnd).size(112.dp, 160.dp).print(), Cut.Medium)
            }
        }
    }
}

private val Figure = Type.Count.copy(fontSize = 92.sp, letterSpacing = (-0.06).em)

/** Search and updates, which stay on top wherever the reader is. */
@Composable
private fun Ways(modifier: Modifier) {
    val model = LocalModel.current
    val events by model.repository.events.collectAsStateWithLifecycle()
    val unseen = remember(events) { events.count { !it.seen } }
    val dot = animateFloatAsState(if (unseen > 0) 1f else 0f, Motion.lively(), label = "dot")
    val explore = rememberPlace()
    val inbox = rememberPlace()
    Box(modifier.fillMaxWidth().padding(horizontal = 14.dp), Alignment.TopEnd) {
        Row(Modifier.background(Tone.Card, Shapes.Slip).padding(horizontal = 6.dp)) {
            Box(explore.modifier) { IconButton(Line.Search, "Explore", color = Color.Transparent, ink = Tone.Ink) { model.navigator.open(Page.Explore, explore.bounds) } }
            Box(inbox.modifier.drawWithContent { drawContent(); dot(Offset(size.width - 12.dp.toPx(), 12.dp.toPx()), 4.5f.dp.toPx(), dot.value) }) {
                IconButton(Line.Bell, if (unseen > 0) "Updates, $unseen new" else "Updates", color = Color.Transparent, ink = Tone.Ink) { model.navigator.open(Page.Inbox, inbox.bounds) }
            }
        }
    }
}

/** Today’s episodes as a row of bubbles, the reader’s own first and with a coloured rim. */
@Composable
private fun OnAir(today: List<Airing>?, onWeek: () -> Unit) {
    val model = LocalModel.current
    val follows = LocalFollows.current
    if (today == null) {
        val beat = rememberBeat()
        Row(Modifier.padding(start = 16.dp, top = 8.dp), Arrangement.spacedBy(12.dp)) { repeat(6) {
                Column(Modifier.width(72.dp).clearAndSetSemantics { }.shimmer(beat), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.size(72.dp).background(Tone.Well, Shapes.Pill))
                    Bone(0.7f, 11.dp)
                    Bone(0.9f, 9.dp)
                }
            } }
        return
    }
    LazyRow(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(today, { it.key }, { "bubble" }) { slot ->
            val place = rememberPlace()
            val mine = slot.title.id in follows
            Column(Modifier.width(80.dp).pressable("open") { model.open(slot.title, place.bounds) }.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                Box(place.modifier.size(76.dp).drawBehind {
                    if (mine) drawCircle(Tone.sweep(), size.minDimension / 2 - 1.5f.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())) else drawCircle(Tone.Card)
                }.padding(6.dp)) { Picture(slot.title.cover, slot.title.color, Modifier.fillMaxSize().clip(Shapes.Pill)) }
                Ticking(Modifier.padding(top = 3.dp), if (mine) Tone.SyrupText else Tone.Ink, remember(slot.at) { { now -> if (slot.at <= now) "On now" else hourOf(slot.at) } })
                Label(slot.title.name, style = Type.Tiny.copy(fontWeight = Type.Meta.fontWeight), color = Tone.Muted, align = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        item("week") {
            Column(Modifier.width(80.dp).pressable("open the calendar", onClick = onWeek), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(76.dp).background(Tone.Card, Shapes.Pill), Alignment.Center) { Glyph(Line.Calendar, size = 26.dp) { Tone.SyrupText } }
                Label("All days", style = Type.Meta)
            }
        }
    }
}

/** The next episode of something the reader follows, as a frame from it with the time running over it. */
@Composable
internal fun NextUp(follow: Follow, active: () -> Boolean, modifier: Modifier) {
    val model = LocalModel.current
    val title = follow.title
    val place = rememberPlace()
    // How far the week between two episodes has come.
    val part by remember(title.nextAt) { derivedStateOf { 1f - ((title.nextAt - Clock.now) / (7f * DAY)).coerceIn(0f, 1f) } }
    Box(modifier.fillMaxWidth().heightIn(min = 176.dp).then(place.modifier).pressable("open") { model.open(title, place.bounds) }.clip(Shapes.Card)) {
        Picture(title.banner ?: title.cover, title.color, Modifier.matchParentSize(), Cut.Large, at = BiasAlignment(0.3f, -0.4f))
        Spacer(Modifier.matchParentSize().drawWithCache { val shade = Brush.horizontalGradient(0f to Color(0xE60D0A12), 0.5f to Color(0xA00D0A12), 1f to Color(0x260D0A12)); onDrawBehind { drawRect(shade) } })
        Column(Modifier.align(Alignment.CenterStart).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 20.dp)) {
            Label("Next up", style = Type.Label, color = Color(0xFFE9E2F0))
            Label(title.name, Modifier.fillMaxWidth(0.74f), Type.Section, Color.White, lines = 2)
            Countdown(title.nextAt, active, Modifier.padding(top = 10.dp), Type.Hero.copy(fontSize = 30.sp)) { Color.White }
            Label("until episode ${title.nextEpisode}, ${dayName(dayOf(title.nextAt)).let { if (it[0] == 'T' && it.length < 9) it.lowercase() else it }} at ${hourOf(title.nextAt)}", style = Type.Meta, color = Color(0xFFE9E2F0), lines = 2)
        }
        Bar(part, Modifier.align(Alignment.BottomStart).fillMaxWidth(), 4.dp, Color(0x40FFFFFF))
    }
}

/** The small way to follow, for cards. */
@Composable
fun RoundFollow(followed: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    var shots by remember { mutableIntStateOf(0) }
    val on = animateFloatAsState(if (followed) 1f else 0f, Motion.soft(), label = "on")
    Box(
        modifier.size(48.dp).pressable(role = Role.Switch) { if (!followed) shots++; onToggle() }.semantics { contentDescription = "Follow"; toggleableState = androidx.compose.ui.state.ToggleableState(followed) },
        Alignment.Center,
    ) {
        Box(Modifier.size(42.dp).burst(shots) { Tone.Syrup }.drawWithCache {
            val slip = Path().apply { slant(Rect(Offset.Zero, size), 7.dp.toPx()) }
            onDrawBehind { drawPath(slip, lerp(Tone.Raised, Tone.Syrup, on.value.coerceIn(0f, 1f))) }
        }, Alignment.Center) {
            if (followed) BellGlyph(true, size = 19.dp) { Tone.OnSyrup } else Glyph(Line.Plus, size = 19.dp, weight = 1.9f)
        }
    }
}

/** Where the reader left off: a frame of the title, how far they are, and the way to tick off the next. */
@Composable
private fun ContinueCard(follow: Follow, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val title = follow.title
    val released = timed(follow) { follow.released(it) }
    val left = timed(follow) { follow.waiting(it) }
    val stands = timed(follow) { standing(follow, it) }
    Column(modifier.width(220.dp).pressable("open") { model.open(title, place.bounds) }.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(1.dp)) {
        Box(place.modifier.fillMaxWidth().height(124.dp).clip(Shapes.Row)) {
            Picture(title.banner ?: title.cover, title.color, Modifier.fillMaxSize(), Cut.Medium)
            Spacer(Modifier.fillMaxSize().drawWithCache { val shade = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xB80D0A12)); onDrawBehind { drawRect(shade) } })
            if (left > 0) IconButton(Line.Check, "Mark ${title.kind.unit} ${follow.progress + 1} as done", Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 12.dp), Tone.Syrup, Tone.OnSyrup) { model.setProgress(follow, follow.progress + 1) }
            Bar(follow.progress / (if (title.total > 0) title.total else released).coerceAtLeast(1).toFloat(), Modifier.align(Alignment.BottomStart).fillMaxWidth(), 4.dp, Color(0x4DFFFFFF))
        }
        Label(title.name, Modifier.padding(start = 2.dp, top = 8.dp), Type.Head)
        Label(if (left == 0) stands else "${if (title.kind == Kind.Anime) "Episode" else "Chapter"} ${follow.progress + 1}" + if (title.total > 0) " of ${title.total}" else if (left > 1) ", ${left - 1} more" else "", Modifier.padding(start = 2.dp), Type.Meta, Tone.Muted)
    }
}

/** How much is done, in all three colours. */
@Composable
fun Bar(part: Float, modifier: Modifier = Modifier, thick: Dp = 6.dp, track: Color = Tone.Hair) {
    val at = animateFloatAsState(part.coerceIn(0f, 1f), Motion.soft(), label = "part")
    Spacer(modifier.height(thick).drawBehind {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = round)
        if (at.value > 0.005f) drawRoundRect(Tone.sweep(endX = size.width * at.value), size = Size(size.width * at.value, size.height), cornerRadius = round)
    })
}
