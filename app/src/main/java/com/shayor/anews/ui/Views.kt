package com.shayor.anews.ui

import com.shayor.anews.ui.kit.print
import androidx.compose.ui.unit.em
import com.shayor.anews.ui.kit.captionOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.shayor.anews.data.Cluster
import com.shayor.anews.data.HOUR
import com.shayor.anews.data.MINUTE
import com.shayor.anews.data.Sources
import com.shayor.anews.data.Story
import com.shayor.anews.data.Title
import com.shayor.anews.ui.kit.BellGlyph
import com.shayor.anews.ui.kit.Bone
import com.shayor.anews.ui.kit.Glyph
import com.shayor.anews.ui.kit.IconButton
import com.shayor.anews.ui.kit.Label
import com.shayor.anews.ui.kit.Line
import com.shayor.anews.ui.kit.SaveGlyph
import com.shayor.anews.ui.kit.Shapes
import com.shayor.anews.ui.kit.Tone
import com.shayor.anews.ui.kit.Type
import com.shayor.anews.ui.kit.card
import com.shayor.anews.ui.kit.pressable
import com.shayor.anews.ui.kit.shimmer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import com.shayor.anews.ui.kit.slant
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The time, for everything on screen that depends on it. It moves on twice a minute. */
object Clock {
    var now by mutableLongStateOf(System.currentTimeMillis())
    private val hours = derivedStateOf { now / HOUR }
    /** The hour, for what is only sorted or counted by the time. Watching it does not mean being composed again twice a minute. */
    val hour: Long get() = hours.value
    /** The time without watching it. */
    val glance: Long get() = Snapshot.withoutReadObservation { now }
}

/** Something worked out from the time, for a composable that is to be composed again only when the outcome changes. */
@Composable
fun <T> timed(vararg keys: Any?, work: (Long) -> T): T = remember(*keys) { derivedStateOf { work(Clock.now) } }.value

/** Where an element is, looked up only when it is tapped, so scrolling does no extra work. */
class Place {
    private var at: LayoutCoordinates? = null
    /** The full bounds, also of parts that are scrolled out of view. */
    val bounds: Rect? get() = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
    val modifier: Modifier = Modifier.onPlaced { at = it }
}

@Composable
fun rememberPlace() = remember { Place() }

@Composable
fun statusBar(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

/** Room at the end of a page for the dock and the system bar. */
@Composable
fun dockSpace(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 102.dp

@Composable
fun barSpace(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp

fun ago(time: Long, now: Long): String {
    val minutes = (now - time) / MINUTE
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 24 * 60 -> "${minutes / 60}h"
        minutes < 7 * 24 * 60 -> "${minutes / (24 * 60)}d"
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.US).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
    }
}

private val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
fun hourOf(time: Long): String = clock.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

fun dayName(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE d MMMM" else "d MMMM yyyy", Locale.US).format(day)
}

/** How long until [time], in its largest part. */
fun until(time: Long, now: Long): String {
    val left = time - now
    return when {
        left <= 0 -> "Out now"
        left < HOUR -> "in ${left / MINUTE + 1} min"
        left < 24 * HOUR -> "in ${left / HOUR} h"
        else -> "in ${left / (24 * HOUR)} d"
    }
}

/** The sizes pictures are loaded in. There are only a few, so screens can share what is in memory. */
enum class Cut(internal val tail: String, internal val width: Int, internal val height: Int) { Small("s", 220, 300), Medium("m", 360, 520), Large("l", 1080, 860) }

/** Whether the reader saves mobile data. Provided once, so that not every picture has to watch the settings. */
val LocalSaver = compositionLocalOf { false }

/** Where a picture is cut when it is too tall: key art has its faces in the upper part. */
private val Faces = androidx.compose.ui.BiasAlignment(0f, -0.6f)

/** A picture from the web, on a ground of [tint] while it loads. If a smaller cut is in memory, that shows at once. */
@Composable
fun Picture(url: String?, tint: Int, modifier: Modifier = Modifier, cut: Cut = Cut.Small, scale: ContentScale = ContentScale.Crop, at: androidx.compose.ui.Alignment = Faces, /** What is on it, where that is more than decoration. */ about: String? = null) {
    val base = modifier.drawBehind { drawRect(if (tint == 0) Tone.Well else lerp(Tone.Well, Color(tint), 0.34f)) }
    if (url == null) {
        Box(base)
        return
    }
    val model = LocalModel.current
    val saver = LocalSaver.current
    val context = LocalContext.current
    val request = remember(url, cut, saver) {
        val memory = SingletonImageLoader.get(context).memoryCache
        val ready = Cut.entries.filter { it < cut }.map { "$url#${it.tail}" }.lastOrNull { memory?.get(MemoryCache.Key(it)) != null }
        ImageRequest.Builder(context).data(url).memoryCacheKey("$url#${cut.tail}").placeholderMemoryCacheKey(ready).size(cut.width, cut.height)
            .networkCachePolicy(if (model.mayLoadPictures(saver)) CachePolicy.ENABLED else CachePolicy.DISABLED).crossfade(220).build()
    }
    AsyncImage(request, about, base, alignment = at, contentScale = scale)
}

/** Outlets are told apart by initials in their own colour. */
@Composable
fun SourceMark(id: String, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val source = Sources.find(id)
    val mark = source?.mark ?: "?"
    Box(modifier.size(size).background(Color(source?.color ?: 0xFF7D7289), Shapes.Pill).clearAndSetSemantics { }, Alignment.Center) {
        val scale = when (mark.length) { 1 -> 0.56f; 2 -> 0.43f; else -> 0.33f }
        Label(mark, style = Type.Tiny.copy(fontSize = (size.value * scale).sp, letterSpacing = 0.sp), color = Color.White)
    }
}

/** Watches the clock, but is composed again only when its own words change. */
@Composable
fun Ticking(modifier: Modifier = Modifier, color: Color = Tone.Muted, text: (Long) -> String) {
    val words by remember(text) { derivedStateOf { text(Clock.now) } }
    Label(words, modifier, Type.Meta, color)
}

@Composable
fun Meta(story: Story, sources: List<String>, modifier: Modifier = Modifier, color: Color = Tone.Muted, name: Color = Tone.SyrupText) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        (listOf(story.source) + sources.filter { it != story.source }).take(3).forEachIndexed { i, id -> SourceMark(id, Modifier.padding(start = if (i > 0) 3.dp else 0.dp)) }
        Label(if (sources.size > 1) "${sources.size} outlets" else Sources.find(story.source)?.name.orEmpty(), Modifier.weight(1f, fill = false).padding(start = 8.dp), Type.Meta, name)
        Ticking(Modifier.padding(start = 8.dp), color, remember(story.time) { { ago(story.time, it) } })
    }
}

@Composable
fun SaveButton(story: Story, modifier: Modifier = Modifier, size: Dp = 20.dp, color: () -> Color = { Tone.Muted }) {
    val model = LocalModel.current
    val haptic = LocalHapticFeedback.current
    val saved = model.isSaved(story)
    Box(
        modifier.size(44.dp).pressable(role = Role.Checkbox) {
            haptic.performHapticFeedback(if (saved) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            model.toggleSaved(story)
        }.semantics { contentDescription = "Save for later"; toggleableState = ToggleableState(saved) },
        Alignment.Center,
    ) { SaveGlyph(saved, size = size, color = color) }
}

/** The usual row: a picture, then outlet and headline. Rows lie open on the page, with a hairline between them. */
@Composable
fun StoryRow(cluster: Cluster, modifier: Modifier = Modifier) = StoryRow(cluster.lead, cluster.sources, modifier)

@Composable
fun StoryRow(story: Story, sources: List<String>, modifier: Modifier = Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val picture = story.image != null
    Row(
        modifier.fillMaxWidth().then(place.modifier).pressable("read") { model.open(story, place.bounds) }
            .drawBehind { drawLine(Tone.Hair, Offset((if (picture) 124.dp else 6.dp).toPx(), size.height), Offset(size.width - 6.dp.toPx(), size.height), 1.dp.toPx()) }.padding(start = 6.dp, top = 4.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        if (picture) Picture(story.image, 0, Modifier.padding(top = 4.dp).size(104.dp, 96.dp).clip(Shapes.Thumb), Cut.Medium)
        Column(Modifier.weight(1f).heightIn(min = if (picture) 104.dp else 60.dp)) {
            Label(story.title, Modifier.padding(end = 6.dp, top = 4.dp), Type.Head, if (model.isRead(story)) Tone.Faint else Tone.Ink, lines = 3)
            Spacer(Modifier.weight(1f, fill = false))
            Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Meta(story, sources, Modifier.weight(1f))
                SaveButton(story)
            }
        }
    }
}

/** A cover with the name below it. A followed title carries a small bell. */
@Composable
fun Poster(title: Title, modifier: Modifier = Modifier, note: String? = null) {
    val model = LocalModel.current
    val place = rememberPlace()
    val followed = LocalFollows.current[title.id] != null
    Column(modifier.pressable("open") { model.open(title, place.bounds) }, Arrangement.spacedBy(4.dp)) {
        Box(place.modifier.fillMaxWidth().aspectRatio(0.7f)) {
            Picture(title.cover, title.color, Modifier.matchParentSize().print(), Cut.Medium)
            if (title.score > 0) Badge("${title.score}%", Modifier.align(Alignment.BottomStart).padding(8.dp))
            if (followed) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(28.dp).background(Tone.Syrup, Shapes.Tag), Alignment.Center) { BellGlyph(true, size = 15.dp) { Tone.OnSyrup } }
        }
        Label(title.name, Modifier.padding(start = 2.dp, top = 4.dp), Type.Head.copy(fontSize = 14.sp), lines = 2)
        Label(note ?: listOfNotNull(title.formatLabel, title.year.takeIf { it > 0 }?.toString()).joinToString(" · "), Modifier.padding(start = 2.dp), Type.Meta, Tone.Muted)
    }
}

/** Words on a picture, on a ground dark enough for any cover. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier, color: Color = Color(0xD90D0A12), ink: Color = Color.White, sweep: Boolean = false) =
    Box(modifier.then(if (sweep) Modifier.background(Tone.sweep(), Shapes.Tag) else Modifier.background(color, Shapes.Tag)).padding(horizontal = 9.dp, vertical = 3.dp)) { Label(text, style = Type.Tiny, color = ink) }

/** A heading on the stroke of a marker, with its Japanese reading in small letters above it, as over the words of a manga. */
@Composable
fun Named(text: String, style: TextStyle, modifier: Modifier = Modifier, stroke: Boolean = true) {
    val kana = captionOf(text)?.takeIf { LocalDensity.current.fontScale <= 1.2f }
    Column(modifier.padding(bottom = if (stroke) 4.dp else 0.dp)) {
        if (kana != null) Label(kana, Modifier.clearAndSetSemantics { }, Type.Kana.copy(fontSize = 10.5f.sp, letterSpacing = 0.16f.em), Tone.SyrupText)
        Label(text, Modifier.then(if (stroke) Modifier.drawBehind {
            val tall = 5.dp.toPx()
            drawRoundRect(Tone.Marker, Offset(0f, size.height - tall * 0.5f), Size(size.width, tall), CornerRadius(tall / 2))
        } else Modifier).semantics { heading() }, style)
    }
}

/** The heading of a part of a page, with a way to see all of it. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 7.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Named(text, Type.Section, Modifier.weight(1f))
        if (action != null) Row(Modifier.pressable(onClick = onAction).heightIn(min = 44.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            Label(action, style = Type.Label, color = Tone.Muted)
            Glyph(Line.Next, size = 14.dp, weight = 2f) { Tone.Muted }
        }
    }
}

/** A row of covers to push along. */
@Composable
fun Rail(titles: List<Title>?, modifier: Modifier = Modifier, width: Dp = 124.dp, note: (Title) -> String? = { null }) {
    if (titles == null) {
        val beat = rememberBeat()
        Row(modifier.padding(start = 16.dp), Arrangement.spacedBy(12.dp)) { repeat(4) { PosterBones(Modifier.width(width), beat) } }
        return
    }
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(titles, { it.id }, { "poster" }) { Poster(it, Modifier.width(width), note(it)) }
    }
}

/** One beat for all placeholders of a screen, so the light passes over them together. */
@Composable
fun rememberBeat(): () -> Float {
    val beat = rememberInfiniteTransition(label = "beat").animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Restart), label = "beat")
    return { beat.value }
}

@Composable
fun PosterBones(modifier: Modifier, beat: () -> Float) {
    Column(modifier.clearAndSetSemantics { }.shimmer(beat), Arrangement.spacedBy(9.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).background(Tone.Well, Shapes.Poster))
        Bone(0.9f, 12.dp)
        Bone(0.5f, 10.dp)
    }
}

/** The shape of an episode in the schedule while it loads: the time, and the card with its cover. */
@Composable
fun SlotBones(modifier: Modifier = Modifier, beat: () -> Float) {
    Row(modifier.fillMaxWidth().clearAndSetSemantics { }.shimmer(beat), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(66.dp)) { Bone(0.68f, 11.dp) }
        Row(Modifier.weight(1f).background(Tone.Card, Shapes.Row).padding(10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
            Box(Modifier.size(48.dp, 66.dp).background(Tone.Well, Shapes.Thumb))
            Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) { Bone(0.86f, 13.dp); Bone(0.42f, 10.dp) }
            Box(Modifier.size(42.dp).background(Tone.Well, Shapes.Pill))
        }
    }
}

/** The head of a page that lies over the tabs. */
@Composable
fun PageBar(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val model = LocalModel.current
    Row(modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = statusBar() + 8.dp, bottom = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        IconButton(Line.Back, "Back") { model.navigator.back() }
        Named(title, Type.Section, Modifier.weight(1f), stroke = false)
        trailing()
    }
}
