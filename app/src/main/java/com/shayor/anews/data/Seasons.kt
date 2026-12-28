package com.shayor.anews.data

import androidx.compose.runtime.Immutable

/** A season, film or special of a longer story, and what to call it beside the others. */
@Immutable
data class Part(val title: Title, val label: String)

private val numbered = Regex("""^(?:season\s+(\d+)|(\d+)(?:st|nd|rd|th)\s+season|(\d+))$""", RegexOption.IGNORE_CASE)
private val roman = mapOf("II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6)

/**
 * Puts a story in the order it came out. The catalogue keeps every season as a title of its own, so each is called by what its name
 * adds to that of the first. A number is given only where the name has one: some seasons were split, and counting would be wrong.
 */
fun parts(family: List<Title>): List<Part> {
    val sorted = family.distinctBy { it.id }.sortedBy { if (it.year == 0) Int.MAX_VALUE else it.year * 10_000 + it.month * 100 + it.day }
    val first = sorted.firstOrNull { it.format == "TV" } ?: sorted.firstOrNull() ?: return emptyList()
    fun plain(word: String) = word.lowercase().filter { it.isLetterOrDigit() }
    // A story told in one long show has no seasons, and calling it the first would promise more.
    val alone = sorted.none { it.id != first.id && it.format == first.format }
    val stem = first.name.split(' ').filter { plain(it).isNotEmpty() }
    return sorted.map { title ->
        if (title.id == first.id) return@map Part(title, if (title.format == "MOVIE") "First film" else if (alone) "The series" else if (title.kind == Kind.Anime) "Season 1" else "Part 1")
        val words = title.name.split(' ').filter { plain(it).isNotEmpty() }
        val same = words.zip(stem).takeWhile { (a, b) -> plain(a) == plain(b) }.size
        val rest = words.drop(same).joinToString(" ").trim(' ', ':', '-', '–', '~')
        val number = numbered.find(rest)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toInt() ?: roman[rest]
        Part(title, if (number != null) (if (title.kind == Kind.Manga) "Part" else if (title.format == "MOVIE") "Film" else "Season") + " $number" else rest.ifEmpty { title.formatLabel })
    }
}
