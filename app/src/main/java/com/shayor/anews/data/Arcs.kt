package com.shayor.anews.data

import androidx.compose.runtime.Immutable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.Instant

/** A season inside a long show that the catalogue keeps as one title. The episodes are numbered through the whole show. */
@Immutable
data class Arc(val label: String, val name: String?, val from: Int, val to: Int, val year: Int)

/** The seasons of a long show, and what is known of its single episodes: their names and when they aired. */
@Immutable
data class Run(val arcs: List<Arc> = emptyList(), val names: Map<Int, String> = emptyMap(), val dates: Map<Int, Long> = emptyMap())

/** An episode as TVmaze lists it. */
data class Aired(val season: Int, val name: String?, val at: Long)

/**
 * Finds the seasons of long shows, which AniList doesn't know. Wikipedia has them as they were made, with the names of their
 * stories, and TVmaze has the names and dates of the episodes. Only the name of the show is sent to either.
 */
class Arcs(private val http: OkHttpClient) {
    /** The table of seasons as it is written at Wikipedia, or an empty text if there is no such list. */
    suspend fun table(title: Title): String {
        val pages = names(title).take(6).joinToString("|") { "List of $it episodes" }
        val url = "https://en.wikipedia.org/w/api.php".toHttpUrl().newBuilder().addQueryParameter("action", "query").addQueryParameter("prop", "revisions").addQueryParameter("rvprop", "content")
            .addQueryParameter("rvslots", "main").addQueryParameter("redirects", "1").addQueryParameter("format", "json").addQueryParameter("formatversion", "2").addQueryParameter("titles", pages).build()
        val answer = http.fetch(Request.Builder().url(url).build()) { JSONObject(it.body.string()) }
        return answer.optJSONObject("query")?.optJSONArray("pages").objects().map { page ->
            overview(page.optJSONArray("revisions").objects().firstOrNull()?.optJSONObject("slots")?.optJSONObject("main")?.text("content").orEmpty())
        }.maxByOrNull { it.length }.orEmpty()
    }

    /** Every episode in order. Empty if the show can't be told apart from others of its name. */
    suspend fun episodes(title: Title): JSONArray {
        for (name in names(title).take(3)) {
            val url = "https://api.tvmaze.com/search/shows".toHttpUrl().newBuilder().addQueryParameter("q", name).build()
            val found = http.fetch(Request.Builder().url(url).build()) { JSONArray(it.body.string()) }.objects().mapNotNull { it.optJSONObject("show") }
            val show = found.firstOrNull { it.text("type") == "Animation" && it.text("premiered")?.take(4) == "${title.year}" && plain(it.text("name").orEmpty()) in names(title).map(::plain) } ?: continue
            return http.fetch(Request.Builder().url("https://api.tvmaze.com/shows/${show.getInt("id")}/episodes").build()) { JSONArray(it.body.string()) }
        }
        return JSONArray()
    }

    companion object {
        /** How many episodes make a show long enough to look for seasons in it. */
        const val LONG = 40

        /** What the show may be listed under. Names in capitals are a matter of style, and lists don't follow it. */
        private fun names(title: Title): List<String> {
            val all = listOfNotNull(title.english, title.romaji) + title.aliases.filter { name -> name.length > 3 && name.all { it.code < 0x250 } }
            return all.flatMap { name -> if (name.any { it.isLowerCase() }) listOf(name) else listOf(name.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }) }.filter { '|' !in it }.distinct()
        }

        private fun plain(name: String) = Normalizer.normalize(name, Normalizer.Form.NFD).lowercase().filter { it.isLetterOrDigit() }

        /** Cuts the overview out of a page, with whatever is nested in it. */
        fun overview(page: String): String {
            val from = page.indexOf("{{Series overview", ignoreCase = true)
            if (from < 0) return ""
            var depth = 0
            for (mark in Regex("""\{\{|\}\}""").findAll(page, from)) {
                depth += if (mark.value == "{{") 1 else -1
                if (depth == 0) return page.substring(from, mark.range.last + 1)
            }
            return ""
        }

        private val field = Regex("""^\s*\|\s*([a-zA-Z]+?)(\d+)?([A-Z])?\s*=\s*(.*)$""")
        private val note = Regex("""<!--.*?-->|<ref[^>]*/>|<ref.*?</ref>|<includeonly>|</includeonly>|\{\{efn.*?\}\}""")
        private val wiki = Regex("""\[\[(?:[^|\]]*\|)?([^\]]*)\]\]""")
        private val linked = Regex("""#(?:Season|Series) \d+\s*[:–-]\s*(.+?)\s*(?:\(\d{4}.*)?$""")
        private val year = Regex("""\|(\d{4})\|""")

        private fun words(raw: String) = Text.plain(raw.replace(wiki, "$1").replace(Regex("""(?i)<br\s*/?>"""), ", ").replace("''", "")).trim(' ', '"', ',').takeIf { it.isNotEmpty() && '{' !in it }

        /**
         * Reads the seasons from the table. The number of episodes [out] has to fit it, or the two count differently and every season
         * would begin in the wrong place; then there are none.
         */
        fun read(table: String, title: Title, out: Int): List<Arc> {
            val rows = sortedMapOf<Int, HashMap<String, String>>()
            var named = false
            for (line in table.lines()) {
                val (key, number, half, raw) = field.find(line.replace(note, ""))?.destructured ?: continue
                if (key == "auxA" || key == "aux" && half == "A") if (number.isEmpty()) named = Regex("title|arc|saga|name", RegexOption.IGNORE_CASE).containsMatchIn(raw)
                val n = number.toIntOrNull() ?: continue
                rows.getOrPut(n) { HashMap() }[if (key == "episodes") "episodes$half" else key] = raw.trim()
            }
            var last = 0
            val arcs = rows.mapNotNull { (n, row) ->
                val count = row.filterKeys { it.startsWith("episodes") }.values.sumOf { Regex("""^\d+""").find(it)?.value?.toInt() ?: 0 }
                    // The season that is on now is often counted by the page itself. Then it holds whatever has come out since the one before.
                    .let { if (it == 0 && n == rows.lastKey() && title.airing && row.keys.any { key -> key.startsWith("episodes") }) (out - last).coerceAtLeast(0) else it }
                if (count == 0) return@mapNotNull null
                val name = (if (named) row["auxA"]?.let(::words) else null) ?: row["link"]?.let { linked.find(it)?.groupValues?.get(1) }?.let(::words)
                val from = last + 1
                last += count
                Arc("Season $n", name?.takeIf { !it.contains("season", true) }, from, last, row["start"]?.let { year.find(it) }?.groupValues?.get(1)?.toInt() ?: 0)
            }
            if (arcs.isEmpty() || arcs[0].year != title.year) return emptyList()
            return fit(arcs, title, out)
        }

        /** The same from the episodes of TVmaze, where some shows are only parted by the year. */
        fun read(episodes: List<Aired>, title: Title, out: Int): List<Arc> {
            var last = 0
            val arcs = episodes.groupBy { it.season }.map { (season, all) ->
                val from = last + 1
                last += all.size
                Arc(if (season > 1900) "$season" else "Season $season", null, from, last, if (season > 1900) season else yearOf(all[0].at))
            }
            return fit(arcs, title, out)
        }

        private fun yearOf(at: Long) = if (at == 0L) 0 else dayOf(at).year

        private fun fit(arcs: List<Arc>, title: Title, out: Int): List<Arc> {
            val known = arcs.filter { it.from <= out }
            val end = known.lastOrNull()?.to ?: return emptyList()
            val fitting = when {
                end == out -> known
                // What airs right now is a few episodes ahead of, or behind, whoever keeps the list.
                title.airing && end > out -> known.dropLast(1) + known.last().copy(to = out)
                title.airing && out - end <= 30 -> known.dropLast(1) + known.last().copy(to = out)
                // The list goes on elsewhere, but as far as it goes it is right.
                title.airing -> known + Arc("Later", null, end + 1, out, 0)
                else -> emptyList()
            }
            return if (fitting.size > 1) fitting else emptyList()
        }

        fun aired(list: JSONArray): List<Aired> = list.objects()
            .map { one -> Aired(one.optInt("season"), one.text("name")?.takeUnless { it.matches(Regex("""Episode \d+""")) }, one.text("airstamp")?.let { runCatching { Instant.parse(it.replace("+00:00", "Z")).toEpochMilli() }.getOrNull() } ?: 0) }

        /** Puts both together. The names and dates only count if TVmaze has as many episodes as there are. */
        fun run(table: String, episodes: List<Aired>, title: Title, out: Int): Run {
            // Several seasons of the catalogue can be one show there, so what follows after a finished one is left out.
            val same = if (title.airing) kotlin.math.abs(episodes.count { it.at in 1..System.currentTimeMillis() } - out) <= 1 else episodes.size == out || episodes.size > out && episodes[out].season != episodes[out - 1].season
            val mine = if (same) episodes.take(out) else emptyList()
            return Run(
                read(table, title, out).ifEmpty { read(mine, title, out) },
                mine.withIndex().mapNotNull { (i, one) -> one.name?.let { i + 1 to it } }.toMap(), mine.withIndex().filter { it.value.at > 0 }.associate { (i, one) -> i + 1 to one.at },
            )
        }
    }
}
