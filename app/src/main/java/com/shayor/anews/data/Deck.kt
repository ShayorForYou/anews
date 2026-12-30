package com.shayor.anews.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.ZoneId

/** One title as the widget shows it: what is next, and how far the reader is in what has come out. */
@Immutable
data class Card(
    val title: Title,
    /** "Episode 5", "Extra 1202.5". */
    val heading: String,
    /** It is out already, and waits for the reader. */
    val ready: Boolean,
    /** When the next episode airs, or 0. */
    val at: Long,
    val done: Int, val out: Int, val left: Int,
    /** The newest chapter as it is numbered. */
    val chapter: String? = null,
) {
    val id get() = title.id
    private val manga get() = title.kind == Kind.Manga

    /** The length of the line. Where nobody knows the end, it goes a step beyond what is out while more is to come. */
    val length get() = (if (title.total > 0) maxOf(title.total, out) else out + if (at > 0) 1 else 0).coerceAtLeast(1)

    val mine get() = when {
        done > 0 || left > 0 -> "$done ${if (manga) "read" else "watched"}" + if (left > 0) " · $left left" else ""
        out == 0 -> if (title.total > 0) "${title.total} ${title.kind.unit}s" else "Not out yet"
        else -> "Not started"
    }

    val theirs get() = when {
        manga -> chapter?.let { Chapter.heading(it) }?.takeIf { it != heading }.orEmpty()
        out == 0 -> ""
        title.total > 0 -> "$out of ${title.total} out"
        else -> "$out out"
    }
}

/** The cards of the widget, one for each title that has something to say. */
object Deck {
    private const val MOST = 24

    /** What airs within a day comes first, then what is ready, the newest before the others, and then what is further off. */
    fun of(follows: Collection<Follow>, week: List<Airing>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Card> {
        val today: Map<Int, List<Airing>> = Digest.day(follows, week, dayOf(now, zone), zone).groupBy { it.title.id }
        val cards = follows.filter { it.shelf == Shelf.Current || it.shelf == Shelf.Planned }.mapNotNull { follow -> card(follow, today[follow.id].orEmpty(), now) }
        val (soon, rest) = cards.partition { (card, _) -> !card.ready && card.at - now < DAY }
        val (ready, later) = rest.partition { it.first.ready }
        return (soon.sortedBy { it.second } + ready.sortedByDescending { it.second } + later.sortedBy { it.second }).map { it.first }.take(MOST)
    }

    /** The card, and the moment it is put in order by. */
    private fun card(follow: Follow, today: List<Airing>, now: Long): Pair<Card, Long>? {
        val title = follow.title
        val aired = today.lastOrNull { it.at <= now }
        // The catalogue may not have noticed yet that today's episode is out.
        val out = maxOf(follow.released(now), aired?.last ?: 0)
        val left = if (follow.waiting(now) > 0 || aired != null && follow.shelf == Shelf.Current && (follow.progress > 0 || out < 27)) (out - follow.progress).coerceAtLeast(0) else 0
        if (title.kind == Kind.Manga) {
            val newest = follow.chapter
            val fresh = newest != null && now - follow.chapterAt < 3 * DAY && (follow.progress < out || Chapter.isExtra(newest))
            if (follow.shelf != Shelf.Current || left == 0 && !fresh) return null
            return Card(title, if (left > 0) "Chapter ${follow.progress + 1}" else Chapter.heading(newest!!), true, 0, follow.progress, out, left, newest) to follow.chapterAt
        }
        val coming = (today.filter { it.at > now } + if (title.nextAt > now) listOf(Airing(title, title.nextEpisode, title.nextAt)) else emptyList()).minByOrNull { it.at }
        val near = coming != null && coming.at - now < DAY
        if (left > 0 && !near) return Card(title, "Episode ${follow.progress + 1}", true, coming?.at ?: 0, follow.progress, out, left) to (aired?.at ?: follow.changed)
        return coming?.let { Card(title, it.label, false, it.at, follow.progress, out, left) to it.at }
    }

    /** The place [by] steps on from the card with this [id], going round at the ends. A card that has gone counts as the first. */
    fun step(cards: List<Card>, id: Int?, by: Int): Int = if (cards.isEmpty()) 0 else Math.floorMod(cards.indexOfFirst { it.id == id }.coerceAtLeast(0) + by, cards.size)
}
