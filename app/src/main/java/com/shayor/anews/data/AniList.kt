package com.shayor.anews.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** What to look for in the catalogue. */
data class Wish(
    val text: String = "", val kind: Kind? = null, val genre: String? = null, val status: String? = null, val season: Season? = null, val format: String? = null, val sort: String = "POPULARITY_DESC",
)

/** The AniList catalogue. It allows few requests a minute, so one question asks for as much as fits. */
class AniList(private val http: OkHttpClient) {
    private val turn = Mutex()
    @Volatile private var closedUntil = 0L

    private suspend fun ask(query: String, variables: JSONObject = JSONObject()): JSONObject {
        val body = JSONObject().put("query", query).put("variables", variables).toString().toRequestBody(JSON)
        val request = Request.Builder().url("https://graphql.anilist.co").header("Accept", "application/json").post(body).build()
        repeat(2) { attempt ->
            turn.withLock { delay(closedUntil - System.currentTimeMillis()) }
            try {
                return http.fetch(request) { JSONObject(it.body.string()).getJSONObject("data") }
            } catch (e: Refused) {
                if (e.code != 429 || attempt == 1) throw e
                closedUntil = System.currentTimeMillis() + e.wait.coerceIn(2_000, 65_000)
            }
        }
        error("unreachable")
    }

    suspend fun front(season: Season): JSONObject = ask(
        "query(\$s:MediaSeason,\$y:Int,\$ns:MediaSeason,\$ny:Int){" +
            "trending:Page(perPage:16){media(sort:TRENDING_DESC,type:ANIME,isAdult:false){...c}}" +
            "season:Page(perPage:24){media(season:\$s,seasonYear:\$y,sort:POPULARITY_DESC,type:ANIME,isAdult:false){...c}}" +
            "next:Page(perPage:24){media(season:\$ns,seasonYear:\$ny,sort:POPULARITY_DESC,type:ANIME,isAdult:false){...c}}" +
            "manga:Page(perPage:20){media(sort:TRENDING_DESC,type:MANGA,isAdult:false){...c}}" +
            "top:Page(perPage:20){media(sort:SCORE_DESC,type:ANIME,isAdult:false,format:TV){...c}}}$CARD",
        JSONObject().put("s", season.name).put("y", season.year).put("ns", season.next.name).put("ny", season.next.year),
    )

    suspend fun week(from: Long, to: Long): JSONObject = ask(
        "query(\$a:Int,\$b:Int){" + (1..4).joinToString("") { "p$it:Page(page:$it,perPage:50){airingSchedules(airingAt_greater:\$a,airingAt_lesser:\$b,sort:TIME){episode airingAt media{isAdult ...c}}}" } + "}$CARD",
        JSONObject().put("a", from / 1000 - 1).put("b", to / 1000),
    )

    suspend fun detail(id: Int): JSONObject = ask(
        "query(\$id:Int){" + (1..3).joinToString("") { "p$it:Page(page:$it,perPage:50){airingSchedules(mediaId:\$id,sort:TIME_DESC){episode airingAt}}" } + "Media(id:\$id){...c endDate{year month day} description(asHtml:false) duration source studios(isMain:true){nodes{name}} staff(perPage:4,sort:RELEVANCE){edges{role node{name{full}}}} trailer{id site} " +
            "externalLinks{site url type color language} rankings{rank type context allTime} characters(perPage:14,sort:[ROLE,RELEVANCE]){edges{role voiceActors(language:JAPANESE){name{full}} node{name{full} image{large}}}} " +
            "relations{edges{relationType(version:2) node{isAdult ...c}}} recommendations(perPage:12,sort:RATING_DESC){nodes{mediaRecommendation{isAdult ...c}}} " +
            "stats{scoreDistribution{score amount}} streamingEpisodes{title}}}$CARD",
        JSONObject().put("id", id),
    ).let { all ->
        // The newest dates of broadcast come beside the title and are kept with it.
        all.getJSONObject("Media").put("dates", JSONArray((1..3).flatMap { all.optJSONObject("p$it")?.optJSONArray("airingSchedules").objects() }))
    }

    /** Everything that comes before and after a title, however far away. The catalogue only names the neighbours, so this goes on from one to the next. */
    suspend fun family(id: Int): List<Title> {
        val found = LinkedHashMap<Int, Title>()
        val known = HashSet<Int>()
        var ask = listOf(id)
        repeat(6) {
            val media = ask(
                "query(\$ids:[Int]){Page(perPage:10){media(id_in:\$ids){...c relations{edges{relationType(version:2) node{isAdult ...c relations{edges{relationType(version:2) node{isAdult ...c}}}}}}}}}$CARD", JSONObject().put("ids", JSONArray(ask)),
            ).getJSONObject("Page").getJSONArray("media").objects()
            fun near(one: JSONObject) = one.optJSONObject("relations")?.optJSONArray("edges").objects().filter { it.text("relationType") == "SEQUEL" || it.text("relationType") == "PREQUEL" }
                .mapNotNull { it.optJSONObject("node") }.filter { !it.optBoolean("isAdult") && it.text("type") == one.text("type") && it.text("format") != "MUSIC" }
            for (one in media) {
                found[one.getInt("id")] = Title.read(one)
                known += one.getInt("id")
                for (next in near(one)) {
                    found[next.getInt("id")] = Title.read(next)
                    known += next.getInt("id")
                    for (after in near(next)) found.getOrPut(after.getInt("id")) { Title.read(after) }
                }
            }
            ask = (found.keys - known).take(10)
            if (ask.isEmpty() || found.size > 40) return found.values.toList()
        }
        return found.values.toList()
    }

    /** The current state of followed titles, with their sequels, up to fifty at a time. */
    suspend fun states(ids: List<Int>): List<Pair<Title, List<Title>>> = ids.chunked(50).flatMap { part ->
        ask("query(\$ids:[Int]){Page(perPage:50){media(id_in:\$ids){...c relations{edges{relationType(version:2) node{id type format status title{romaji english} coverImage{extraLarge color}}}}}}}$CARD", JSONObject().put("ids", JSONArray(part)))
            .getJSONObject("Page").getJSONArray("media").objects().map { media ->
                Title.read(media) to media.optJSONObject("relations")?.optJSONArray("edges").objects().filter { it.text("relationType") == "SEQUEL" }.mapNotNull { it.optJSONObject("node")?.let(Title::read) }
            }
    }

    /** One page of titles that match, and whether there are more. */
    suspend fun search(wish: Wish, page: Int): Pair<List<Title>, Boolean> {
        val given = JSONObject().put("page", page)
        val takes = StringBuilder("\$page:Int")
        val filters = StringBuilder("isAdult:false")
        fun add(name: String, type: String, value: Any?) {
            if (value == null) return
            given.put(name, value)
            takes.append(",\$$name:$type")
            filters.append(",$name:\$$name")
        }
        add("search", "String", wish.text.trim().ifEmpty { null })
        add("type", "MediaType", wish.kind?.name?.uppercase())
        add("genre", "String", wish.genre)
        add("status", "MediaStatus", wish.status)
        add("format", "MediaFormat", wish.format)
        add("season", "MediaSeason", wish.season?.name)
        add("seasonYear", "Int", wish.season?.year)
        filters.append(",sort:").append(if (wish.text.isBlank()) wish.sort else "SEARCH_MATCH")
        val found = ask("query($takes){Page(page:\$page,perPage:30){pageInfo{hasNextPage} media($filters){...c}}}$CARD", given).getJSONObject("Page")
        return found.getJSONArray("media").objects().map(Title::read) to found.getJSONObject("pageInfo").optBoolean("hasNextPage")
    }

    /** The public lists of an AniList member. */
    suspend fun lists(name: String): List<Follow> {
        val now = System.currentTimeMillis()
        val shelves = mapOf("CURRENT" to Shelf.Current, "REPEATING" to Shelf.Current, "PLANNING" to Shelf.Planned, "COMPLETED" to Shelf.Done, "PAUSED" to Shelf.Paused)
        val lists = ask(
            "query(\$n:String){" + Kind.entries.joinToString("") { "${it.name.lowercase()}:MediaListCollection(userName:\$n,type:${it.name.uppercase()}){lists{isCustomList entries{status progress updatedAt media{isAdult ...c}}}}" } + "}$CARD",
            JSONObject().put("n", name.trim()),
        )
        return Kind.entries.flatMap { kind ->
            lists.optJSONObject(kind.name.lowercase())?.optJSONArray("lists").objects().filterNot { it.optBoolean("isCustomList") }.flatMap { it.optJSONArray("entries").objects() }.mapNotNull { entry ->
                val shelf = shelves[entry.text("status")] ?: return@mapNotNull null
                val media = entry.optJSONObject("media")?.takeUnless { it.optBoolean("isAdult") } ?: return@mapNotNull null
                Follow(Title.read(media), shelf, entry.optInt("progress"), alerts = shelf != Shelf.Done, news = shelf == Shelf.Current || shelf == Shelf.Planned, added = now, changed = entry.optLong("updatedAt") * 1000)
            }
        }.distinctBy { it.id }
    }

    /** The titles a list file names, fifty at a time. [onShare] hears how much of it is done. */
    suspend fun kept(all: List<Kept>, onShare: (Float) -> Unit): List<Follow> {
        val now = System.currentTimeMillis()
        val found = ArrayList<Follow>(all.size)
        var done = 0
        for ((of, group) in all.groupBy { it.kind to it.mal }) for (part in group.chunked(50)) {
            val (kind, mal) = of
            val byId = part.associateBy { it.id }
            val field = if (mal) "idMal" else "id"
            ask("query(\$ids:[Int],\$t:MediaType){Page(perPage:50){media(${field}_in:\$ids,type:\$t,isAdult:false){idMal ...c}}}$CARD", JSONObject().put("ids", JSONArray(part.map { it.id })).put("t", kind.name.uppercase()))
                .getJSONObject("Page").getJSONArray("media").objects().mapNotNullTo(found) { media ->
                    byId[media.optInt(field)]?.let { Follow(Title.read(media), it.shelf, it.progress, alerts = it.shelf != Shelf.Done, news = it.shelf == Shelf.Current || it.shelf == Shelf.Planned, added = now, changed = it.changed) }
                }
            done += part.size
            onShare(done / all.size.toFloat())
        }
        return found.distinctBy { it.id }
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private const val CARD = " fragment c on Media{id type format status episodes chapters averageScore popularity season genres synonyms title{romaji english native} coverImage{extraLarge color} bannerImage " +
            "nextAiringEpisode{episode airingAt} startDate{year month day}}"

        fun titles(page: JSONObject?): List<Title> = page?.optJSONArray("media").objects().map(Title::read)

        fun readFront(json: JSONObject) = Front(
            titles(json.optJSONObject("trending")), titles(json.optJSONObject("season")), titles(json.optJSONObject("next")), titles(json.optJSONObject("manga")), titles(json.optJSONObject("top")),
        )

        fun readWeek(json: JSONObject): List<Airing> = (1..4).flatMap { json.optJSONObject("p$it")?.optJSONArray("airingSchedules").objects() }.mapNotNull { slot ->
            val media = slot.optJSONObject("media")?.takeUnless { it.optBoolean("isAdult") } ?: return@mapNotNull null
            Airing(Title.read(media), slot.optInt("episode"), slot.optLong("airingAt") * 1000)
        }.groupBy { it.title.id to it.at }.map { (_, same) -> same.minBy { it.episode }.copy(last = same.maxOf { it.episode }) }.sortedBy { it.at }

        fun readDetail(json: JSONObject): Detail {
            val title = Title.read(json)
            return Detail(
                title = title,
                about = json.text("description")?.let(::prose).orEmpty(),
                minutes = json.optInt("duration"),
                source = json.text("source")?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() },
                makers = json.optJSONObject("studios")?.optJSONArray("nodes").objects().mapNotNull { it.text("name") }.distinct(),
                staff = json.optJSONObject("staff")?.optJSONArray("edges").objects().mapNotNull { edge -> edge.optJSONObject("node")?.optJSONObject("name")?.text("full")?.let { it to edge.text("role").orEmpty() } },
                trailer = json.optJSONObject("trailer")?.takeIf { it.text("site") == "youtube" }?.text("id"),
                links = json.optJSONArray("externalLinks").objects().mapNotNull { link ->
                    val type = link.text("type")
                    if (type == "SOCIAL") return@mapNotNull null
                    Link(link.text("site") ?: return@mapNotNull null, (link.text("url") ?: return@mapNotNull null).replaceFirst("http://", "https://"),
                        link.text("color")?.removePrefix("#")?.toIntOrNull(16)?.let { it or (0xFF shl 24) } ?: 0, type == "STREAMING")
                }.distinctBy { it.site }.sortedByDescending { it.streaming },
                people = json.optJSONObject("characters")?.optJSONArray("edges").objects().mapNotNull { edge ->
                    val node = edge.optJSONObject("node") ?: return@mapNotNull null
                    Person(
                        node.optJSONObject("name")?.text("full") ?: return@mapNotNull null, if (edge.text("role") == "MAIN") "Main" else "Supporting", node.optJSONObject("image")?.text("large"),
                        edge.optJSONArray("voiceActors").objects().firstOrNull()?.optJSONObject("name")?.text("full"),
                    )
                },
                related = json.optJSONObject("relations")?.optJSONArray("edges").objects().mapNotNull { edge ->
                    val node = edge.optJSONObject("node")?.takeUnless { it.optBoolean("isAdult") } ?: return@mapNotNull null
                    Related(edge.text("relationType").orEmpty().lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }, Title.read(node))
                }.filter { it.relation != "Character" && it.title.format != "MUSIC" }.sortedBy { order.indexOf(it.relation).let { i -> if (i < 0) 9 else i } },
                similar = json.optJSONObject("recommendations")?.optJSONArray("nodes").objects().mapNotNull { it.optJSONObject("mediaRecommendation")?.takeUnless { m -> m.optBoolean("isAdult") }?.let(Title::read) },
                scores = json.optJSONObject("stats")?.optJSONArray("scoreDistribution").objects().associate { it.optInt("score") to it.optInt("amount") }.let { by -> if (by.isEmpty()) emptyList() else (1..10).map { by[it * 10] ?: 0 } },
                rank = json.optJSONArray("rankings").objects().filter { it.optBoolean("allTime") }.minByOrNull { it.optInt("rank") }?.let { "#${it.optInt("rank")} ${if (it.text("type") == "RATED") "highest rated" else "most popular"}" },
                airings = json.optJSONArray("dates").objects().map { Airing(title, it.optInt("episode"), it.optLong("airingAt") * 1000) }.filter { it.episode > 0 && it.at > 0 }.distinctBy { it.episode }.sortedBy { it.episode },
                names = names(json.optJSONArray("streamingEpisodes").objects()),
                ended = json.optJSONObject("endDate")?.let { end -> runCatching { java.time.LocalDate.of(end.getInt("year"), end.getInt("month"), end.getInt("day")) }.getOrNull() },
            )
        }

        private val numbered = Regex("""^Episode (\d+)(?:\s*[-–:]\s*(.+))?$""")

        /** The names of episodes, by their number. Whatever has no number cannot be placed. */
        fun names(list: List<JSONObject>): Map<Int, String> = list.mapNotNull { one ->
            val (number, name) = numbered.find(one.text("title")?.trim() ?: return@mapNotNull null)?.destructured ?: return@mapNotNull null
            if (name.isBlank()) null else number.toInt() to name.trim()
        }.toMap()

        private val order = listOf("Sequel", "Prequel", "Source", "Adaptation", "Parent", "Side story")
        private val breaks = Regex("""(?i)<br\s*/?>\s*""")
        private val credit = Regex("""\s*\((?:Source|Written by)[^)]*\)\s*""", RegexOption.IGNORE_CASE)
        private val spoiler = Regex("""~!.*?!~""", RegexOption.DOT_MATCHES_ALL)

        /** Descriptions mix HTML, Markdown and hidden spoilers. What is left are plain paragraphs. */
        fun prose(raw: String): String = raw.replace(spoiler, "").replace(breaks, "\n").split('\n').map { Text.plain(it).replace(credit, "").replace("__", "").replace("**", "").trim() }
            .takeWhile { !it.startsWith("Note", true) && !it.startsWith("*") }.filter { it.isNotEmpty() }.joinToString("\n\n")
    }
}
