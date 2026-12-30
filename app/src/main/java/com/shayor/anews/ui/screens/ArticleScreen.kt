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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.first

private sealed interface Loading {
    data object Busy : Loading
    data class Done(val body: Body) : Loading
    data object Failed : Loading
}

/** One story: its picture and headline at once, then the text, the titles it is about, and what to read next. */
@Composable
fun ArticleScreen(story: Story, entry: Entry) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val follows = LocalFollows.current
    val list = rememberLazyListState()
    var attempt by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<Loading>(Loading.Busy) }
    LaunchedEffect(attempt) {
        found = Loading.Busy
        val body = model.repository.body(story)
        // Text put in while the page is still opening would disturb the movement.
        snapshotFlow { entry.settled }.first { it }
        found = if (body == null) Loading.Failed else Loading.Done(body)
        model.read(story)
    }
    val body = (found as? Loading.Done)?.body
    val cluster = remember(edition?.made) { edition?.cluster(story.id) }
    val others = remember(cluster) { cluster?.stories?.filter { it.source != story.source }?.distinctBy { it.source }.orEmpty() }
    val about = remember(cluster, follows) { cluster?.about.orEmpty().mapNotNull { follows[it]?.title } }
    // Decided once, so the end of the page doesn't change while it is being read.
    val more = remember(entry.settled) { if (!entry.settled) emptyList() else edition?.clusters?.filter { it.lead.topic == story.topic && it.key != cluster?.key }?.take(4).orEmpty() }
    val image = story.image ?: body?.image
    val source = Sources.find(story.source)?.name ?: "the source"
    val size = (if (prefs.serif) 19f else 17f) * prefs.textScale
    val text = remember(prefs.serif, prefs.textScale) { TextStyle(fontFamily = if (prefs.serif) Serif else Sans, fontSize = size.sp, fontWeight = FontWeight(400), lineHeight = (size * 1.58f).sp, lineBreak = LineBreak.Paragraph) }
    var letters by remember { mutableStateOf(false) }
    val away = animateFloatAsState(if (readingOn(list) { letters = false } && !letters) 1f else 0f, Motion.soft(), label = "away")

    Box(Modifier.fillMaxSize()) {
        Backdrop()
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = barSpace() + 76.dp)) {
                item("head", "head") { Head(story, image, body, list) }
                when (val state = found) {
                    Loading.Busy -> item("bones") {
                        val beat = rememberBeat()
                        Column(Modifier.padding(horizontal = 22.dp, vertical = 14.dp).shimmer(beat), Arrangement.spacedBy(13.dp)) { listOf(1f, 0.95f, 0.98f, 0.6f, 1f, 0.92f, 0.7f).forEach { Bone(it, 14.dp) } }
                    }
                    Loading.Failed -> item("failed") { Empty(Line.Cloud, "The text couldn’t be loaded", "Check your connection, or read it on the publisher’s site.") { Button("Try again", strong = false) { attempt++ } } }
                    is Loading.Done -> if (state.body.blocks.isEmpty()) item("none") {
                        Notes(if (state.body.locked) "This story is for subscribers" else "Best read on the publisher’s site", "$source doesn’t make the full text available to other apps.")
                    } else itemsIndexed(state.body.blocks, { i, _ -> "b$i" }, { _, it -> it.kind }) { i, block -> Paragraph(block, text, i == 0) }
                }
                item("source") { Button("Read at $source", Modifier.padding(horizontal = 22.dp).padding(top = 22.dp).fillMaxWidth(), Line.Open) { model.browse(story.url) } }
                if (about.isNotEmpty()) item("about") {
                    Column(Modifier.padding(top = 18.dp)) {
                        Heading(if (about.size == 1) "The title it’s about" else "The titles it’s about")
                        Rail(about)
                    }
                }
                if (others.isNotEmpty()) {
                    item("others") { Heading("How others tell it", Modifier.padding(top = 18.dp)) }
                    items(others, { "o${it.id}" }) { StoryRow(it, listOf(it.source), Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                }
                if (more.isNotEmpty()) {
                    item("more") { Heading("Keep reading", Modifier.padding(top = 18.dp)) }
                    items(more, { it.key }, { "row" }) { StoryRow(it, Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                }
            }
        }
        TopFade(statusBar() + 10.dp)
        IconButton(Line.Back, "Back", Modifier.padding(start = 14.dp, top = statusBar() + 8.dp).graphicsLayer { translationY = -away.value * 130.dp.toPx() }.shadow(8.dp, Shapes.Control), Tone.Card) { model.navigator.back() }
        Tools(story, prefs, list, letters, { letters = it }, Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = away.value * 150.dp.toPx() })
    }
}

@Composable
private fun Head(story: Story, image: String?, body: Body?, list: LazyListState) {
    Column {
        if (image != null) Box(Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(1.16f).drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0.5f to Tone.Ground.copy(alpha = 0f), 1f to Tone.Ground)) }) {
            val model = LocalModel.current
            Picture(image, 0, Modifier.fillMaxSize().pressableFlat("enlarge") { model.looking = Look(image) }.graphicsLayer { translationY = (if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f) * 0.45f }, Cut.Large, about = "Picture of the story")
        } else Spacer(Modifier.height(statusBar() + 66.dp))
        Column(Modifier.padding(horizontal = 22.dp).padding(top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(14.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                SourceMark(story.source, size = 34.dp)
                Column(Modifier.weight(1f)) {
                    Label(Sources.find(story.source)?.name.orEmpty(), style = Type.Label)
                    val length = body?.takeIf { it.blocks.isNotEmpty() }?.let { "  ·  ${it.minutes} min read" }.orEmpty()
                    Ticking(text = remember(length) { { now -> ago(story.time, now).let { if (it == "now") "Just now" else if (it.last() in "mhd") "$it ago" else it } + length } })
                }
                SyrupChip(story.topic.label)
            }
            Label(story.title, Modifier.semantics { heading() }, if (story.title.length > 100) Type.Hero else Type.Title, lines = 12)
            // Many feeds send the opening of the text as the summary. Once the text is there, it isn't said twice.
            if (story.summary.isNotEmpty() && body?.opensWith(story.summary) != true) Label(story.summary, style = Type.Large.copy(fontWeight = FontWeight(400), lineHeight = 26.sp), color = Tone.Muted, lines = 12)
            if (story.author != null) Label("By ${story.author}", style = Type.Meta, color = Tone.Faint, lines = 2)
        }
    }
}

@Composable
private fun Paragraph(block: Block, text: TextStyle, first: Boolean) {
    val base = Modifier.fillMaxWidth().padding(horizontal = 22.dp)
    when (block.kind) {
        Block.Kind.Text -> Words(block, base.padding(vertical = 9.dp), if (first) text.copy(fontWeight = FontWeight(500)) else text)
        Block.Kind.Heading -> Label(block.text, base.padding(top = 22.dp, bottom = 4.dp).semantics { heading() }, Type.Lead, lines = 5)
        Block.Kind.Point -> Row(base.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 11.dp).size(6.dp).background(Tone.SyrupLine, Shapes.Pill))
            Words(block, Modifier, text)
        }
        Block.Kind.Quote -> Words(block, base.padding(vertical = 14.dp, horizontal = 14.dp), Type.Lead.copy(lineHeight = 30.sp), Tone.Muted)
        Block.Kind.Picture -> Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            // Shown whole: key visuals are often upright, and cropping them would cut off what the story is about.
            val model = LocalModel.current
            Picture(
                block.image, 0, Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 560.dp).clip(Shapes.Row).pressableFlat("enlarge") { block.image?.let { model.looking = Look(it, block.text, block.about) } },
                Cut.Large, androidx.compose.ui.layout.ContentScale.Fit, about = block.about ?: block.text.ifEmpty { "Picture from the story" },
            )
            if (block.text.isNotEmpty()) Label(block.text, Modifier.padding(horizontal = 8.dp), Type.Meta, Tone.Muted, lines = 4)
        }
    }
}

/** Text with what the publisher has set apart in it: strong and slanted words, and links, which open over the app. */
@Composable
private fun Words(block: Block, modifier: Modifier, style: TextStyle, color: Color = Tone.Ink) {
    if (block.marks.isEmpty()) return Label(block.text, modifier, style, color, lines = Int.MAX_VALUE)
    val model = LocalModel.current
    val link = Tone.SyrupText
    val text = remember(block, link) {
        buildAnnotatedString {
            append(block.text)
            for (mark in block.marks) when (mark.kind) {
                Mark.Kind.Strong -> addStyle(SpanStyle(fontWeight = FontWeight(700)), mark.from, mark.to)
                Mark.Kind.Slanted -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), mark.from, mark.to)
                Mark.Kind.Link -> mark.url?.let { url ->
                    addLink(LinkAnnotation.Clickable(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))) { model.browse(url) }, mark.from, mark.to)
                }
            }
        }
    }
    BasicText(text, modifier, style, color = { color })
}

@Composable
private fun Notes(title: String, note: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().card().padding(20.dp), Arrangement.spacedBy(6.dp)) {
        Label(title, style = Type.Large, lines = 2)
        Label(note, color = Tone.Muted, lines = 5)
        if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
    }
}

/** Whether the reader is moving down the page, when the controls are only in the way. */
@Composable
private fun readingOn(list: LazyListState, onDown: () -> Unit): Boolean {
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        var index = 0
        var offset = 0
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (i, o) ->
            val on = i > index || i == index && o > offset + 6
            if (on || i < index || o < offset - 6) {
                down = on && list.canScrollForward && list.isScrollInProgress
                if (on) onDown()
                index = i
                offset = o
            }
        }
    }
    return down
}

/** Actions within reach of the thumb. They step aside while reading on and come back on scrolling up. */
@Composable
private fun Tools(story: Story, prefs: Prefs, list: LazyListState, letters: Boolean, onLetters: (Boolean) -> Unit, modifier: Modifier) {
    val model = LocalModel.current
    val far = remember { derivedStateOf { list.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) / (totalItemsCount - 1).coerceAtLeast(1).toFloat() } } }
    val line = animateFloatAsState(far.value, tween(420, easing = Motion.Out), label = "read")
    Column(modifier.navigationBarsPadding().padding(bottom = 10.dp).floating(Shapes.Bar), horizontalAlignment = Alignment.CenterHorizontally) {
        Unfold(letters) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp).width(250.dp), Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(Line.Minus, "Smaller text", color = Tone.Well) { model.change { it.copy(textScale = (it.textScale - 0.1f).coerceAtLeast(0.8f)) } }
                    Label("${(prefs.textScale * 100 + 0.5f).toInt()}%", Modifier.weight(1f), Type.Large, align = TextAlign.Center)
                    IconButton(Line.Plus, "Larger text", color = Tone.Well) { model.change { it.copy(textScale = (it.textScale + 0.1f).coerceAtMost(1.6f)) } }
                }
                Segments(listOf("Sans", "Serif"), if (prefs.serif) 1 else 0, Modifier.fillMaxWidth().background(Tone.Hair, Shapes.Slip)) { choice -> model.change { it.copy(serif = choice == 1) } }
            }
        }
        // The bar is a glass that fills as the reader gets on.
        Row(Modifier.soda(Shapes.Bar, { Tone.Card }, { SolidColor(Tone.Fill) }, { line.value * 12f }) { line.value }.padding(6.dp)) {
            Tool(Line.Letters, "Text size and font") { onLetters(!letters) }
            SaveButton(story, Modifier.size(60.dp, 52.dp), 23.dp) { Tone.Ink }
            Tool(Line.Share, "Share") { model.share(story.title, story.url) }
            Tool(Line.Open, "Open on the web") { model.browse(story.url) }
        }
    }
}

@Composable
private fun Tool(icon: String, description: String, onClick: () -> Unit) =
    Box(Modifier.pressable(onClick = onClick).semantics { contentDescription = description }.size(60.dp, 52.dp), Alignment.Center) { Glyph(icon, size = 23.dp) }
