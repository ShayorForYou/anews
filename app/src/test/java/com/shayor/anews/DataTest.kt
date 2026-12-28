package com.shayor.anews

import com.shayor.anews.data.answers
import com.shayor.anews.alerts.Alerts
import com.shayor.anews.alerts.Schedule
import com.shayor.anews.ui.kit.leap
import com.shayor.anews.data.*
import com.shayor.anews.ui.ago
import com.shayor.anews.ui.until
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

private const val NOW = 1_798_000_000_000L

private fun title(name: String, id: Int = 1, kind: Kind = Kind.Anime, nextEpisode: Int = 0, nextAt: Long = 0, episodes: Int = 0, romaji: String = name) =
    Title(id, kind, romaji, name, null, null, null, 0, "TV", "RELEASING", episodes, 0, 80, 1, listOf("Action"), emptyList(), "FALL", 2026, 10, 3, nextEpisode, nextAt)

private fun story(headline: String, source: String = "ann", time: Long = NOW) = Story("https://$source.example/${headline.hashCode()}", headline, "", null, source, Topic.classify(headline), time, null)

class MatchTest {
    private fun about(headline: String, name: String) = Match.mentions(headline, Match.names(title(name)))

    @Test fun `finds a title whatever its season is called`() {
        assertTrue(about("Black Clover Anime Announces Final Season With New Visual", "Black Clover Season 2"))
        assertTrue(about("Blue Box Season 3 Announced", "Blue Box Season 2"))
        assertTrue(about("One-Punch Man Season 3 Cour 2 to Stream", "One-Punch Man Season 3"))
    }

    @Test fun `finds a title without its subtitle`() = assertTrue(about("Frieren Season 3 Gets First Teaser", "Frieren: Beyond Journey’s End"))
    @Test fun `treats curly and straight apostrophes alike`() = assertTrue(about("Hell's Paradise returns", "Hell’s Paradise"))
    @Test fun `does not find a name inside another word`() = assertFalse(about("Bleachers Announce Tour", "Bleach: Thousand-Year Blood War"))
    @Test fun `a single word has to be written like a name`() = assertFalse(about("How to bleach your hair like a hero", "Bleach"))

    @Test fun `everyday words need more than a mention`() {
        assertFalse(about("Another Anime Studio Closes", "Another"))
        assertFalse(about("Monster Hunter Gets New Game", "Monster"))
        assertTrue(about("\"Monster\" Turns 30", "Monster"))
        assertTrue(about("Naoki Urasawa's Monster Manga Gets New Edition", "Monster"))
    }
}

class ClusterTest {
    @Test fun `puts the same news from several outlets together`() {
        val found = Clusters.build(
            listOf(
                story("Blue Box Season 3 Announced for 2027 by Telecom Animation", "corner"), story("Blue Box Season 3 Anime Announced for 2027", "cr"), story("Manga Creator Hideshi Hino Dies at 80", "ann"),
                story("Tale of the Secret Saint Confirms Second Season", "tvjp"),
            ),
        )
        assertEquals(3, found.size)
        assertEquals(2, found.maxOf { it.sources.size })
    }

    @Test fun `the top has no more than three stories of one outlet`() {
        val words = listOf("Dragon", "Pirate", "Ninja", "Robot", "Witch", "Samurai")
        val top = Clusters.top(words.map { Cluster(story("$it Announced", "ann"), listOf(story("$it Announced", "ann"))) }, NOW)
        assertEquals(3, top.size)
    }
}

class FollowTest {
    private val hour = HOUR

    @Test fun `an episode is due once it has aired`() {
        val follow = Follow(title("A", nextEpisode = 5, nextAt = NOW))
        assertEquals(emptyList<Any>(), Alerts.due(follow, NOW - MINUTE, 0))
        assertEquals(listOf(5 to NOW), Alerts.due(follow, NOW, 0))
        assertEquals(emptyList<Any>(), Alerts.due(follow, NOW + 3 * DAY, 0))
    }

    @Test fun `a delayed alert survives the catalogue moving on`() {
        val follow = Follow(title("A", nextEpisode = 5, nextAt = NOW))
        val later = follow.renewed(title("A", nextEpisode = 6, nextAt = NOW + 7 * DAY), NOW + 5 * MINUTE)
        assertEquals(5, later.owed)
        assertEquals(emptyList<Any>(), Alerts.due(later, NOW + 10 * MINUTE, 60))
        assertEquals(listOf(5 to NOW), Alerts.due(later, NOW + hour, 60))
        assertEquals(NOW + hour, Schedule.next(listOf(later), Prefs(wait = 60), NOW + 5 * MINUTE))
    }

    @Test fun `a postponed episode is not owed`() {
        val moved = Follow(title("A", nextEpisode = 5, nextAt = NOW)).renewed(title("A", nextEpisode = 5, nextAt = NOW + 7 * DAY), NOW + MINUTE)
        assertEquals(0, moved.owed)
        assertEquals(emptyList<Any>(), Alerts.due(moved, NOW + MINUTE, 0))
    }

    @Test fun `the alarm stands at the first episode with alerts on`() {
        val follows = listOf(Follow(title("A", 1, nextAt = NOW + hour, nextEpisode = 1), alerts = false), Follow(title("B", 2, nextAt = NOW + 3 * hour, nextEpisode = 2)), Follow(title("C", 3, nextAt = NOW + 2 * hour, nextEpisode = 2)))
        assertEquals(NOW + 2 * hour, Schedule.next(follows, Prefs(), NOW))
        assertNull(Schedule.next(follows, Prefs(episodes = false), NOW))
    }

    @Test fun `counts what has come out`() {
        val follow = Follow(title("A", nextEpisode = 5, nextAt = NOW + hour), progress = 2)
        assertEquals(4, follow.released(NOW))
        assertEquals(2, follow.behind(NOW))
        assertEquals(5, follow.released(NOW + hour))
        assertEquals(1202, Follow(title("M", kind = Kind.Manga), chapter = "1202.5").released(NOW))
    }
}

class ParsingTest {
    @Test fun `a title survives being written and read`() {
        val before = title("Frieren", nextEpisode = 3, nextAt = NOW, episodes = 28).copy(color = 0xFF43AEF1.toInt(), cover = "https://a/b.jpg", native = "葬送のフリーレン", aliases = listOf("Sousou"))
        assertEquals(before, Title.read(JSONObject(before.write().toString())))
    }

    @Test fun `nulls of the catalogue stay nulls`() {
        val title = Title.read(JSONObject("""{"id":7,"type":"MANGA","title":{"romaji":"X Y","english":null},"nextAiringEpisode":null,"bannerImage":null,"episodes":null,"coverImage":{"extraLarge":null,"color":null}}"""))
        assertNull(title.english); assertNull(title.banner); assertNull(title.cover)
        assertEquals(0L, title.nextAt); assertEquals(0, title.color); assertEquals(Kind.Manga, title.kind)
    }

    @Test fun `the newest chapter keeps its first date and the publisher's link`() {
        fun item(number: String, at: String, url: String?) = """{"attributes":{"chapter":"$number","title":null,"readableAt":"$at","externalUrl":${url?.let { "\"$it\"" }}}}"""
        val found = MangaDex.read(JSONObject("""{"data":[${item("9", "2026-12-01T00:00:00+00:00", null)},${item("10", "2026-12-20T15:00:00+00:00", "https://publisher/10")},${item("10", "2026-12-18T15:00:00+00:00", null)}]}"""))
        assertEquals("10", found[0].number)
        assertEquals("https://publisher/10", found[0].url)
        assertEquals(Dates.parse("2026-12-18T15:00:00+00:00"), found[0].at)
    }

    @Test fun `descriptions lose markup, credits and spoilers`() =
        assertEquals("One & two.\n\nThree.", AniList.prose("<i>One</i> &amp; two.<br><br>\nThree. ~!He dies!~<br>(Source: Crunchyroll)<br><b>*This includes specials</b><br>- one"))

    @Test fun `settings survive being written and read`() {
        val before = Prefs(welcomed = true, english = false, switched = mapOf("cbr" to true), searches = listOf("a b"), wait = 60, digest = 8, quiet = false, textScale = 1.2f)
        assertEquals(before, PrefStore.read(PrefStore.write(before)))
    }

    @Test fun `sorts headlines by subject`() {
        assertEquals(Topic.Trailers, Topic.classify("Chainsaw Man Film Reveals New Trailer"))
        assertEquals(Topic.Announced, Topic.classify("Blue Box Season 3 Announced"))
        assertEquals(Topic.Manga, Topic.classify("Hunter x Hunter Manga Goes on Hiatus"))
        assertEquals(Topic.Reviews, Topic.classify("10 Best Anime of the Year"))
    }
}

class TimeTest {
    @Test fun `seasons follow each other`() {
        assertEquals(Season("FALL", 2026), Season.of(LocalDate.of(2026, 12, 27)))
        assertEquals(Season("WINTER", 2027), Season("FALL", 2026).next)
        assertEquals(Season("FALL", 2026), Season("WINTER", 2027).previous)
    }

    @Test fun `the daily summary waits for its hour`() {
        assertEquals(30, Schedule.wait(LocalDateTime.of(2026, 1, 1, 7, 30), 8).toMinutes())
        assertEquals(24 * 60, Schedule.wait(LocalDateTime.of(2026, 1, 1, 8, 0), 8).toMinutes())
    }

    @Test fun `quiet hours pass midnight`() {
        assertTrue(Prefs().isQuiet(23)); assertTrue(Prefs().isQuiet(3)); assertFalse(Prefs().isQuiet(7)); assertFalse(Prefs(quiet = false).isQuiet(3))
    }

    @Test fun `says times in few words`() {
        assertEquals("5m", ago(NOW - 5 * MINUTE, NOW)); assertEquals("3h", ago(NOW - 3 * HOUR, NOW))
        assertEquals("in 2 h", until(NOW + 2 * HOUR + MINUTE, NOW)); assertEquals("Out now", until(NOW, NOW))
    }

    @Test fun `the last episode finishes a title and going back takes it up again`() {
        val anime = title("A").copy(kind = Kind.Anime, episodes = 12)
        assertEquals(Shelf.Current, Follow(anime, Shelf.Planned).reached(1).shelf)
        val done = Follow(anime, progress = 11).reached(12)
        assertEquals(Shelf.Done, done.shelf); assertEquals(12, done.progress)
        assertEquals(Shelf.Current, done.reached(11).shelf)
    }

    @Test fun `a span runs either way and is never too long`() {
        val day = java.time.LocalDate.of(2027, 1, 10)
        assertEquals(Span(day.minusDays(3), day), Span.between(day, day.minusDays(3)))
        assertEquals(1, Span.between(day, day).days.size)
        assertEquals(Span.MOST, Span.between(day, day.plusDays(90)).days.size)
        assertEquals(Span(day.minusDays(30), day), Span.between(day, day.minusDays(90)))
        assertEquals("10–12 January 2027", Span(day, day.plusDays(2)).label())
        assertEquals("30 Dec 2026 – 10 Jan 2027", Span(day.minusDays(11), day).label())
    }

    @Test
    fun quietHoursFollowTheReader() {
        val nap = Prefs(quietFrom = 13, quietTo = 16)
        assertFalse(nap.isQuiet(12)); assertTrue(nap.isQuiet(13)); assertTrue(nap.isQuiet(15)); assertFalse(nap.isQuiet(16))
        val late = Prefs(quietFrom = 20, quietTo = 9, colours = "own1", own = listOf(com.shayor.anews.ui.kit.Own("own1", "Mine", -1, 0x7F123456, -256)))
        assertTrue(late.isQuiet(20)); assertTrue(late.isQuiet(0)); assertTrue(late.isQuiet(8)); assertFalse(late.isQuiet(9)); assertFalse(late.isQuiet(19))
        assertEquals(late, com.shayor.anews.data.PrefStore.read(com.shayor.anews.data.PrefStore.write(late)))
    }

    @Test
    fun episodesAreFoundByTheirNumber() {
        fun one(title: String) = org.json.JSONObject().put("title", title).put("thumbnail", "t").put("url", "http://a.b")
        val names = com.shayor.anews.data.AniList.names(listOf(one("Episode 12 - A - B"), one("Episode 3"), one("Trailer"), org.json.JSONObject()))
        assertEquals(mapOf(12 to "A - B"), names)
    }

    @Test
    fun aThemeOfOnesOwnStaysReadable() {
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
            val (x, y) = listOf(a, b).map { with(androidx.compose.ui.graphics.Color(it.value)) { 0.2126f * line(red) + 0.7152f * line(green) + 0.0722f * line(blue) } }
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }
        val some = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFF0000FF, 0xFFFF0000, 0xFF00FF00, 0xFF808080).map { it.toInt() }
        for (light in some) for (sea in some) {
            val c = com.shayor.anews.ui.kit.Own("own1", "Mine", light, sea, sea).colours()
            val white = androidx.compose.ui.graphics.Color.White
            for (deep in c.deep + c.sea + c.text) assertTrue("$deep", contrast(deep, white) >= 4.5f)
            for (bright in c.bright + c.light) assertTrue("$bright", contrast(bright, com.shayor.anews.ui.kit.Tone.OnSweep) >= 6f)
            assertTrue(contrast(c.main, c.onMain) >= 4.5f)
        }
    }

    private fun line(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow((v + 0.055) / 1.055, 2.4).toFloat()

    @Test
    fun theOldNameOfAThemeStillFindsIt() = assertEquals("Lantern", com.shayor.anews.data.PrefStore.read("{\"colours\":\"Stack\"}").colours)

    @Test
    fun theScheduleFillsSmallGapsOnly() {
        val title = com.shayor.anews.data.Title.read(org.json.JSONObject("{\"id\":1,\"type\":\"ANIME\",\"title\":{\"romaji\":\"A\"}}"))
        fun plan(vararg n: Int) = com.shayor.anews.ui.screens.slots(n.map { com.shayor.anews.data.Airing(title, it, it * 1000L) }, java.time.LocalDate.of(2023, 9, 29)) { java.time.LocalDate.of(2023, 10, 6) }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), plan(5, 6).map { it.episode })
        assertEquals(java.time.LocalDate.of(2023, 9, 29), plan(5, 6)[0].day); assertEquals(null, plan(5, 6)[1].day); assertEquals(5000L, plan(5, 6)[4].at)
        assertEquals(listOf(1040, 1041), plan(1040, 1041).map { it.episode })
        assertTrue(plan().isEmpty())
    }

    @Test
    fun aListComesOutOfItsFile() {
        val ani = """{"user":{"about":"\\"lists\\": [","lists":[9]},"activity":[{"lists":[]}],"lists":[
            {"series_type":0,"series_id":21,"status":0,"progress":1100,"updated_at":"2024-05-01 10:00:00"},{"series_type":1,"series_id":30002,"status":1,"progress":0},
            {"series_type":0,"series_id":5,"status":3,"progress":2},{"series_type":0,"series_id":21,"status":2,"progress":3}],"favourites":[]}"""
        val read = ListFile.read(ani.byteInputStream())!!
        assertEquals(listOf(21 to Shelf.Current, 30002 to Shelf.Planned), read.map { it.id to it.shelf })
        assertEquals(1100, read[0].progress); assertEquals(Kind.Manga, read[1].kind); assertTrue(read[0].changed > 0); assertFalse(read[0].mal)
        val mal = "<?xml version=\"1.0\"?><myanimelist><myinfo><user_id>1</user_id></myinfo><anime><series_animedb_id>31964</series_animedb_id><series_title><![CDATA[A & <B>]]></series_title><my_watched_episodes>13</my_watched_episodes><my_status>Completed</my_status></anime>" +
            "<manga><manga_mangadb_id>2</manga_mangadb_id><my_read_chapters>7</my_read_chapters><my_status>On-Hold</my_status></manga><anime><series_animedb_id>3</series_animedb_id><my_status>Dropped</my_status></anime></myanimelist>"
        val packed = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(mal.toByteArray()) } }.toByteArray()
        assertEquals(listOf(Kept(31964, true, Kind.Anime, Shelf.Done, 13), Kept(2, true, Kind.Manga, Shelf.Paused, 7)), ListFile.read(packed.inputStream()))
        for (other in listOf("", "hello", "{\"a\":1}", "<html></html>")) assertNull(ListFile.read(other.byteInputStream()))
    }

    @Test
    fun aProfileLinkLeadsToItsMember() {
        for (link in listOf("https://anilist.co/user/Some_One/animelist", "anilist.co/user/Some_One", "www.anilist.co/user/Some_One?x=1", "@Some_One", " Some_One ")) assertEquals("Some_One", ListFile.member(link))
        for (other in listOf("https://anilist.co/anime/21", "https://example.com/user/a", "")) assertNull(ListFile.member(other))
    }
}

class ShelfTest {
    private val anime = title("A").copy(episodes = 12, status = "FINISHED")

    @Test fun `finishing by hand marks every episode`() = assertEquals(12, Follow(anime, progress = 3).moved(Shelf.Done, NOW).progress)

    @Test fun `finishing a show that still airs marks only what is out`() =
        assertEquals(4, Follow(title("A", nextEpisode = 5, nextAt = NOW + DAY).copy(episodes = 12), progress = 1).moved(Shelf.Done, NOW).progress)

    @Test fun `taking up a finished show starts it over, and pausing keeps the place`() {
        assertEquals(0, Follow(anime, Shelf.Done, 12).moved(Shelf.Current, NOW).progress)
        assertEquals(5, Follow(anime, progress = 5).moved(Shelf.Paused, NOW).progress)
    }

    @Test fun `a paused show is quiet`() {
        val airing = Follow(title("A", nextEpisode = 5, nextAt = NOW + DAY))
        assertEquals(NOW + DAY, Schedule.next(listOf(airing), Prefs(wait = 0), NOW))
        assertNull(Schedule.next(listOf(airing.moved(Shelf.Paused, NOW)), Prefs(wait = 0), NOW))
    }

    @Test fun `seasons are called by what their names add`() {
        fun one(id: Int, name: String, year: Int, format: String = "TV") = title(name, id).copy(year = year, format = format)
        val all = listOf(
            one(4, "Demon Slayer: Kimetsu no Yaiba Entertainment District Arc", 2022), one(1, "Demon Slayer: Kimetsu no Yaiba", 2019), one(2, "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train", 2020, "MOVIE"),
        )
        assertEquals(listOf("Season 1", "The Movie: Mugen Train", "Entertainment District Arc"), parts(all).map { it.label })
        assertEquals(listOf("Season 1", "Season 2", "Season 3"), parts(listOf(one(1, "Haikyu!!", 2014), one(2, "Haikyu!! 2nd Season", 2015), one(3, "Haikyu!! 3", 2016))).map { it.label })
        assertEquals("The series", parts(listOf(one(1, "ONE PIECE", 1999), one(2, "MONSTERS", 2024, "ONA")))[0].label)
        assertEquals("Final Season", parts(listOf(one(1, "Attack on Titan", 2013), one(2, "Attack on Titan Final Season", 2020)))[1].label)
    }

    @Test fun `holding goes faster the longer it lasts, and stops at the end`() {
        var at = 0
        var beats = 0
        while (at < 1180) at = leap(at, beats++, 1, 1180)
        assertEquals(1180, at)
        assertEquals(1180, leap(1180, 0, 1, 1180))
        assertTrue("took $beats", beats < 75)
        assertEquals(4, leap(3, 40, 1, 24)) // a short show is counted one by one
        assertEquals(0, leap(3, 60, -1, 1180))
    }
}

class ArcTest {
    private val show = title("ONE PIECE", nextEpisode = 1181, nextAt = NOW).copy(year = 1999)
    private val table = """{{Series overview
| auxA       = Main arc title(s)
| link1      = One Piece season 1
| auxA1      = ''East Blue''
| episodes1  = 61
| start1     = {{Start date|1999|10|20}}
| auxA2      = ''[[Grand Line (One Piece)|Entering into the Grand Line]]''<ref>note</ref>
| episodes2A = 10
| episodes2B = 6
| start2     = {{Start date|2001|3|21}}
| auxA3      = ''Elbaph''
| episodes3  = {{Tmpv|One Piece season 3|x}}
| start3     = {{Start date|2026|4|5}}
}}"""

    @Test fun `reads seasons with their names, and gives the newest what is left`() = assertEquals(
        listOf(Arc("Season 1", "East Blue", 1, 61, 1999), Arc("Season 2", "Entering into the Grand Line", 62, 77, 2001), Arc("Season 3", "Elbaph", 78, 90, 2026)), Arcs.read(table, show, 90),
    )

    @Test fun `a list of another show or another count is not used`() {
        assertTrue(Arcs.read(table, show.copy(year = 2023), 90).isEmpty())
        assertTrue(Arcs.read(table, show.copy(status = "FINISHED"), 70).isEmpty())
    }

    @Test fun `seasons that are titles of their own are left out`() {
        val gintama = (1..6).map { it to listOf(49, 50, 51, 51, 51, 13)[it - 1] }.flatMap { (season, count) -> List(count) { Aired(season, "x", NOW) } }
        val run = Arcs.run("", gintama, title("Gintama").copy(year = 2006, status = "FINISHED"), 201)
        assertEquals(listOf(1, 50, 100, 151), run.arcs.map { it.from })
        assertEquals(201, run.names.size)
        assertEquals(Run(), Arcs.run("", gintama, title("Gintama").copy(status = "FINISHED"), 190))
    }

    @Test fun `cuts the table out of a page`() = assertEquals(table, Arcs.overview("before {{x}} $table after {{y}}"))

    @Test fun `nobody can be further than what has come out`() {
        assertEquals(1180, Follow(show).most(NOW - 1))
        assertEquals(4, Follow(title("A", nextEpisode = 5, nextAt = NOW, episodes = 12)).most(NOW - 1))
        assertEquals(12, Follow(title("A", episodes = 12)).most(NOW))
        assertEquals(0, Follow(title("A", episodes = 12).copy(status = "NOT_YET_RELEASED")).most(NOW))
        assertNull(Follow(title("M", kind = Kind.Manga)).most(NOW))
    }
}

class StageTest {
    private fun titles(from: Int, count: Int) = List(count) { com.shayor.anews.data.Title.read(org.json.JSONObject("{\"id\":${from + it},\"type\":\"ANIME\",\"title\":{\"romaji\":\"A\"},\"coverImage\":{\"extraLarge\":\"https://a.b/$it\",\"large\":\"https://a.b/$it\"}}")) }
    private val front = com.shayor.anews.data.Front(titles(18, 16), titles(1, 24), emptyList(), emptyList(), emptyList())

    @Test fun `each turn on the stage is another six, until everything has been shown`() {
        val turns = (0..4).map { turn -> front.stage(turn, 6).map { it.id } }
        assertTrue(turns.all { it.toSet().size == 6 })
        assertEquals(30, turns.flatten().toSet().size)
        assertTrue(front.stage(1_000_003, 6).size == 6 && front.stage(-1, 6).size == 6)
    }

    @Test fun `the season row leaves out what is on the stage and starts elsewhere each time`() {
        val staged = front.stage(0, 6)
        val row = front.rest(0, staged).map { it.id }
        assertTrue(row.none { id -> staged.any { it.id == id } })
        assertEquals(row.toSet(), front.rest(1, staged).map { it.id }.toSet())
        assertTrue(row.first() != front.rest(1, staged).first().id)
    }

    @Test fun `too few titles are simply all shown`() = assertEquals(3, com.shayor.anews.data.Front(emptyList(), titles(1, 3), emptyList(), emptyList(), emptyList()).stage(4, 6).size)
}

class AnswersTest {
    private fun title(romaji: String, english: String, native: String) = com.shayor.anews.data.Title.read(org.json.JSONObject().put("id", 1).put("type", "ANIME").put("title", org.json.JSONObject().put("romaji", romaji).put("english", english).put("native", native)).put("coverImage", org.json.JSONObject()))

    @Test fun `a title is found by any of its names, however it is typed`() {
        val zero = title("Re:Zero kara Hajimeru Isekai Seikatsu", "Re:ZERO -Starting Life in Another World-", "Re:ゼロから始める異世界生活")
        for (wish in listOf("rezero", "re zero", "RE:ZERO", "life starting", "isekai", "ゼロ", "異世界")) assertTrue(wish, zero.answers(wish))
        assertTrue(!zero.answers("one piece") && !zero.answers("!!"))
        assertTrue(title("Pokémon", "Pokémon", "ポケモン").answers("pokemon"))
    }
}
