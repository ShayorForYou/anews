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

    @Test fun `extras between chapters are not called chapters`() {
        assertEquals("Extra 1202.5 · Illustration is out", Chapter("1202.5", "Illustration", 0, null).news)
        assertEquals("Chapter 1203 is out", Chapter("1203", null, 0, null).news)
        assertEquals("Chapter 45.2", Chapter.heading("45.2"))
        assertEquals("Extra 10.6", Chapter.heading("10.6"))
        assertEquals("Chapter Special", Chapter.heading("Special"))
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

class ReaderTest {
    private val words = "Sandai Kitetsu is another powerful sword that Zoro picked up in Loguetown, and it is said to be cursed. ".repeat(4)
    private fun figure(name: String, credit: String) = """<figure><img src="https://a.example/$name.jpg?w=9"><figcaption style="display: none;">Zoro</figcaption><small class="body-img-caption">$credit</small></figure>"""
    private fun read(inside: String) = Reader.extract("<html><body><article><p>$words</p>$inside<p>$words</p></article></body></html>", "https://a.example/x").blocks

    @Test fun `a gallery is pictures with their credit and no points`() {
        val blocks = read("""<div><img src="https://a.example/one.jpg?w=1"></div><ul><li>${figure("one", "Image via Toei Animation")}</li><li>${figure("two", "Image via Weekly Shonen Jump")}</li></ul>""")
        assertTrue(blocks.none { it.kind == Block.Kind.Point })
        assertEquals(listOf("Image via Toei Animation", "Image via Weekly Shonen Jump"), blocks.filter { it.kind == Block.Kind.Picture }.map { it.text })
    }

    @Test fun `a list of words stays a list`() =
        assertEquals(listOf("First point", "Second point"), read("<ul><li>First point</li><li>${figure("one", "Image via Toei")}Second point</li></ul>").filter { it.kind == Block.Kind.Point }.map { it.text })

    @Test fun `pictures that lead elsewhere are not a gallery`() =
        assertTrue(read("""<ul><li><a href="/other-story/"><img src="https://a.example/one.jpg"></a></li></ul>""").none { it.kind == Block.Kind.Picture })

    @Test fun `texts kept from an earlier version are known`() {
        assertTrue(Body.isCurrent(Body(emptyList()).write()))
        assertFalse(Body.isCurrent("""{"locked":false,"blocks":[]}"""))
    }

    @Test fun `the summary finds its way through the link`() {
        val digest = Digest(listOf(21 to 1150, 5 to 3), listOf(-7L, 9L))
        val (episodes, stories) = digest.address().substringAfter('?').split('&').map { it.substringAfter('=') }
        assertEquals(digest, Digest.read(episodes, stories))
        assertEquals(Digest(emptyList(), emptyList()), Digest.read("x,1", null))
    }

    @Test fun `links and strong words are kept with their places`() {
        val block = read("""<p>Read  the <a href="/full">whole <b>story</b> </a>and <em>smile</em>, for it is long enough to count as text here.</p>""").first { it.text.startsWith("Read") }
        assertTrue(block.text.startsWith("Read the whole story and smile, for"))
        fun of(kind: Mark.Kind) = block.marks.single { it.kind == kind }.let { block.text.substring(it.from, it.to) }
        assertEquals("whole story", of(Mark.Kind.Link)); assertEquals("story", of(Mark.Kind.Strong)); assertEquals("smile", of(Mark.Kind.Slanted))
        assertEquals("https://a.example/full", block.marks.single { it.kind == Mark.Kind.Link }.url)
        val body = Body(listOf(block, Block(Block.Kind.Picture, "", "https://a.example/one.jpg", about = "Zoro")))
        assertEquals(body, Body.read(body.write()))
    }

    @Test fun `links that are no pages are only words`() = assertTrue(read("""<p>Do not <a href="javascript:alert(1)">press this</a>, whatever it says, since it leads to no page at all.</p>""").all { it.marks.isEmpty() })
}

class CopyTest {
    private fun back(follows: List<Follow>) = ListFile.read(ListFile.write(follows).byteInputStream())!!

    @Test fun `a copy brings the whole list back`() {
        val soon = System.currentTimeMillis() / 1000 * 1000 + DAY
        val list = listOf(Follow(title("One “Piece”", 21, nextEpisode = 9, nextAt = soon), Shelf.Current, 8, alerts = false, added = 5, changed = 6), Follow(title("Berserk", 2, Kind.Manga), Shelf.Paused, 300, news = false))
        assertEquals(list, back(list).map { it.whole })
        assertEquals(emptyList<Kept>(), back(emptyList()))
    }

    @Test fun `an old copy does not call out episodes of long ago`() = assertEquals(0L, back(listOf(Follow(title("A", nextEpisode = 3, nextAt = 1_000_000)))).single().whole!!.title.nextAt)

    @Test fun `what is broken is left out`() = assertEquals(0, ListFile.read("""{"anews":1,"list":[{"shelf":"Current"},{"title":{"id":1},"shelf":"Nowhere"}]}""".byteInputStream())!!.size)
}

class SummaryTest {
    private val zone = java.time.ZoneId.of("UTC")
    private val day = LocalDate.of(2026, 12, 30)
    private fun at(hour: Int, of: LocalDate = day) = of.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun `an episode that has aired today is still one of today`() {
        val moved = Follow(title("Aired", 1, nextEpisode = 6, nextAt = at(16, day.plusDays(7))))
        val coming = Follow(title("Coming", 2, nextEpisode = 3, nextAt = at(21)))
        val paused = Follow(title("Paused", 3, nextEpisode = 3, nextAt = at(21)), Shelf.Paused)
        val week = listOf(Airing(title("Aired", 1), 5, at(16)), Airing(title("Coming", 2), 3, at(21)), Airing(title("Not followed", 9), 1, at(10)))
        assertEquals(listOf(1 to 5, 2 to 3), Digest.day(listOf(moved, coming, paused), week, day, zone).map { it.title.id to it.episode })
    }

    @Test fun `the summary keeps its hour when the clocks change`() {
        val berlin = java.time.ZoneId.of("Europe/Berlin")
        assertEquals(12 * 60 + 60L, Schedule.wait(LocalDateTime.of(2026, 10, 24, 20, 0), 8, berlin).toMinutes())
        assertEquals(12 * 60 - 60L, Schedule.wait(LocalDateTime.of(2026, 3, 28, 20, 0), 8, berlin).toMinutes())
    }
}

class DeckTest {
    private val zone = java.time.ZoneId.of("UTC")
    private val now = LocalDate.of(2026, 12, 30).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun manga(id: Int, progress: Int, chapter: String, at: Long) = Follow(title("Manga", id).copy(kind = Kind.Manga, episodes = 0), progress = progress, chapter = chapter, chapterAt = at)

    @Test fun `what airs soon comes first, then what is ready, then what is far off`() {
        val far = Follow(title("Far", 1, nextEpisode = 1, nextAt = now + 10 * DAY, episodes = 12), Shelf.Planned)
        val soon = Follow(title("Soon", 2, nextEpisode = 4, nextAt = now + 3 * HOUR), progress = 1)
        val behind = Follow(title("Behind", 3, nextEpisode = 6, nextAt = now + 5 * DAY, episodes = 12), progress = 3)
        val held = Follow(title("Held", 4, nextEpisode = 6, nextAt = now + DAY), Shelf.Paused)
        val over = Follow(title("Over", 5, episodes = 12), Shelf.Current, progress = 12)
        val cards = Deck.of(listOf(far, soon, behind, held, over), emptyList(), now, zone)
        assertEquals(listOf(2, 3, 1), cards.map { it.id })
        assertEquals(listOf("Episode 4", "Episode 4", "Episode 1"), cards.map { it.heading })
        assertEquals(listOf(false, true, false), cards.map { it.ready })
        assertEquals("3 watched · 2 left", cards[1].mine); assertEquals("5 of 12 out", cards[1].theirs); assertEquals(12, cards[1].length)
        assertEquals("12 episodes", cards[2].mine); assertEquals("", cards[2].theirs)
    }

    @Test fun `today's episode is ready as soon as it has aired`() {
        val moved = Follow(title("Aired", 1, nextEpisode = 6, nextAt = now + 7 * DAY - HOUR), progress = 4)
        val week = listOf(Airing(title("Aired", 1), 5, now - HOUR))
        assertEquals("Episode 5" to true, Deck.of(listOf(moved), week, now, zone).single().let { it.heading to it.ready })
        assertEquals("Episode 6" to false, Deck.of(listOf(moved.copy(progress = 5)), week, now, zone).single().let { it.heading to it.ready })
    }

    @Test fun `chapters wait to be read, and extras are shown for a few days`() {
        assertEquals("Chapter 11", Deck.of(listOf(manga(1, 10, "12", now - 30 * DAY)), emptyList(), now, zone).single().heading)
        assertEquals("Extra 12.5", Deck.of(listOf(manga(1, 12, "12.5", now - DAY)), emptyList(), now, zone).single().heading)
        assertEquals("Chapter 1203", Deck.of(listOf(manga(1, 0, "1203", now - DAY)), emptyList(), now, zone).single().heading)
        assertEquals(0, Deck.of(listOf(manga(1, 12, "12.5", now - 9 * DAY), manga(2, 12, "12", now - DAY)), emptyList(), now, zone).size)
    }

    @Test fun `turning goes round`() {
        val cards = Deck.of((1..3).map { Follow(title("T$it", it, nextEpisode = 1, nextAt = now + it * HOUR)) }, emptyList(), now, zone)
        assertEquals(1, Deck.step(cards, 1, 1)); assertEquals(2, Deck.step(cards, 1, -1)); assertEquals(0, Deck.step(cards, 3, 1)); assertEquals(1, Deck.step(cards, 99, 1)); assertEquals(0, Deck.step(emptyList(), 1, 1))
    }
}

class VersionTest {
    @Test fun `versions are compared by their numbers`() {
        assertTrue(Updates.isNewer("1.0.1", "1.0.0")); assertTrue(Updates.isNewer("1.10", "1.9.9")); assertTrue(Updates.isNewer("1.1.0", "1.1.0-beta1"))
        assertFalse(Updates.isNewer("1.0.0", "1.0.0")); assertFalse(Updates.isNewer("1.0", "1.0.0")); assertFalse(Updates.isNewer("1.1.0-beta1", "1.1.0")); assertFalse(Updates.isNewer("latest", "1.0.0"))
    }
}
