package com.shayor.anews.ui

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import kotlin.math.roundToInt
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.pointer.PointerEventPass
import android.os.SystemClock
import kotlin.math.sin
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.clip
import com.shayor.anews.AppModel
import com.shayor.anews.data.Digest
import com.shayor.anews.data.Follow
import com.shayor.anews.data.Story
import com.shayor.anews.data.Title
import com.shayor.anews.data.Wish
import com.shayor.anews.ui.kit.*
import com.shayor.anews.ui.screens.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.STAGED
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface Page {
    /** A title. [card] is what was known where it was opened from, to show at once. */
    data class About(val id: Int, val card: Title?) : Page {
        override fun equals(other: Any?) = other is About && other.id == id
        override fun hashCode() = id
    }
    data class Article(val story: Story) : Page {
        override fun equals(other: Any?) = other is Article && other.story.id == story.id
        override fun hashCode() = story.id.hashCode()
    }
    data object Explore : Page
    data object Buzz : Page
    /** For titles, or for [news]. */
    data class Search(val news: Boolean = false) : Page
    data class Browse(val heading: String, val wish: Wish) : Page
    data object Inbox : Page
    data class Today(val digest: Digest) : Page
}

/** An open page. It comes up a little from [origin], the place on screen it was opened from. */
@Stable
class Entry(val page: Page, val key: Int, val origin: Rect?) {
    internal val open = Animatable(0f)
    var closing by mutableStateOf(false)
        internal set
    /** Set once the opening has finished, which is the moment for heavier content to appear. */
    var settled by mutableStateOf(false)
        internal set
}

@Stable
class Navigator {
    private var nextKey = 1
    val entries = mutableStateListOf<Entry>()
    val top get() = entries.lastOrNull { !it.closing }

    fun open(page: Page, from: Rect? = null) {
        if (top?.page == page) return // a double tap must not open the same page twice
        entries += Entry(page, nextKey++, from)
    }

    fun back() {
        top?.closing = true
    }

    internal fun remove(entry: Entry) {
        entries.remove(entry)
    }
}

val LocalModel = staticCompositionLocalOf<AppModel> { error("No model") }

private class Tab(val label: String, val icon: Thing)

private val tabs = listOf(Tab("Home", Thing.House), Tab("Calendar", Thing.Calendar), Tab("My List", Thing.Books), Tab("Settings", Thing.Gear))

/** What the reader follows, for every card that shows it. */
val LocalFollows = compositionLocalOf<Map<Int, Follow>> { emptyMap() }

@Composable
fun Shell(model: AppModel, onTheme: (ThemeMode) -> Unit) {
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val follows by model.repository.follows.collectAsStateWithLifecycle()
    var settled by remember { mutableStateOf(prefs.welcomed) }
    LaunchedEffect(prefs.welcomed) { if (prefs.welcomed) { delay(1000); settled = true } else settled = false }
    LaunchedEffect(Unit) {
        while (true) {
            Clock.now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    CompositionLocalProvider(LocalModel provides model, LocalSaver provides prefs.saver, LocalFollows provides follows.orEmpty(),
        // At the end of a list the system would stretch the whole screen, for which it has to be drawn twice in every frame.
        LocalOverscrollFactory provides null) {
        ThemeHost({ mode -> model.change { it.copy(theme = mode) }; onTheme(mode) }, { colours -> model.change { it.copy(colours = colours.id) }; Tone.colours = colours }) {
            // Once the app is open, its own backdrop covers all of this, and painting below it would be for nothing.
            Box(Modifier.fillMaxSize().drawBehind { if (!prefs.welcomed || !settled) drawRect(Tone.Ground) }) {
                // The first screen leaves while the app comes in behind it.
                AnimatedContent(
                    prefs.welcomed, transitionSpec = { (fadeIn(tween(420, 80)) + scaleIn(tween(620, easing = Motion.Out), 0.94f)) togetherWith (fadeOut(tween(260)) + scaleOut(tween(420, easing = Motion.InOut), 1.06f)) }, label = "welcome",
                ) { welcomed ->
                    if (welcomed) Box(Modifier.fillMaxSize()) {
                        // Explore is made ready ahead of time, and the very same page moves into its frame when it is opened.
                        val explore = remember { movableContentOf { Box { Backdrop(); ExploreScreen() } } }
                        var idle by remember { mutableStateOf(false) }
                        // These lie below Home, which covers them wholly. There they can be drawn just as they will be when they are opened.
                        Rehearsal(model)
                        if (idle && model.navigator.entries.none { it.page == Page.Explore }) TabPane(shown = false, uncovered = false, below = true) { explore() }
                        Home(model) { idle = true }
                        Pages(model, explore)
                    } else WelcomeScreen()
                }
                LeaveSheet(model)
                PlaceSheet(model)
                ThemeSheet(model)
                Viewer(model)
                NoticeBar(model, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun Home(model: AppModel, onIdle: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sorting by remember { mutableStateOf(false) }
    val visited = remember { mutableStateListOf(tab) }
    // The other tabs are made ready one by one while nothing else goes on, so that the first look at each is as quick as the next.
    LaunchedEffect(Unit) {
        delay(2200)
        for (index in tabs.indices) if (index !in visited) {
            rest(model)
            visited += index
            delay(700)
        }
        rest(model)
        onIdle()
    }
    val entries = model.navigator.entries
    val covered by remember { derivedStateOf { entries.any { it.settled && !it.closing && it.open.value > 0.999f } } }
    val haptic = LocalHapticFeedback.current

    // Back on another tab leads to the first before it leaves the app.
    PredictiveBackHandler(enabled = tab != 0 && model.navigator.top == null) { events ->
        events.collect { }
        tab = 0
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touched = SystemClock.uptimeMillis() } } }
            .drawWithContent { if (!covered) drawContent() }
            .then(if (entries.isNotEmpty()) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        Backdrop()
        for (index in tabs.indices) if (index in visited || index == tab) key(index) {
            TabPane(index == tab, entries.isEmpty()) {
                when (index) {
                    0 -> HomeScreen({ tab == 0 && entries.isEmpty() }) { tab = it; if (it !in visited) visited += it }
                    1 -> CalendarScreen()
                    2 -> LibraryScreen({ tab == 2 && entries.isEmpty() }, { model.navigator.open(Page.Explore) }) { sorting = true }
                    else -> SettingsScreen()
                }
            }
        }
        val events by model.repository.events.collectAsStateWithLifecycle()
        val unseen by remember { derivedStateOf { events.any { !it.seen } } }
        TabBar(tab, unseen, Modifier.align(Alignment.BottomCenter)) {
            if (it != tab) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            if (it !in visited) visited += it
            tab = it
        }
        // It lies over the bar as well, so it cannot be part of its tab.
        OrderSheet(sorting) { sorting = false }
    }
}

/**
 * Draws the page of a title once where nobody sees it. The graphics chip makes a program for every way of drawing something the first
 * time it is needed, which takes several frames, and otherwise that would be while the first page opens.
 */
@Composable
private fun Rehearsal(model: AppModel) {
    var title by remember { mutableStateOf<Title?>(null) }
    LaunchedEffect(Unit) {
        val front = model.repository.front.first { it != null }!!
        delay(4500) // well after the opening, and after the other tabs
        rest(model)
        title = front.stage(model.turn, STAGED).firstOrNull()
    }
    title?.let { one ->
        TabPane(shown = false, uncovered = false, below = true, onReady = { title = null }) { TitleScreen(one.id, one, remember { Entry(Page.About(one.id, one), 0, null) }, rehearsal = true) }
    }
}

/** When the screen was last touched. */
private var touched = 0L

/** Waits for a quiet moment: never under a moving finger, nor while a page still glides on from it, nor under an open page. */
private suspend fun rest(model: AppModel) {
    while (SystemClock.uptimeMillis() - touched < 1400 || model.navigator.entries.isNotEmpty()) delay(300)
}

/** Tabs stay composed, so going back to one costs nothing and keeps its place. A hidden one is not even placed. */
@Composable
private fun TabPane(shown: Boolean, uncovered: Boolean, /** Whether something lies over it that covers it. */ below: Boolean = false, onReady: () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    // The tab the app opens on is there at once. Leaving one takes no time at all, so never are two of them drawn.
    val at = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(shown) {
        if (shown) {
            repeat(2) { withFrameNanos { } } // a tab is composed and drawn for the first time before it is seen
            at.snapTo(1f) // no fade: that is a whole screen drawn through another in every frame of it
        } else at.snapTo(0f)
    }
    val present by remember { derivedStateOf { at.value > 0f } }
    val model = LocalModel.current
    // Made ready out of sight, a tab grows downwards step by step, so that no single frame has to make all of its rows. At last it
    // is drawn once, too faint to be seen, by which the graphics chip has everything it needs before the reader comes here. What lies
    // below something is drawn as it is when it opens: first as a moving picture, and then plainly.
    var room by remember { mutableFloatStateOf(if (shown) 1f else 0.1f) }
    var priming by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (room < 1f) {
            rest(model)
            repeat(2) { withFrameNanos { } }
            room = (room + 0.15f).coerceAtMost(1f)
        }
        if (at.value == 0f) {
            repeat(6) { withFrameNanos { } }
            rest(model)
            for (way in 1..if (below) 2 else 1) {
                priming = way
                repeat(2) { withFrameNanos { } }
            }
            priming = 0
        }
        onReady()
    }
    Box(
        Modifier.fillMaxSize()
            .layout { measurable, constraints ->
                val tall = if (shown || room >= 1f) constraints.maxHeight else (constraints.maxHeight * room).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = tall, maxHeight = tall))
                layout(placeable.width, constraints.maxHeight) { if (present || shown || priming > 0) placeable.place(0, 0) }
            }
            .graphicsLayer {
                alpha = if (shown) at.value.coerceAtLeast(FAINT) else if (priming == 0) at.value else if (!below) 0.004f else if (priming == 1) 0.6f else 1f
                // The two faint frames need no picture of their own.
                compositingStrategy = if (!below) CompositingStrategy.ModulateAlpha else if (priming == 1) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                scaleX = if (below && priming == 1) 0.97f else 1f
                scaleY = scaleX
            }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
        Alignment.TopCenter,
    ) { CompositionLocalProvider(LocalShown provides (shown && uncovered)) { Box(Modifier.widthIn(max = 680.dp).fillMaxSize(), content = content) } }
}

/** Too little to be seen, but enough for the system to draw it, which it skips for what is wholly transparent. */
private const val FAINT = 0.01f

private val POOL = 56.dp
private val CELL = 58.dp
/** How far the ball reaches out over the edge. */
private val POKE = 24.dp
private val FOOT = 4.dp

/**
 * The menu is a small pool that floats over the page, with a ball in it that carries the chosen one and has its name below. Choosing
 * another sends it there: it goes under between two places and bobs up again at each. All of that is only drawn, from finished pictures,
 * and the pool is kept as a picture of its own, so that a page scrolling beneath it costs nothing here.
 * While there is something [unseen], a dot sits on Home, where the updates are. On Home itself the bell carries it.
 */
@Composable
private fun TabBar(selected: Int, unseen: Boolean, modifier: Modifier, onSelect: (Int) -> Unit) {
    val cherry = animateFloatAsState(if (unseen && selected != 0) 1f else 0f, Motion.lively(), label = "cherry")
    val at = animateFloatAsState(selected.toFloat(), spring(0.68f, 300f, 0.002f), label = "at")
    val density = LocalDensity.current
    val cell = with(density) { CELL.toPx() }
    fun near(i: Int) = (1f - abs(at.value - i)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    fun out() = near(at.value.roundToInt()).let { ((it - 0.5f) * 2).coerceIn(0f, 1f) }
    Box(
        modifier.navigationBarsPadding().padding(bottom = 8.dp).baked().pool(POKE, FOOT, { it / 2 + (at.value + 0.5f - tabs.size / 2f) * cell }, ::out)
            .padding(top = POKE, bottom = FOOT).pointerInput(Unit) { }.padding(horizontal = 26.dp),
    ) {
        Row {
            tabs.forEachIndexed { i, tab ->
                Box(
                    Modifier.size(CELL, POOL).pressable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = i == selected; contentDescription = if (i == 0 && unseen && selected != 0) "${tab.label}, new updates" else tab.label },
                    Alignment.Center,
                ) {
                    MenuGlyph(tab.icon, Modifier.graphicsLayer {
                        val t = near(i)
                        translationX = (at.value - i) * cell * t // it stays on the ball
                        translationY = -24.dp.toPx() * t
                        rotationZ = ((at.value - i) * 50f * t).coerceIn(-16f, 16f) // it rolls in with the ball
                    }.size(27.dp), { near(i) }) { if (i == 0) cherry.value.coerceAtLeast(0f) else 0f }
                    // The name has a fixed room, so it grows only as far as it fits.
                    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.1f))) {
                        TintedLabel(tab.label, Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).graphicsLayer {
                            alpha = ((near(i) - 0.5f) * 2).coerceIn(0f, 1f)
                            translationY = (1f - near(i)) * 8.dp.toPx()
                        }.clearAndSetSemantics { }, Type.Tiny.copy(lineHeight = 14.sp)) { Sea.Foam }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pages(model: AppModel, explore: @Composable () -> Unit) {
    val navigator = model.navigator
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = navigator.top != null) { events ->
        val entry = navigator.top ?: return@PredictiveBackHandler
        try {
            events.collect { entry.open.snapTo(1f - 0.16f * Motion.Out.transform(it.progress)) }
            entry.closing = true
        } catch (e: CancellationException) {
            scope.launch { entry.open.animateTo(1f, Motion.settle()) }
            throw e
        }
    }
    for ((index, entry) in navigator.entries.withIndex()) key(entry.key) {
        LaunchedEffect(entry.closing) {
            if (entry.closing) {
                entry.open.animateTo(0f, tween(170, easing = LinearEasing))
                navigator.remove(entry)
            } else {
                // Composed, measured and drawn for the first time before it moves, so that whatever that takes is over by then.
                repeat(2) { withFrameNanos { } }
                entry.open.animateTo(1f, tween(230, easing = Motion.Out))
                entry.settled = true
            }
        }
        val hidden by remember(index) { derivedStateOf { navigator.entries.drop(index + 1).any { it.settled && !it.closing && it.open.value > 0.999f } } }
        PageFrame(entry, hidden, last = index == navigator.entries.lastIndex) {
            when (val page = entry.page) {
                is Page.About -> TitleScreen(page.id, page.card, entry)
                is Page.Article -> ArticleScreen(page.story, entry)
                Page.Explore -> explore()
                Page.Buzz -> Box { Backdrop(); BuzzScreen() }
                is Page.Search -> SearchScreen(page.news)
                is Page.Browse -> BrowseScreen(page.heading, page.wish)
                Page.Inbox -> InboxScreen()
                is Page.Today -> TodayScreen(page.digest)
            }
        }
    }
}

/**
 * Fades a page in while it comes up a little from the card it belongs to. It is drawn once into a picture, and that is all that
 * moves: nothing is clipped, dimmed or drawn anew on the way, so opening costs the same however much is on the page.
 */
@Composable
private fun PageFrame(entry: Entry, hidden: Boolean, last: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                // The last hair of the way is left out: drawn directly at almost its full size, every edge on the page would be blended.
                val t = entry.open.value.coerceIn(0f, 1f).let { if (it > 0.999f) 1f else it }
                val from = entry.origin
                if (from != null) transformOrigin = TransformOrigin((from.center.x / size.width).coerceIn(0f, 1f), (from.center.y / size.height).coerceIn(0f, 1f))
                scaleX = 0.95f + 0.05f * t
                scaleY = scaleX
                alpha = (t * 1.5f).coerceIn(FAINT, 1f)
                compositingStrategy = if (t < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                if (!hidden) {
                    drawRect(Brush.verticalGradient(0f to Tone.Base[0], 0.4f to Tone.Base[1]))
                    drawContent()
                }
            }
            .pointerInput(Unit) { } // touches must not reach what lies below
            .then(if (last) Modifier else Modifier.clearAndSetSemantics { }),
        Alignment.TopCenter,
    ) { Box((Modifier.widthIn(max = 720.dp)).fillMaxSize()) { content() } }
}

/** Asks before a title goes off the list. */
@Composable
private fun LeaveSheet(model: AppModel) = BottomSheet(model.leaving, { "Take it off your list?" }, { model.leaving = null }) { follow ->
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Picture(follow.title.cover, follow.title.color, Modifier.size(62.dp, 88.dp).clip(Shapes.Thumb))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Label(follow.title.name, style = Type.Lead, lines = 2)
            Label(if (follow.progress > 0) "Its alerts stop, and your place at ${follow.title.kind.unit} ${follow.progress} is forgotten." else "Its alerts stop.", style = Type.Label, color = Tone.Muted, lines = 3)
        }
    }
    Row(Modifier.padding(horizontal = 24.dp).padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
        Button("Take it off", Modifier.weight(1f), strong = false) { model.unfollow(follow) }
        Button("Keep it", Modifier.weight(1f)) { model.leaving = null }
    }
}

/** For typing the episode or chapter the reader is at, which in a long story is quicker than counting. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceSheet(model: AppModel) = BottomSheet(model.placing, { "Which ${it.title.kind.unit} are you at?" }, { model.placing = null }) { follow ->
    val title = follow.title
    val unit = title.kind.unit
    val out = follow.released(Clock.now)
    val state = remember(follow) { TextFieldState(if (follow.progress > 0) "${follow.progress}" else "") }
    val typed = state.text.toString().toIntOrNull()
    val most = follow.most(Clock.now)
    val over = most != null && (typed ?: 0) > most
    val requester = remember { FocusRequester() }
    LaunchedEffect(follow) {
        delay(320) // the sheet arrives before the keyboard
        requester.requestFocus()
        state.edit { selectAll() }
    }
    fun keep(number: Int) {
        model.placing = null
        model.setProgress(follow, number)
    }
    Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp)) {
        Label(title.name, style = Type.Label, color = Tone.Muted, lines = 2)
        Row(Modifier.fillMaxWidth().height(72.dp).background(Tone.Groove, Shapes.Slip).padding(horizontal = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            BasicTextField(
                state, Modifier.weight(1f).focusRequester(requester).semantics { contentDescription = "Number of the $unit" },
                inputTransformation = InputTransformation { if (length > 5 || !asCharSequence().all { it in '0'..'9' }) revertAllChanges() },
                textStyle = Type.Title.copy(color = Tone.Ink), cursorBrush = SolidColor(Tone.SyrupLine), lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), onKeyboardAction = { if (typed != null && !over) keep(typed) },
            )
            Label(if (title.total > 0) "of ${title.total}" else if (out > 0) "of $out out" else "${unit}s", style = Type.Head, color = Tone.Muted)
        }
        if (over) Label(if (most == 0) "None have come out yet." else if (most == title.total) "It has only $most ${unit}s." else "Only $most ${unit}s have come out so far.", style = Type.Label, color = Tone.Cherry)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip("Not started", sunk = true) { keep(0) }
            if (out > 0 && out != title.total) Chip("Newest, $out", sunk = true) { keep(out) }
            if (title.total > 0 && !title.ahead && title.nextAt == 0L) Chip("All ${title.total}", sunk = true) { keep(title.total) }
        }
        Button("Save", Modifier.fillMaxWidth(), Line.Check, enabled = typed != null && !over) { if (typed != null) keep(typed) }
    }
}

/**
 * What there is to say, on a card that comes down from the upper edge and lies on the page like the other bars. What happened to a title
 * has its picture beside it and opens when it is tapped. Pushed up, it goes.
 */
@Composable
private fun NoticeBar(model: AppModel, modifier: Modifier) {
    val notice = model.notice
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(notice, held) {
        if (notice != null && !held) {
            delay(if (notice.event != null || notice.action != null) 5500 else 2600)
            if (model.notice === notice) model.notice = null
        }
    }
    AnimatedContent(
        notice, modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
        transitionSpec = {
            (slideInVertically(tween(320, easing = Motion.Out)) { -it } + fadeIn(tween(160))) togetherWith (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(140))) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.TopCenter, label = "notice",
    ) { shown ->
        if (shown == null) return@AnimatedContent
        val event = shown.event
        val shape = if (event != null) Shapes.Row else Shapes.Pill
        var pushed by remember { mutableFloatStateOf(0f) }
        val away = with(LocalDensity.current) { 24.dp.toPx() }
        fun act() {
            model.notice = null
            shown.onAction()
        }
        Row(
            Modifier.widthIn(max = 460.dp).then(if (event != null) Modifier.fillMaxWidth() else Modifier).graphicsLayer { translationY = pushed }
                .draggable(
                    rememberDraggableState { pushed = (pushed + it).coerceAtMost(0f) }, Orientation.Vertical, onDragStarted = { held = true },
                    onDragStopped = { speed -> held = false; if (speed < -600f || pushed < -away) { if (model.notice === shown) model.notice = null } else pushed = 0f },
                )
                .then(if (event != null) Modifier.pressable("open", onClick = ::act) else Modifier).semantics(mergeDescendants = event != null) { liveRegion = LiveRegionMode.Polite }
                .shadow(14.dp, shape, ambientColor = Tone.Shade.copy(alpha = 0.4f), spotColor = Tone.Shade.copy(alpha = 0.4f)).background(Tone.Raised, shape),
            Arrangement.spacedBy(if (event != null) 12.dp else 4.dp), Alignment.CenterVertically,
        ) {
            if (event != null) {
                if (event.image != null) Picture(event.image, 0, Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp).size(52.dp).clip(Shapes.Thumb))
                Column(Modifier.weight(1f).padding(start = if (event.image == null) 18.dp else 0.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(2.dp)) {
                    Label(event.heading, style = Type.Meta, color = Tone.SyrupText)
                    Label(event.text, style = Type.Label.copy(fontWeight = FontWeight(500)), lines = 2)
                }
                Glyph(Line.Next, Modifier.padding(end = 14.dp), 16.dp, 2f) { Tone.Muted }
            } else {
                Label(shown.text, Modifier.weight(1f, fill = false).padding(start = 20.dp, end = if (shown.action != null) 0.dp else 20.dp, top = 12.dp, bottom = 12.dp), Type.Label.copy(fontWeight = FontWeight(500)), lines = 2)
                if (shown.action != null) Box(Modifier.pressable(onClick = ::act).heightIn(min = 46.dp).padding(start = 12.dp, end = 20.dp), Alignment.Center) { Label(shown.action, style = Type.Label, color = Tone.SyrupText) }
            }
        }
    }
}
