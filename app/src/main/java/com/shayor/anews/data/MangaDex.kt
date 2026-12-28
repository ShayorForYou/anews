package com.shayor.anews.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class Chapter(val number: String, val name: String?, val at: Long, val url: String?)

/** Knows when chapters come out, which AniList doesn't. Only their numbers and dates are used, and links to the publisher. */
class MangaDex(private val http: OkHttpClient) {
    private suspend fun ask(path: String, vararg query: Pair<String, String>): JSONObject {
        val url = "https://api.mangadex.org/$path".toHttpUrl().newBuilder().apply { query.forEach { addQueryParameter(it.first, it.second) } }.build()
        return http.fetch(Request.Builder().url(url).build()) { JSONObject(it.body.string()) }
    }

    /** The id of the manga that says it is the same as the one at AniList, or an empty text if there is none. */
    suspend fun find(title: Title): String {
        for (name in listOfNotNull(title.romaji, title.english).distinct()) {
            val found = ask("manga", "title" to name, "limit" to "20", "order[relevance]" to "desc").optJSONArray("data").objects()
            found.firstOrNull { it.optJSONObject("attributes")?.optJSONObject("links")?.text("al") == "${title.id}" }?.let { return it.getString("id") }
        }
        return ""
    }

    suspend fun latest(id: String): List<Chapter> = ask(
        "manga/$id/feed", "limit" to "12", "translatedLanguage[]" to "en", "order[chapter]" to "desc", "includeFuturePublishAt" to "0",
    ).let { read(it) }

    companion object {
        fun read(json: JSONObject): List<Chapter> = json.optJSONArray("data").objects().mapNotNull { item ->
            val a = item.optJSONObject("attributes") ?: return@mapNotNull null
            Chapter(a.text("chapter") ?: return@mapNotNull null, a.text("title"), Dates.parse(a.text("readableAt").orEmpty()) ?: 0, a.text("externalUrl"))
        }.groupBy { it.number }.map { (_, same) ->
            // The date is the first time it could be read; the link is the publisher's, whoever listed it.
            same.minBy { it.at }.copy(url = same.firstNotNullOfOrNull { it.url }, name = same.firstNotNullOfOrNull { it.name })
        }.sortedByDescending { it.number.toFloatOrNull() ?: 0f }
    }
}
