package com.shayor.anews.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.ZoneId

/** What the daily summary told of: titles with the number of their episode, and stories. It travels in the link of the notification. */
@Immutable
data class Digest(val episodes: List<Pair<Int, Int>>, val stories: List<Long>) {
    fun address() = "today?episodes=${episodes.joinToString(",") { "${it.first}:${it.second}" }}&stories=${stories.joinToString(",")}"

    companion object {
        /**
         * The episodes of one day among what is followed, in order. As soon as one has aired, the catalogue only knows of the next, so
         * the schedule of the [week] is asked as well.
         */
        fun day(follows: Collection<Follow>, week: List<Airing>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Airing> {
            val mine = follows.filter { it.shelf != Shelf.Paused }.associateBy { it.id }
            val slots = mine.values.flatMap { follow -> follow.slots.map { (number, at) -> Airing(follow.title, number, at) } }
            return (slots + week.mapNotNull { one -> mine[one.title.id]?.let { one.copy(title = it.title) } })
                .filter { dayOf(it.at, zone) == day }.distinctBy { it.title.id to it.episode }.sortedBy { it.at }
        }

        fun read(episodes: String?, stories: String?) = Digest(
            episodes.orEmpty().split(',').mapNotNull { one -> (one.substringBefore(':').toIntOrNull() ?: return@mapNotNull null) to (one.substringAfter(':', "").toIntOrNull() ?: return@mapNotNull null) }.distinct(),
            stories.orEmpty().split(',').mapNotNull { it.toLongOrNull() }.distinct(),
        )
    }
}
