package com.shayor.anews.data

/** Finds out whether a headline is about a title. */
object Match {
    private val season = Regex("""[\s:,\-–]*\b((the )?final season|(season|part|cour) (\d+|[ivx]+)|\d+(st|nd|rd|th) (season|cour)|(second|third|fourth) season)\b.*$""", RegexOption.IGNORE_CASE)
    private val numeral = Regex("""\s+(II|III|IV|V|\d)$""")
    /** Titles that are also everyday words. They only count when the headline says what it means by them. */
    private val everyday = setOf(
        "monster", "another", "given", "orange", "erased", "free", "blue", "charlotte", "pluto", "nana", "days", "wave", "bloom", "relife", "major", "drifters", "beck", "planetes",
        "chi", "air", "k", "x", "c", "btooom", "barrage", "basilisk", "gate", "real", "eden", "paprika", "memories", "summer", "horizon", "mars", "ajin", "noir", "canaan", "nichijou", "stars", "red", "dogs", "ping pong",
    )

    /** The names a headline could use, without the number of the season and, if enough is left, without the subtitle. */
    fun names(title: Title): List<String> = (listOfNotNull(title.english, title.romaji) + title.aliases.filter { a -> a.length >= 6 && a.all { it.code < 0x250 } }.take(6))
        .flatMap { full ->
            val bare = tidy(full).replace(season, "").replace(numeral, "").trim()
            val short = bare.substringBefore(": ").trim()
            listOf(bare, short)
        }
        .filter { it.length >= 4 }.distinctBy { it.lowercase() }

    fun mentions(text: String, names: List<String>): Boolean {
        val line = tidy(text)
        return names.any { mentions(line, it) }
    }

    private fun mentions(line: String, name: String): Boolean {
        // One word could be anything, so it has to be written like a name. A phrase is clear enough in any case.
        val single = ' ' !in name
        val common = name.lowercase() in everyday
        var from = 0
        while (true) {
            val at = line.indexOf(name, from, ignoreCase = !single)
            if (at < 0) return false
            val end = at + name.length
            if (line.getOrNull(at - 1)?.isLetterOrDigit() != true && line.getOrNull(end)?.isLetterOrDigit() != true) {
                if (!common) return true
                val rest = line.substring(end).trimStart()
                val quoted = line.getOrNull(at - 1) in quotes && line.getOrNull(end) in quotes
                if (quoted || name.lowercase() !in leading && (rest.startsWith("anime", true) || rest.startsWith("manga", true))) return true
            }
            from = at + 1
        }
    }

    /** Words that can stand before "anime" in any sentence, so only quotes make them a title. */
    private val leading = setOf("another", "given", "free", "real", "blue", "major", "red")
    private val quotes = setOf('"', '\'')
    private fun tidy(text: String) = text.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace('×', 'x').replace('\u00A0', ' ')
}
