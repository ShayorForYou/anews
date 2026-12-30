package com.shayor.anews.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream

/** A title as a list file names it: by its number at AniList, or at MyAnimeList where [mal] is set. */
data class Kept(val id: Int, val mal: Boolean, val kind: Kind, val shelf: Shelf, val progress: Int, val changed: Long = 0, /** All that is known, if it comes from a copy this app has made. */ val whole: Follow? = null)

/** Writes and reads copies of the list, and reads the files in which AniList (gdpr_data.json) and MyAnimeList (XML, mostly gzipped) hand out a member's lists. */
object ListFile {
    private const val MOST = 64 * 1024 * 1024
    private val profile = Regex("""^(?:https?://)?(?:www\.)?anilist\.co/user/([^/?#\s]+).*$""", RegexOption.IGNORE_CASE)

    /** The member a profile link leads to. A name alone will do as well. Null if it is neither. */
    fun member(text: String): String? = text.trim().let { given -> profile.find(given)?.groupValues?.get(1) ?: given.removePrefix("@").takeIf { it.matches(Regex("\\w{2,}")) } }

    private const val OWN = "{\"anews\":"

    /** A copy of the reader's list, from which it can be put back without asking anyone. */
    fun write(follows: Collection<Follow>): String = OWN + "1,\"list\":" + JSONArray(follows.map {
        JSONObject().put("title", it.title.write()).put("shelf", it.shelf.name).put("progress", it.progress).put("alerts", it.alerts).put("news", it.news).put("added", it.added).put("changed", it.changed)
    }) + "}"

    private fun own(text: String): List<Kept>? = JSONObject(text).optJSONArray("list")?.objects()?.mapNotNull { one ->
        runCatching {
            // An episode that was coming up then may be long past. The next look at the catalogue brings the right one.
            val title = Title.read(one.getJSONObject("title")).let { if (it.nextAt < System.currentTimeMillis()) it.copy(nextAt = 0, nextEpisode = 0) else it }
            val shelf = Shelf.valueOf(one.getString("shelf"))
            val follow = Follow(title, shelf, one.optInt("progress").coerceAtLeast(0), one.optBoolean("alerts", true), one.optBoolean("news", true), one.optLong("added"), one.optLong("changed"))
            Kept(title.id, false, title.kind, shelf, follow.progress, follow.changed, follow)
        }.getOrNull()
    }

    /** Null if it is no such file. What was dropped stays behind. */
    fun read(input: InputStream): List<Kept>? {
        var bytes = input.whole()
        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) bytes = GZIPInputStream(bytes.inputStream()).use { it.whole() }
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return when (text.firstOrNull()) {
            '{' -> if (text.startsWith(OWN)) own(text) else aniList(text)
            '<' -> myAnimeList(text)
            else -> null
        }?.distinctBy { it.kind to it.id }
    }

    private fun InputStream.whole(): ByteArray {
        val out = ByteArrayOutputStream()
        val part = ByteArray(64 * 1024)
        while (true) {
            val n = read(part)
            if (n < 0) return out.toByteArray()
            out.write(part, 0, n)
            if (out.size() > MOST) throw IOException("Too large")
        }
    }

    private fun aniList(text: String): List<Kept>? {
        val lists = JSONTokener(text.substring(listsAt(text) ?: return null)).nextValue() as? JSONArray ?: return null
        return lists.objects().mapNotNull { one ->
            val shelf = when (one.optInt("status", -1)) { 0, 5 -> Shelf.Current; 1 -> Shelf.Planned; 2 -> Shelf.Done; 4 -> Shelf.Paused; else -> null }
            val kind = when (one.optInt("series_type", -1)) { 0 -> Kind.Anime; 1 -> Kind.Manga; else -> null }
            val id = one.optInt("series_id")
            if (shelf == null || kind == null || id <= 0) null else Kept(id, false, kind, shelf, one.optInt("progress").coerceAtLeast(0), one.text("updated_at")?.let(::moment) ?: 0)
        }
    }

    /** Where the value of the outermost "lists" begins. The rest of the file, years of activity, is never turned into objects. */
    private fun listsAt(text: String): Int? {
        var depth = 0
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '{', '[' -> depth++
                '}', ']' -> depth--
                '"' -> {
                    val start = i + 1
                    i = start
                    while (i < text.length && text[i] != '"') i += if (text[i] == '\\') 2 else 1
                    if (depth == 1 && i - start == 5 && text.startsWith("lists", start)) {
                        var next = i + 1
                        while (next < text.length && text[next].isWhitespace()) next++
                        if (next < text.length && text[next] == ':') return next + 1
                    }
                }
            }
            i++
        }
        return null
    }

    private fun moment(text: String): Long? = runCatching { LocalDateTime.parse(text.take(19).replace(' ', 'T')).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()

    private fun myAnimeList(text: String): List<Kept>? {
        val root = Jsoup.parse(text, "", Parser.xmlParser()).selectFirst("myanimelist") ?: return null
        return root.children().mapNotNull { one ->
            fun tag(name: String) = one.children().firstOrNull { it.tagName() == name }?.text()?.trim()
            val kind = when (one.tagName()) { "anime" -> Kind.Anime; "manga" -> Kind.Manga; else -> return@mapNotNull null }
            val shelf = when (tag("my_status")?.lowercase()) {
                "watching", "reading", "1" -> Shelf.Current
                "completed", "2" -> Shelf.Done
                "on-hold", "3" -> Shelf.Paused
                "plan to watch", "plan to read", "6" -> Shelf.Planned
                else -> return@mapNotNull null
            }
            val id = (tag("series_animedb_id") ?: tag("manga_mangadb_id"))?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            Kept(id, true, kind, shelf, tag(if (kind == Kind.Anime) "my_watched_episodes" else "my_read_chapters")?.toIntOrNull() ?: 0)
        }
    }
}
