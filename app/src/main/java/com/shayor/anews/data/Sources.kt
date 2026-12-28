package com.shayor.anews.data

import androidx.compose.runtime.Immutable

/** An outlet and its feed. [on] is whether it is read unless the reader decides otherwise. */
@Immutable
data class Source(val id: String, val name: String, val mark: String, val color: Long, val feed: String, val note: String, val on: Boolean = true)

object Sources {
    val all = listOf(
        Source("ann", "Anime News Network", "ANN", 0xFF2B4C7E, "https://www.animenewsnetwork.com/news/rss.xml?ann-edition=us", "Industry news since 1998"),
        Source("cr", "Crunchyroll News", "CR", 0xFFDD6B1F, "https://cr-news-api-service.prd.crunchyrollsvc.com/v1/en-US/rss", "Announcements and streaming"),
        Source("mal", "MyAnimeList", "MAL", 0xFF2E51A2, "https://myanimelist.net/rss/news.xml", "New seasons, casts and dates"),
        Source("corner", "Anime Corner", "AC", 0xFFC23B52, "https://animecorner.me/feed/", "News and weekly polls"),
        Source("trendz", "AniTrendz", "AT", 0xFF7A4FBF, "https://anitrendz.net/news/feed/", "News and charts"),
        Source("hunch", "AnimeHunch", "AH", 0xFF1D7F74, "https://animehunch.com/feed/", "Anime and manga news"),
        Source("tvjp", "AnimeTV Japan", "TV", 0xFF3D6FB6, "https://animetv-jp.net/feed/", "Announcements from Japan"),
        Source("auk", "Anime UK News", "UK", 0xFF8A3A3A, "https://animeuknews.net/feed/", "Reviews and UK releases"),
        Source("sora", "SoraNews24", "S24", 0xFF3E8E5A, "https://soranews24.com/feed/", "Life and pop culture in Japan", false),
        Source("sili", "Siliconera", "Si", 0xFF4A5A70, "https://www.siliconera.com/feed/", "Japanese games", false),
        Source("comic", "ComicBook", "CB", 0xFFB5402C, "https://comicbook.com/category/anime/feed/", "Anime features", false),
        Source("cbr", "CBR", "CBR", 0xFF9B2335, "https://www.cbr.com/feed/category/anime/", "Lists and features", false),
        Source("rant", "Game Rant", "GR", 0xFFA8323E, "https://gamerant.com/feed/anime/", "Lists and features", false),
        Source("screen", "Screen Rant", "SR", 0xFF7C2D3F, "https://screenrant.com/feed/anime/", "Lists and features", false),
    )
    private val byId = all.associateBy { it.id }
    fun find(id: String) = byId[id]
}
