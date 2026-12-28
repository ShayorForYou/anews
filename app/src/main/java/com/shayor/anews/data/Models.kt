package com.shayor.anews.data

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR

enum class Kind(val label: String) {
    Anime("Anime"), Manga("Manga");

    val unit get() = if (this == Anime) "episode" else "chapter"
    val short get() = if (this == Anime) "EP" else "CH"
}

/** Which name of a title is shown. Read while composing, so every list follows the setting at once. */
object Naming {
    var english by mutableStateOf(true)
}

/** An anime or a manga, with everything a card or a row needs. */
@Immutable
data class Title(
    val id: Int,
    val kind: Kind,
    val romaji: String,
    val english: String?,
    val native: String?,
    val cover: String?,
    val banner: String?,
    /** The main colour of the cover, as ARGB, or 0 when unknown. */
    val color: Int,
    val format: String?,
    val status: String?,
    val episodes: Int,
    val chapters: Int,
    val score: Int,
    val popularity: Int,
    val genres: List<String>,
    val aliases: List<String>,
    val season: String?,
    val year: Int,
    val month: Int,
    val day: Int,
    /** The next episode and when it airs, in milliseconds. Both are 0 when nothing is scheduled. */
    val nextEpisode: Int,
    val nextAt: Long,
) {
    val name: String get() = if (Naming.english) english ?: romaji else romaji
    val total: Int get() = if (kind == Kind.Anime) episodes else chapters
    val airing: Boolean get() = status == "RELEASING"
    val ahead: Boolean get() = status == "NOT_YET_RELEASED"

    val formatLabel: String get() = when (format) {
        null -> kind.label
        "TV" -> "TV"
        "TV_SHORT" -> "TV short"
        "MOVIE" -> "Film"
        "SPECIAL" -> "Special"
        "ONE_SHOT" -> "One shot"
        "NOVEL" -> "Novel"
        "MANGA" -> "Manga"
        "MUSIC" -> "Music"
        else -> format
    }
    val statusLabel: String get() = when (status) {
        "RELEASING" -> if (kind == Kind.Anime) "Airing" else "Publishing"
        "FINISHED" -> "Finished"
        "NOT_YET_RELEASED" -> "Coming"
        "CANCELLED" -> "Cancelled"
        "HIATUS" -> "On hiatus"
        else -> "Unknown"
    }

    /** In the shape the API uses, so there is only one parser. */
    fun write(): JSONObject = JSONObject()
        .put("id", id).put("type", if (kind == Kind.Anime) "ANIME" else "MANGA").put("format", format).put("status", status)
        .put("episodes", episodes).put("chapters", chapters).put("averageScore", score).put("popularity", popularity)
        .put("season", season).put("genres", JSONArray(genres)).put("synonyms", JSONArray(aliases))
        .put("title", JSONObject().put("romaji", romaji).put("english", english).put("native", native))
        .put("coverImage", JSONObject().put("extraLarge", cover).put("color", if (color == 0) null else "#%06x".format(color and 0xFFFFFF)))
        .put("bannerImage", banner)
        .put("startDate", JSONObject().put("year", year).put("month", month).put("day", day))
        .put("nextAiringEpisode", if (nextAt == 0L) null else JSONObject().put("episode", nextEpisode).put("airingAt", nextAt / 1000))

    companion object {
        fun read(json: JSONObject): Title {
            val names = json.optJSONObject("title")
            val art = json.optJSONObject("coverImage")
            val start = json.optJSONObject("startDate")
            val next = json.optJSONObject("nextAiringEpisode")
            val romaji = names?.text("romaji")
            val english = names?.text("english")
            val native = names?.text("native")
            return Title(
                id = json.getInt("id"),
                kind = if (json.text("type") == "MANGA") Kind.Manga else Kind.Anime,
                romaji = romaji ?: english ?: native ?: "Untitled",
                english = english,
                native = native,
                cover = art?.text("extraLarge") ?: art?.text("large"),
                banner = json.text("bannerImage"),
                color = art?.text("color")?.removePrefix("#")?.toIntOrNull(16)?.let { it or (0xFF shl 24) } ?: 0,
                format = json.text("format"),
                status = json.text("status"),
                episodes = json.optInt("episodes"),
                chapters = json.optInt("chapters"),
                score = json.optInt("averageScore"),
                popularity = json.optInt("popularity"),
                genres = json.optJSONArray("genres").strings(),
                aliases = json.optJSONArray("synonyms").strings(),
                season = json.text("season"),
                year = start?.optInt("year") ?: 0,
                month = start?.optInt("month") ?: 0,
                day = start?.optInt("day") ?: 0,
                nextEpisode = next?.optInt("episode") ?: 0,
                nextAt = (next?.optLong("airingAt") ?: 0) * 1000,
            )
        }
    }
}

/** `optString` answers "null" for a JSON null; this answers null. */
fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }.filter { it.isNotBlank() }
fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

@Immutable
data class Airing(val title: Title, val episode: Int, val at: Long, /** Differs from [episode] when several come out together. */ val last: Int = episode) {
    val label: String get() = if (last > episode) "Episodes $episode–$last" else "Episode $episode"
    val key: Long get() = title.id * 10_000L + episode
}

@Immutable data class Person(val name: String, val role: String, val image: String?, val voice: String?)
@Immutable data class Link(val site: String, val url: String, val color: Int, val streaming: Boolean)
@Immutable data class Related(val relation: String, val title: Title)

/** What the page of a title shows beyond its card. */
@Immutable
data class Detail(
    val title: Title, val about: String, val minutes: Int, val source: String?, val makers: List<String>, val staff: List<Pair<String, String>>,
    val trailer: String?, val links: List<Link>, val people: List<Person>, val related: List<Related>, val similar: List<Title>,
    val scores: List<Int>, val rank: String?, /** When each episode was or will be broadcast, as far as that is known. */ val airings: List<Airing>,
    val names: Map<Int, String> = emptyMap(), val ended: LocalDate? = null,
)

enum class Shelf(private val anime: String, private val manga: String) {
    Current("Watching", "Reading"), Planned("Planned", "Planned"), Done("Finished", "Finished"), Paused("Paused", "Paused");

    fun label(kind: Kind?) = if (kind == Kind.Manga) manga else anime
}

/** A title the reader follows, and how far they are. */
@Immutable
data class Follow(
    val title: Title,
    val shelf: Shelf = Shelf.Current,
    val progress: Int = 0,
    /** Told about new episodes and chapters. */
    val alerts: Boolean = true,
    /** Told about news that mentions the title. */
    val news: Boolean = true,
    val added: Long = 0,
    val changed: Long = 0,
    /** The same manga at MangaDex. Null means not looked up yet, empty means it has no page there. */
    val dex: String? = null,
    /** The newest chapter in English, as it is numbered, and when it came out. */
    val chapter: String? = null,
    val chapterAt: Long = 0,
    /** The publisher's own page for the chapter, if there is one. */
    val chapterUrl: String? = null,
    /** Sequels that were known the last time we looked, to notice a new one. Null before the first look. */
    val sequels: Set<Int>? = null,
    /** An episode that has aired while its alert is still to come, kept because the catalogue has moved on to the next one. */
    val owed: Int = 0,
    val owedAt: Long = 0,
) {
    val id get() = title.id

    /** Episodes with a time, as number and moment, whether that moment has passed or not. */
    val slots: List<Pair<Int, Long>> get() = buildList {
        if (owedAt > 0) add(owed to owedAt)
        if (title.nextAt > 0 && title.nextEpisode != owed) add(title.nextEpisode to title.nextAt)
    }

    /** Takes over what the catalogue says now, without losing an episode that aired in the meantime. */
    fun renewed(now: Title, at: Long): Follow =
        if (title.nextAt in 1..at && now.nextEpisode != title.nextEpisode) copy(title = now, owed = title.nextEpisode, owedAt = title.nextAt) else copy(title = now)

    /** How many episodes or chapters have come out so far. */
    fun released(now: Long): Int = when {
        title.kind == Kind.Manga -> maxOf(chapter?.toFloatOrNull()?.toInt() ?: 0, title.chapters)
        title.nextAt > 0 -> if (title.nextAt <= now) title.nextEpisode else title.nextEpisode - 1
        title.ahead -> 0
        else -> title.episodes
    }

    /** The furthest anyone can be: what has come out, or the whole of it where that is not known. Null if neither is. */
    fun most(now: Long): Int? {
        val out = released(now)
        return when {
            title.ahead -> 0
            out > 0 || title.nextAt > 0 -> out
            title.total > 0 -> title.total
            else -> null
        }
    }

    /** After watching or reading up to [number]. The last one finishes the title; going back takes it up again. */
    fun reached(number: Int): Follow {
        val done = title.total > 0 && number >= title.total
        return copy(progress = number, shelf = if (done) Shelf.Done else if (shelf == Shelf.Done || shelf == Shelf.Planned && number > 0) Shelf.Current else shelf)
    }

    /** Whether new episodes and chapters are told. What is finished or on hold stays quiet, however its bell is set. */
    val tells get() = alerts && shelf != Shelf.Done && shelf != Shelf.Paused

    /**
     * Put on another shelf by hand, with a place that fits it. Finishing marks all there is as watched, and taking up something that
     * was watched to its end starts it over.
     */
    fun moved(to: Shelf, now: Long): Follow {
        if (to == shelf) return this
        val all = if (title.total > 0 && title.nextAt == 0L && !title.ahead) title.total else released(now)
        val whole = title.total > 0 && progress >= title.total
        return copy(shelf = to, progress = if (to == Shelf.Done) maxOf(progress, all) else if (whole) 0 else progress)
    }

    /** What its shelf and its place come to, in plain words. */
    fun meaning(now: Long): String {
        val unit = title.kind.unit
        val coming = alerts && (title.nextAt > now || title.kind == Kind.Manga && title.status == "RELEASING")
        val left = behind(now)
        return when (shelf) {
            Shelf.Current -> when {
                title.ahead || released(now) == 0 -> "On Home under Continue."
                left == 0 -> "On Home under Continue. You’re up to date."
                else -> "On Home under Continue. Next is $unit ${progress + 1}, and $left ${if (left == 1) "is" else "are"} waiting."
            } + if (coming) " Each new $unit sends an alert." else ""
            Shelf.Planned -> "Saved for later. Mark your first $unit and it moves to ${Shelf.Current.label(title.kind)}." + if (coming) " Each new $unit sends an alert." else ""
            Shelf.Done -> (if (title.total > 0 && progress >= title.total) "All ${title.total} ${unit}s done." else if (progress > 0) "Finished at $unit $progress." else "Finished.") + " It sends no more alerts."
            Shelf.Paused -> "On hold" + (if (progress > 0) " at $unit $progress" else "") + ". It leaves Continue and sends no alerts until you take it up again."
        }
    }

    fun behind(now: Long) = (released(now) - progress).coerceAtLeast(0)

    /** What is left to catch up on. Whoever has not begun a long story is not behind with it. */
    fun waiting(now: Long) = behind(now).takeIf { shelf == Shelf.Current && (progress > 0 || it < 27) } ?: 0
}

enum class Topic(val label: String) {
    Announced("Announced"), Trailers("Trailers"), Manga("Manga"), Reviews("Reviews"), Culture("Culture");

    companion object {
        private val rules = listOf(
            Trailers to Regex("""\b(trailer|teaser|promo video|pv|key visual|visual|clip|preview|opening|ending theme|creditless)s?\b""", RegexOption.IGNORE_CASE),
            Reviews to Regex("""\b(reviews?|impressions?|ranked|ranking|best|worst|top \d+|\d+ (best|great|anime|manga|perfect|underrated)|retrospective|explained|why)\b""", RegexOption.IGNORE_CASE),
            Manga to Regex("""\b(manga|mangaka|manhwa|webtoon|light novel|novel|chapter|volume|shonen jump|serializ\w+|one[- ]shot|hiatus)\b""", RegexOption.IGNORE_CASE),
            Announced to Regex("""\b(announce[sd]?|announcing|confirm(s|ed)|reveal(s|ed)|season \d+|(2nd|second|3rd|third|4th|fourth|new|final) season|premieres?|debuts?|release date|greenlit|adaptation|sequel|gets|returns?|slated|cast)\b""", RegexOption.IGNORE_CASE),
        )

        fun classify(headline: String) = rules.firstOrNull { it.second.containsMatchIn(headline) }?.first ?: Culture
        fun of(name: String?) = entries.find { it.name == name } ?: Culture
    }
}

@Immutable
data class Story(
    val url: String, val title: String, val summary: String, val image: String?, val source: String, val topic: Topic, val time: Long, val author: String?,
    val saved: Boolean = false, val read: Boolean = false,
) {
    val id: Long = hash(url)

    companion object {
        /** 64-bit FNV-1a: stable between runs, and collisions are not a practical concern for a few thousand links. */
        fun hash(text: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in text) h = (h xor c.code.toLong()) * 0x100000001b3L
            return h
        }
    }
}

/** The same event as told by one or more outlets, and which followed titles it is about. */
@Immutable
data class Cluster(val lead: Story, val stories: List<Story>, val about: Set<Int> = emptySet()) {
    val key: Long get() = lead.id
    val sources: List<String> = stories.map { it.source }.distinct()
    val newest: Long = stories.maxOf { it.time }
}

/** All the news on the phone, worked out away from the main thread and published in one piece. */
@Immutable
data class Edition(val clusters: List<Cluster> = emptyList(), val top: List<Cluster> = emptyList(), val made: Long = 0) {
    private val byStory = HashMap<Long, Cluster>().apply { clusters.forEach { c -> c.stories.forEach { put(it.id, c) } } }
    fun cluster(id: Long) = byStory[id]
}

/** The shelves of the Explore tab. */
@Immutable
data class Front(val trending: List<Title>, val season: List<Title>, val next: List<Title>, val manga: List<Title>, val top: List<Title>) {
    /**
     * The [count] titles whose turn it is on the stage. What is most popular stays the same for a whole season, so everything that
     * is popular or trending takes turns, and the next turn shares no title with this one.
     */
    fun stage(turn: Int, count: Int): List<Title> {
        val pool = (0 until maxOf(season.size, trending.size)).flatMap { listOfNotNull(season.getOrNull(it), trending.getOrNull(it)) }.filter { it.cover != null }.distinctBy { it.id }
        return if (pool.size <= count) pool else List(count) { pool[Math.floorMod(turn * count + it, pool.size)] }
    }

    /** The rest of the season, beginning somewhere else with every [turn]. */
    fun rest(turn: Int, staged: List<Title>): List<Title> {
        val shown = staged.mapTo(HashSet()) { it.id }
        val left = season.filter { it.id !in shown }
        if (left.isEmpty()) return left
        val first = Math.floorMod(turn * 5, left.size)
        return left.drop(first) + left.take(first)
    }
}

/** Something the reader was told about. [key] is what keeps it from being told twice. */
@Immutable
data class Event(
    val key: String, val sort: Sort, val titleId: Int, val heading: String, val text: String, val image: String?, val url: String?, val time: Long, val seen: Boolean = false,
) {
    enum class Sort { Episode, Chapter, News, Announcement }
}

/** The four seasons of the anime year. */
@Immutable
data class Season(val name: String, val year: Int) {
    val label get() = name.lowercase().replaceFirstChar { it.uppercase() } + " " + year
    val next: Season get() = names.indexOf(name).let { if (it == 3) Season(names[0], year + 1) else Season(names[it + 1], year) }
    val previous: Season get() = names.indexOf(name).let { if (it == 0) Season(names[3], year - 1) else Season(names[it - 1], year) }

    companion object {
        private val names = listOf("WINTER", "SPRING", "SUMMER", "FALL")
        fun of(day: LocalDate) = Season(names[(day.monthValue - 1) / 3], day.year)
        fun now() = of(LocalDate.now())
    }
}

fun dayOf(time: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
fun startOf(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

/** Some days in a row. */
data class Span(val first: LocalDate, val last: LocalDate) {
    val days: List<LocalDate> get() = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()

    fun label(): String {
        fun say(pattern: String, day: LocalDate) = java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.US).format(day)
        return when {
            first == last -> say("EEEE d MMMM yyyy", first)
            first.year != last.year -> "${say("d MMM yyyy", first)} – ${say("d MMM yyyy", last)}"
            first.month != last.month -> "${say("d MMM", first)} – ${say("d MMM yyyy", last)}"
            else -> "${first.dayOfMonth}–${say("d MMMM yyyy", last)}"
        }
    }

    companion object {
        /** The most days at once; each few of them are a question to the catalogue. */
        const val MOST = 31

        /** From one end to the other, whichever comes first. If that is too long, it ends as far from [anchor] as it may. */
        fun between(anchor: LocalDate, other: LocalDate): Span =
            if (other < anchor) Span(maxOf(other, anchor.minusDays(MOST - 1L)), anchor) else Span(anchor, minOf(other, anchor.plusDays(MOST - 1L)))
    }
}

private val marks = Regex("\\p{M}+")
private val gaps = Regex("[^\\p{L}\\p{N}]+")

/** Letters and figures only, small and without accents, so that a name is found however it is typed. */
private fun plain(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD).replace(marks, "").lowercase().replace(gaps, " ").trim()

/** Whether one of the names of this title has all the words of [wish], in any order, or has it when written as one word. */
fun Title.answers(wish: String): Boolean {
    val asked = plain(wish)
    if (asked.isEmpty()) return wish.isBlank()
    val words = asked.split(' ')
    val whole = asked.replace(" ", "")
    return (listOfNotNull(english, romaji, native) + aliases).any { name -> plain(name).let { own -> words.all { it in own } || whole in own.replace(" ", "") } }
}
