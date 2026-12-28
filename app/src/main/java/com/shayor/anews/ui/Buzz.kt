package com.shayor.anews.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shayor.anews.data.Cluster
import com.shayor.anews.ui.kit.*

/** Deep enough for white words. */
private val Deep = Color(0xFF120D18)

/** The stories as rows of a wall: one across, then three pairs, and again. */
fun wall(stories: List<Cluster>): List<List<Cluster>> = buildList {
    var i = 0
    while (i < stories.size) {
        val n = if (size % 4 == 0) 1 else 2
        add(stories.subList(i, (i + n).coerceAtMost(stories.size)))
        i += n
    }
}

/** One row of the [wall]. The pairs lean one way and then the other. */
@Composable
fun WallRow(row: List<Cluster>, index: Int, modifier: Modifier = Modifier) {
    if (row.size == 1) return BuzzCard(row[0], modifier.fillMaxWidth().aspectRatio(if (index % 4 == 0) 1.12f else 1.6f), large = true)
    Row(modifier.fillMaxWidth().height(236.dp), Arrangement.spacedBy(10.dp)) {
        val lean = when (index % 4) { 1 -> 1.16f; 2 -> 0.86f; else -> 1f }
        BuzzCard(row[0], Modifier.weight(lean).fillMaxHeight())
        BuzzCard(row[1], Modifier.weight(1f).fillMaxHeight())
    }
}

/** Stories side by side, for the pages that are about something else. */
@Composable
fun BuzzRail(stories: List<Cluster>, modifier: Modifier = Modifier) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(stories, { it.key }, { "buzz" }) { BuzzCard(it, Modifier.size(196.dp, 236.dp)) }
    }
}

/** What happened, as a scene from a visual novel: the picture, and the words in a box below. */
@Composable
fun BuzzCard(cluster: Cluster, modifier: Modifier = Modifier, large: Boolean = false) {
    val model = LocalModel.current
    val place = rememberPlace()
    val story = cluster.lead
    val soda = Deep
    Box(modifier.then(place.modifier).pressable("read") { model.open(story, place.bounds) }.clip(if (large) Shapes.Hero else Shapes.Photo).background(lerp(soda, Color.White, 0.3f))) {
        if (story.image != null) Picture(story.image, 0, Modifier.fillMaxSize(), if (large) Cut.Large else Cut.Medium)
        Box(Modifier.align(Alignment.TopStart).padding(if (large) 14.dp else 10.dp).background(Tone.sweep(), Shapes.Tag).padding(horizontal = 10.dp, vertical = 4.dp).clearAndSetSemantics { }) {
            Label(captionOf(story.topic.label).orEmpty(), style = Type.Kana, color = Tone.OnSweep)
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(7.dp).fillMaxWidth().drawBehind {
                val line = 2.5f.dp.toPx()
                val r = 15.dp.toPx()
                drawRoundRect(Tone.Cream, cornerRadius = CornerRadius(r))
                drawRoundRect(soda, Offset(line, line), Size(size.width - 2 * line, size.height - 2 * line), CornerRadius(r - line))
            }.padding(start = if (large) 16.dp else 13.dp, end = if (large) 8.dp else 11.dp, top = if (large) 14.dp else 11.dp, bottom = if (large) 4.dp else 11.dp),
            Arrangement.spacedBy(if (large) 0.dp else 7.dp),
        ) {
            val read = if (model.isRead(story)) 0.66f else 1f
            Label(story.title, Modifier.padding(end = if (large) 10.dp else 0.dp), if (large) Type.Hero.copy(fontSize = 21.sp) else Type.Head.copy(fontSize = 14.sp, lineHeight = 18.sp), Color.White.copy(alpha = read), lines = if (large) 3 else 4)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Meta(story, cluster.sources, Modifier.weight(1f), Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.9f))
                if (large) SaveButton(story) { Color.White }
            }
        }
    }
}

/** The wall while it loads. */
@Composable
fun WallBones(index: Int, modifier: Modifier, beat: () -> Float) {
    if (index % 4 == 0) CardBones(modifier.fillMaxWidth().aspectRatio(1.12f), true, beat)
    else Row(modifier.fillMaxWidth().height(236.dp), Arrangement.spacedBy(10.dp)) {
        CardBones(Modifier.weight(if (index % 4 == 1) 1.16f else 0.86f).fillMaxHeight(), false, beat)
        CardBones(Modifier.weight(1f).fillMaxHeight(), false, beat)
    }
}

@Composable
private fun CardBones(modifier: Modifier, large: Boolean, beat: () -> Float) {
    Box(modifier.clip(if (large) Shapes.Hero else Shapes.Photo).shimmer(beat).background(Tone.Well)) {
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().drawWithCache {
                val foot = Path().apply { moveTo(0f, 18.dp.toPx()); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                onDrawBehind { drawPath(foot, Tone.Card) }
            }.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 18.dp), Arrangement.spacedBy(9.dp),
        ) { Bone(0.92f, 13.dp); Bone(0.66f, 13.dp); Bone(0.36f, 10.dp) }
    }
}
