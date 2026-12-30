package com.shayor.anews.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.anews.Bringing
import com.shayor.anews.alerts.Schedule
import com.shayor.anews.data.Kind
import com.shayor.anews.data.MINUTE
import com.shayor.anews.data.Prefs
import com.shayor.anews.data.Title
import com.shayor.anews.ui.*
import com.shayor.anews.ui.kit.*
import com.shayor.anews.widget.NextWidget
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val waits = listOf(0 to "At once", 30 to "30 min", 60 to "1 h", 180 to "3 h")
private val hours = listOf(-1 to "Off", 8 to "", 12 to "", 19 to "")
private val rounds = listOf(15 to "15 min", 30 to "30 min", 60 to "1 h", 180 to "3 h")

/** What comes next for the reader on top, over its own art. Then what to be told about, as posters that light up, the night, the colours, and all else that can be set, right where it stands. */
@Composable
internal fun SettingsScreen() {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val follows = LocalFollows.current
    val front by model.repository.front.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val allowed = rememberAllowed { NotificationManagerCompat.from(it).areNotificationsEnabled() }
    fun notifications() = runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (!granted) notifications() }
    fun allow() { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else notifications() }
    val exact = rememberAllowed { Schedule.exact(it) }
    val offered = remember { NextWidget.canOffer(context) }
    val newer by model.newVersion.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val next = timed(follows) { now -> follows.values.filter { it.tells && it.title.nextAt > now }.minByOrNull { it.title.nextAt }?.title }
    // Four different pictures, the reader’s own before others.
    val art = remember(follows.keys, front) {
        val own = follows.values.sortedByDescending { it.changed }.map { it.title }
        val anime = (own.filter { it.kind == Kind.Anime } + front?.trending.orEmpty()).distinctBy { it.id }
        val manga = (own.filter { it.kind == Kind.Manga } + front?.manga.orEmpty()).distinctBy { it.id }
        listOf(anime.getOrNull(0), manga.getOrNull(0), anime.getOrNull(1), front?.next?.firstOrNull() ?: anime.getOrNull(2))
    }

    LazyColumn(Modifier.fillMaxSize().imePadding(), list, contentPadding = PaddingValues(bottom = dockSpace())) {
        item("next") { Premiere(next, next ?: art[0], list, allowed, ::allow) }
        item("about") {
            Column {
                Heading("Tell me about")
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
                    Lit("Episodes", "When they air", art[0], prefs.episodes) { model.change { it.copy(episodes = !it.episodes) } }
                    Lit("Chapters", "In English", art[1], prefs.chapters) { model.change { it.copy(chapters = !it.chapters) } }
                    Lit("News", "On my titles", art[2], prefs.news) { model.change { it.copy(news = !it.news) } }
                    Lit("Sequels", "Once announced", art[3], prefs.sequels) { model.change { it.copy(sequels = !it.sequels) } }
                }
            }
        }
        item("night") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Night")
                Night(prefs, Modifier.padding(horizontal = 20.dp).padding(top = 4.dp))
            }
        }
        item("colours") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Colours")
                Themes(prefs, art[0])
                LookPicker(prefs.theme, Modifier.padding(horizontal = 20.dp).padding(top = 12.dp).fillMaxWidth())
            }
        }
        item("sources") { Outlets(prefs, Modifier.padding(top = 24.dp)) { scope.launch { list.animateScrollToItem(4) } } }
        item("timing") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Timing")
                Column(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp).fillMaxWidth().card().padding(vertical = 6.dp)) {
                    Stops(Line.Bell, "Episode alerts", if (prefs.wait == 0) "As it airs in Japan" else "${span(prefs.wait)} after Japan", waits, prefs.wait) { value -> model.change { it.copy(wait = value) } }
                    Divide()
                    Stops(Line.Sun, "Daily summary", if (prefs.digest < 0) "Off" else "At ${clock(prefs.digest)}", hours.map { (hour, name) -> hour to name.ifEmpty { clock(hour) } }, prefs.digest) { value -> model.change { it.copy(digest = value) } }
                    Divide()
                    Stops(Line.Data, "Look for updates", "Every ${span(prefs.refresh).removePrefix("1 ")}", rounds, prefs.refresh) { value -> model.change { it.copy(refresh = value) } }
                    Divide()
                    Row(Modifier.switch(prefs.saver) { model.change { it.copy(saver = !it.saver) } }.semantics(mergeDescendants = true) { }.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Glyph(Line.Globe, size = 20.dp, weight = 2f) { Tone.SyrupLine }
                        Label("Pictures on Wi-Fi only", Modifier.weight(1f), Type.Head, lines = 2)
                        Toggle(prefs.saver)
                    }
                    if (!exact) {
                        Divide()
                        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Label("Android may delay alerts by a few minutes", Modifier.weight(1f), Type.Label, Tone.Muted, lines = 3)
                            Button("Allow exact") {
                                if (Build.VERSION.SDK_INT >= 31) runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                            }
                        }
                    }
                }
            }
        }
        item("names") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Titles in")
                Tongues(art.firstOrNull { it?.english != null && it.english != it.romaji }, prefs.english, Modifier.padding(horizontal = 20.dp).padding(top = 4.dp))
            }
        }
        if (offered) item("widget") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("On your home screen")
                Row(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp).fillMaxWidth().card().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                        Label("Next episode widget", style = Type.Head, lines = 2)
                        Label("A card for each title, with a countdown and what is ready", style = Type.Meta, color = Tone.Muted, lines = 3)
                    }
                    Button("Add") { NextWidget.offer(context) }
                }
            }
        }
        item("import") {
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Bring your list")
                Import(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp))
            }
        }
        if (follows.isNotEmpty()) item("copy") {
            val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(model::keepCopy) }
            Column(Modifier.padding(top = 24.dp)) {
                Heading("Keep it safe")
                Row(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp).fillMaxWidth().card().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                        Label("Save a copy of your list", style = Type.Head, lines = 2)
                        Label("Choose the file under Bring your list to put it back", style = Type.Meta, color = Tone.Muted, lines = 3)
                    }
                    Button("Save") { runCatching { save.launch("anews-list-${java.time.LocalDate.now()}.json") } }
                }
            }
        }
        item("app") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp).padding(top = 40.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Mark(size = 52.dp)
                Label("Anews ${model.currentVersion}", Modifier.padding(top = 4.dp), Type.Head)
                newer?.let { version -> Button("Get version $version", Modifier.padding(vertical = 8.dp), Line.Import) { model.getVersion() } }
                Label("Titles and schedules come from AniList, chapter dates from MangaDex, the seasons of long shows from Wikipedia and TVmaze, and stories from their publishers. Your list stays on this phone.", style = Type.Meta, color = Tone.Muted, align = TextAlign.Center, lines = 8)
            }
        }
    }
    TopFade(statusBar())
}

/** The next alert as it will come, over the art of its title. With nothing to wait for, it says so; without permission, it asks. */
@Composable
private fun Premiere(next: Title?, shown: Title?, list: LazyListState, allowed: Boolean, onAllow: () -> Unit) {
    val model = LocalModel.current
    fun scrolled() = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
    Box(Modifier.fillMaxWidth().heightIn(min = 280.dp).clipToBounds()) {
        Picture((if (next != null) shown?.banner else null) ?: shown?.cover, shown?.color ?: 0, Modifier.matchParentSize().padding(bottom = 30.dp).graphicsLayer { translationY = scrolled() * 0.4f }, Cut.Large, at = Alignment.Center)
        // The heading lies on the art, so the page reaches in behind it.
        Spacer(Modifier.matchParentSize().dissolve(0.3f).drawWithCache {
            val behind = Brush.radialGradient(listOf(Tone.Ground.copy(alpha = if (Tone.dark) 0.6f else 0.92f), Tone.Ground.copy(alpha = 0f)), Offset(60.dp.toPx(), 66.dp.toPx()), 230.dp.toPx())
            onDrawBehind { drawRect(behind) }
        })
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = statusBar() + 14.dp, bottom = 24.dp)) {
            Label("Settings", Modifier.semantics { heading() }, Type.Title)
            Spacer(Modifier.height(96.dp))
            Column(Modifier.fillMaxWidth().shadow(20.dp, Shapes.Card, ambientColor = Color.Black, spotColor = Color.Black).background(Tone.Card, Shapes.Card)) { Row(
                Modifier.fillMaxWidth().padding(13.dp),
                Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
            ) {
                if (!allowed) {
                    Column(Modifier.weight(1f).padding(start = 5.dp), Arrangement.spacedBy(1.dp)) {
                        Label("Alerts are off", style = Type.Lead)
                        Label("Android doesn’t let Anews notify you yet", style = Type.Meta, color = Tone.Muted, lines = 3)
                    }
                    Button("Allow", onClick = onAllow)
                } else {
                    if (next != null) Picture(next.cover, next.color, Modifier.size(54.dp, 72.dp).clip(Shapes.Thumb))
                    Column(Modifier.weight(1f).padding(start = if (next == null) 5.dp else 0.dp), Arrangement.spacedBy(1.dp)) {
                        if (next != null) {
                            Ticking { now -> if (next.nextAt > now) "Alert " + until(next.nextAt, now) else "Out now" }
                            Label(next.name, style = Type.Lead)
                            Label("Episode ${next.nextEpisode}", style = Type.Label)
                        } else {
                            Label("Nothing scheduled", style = Type.Lead)
                            Label("Follow a show that is airing and its next episode waits here", style = Type.Meta, color = Tone.Muted, lines = 3)
                        }
                    }
                }
            }
                // Sends one alert now, so the reader sees that they arrive and how they look.
                if (allowed && shown != null) {
                    Divide()
                    Row(Modifier.pressable("send a sample alert") { model.rehearse(shown) }.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Glyph(Line.Bell, size = 18.dp, weight = 2f) { Tone.SyrupLine }
                        Label("Show me a sample alert", Modifier.weight(1f), Type.Label)
                        Glyph(Line.Next, size = 14.dp, weight = 2.2f) { Tone.Muted }
                    }
                }
            }
        }
    }
}

/** One kind of alert as a poster. Pressing it lights it or puts it out: the picture gets its colours back and a rim in all three. */
@Composable
private fun Lit(name: String, note: String, title: Title?, on: Boolean, onToggle: () -> Unit) {
    val lit = animateFloatAsState(if (on) 1f else 0f, tween(420, easing = Motion.InOut), label = "lit")
    val roomy = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    Box(Modifier.size(112.dp * roomy, 196.dp).switch(on, onToggle).semantics(mergeDescendants = true) { }.frame(Shapes.Card) { lit.value }.padding(2.5.dp).clip(Shapes.Inset)) {
        Picture(title?.cover, title?.color ?: 0, Modifier.fillMaxSize().lit { lit.value }, Cut.Medium)
        Spacer(Modifier.fillMaxSize().drawWithCache { val shade = Brush.verticalGradient(0.42f to Color.Transparent, 0.82f to Color(0xE60D0A12)); onDrawBehind { drawRect(shade) } })
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).notch({ lit.value }) { Color.White }, Alignment.Center) { Glyph(Line.Check, Modifier.graphicsLayer { alpha = lit.value; scaleX = lit.value; scaleY = lit.value }, 16.dp, 2.8f) { Tone.OnSyrup } }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 11.dp, end = 6.dp, bottom = 11.dp)) {
            Label(name, style = Type.Lead.copy(fontSize = 16.sp), color = Color.White)
            Label(if (on) note else "Off", style = Type.Tiny.copy(fontWeight = Type.Meta.fontWeight), color = Color(0xFFE9E2F0))
        }
    }
}

/** Hours since noon, so that a night lies in one piece. */
private fun since(hour: Int) = (hour + 12) % 24
private fun clock(hour: Int) = hourOf(java.time.LocalDate.now().atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()).let { if (it.last().isDigit()) it else it.replace(":00", "") }

/** The day from noon to noon with the quiet hours lying in it. Either end is dragged, an hour at a time. */
@Composable
private fun Night(prefs: Prefs, modifier: Modifier) {
    val model = LocalModel.current
    val haptic = LocalHapticFeedback.current
    var from by remember(prefs.quietFrom) { mutableIntStateOf(since(prefs.quietFrom)) }
    var to by remember(prefs.quietTo) { mutableIntStateOf(since(prefs.quietTo).let { if (it == 0) 24 else it }) }
    fun move(first: Boolean, hour: Int) {
        val was = from to to
        if (first) from = hour.coerceIn(maxOf(0, to - 23), to - 1) else to = hour.coerceIn(from + 1, minOf(24, from + 23))
        if (was != from to to) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    fun keep() = model.change { it.copy(quiet = true, quietFrom = (from + 12) % 24, quietTo = (to + 12) % 24) }
    val on = animateFloatAsState(if (prefs.quiet) 1f else 0f, tween(320), label = "quiet")
    val start = animateFloatAsState(from / 24f, spring(0.8f, 700f), label = "from")
    val end = animateFloatAsState(to / 24f, spring(0.8f, 700f), label = "to")
    Column(modifier.fillMaxWidth().card().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(Modifier.switch(prefs.quiet) { model.change { it.copy(quiet = !it.quiet) } }.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(if (prefs.quiet) "Quiet from ${clock((from + 12) % 24)} to ${clock((to + 12) % 24)}" else "Sound all night", style = Type.Head, lines = 2)
                Label(if (prefs.quiet) "Alerts still come, without a sound" else "Turn on to sleep through alerts", style = Type.Meta, color = Tone.Muted, lines = 2)
            }
            Toggle(prefs.quiet)
        }
        BoxWithConstraints(Modifier.padding(top = 12.dp).fillMaxWidth().height(48.dp)) {
            val wide = constraints.maxWidth.toFloat()
            Spacer(Modifier.fillMaxSize().drawBehind {
                val tall = 36.dp.toPx()
                val y = (size.height - tall) / 2
                val slip = Path()
                slip.slant(Rect(0f, y, size.width, y + tall), 9.dp.toPx())
                drawPath(slip, Tone.Groove)
                for (h in 1 until 24) drawCircle(Tone.Faint, (if (h % 6 == 0) 1.8f else 1f).dp.toPx(), Offset(size.width * h / 24, size.height / 2), alpha = 0.7f)
                // Two knobs need room even when the night is an hour long.
                val a = start.value * size.width
                val b = end.value * size.width
                slip.slant(Rect(a, y, a + (b - a).coerceAtLeast(tall * 0.6f), y + tall), 9.dp.toPx())
                drawPath(slip, Tone.Syrup, 0.25f + 0.75f * on.value)
            })
            for (first in listOf(true, false)) key(first) {
                val hour = if (first) from else to
                Box(
                    Modifier.graphicsLayer { translationX = (if (first) start.value * wide - 6.dp.toPx() else end.value * wide - 42.dp.toPx()).coerceIn(-6.dp.toPx(), wide - 42.dp.toPx()) }.size(48.dp)
                        .pointerInput(first) {
                            var at = 0f
                            detectHorizontalDragGestures({ at = (if (first) from else to).toFloat() }, { keep() }, { keep() }) { change, by -> change.consume(); at += by / wide * 24; move(first, at.roundToInt()) }
                        }
                        .semantics {
                            contentDescription = if (first) "Quiet from" else "Quiet until"
                            stateDescription = clock((hour + 12) % 24)
                            progressBarRangeInfo = ProgressBarRangeInfo(hour.toFloat(), 0f..24f, 23)
                            setProgress { move(first, it.roundToInt()); keep(); true }
                        }.drawWithCache { val knob = Path().apply { slant(Rect(9.dp.toPx(), 11.dp.toPx(), size.width - 9.dp.toPx(), size.height - 11.dp.toPx()), 6.dp.toPx()) }; onDrawBehind { drawPath(knob, Tone.Cream) } },
                    Alignment.Center,
                ) { Glyph(if (first) Line.Moon else Line.Sun, size = 16.dp, weight = 2.2f) { Tone.colours.deep[if (first) 1 else 2] } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { }, Arrangement.SpaceBetween) { for (h in listOf(12, 18, 0, 6, 12)) Label(if (h == 0) "Midnight" else if (h == 12) "Noon" else clock(h), style = Type.Meta.copy(fontSize = 12.sp), color = Tone.Muted) }
    }
}

/** A picture that is grey at 0 and has all its colours at 1. */
private fun Modifier.lit(at: () -> Float) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
    val layer = Paint()
    onDrawWithContent {
        val t = at().coerceIn(0f, 1f)
        if (t >= 1f) drawContent() else drawIntoCanvas { canvas ->
            layer.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(t) })
            canvas.saveLayer(Rect(Offset.Zero, size), layer)
            drawContent()
            canvas.restore()
        }
        drawRect(Color(0xFF0D0A12), alpha = 0.4f * (1f - t))
    }
}

@Composable
private fun Divide() = Spacer(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).drawBehind { drawRect(Tone.Hair) })

private fun span(minutes: Int) = when { minutes < 60 -> "$minutes minutes"; minutes == 60 -> "1 hour"; else -> "${minutes / 60} hours" }

/** One of a few values on a line, reached by dragging the knob or by pressing a word below. The line fills up to it. */
@Composable
private fun Stops(icon: String, name: String, now: String, stops: List<Pair<Int, String>>, value: Int, onChoose: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val last = stops.lastIndex
    var at by remember(value) { mutableIntStateOf(stops.indexOfFirst { it.first == value }.coerceAtLeast(0)) }
    val knob = animateFloatAsState(at.toFloat() / last, spring(0.76f, 520f, 0.001f), label = "knob")
    fun move(to: Int) { if (to.coerceIn(0, last) != at) { at = to.coerceIn(0, last); haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
    fun keep() = onChoose(stops[at].first)
    val keeping by rememberUpdatedState(::keep)
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 13.dp, bottom = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, size = 20.dp, weight = 2f) { Tone.SyrupLine }
            // Large words need a line each.
            val roomy = LocalDensity.current.fontScale > 1.15f
            Column(Modifier.weight(1f)) {
                Label(name, style = Type.Head, lines = 2)
                if (roomy) Label(now, style = Type.Label, color = Tone.Muted)
            }
            if (!roomy) RollingLabel(now, style = Type.Label, color = Tone.Muted)
        }
        Spacer(
            Modifier.padding(top = 6.dp).fillMaxWidth().height(44.dp)
                .semantics {
                    contentDescription = name
                    stateDescription = now
                    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..last.toFloat(), last - 1)
                    setProgress { move(it.roundToInt()); keep(); true }
                }
                .pointerInput(last) {
                    val inset = 14.dp.toPx()
                    fun near(x: Float) = ((x - inset) / (size.width - 2 * inset) * last).roundToInt()
                    detectHorizontalDragGestures({ move(near(it.x)) }, { keeping() }, { keeping() }) { change, _ -> change.consume(); move(near(change.position.x)) }
                }
                .drawBehind {
                    val y = size.height / 2
                    val inset = 14.dp.toPx()
                    val run = size.width - 2 * inset
                    val tall = 10.dp.toPx()
                    val slip = Path()
                    val x = inset + run * knob.value
                    slip.slant(Rect(0f, y - tall / 2, size.width, y + tall / 2), 2.dp.toPx())
                    drawPath(slip, Tone.Groove)
                    if (knob.value > 0f) { slip.slant(Rect(0f, y - tall / 2, x, y + tall / 2), 2.dp.toPx()); drawPath(slip, Tone.sweep(0f, size.width)) }
                    for (i in 0..last) { val stop = inset + run * i / last; if (stop > x) drawCircle(Tone.Faint, 1.8f.dp.toPx(), Offset(stop, y)) }
                    fun mark(w: Float, h: Float, color: Color) { slip.slant(Rect(x - w, y - h, x + w, y + h), w * 0.4f); drawPath(slip, color) }
                    mark(13.dp.toPx(), 14.dp.toPx(), Tone.Card) // a gap between the line and the knob
                    mark(10.dp.toPx(), 12.dp.toPx(), Tone.Syrup)
                },
        )
        // Each word stands under its stop, the outer ones flush with the line.
        Snug(1.2f) {
            Box(Modifier.fillMaxWidth()) {
                stops.forEachIndexed { i, (_, word) ->
                    Box(
                        Modifier.align(BiasAlignment(2f * i / last - 1f, 0f)).pressable(role = Role.RadioButton) { move(i); keep() }.semantics { selected = i == at }.heightIn(min = 40.dp).widthIn(min = 44.dp),
                        BiasAlignment(2f * i / last - 1f, -0.5f),
                    ) { Label(word, style = Type.Meta.copy(fontWeight = if (i == at) Type.Head.fontWeight else Type.Meta.fontWeight), color = if (i == at) Tone.Ink else Tone.Muted) }
                }
            }
        }
    }
}

/** How names are written, shown on a title of the reader’s: one picture in two halves, of which the chosen one is lit. */
@Composable
private fun Tongues(title: Title?, english: Boolean, modifier: Modifier) {
    val model = LocalModel.current
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (first in listOf(true, false)) {
            val on = english == first
            val lit = animateFloatAsState(if (on) 1f else 0f, tween(420, easing = Motion.InOut), label = "lit")
            Box(
                Modifier.weight(1f).heightIn(min = 132.dp).pressable(role = Role.RadioButton) { model.change { it.copy(english = first) } }.semantics(mergeDescendants = true) { selected = on }.frame(Shapes.Card) { lit.value }.padding(2.5.dp).clip(Shapes.Inset),
                Alignment.BottomStart,
            ) {
                Picture(title?.banner ?: title?.cover, title?.color ?: 0, Modifier.matchParentSize().lit { lit.value }, Cut.Large, at = BiasAlignment(if (first) -0.55f else 0.55f, -0.4f))
                Spacer(Modifier.matchParentSize().drawWithCache { val shade = Brush.verticalGradient(0.1f to Color(0x330D0A12), 0.85f to Color(0xE60D0A12)); onDrawBehind { drawRect(shade) } })
                Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp), Arrangement.spacedBy(2.dp)) {
                    Label((if (first) title?.english else title?.romaji) ?: if (first) "Demon Slayer" else "Kimetsu no Yaiba", style = Type.Lead.copy(fontSize = 16.sp), color = Color.White, lines = 2)
                    Label(if (first) "English" else "Romaji", style = Type.Meta, color = Color(0xFFE9E2F0))
                }
            }
        }
    }
}

/** One thing to set: what it is, and its control at the end. */
@Composable
internal fun Setting(name: String, note: String?, modifier: Modifier = Modifier, first: Boolean = false, control: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().drawBehind { if (!first) drawLine(Tone.Hair, Offset(24.dp.toPx(), 0f), Offset(size.width - 24.dp.toPx(), 0f), 1.dp.toPx()) }.heightIn(min = if (note == null) 58.dp else 70.dp).padding(start = 24.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Label(name, style = Type.Head, lines = 2)
            if (note != null) Label(note, style = Type.Meta, color = Tone.Muted, lines = 3)
        }
        control()
    }
}

@Composable
internal fun Check(on: Boolean) {
    val at = animateFloatAsState(if (on) 1f else 0f, tween(200, easing = Motion.Out), label = "check")
    Box(Modifier.size(26.dp).notch({ at.value }), Alignment.Center) { Glyph(Line.Check, Modifier.graphicsLayer { alpha = at.value }, 15.dp, 2.4f) { Tone.OnSyrup } }
}

/** Brings over what the reader has kept elsewhere: from a file that AniList or MyAnimeList hands out, or from the link of an AniList profile. */
@Composable
private fun Import(modifier: Modifier) {
    val model = LocalModel.current
    val now = model.bringing
    val link = rememberTextFieldState()
    val focus = LocalFocusManager.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::choose) }
    Column(modifier.fillMaxWidth().card().padding(14.dp)) {
        AnimatedContent(now.file, transitionSpec = { (fadeIn(tween(280, 90)) + scaleIn(tween(360, 60, Motion.Out), 0.96f)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) { _, _ -> tween(360, easing = Motion.Out) } }, label = "file") { file ->
            if (file == null) Tray { pick.launch(arrayOf("*/*")) } else Chosen(file, now.share)
        }
        AnimatedContent(now.said, transitionSpec = { fadeIn(tween(240, 80)) togetherWith fadeOut(tween(100)) }, label = "said") { said ->
            if (said != null) Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Glyph(if (now.failed) Line.Close else Line.Check, size = 18.dp, weight = 2.4f) { if (now.failed) Tone.Muted else Tone.SyrupLine }
                Label(said, Modifier.weight(1f), Type.Label, lines = 3)
            }
        }
        AnimatedVisibility(now.file == null, enter = expandVertically(tween(320, easing = Motion.Out)) + fadeIn(tween(240)), exit = shrinkVertically(tween(280)) + fadeOut(tween(140))) {
            Column {
                Row(Modifier.padding(top = 6.dp).fillMaxWidth().pressable(role = Role.Button) { model.browse("https://anilist.co/settings/account") }.heightIn(min = 52.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Label("Get your file from AniList", Modifier.weight(1f), Type.Head, Tone.SyrupText, lines = 2)
                    Glyph(Line.Open, size = 18.dp, weight = 2f) { Tone.SyrupLine }
                }
                Label("Sign in and tap GDPR Data Download.", Modifier.padding(horizontal = 6.dp), Type.Meta, Tone.Muted, lines = 3)
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(Tone.Hair))
                    Label("or", style = Type.Meta, color = Tone.Muted)
                    Box(Modifier.weight(1f).height(1.dp).background(Tone.Hair))
                }
                fun go() { if (link.text.isNotBlank() && now.share == null) { focus.clearFocus(); model.bringFrom(link.text.toString()) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(link, "anilist.co/user/you", Modifier.weight(1f), Line.Link, web = true, color = Tone.Groove) { go() }
                    AnimatedVisibility(link.text.isNotBlank(), enter = expandHorizontally(tween(320, easing = Motion.Out)) + fadeIn(tween(240)) + scaleIn(tween(320, easing = Motion.Out), 0.6f), exit = shrinkHorizontally(tween(240)) + fadeOut(tween(140)) + scaleOut(tween(240), 0.6f)) {
                        Box(Modifier.padding(start = 8.dp).size(50.dp).pressable(enabled = now.share == null) { go() }.semantics { contentDescription = "Import from this profile" }.background(Tone.Syrup, Shapes.Pill), Alignment.Center) {
                            Glyph(if (now.share == null) Line.Next else Line.Clock, size = 20.dp, weight = 2.4f) { Tone.OnSyrup }
                        }
                    }
                }
            }
        }
    }
}

/** Where a file goes in. Its edge is dashed like the outline of something missing. */
@Composable
private fun Tray(onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().pressable(role = Role.Button, onClick = onOpen).drawWithCache {
            val line = 1.6f.dp.toPx()
            val dash = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx())))
            val round = CornerRadius(20.dp.toPx())
            onDrawBehind {
                drawRoundRect(Tone.Groove, cornerRadius = round)
                drawRoundRect(Tone.Faint, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), round, style = dash)
            }
        }.padding(horizontal = 18.dp, vertical = 22.dp).semantics(mergeDescendants = true) { },
        Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
    ) {
        Sheet("", Modifier.padding(bottom = 9.dp))
        Label("Choose a file", style = Type.Lead)
        Label("gdpr_data.json from AniList, a MyAnimeList export, or a copy saved here", style = Type.Meta, color = Tone.Muted, align = TextAlign.Center, lines = 3)
    }
}

/** The file that was chosen and what is in it. While it is taken over, colour runs along its row. */
@Composable
private fun Chosen(file: Bringing.File, share: Float?) {
    val model = LocalModel.current
    val done = animateFloatAsState(share ?: 0f, Motion.soft(), label = "share")
    val anime = remember(file) { file.kept.count { it.kind == Kind.Anime } }
    val manga = file.kept.size - anime
    Column {
        Row(
            Modifier.fillMaxWidth().clip(Shapes.Photo).drawBehind {
                drawRect(Tone.Groove)
                if (share != null) {
                    drawRect(Tone.sweep(0f, size.width), size = Size(size.width * done.value, size.height), alpha = 0.22f)
                    drawRect(Tone.sweep(0f, size.width), Offset(0f, size.height - 3.dp.toPx()), Size(size.width * done.value, 3.dp.toPx()))
                }
            }.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Sheet(file.name.removeSuffix(".gz").substringAfterLast('.', "").take(4).uppercase())
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(2.dp)) {
                Label(file.name, style = Type.Head, lines = 2)
                Label(listOfNotNull("$anime anime".takeIf { anime > 0 || manga == 0 }, "$manga manga".takeIf { manga > 0 }, weight(file.size)).joinToString("  "), style = Type.Meta, color = Tone.Muted, lines = 2)
            }
            if (share == null) Box(Modifier.size(48.dp).pressable(role = Role.Button) { model.putAway() }.semantics { contentDescription = "Put the file away" }, Alignment.Center) { Glyph(Line.Close, size = 18.dp) { Tone.Muted } }
            else Label("${(share * 100).roundToInt()}%", Modifier.padding(end = 12.dp), Type.Head)
        }
        Button(
            when { share != null -> "Importing"; file.kept.isEmpty() -> "There is nothing on this list"; file.kept.size == 1 -> "Import 1 title"; else -> "Import ${file.kept.size} titles" },
            Modifier.padding(top = 10.dp).fillMaxWidth(), enabled = share == null && file.kept.isNotEmpty(),
        ) { model.bringFile() }
    }
}

private fun weight(bytes: Long) = when {
    bytes <= 0 -> null
    bytes < 1_000_000 -> "${(bytes / 1000).coerceAtLeast(1)} KB"
    else -> "%.1f MB".format(java.util.Locale.US, bytes / 1_000_000f)
}

/** A sheet of paper with a folded corner. Without a [sort] an arrow points out of it, as nothing is on it yet. */
@Composable
private fun Sheet(sort: String, modifier: Modifier = Modifier) {
    Box(
        modifier.size(42.dp, 52.dp).drawWithCache {
            val fold = 13.dp.toPx()
            val r = 7.dp.toPx()
            val w = size.width
            val h = size.height
            val page = Path().apply {
                moveTo(r, 0f); lineTo(w - fold, 0f); lineTo(w, fold); lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
            }
            val corner = Path().apply { moveTo(w - fold, 0f); lineTo(w, fold); lineTo(w - fold + 4.dp.toPx(), fold); quadraticTo(w - fold, fold, w - fold, fold - 4.dp.toPx()); close() }
            onDrawBehind {
                drawPath(page, Tone.sweep(0f, w))
                drawPath(corner, Color.White, alpha = 0.55f)
            }
        }.clearAndSetSemantics { },
        Alignment.Center,
    ) {
        if (sort.isEmpty()) Glyph(Line.Import, Modifier.padding(top = 8.dp), size = 22.dp, weight = 2.2f) { Tone.OnSweep }
        else Snug(1f) { Label(sort, Modifier.padding(top = 10.dp), Type.Tiny.copy(fontWeight = Type.Head.fontWeight), Tone.OnSweep) }
    }
}
