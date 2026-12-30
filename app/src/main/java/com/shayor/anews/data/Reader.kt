package com.shayor.anews.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** A stretch of a text that is set apart: strong, slanted, or leading to [url]. */
@Immutable
data class Mark(val from: Int, val to: Int, val kind: Kind, val url: String? = null) {
    enum class Kind { Strong, Slanted, Link }
}

/** A piece of an article. [text] is the caption of a picture, and [about] says what is on it, for those who can't see it. */
@Immutable
data class Block(val kind: Kind, val text: String, val image: String? = null, val marks: List<Mark> = emptyList(), val about: String? = null) {
    enum class Kind { Text, Heading, Quote, Point, Picture }
}

/**
 * [blocks] is empty when the page has no readable text. [locked] is set when the publisher says the story is for
 * subscribers; then nothing beyond the summary is shown and the reader is sent to the publisher.
 */
@Immutable
data class Body(val blocks: List<Block>, val locked: Boolean = false, val image: String? = null) {
    val minutes: Int get() = (blocks.sumOf { it.text.split(' ').size } / 220).coerceAtLeast(1)

    /** Whether the text begins with the same words as [summary], which then says nothing new. */
    fun opensWith(summary: String): Boolean {
        fun plain(text: String) = text.filter { it.isLetterOrDigit() }.lowercase().take(50)
        val first = plain(blocks.firstOrNull { it.kind == Block.Kind.Text }?.text ?: return false)
        val said = plain(summary)
        return minOf(first.length, said.length) >= 20 && (first.startsWith(said) || said.startsWith(first))
    }

    fun write(): String = JSONObject().put("v", VERSION).put("locked", locked).put("image", image).put(
        "blocks", JSONArray(blocks.map { JSONObject().put("k", it.kind.name).put("t", it.text).put("i", it.image).put("a", it.about).put("m", JSONArray(it.marks.map { m -> JSONObject().put("f", m.from).put("t", m.to).put("k", m.kind.name).put("u", m.url) })) }),
    ).toString()

    companion object {
        /** Goes up when pages are read better than before, so that texts kept from earlier are fetched anew. */
        private const val VERSION = 3

        fun isCurrent(text: String) = runCatching { JSONObject(text).optInt("v", 1) }.getOrDefault(0) >= VERSION

        fun read(text: String): Body {
            val json = JSONObject(text)
            val list = json.getJSONArray("blocks")
            return Body(
                List(list.length()) { i -> list.getJSONObject(i).let { block(it) } },
                json.optBoolean("locked"), json.optString("image").ifEmpty { null },
            )
        }

        private fun block(json: JSONObject): Block {
            val text = json.getString("t")
            val marks = json.optJSONArray("m").objects().mapNotNull { m ->
                val kind = Mark.Kind.entries.find { it.name == m.optString("k") }
                val from = m.optInt("f")
                val to = m.optInt("t")
                if (kind == null || from !in 0 until to || to > text.length) null else Mark(from, to, kind, m.text("u"))
            }
            return Block(Block.Kind.valueOf(json.getString("k")), text, json.text("i"), marks, json.text("a"))
        }
    }
}

/** Finds the article in a page: the element holding the most real paragraphs, without the navigation and promotion around it. */
object Reader {
    private const val NOISE = "script,style,noscript,nav,aside,footer,form,button,iframe,svg,template,header nav,[aria-hidden=true],[hidden],[role=navigation],[role=complementary]"
    private val noisy = Regex("""(^|[-_\s])(related|promo|newsletter|share|social|sidebar|comment|comments|advert|ad|ads|recirc|recommended|subscribe|breadcrumb|cookie|consent|toolbar|byline|tags|most-read|also-read|more-on)([-_\s]|$)""", RegexOption.IGNORE_CASE)
    private val filler = Regex("""^(advertisement|sign up|subscribe|read more|follow us|share this|click here|download our|get the latest|this article was|copyright|©|related:|also read|আরও পড়ুন|আরো পড়ুন)""", RegexOption.IGNORE_CASE)

    private val imageFile = Regex("""\.(jpe?g|png|webp|avif)([?#]|$)""", RegexOption.IGNORE_CASE)
    private val hiding = Regex("""display\s*:\s*none""", RegexOption.IGNORE_CASE)

    fun extract(html: String, url: String): Body {
        val page = Jsoup.parse(html, url)
        val image = page.selectFirst("meta[property=og:image]")?.attr("abs:content")?.ifEmpty { null }
        if (isLocked(page)) return Body(emptyList(), locked = true, image = image)
        val structured = structuredText(page)
        page.select(NOISE).remove()
        page.select("[class],[id]").filter { it.tagName() !in setOf("body", "main", "article", "html") && (noisy.containsMatchIn(it.className()) || noisy.containsMatchIn(it.id())) }
            .forEach { if (it.parent() != null && it.text().length < 1200) it.remove() }

        val scores = HashMap<Element, Double>()
        for (paragraph in page.select("p")) {
            val text = paragraph.text()
            if (text.length < 40 || linkShare(paragraph) > 0.5) continue
            val points = 1 + text.length / 100.0 + text.count { it == ',' || it == '،' || it == '।' }
            var parent = paragraph.parent()
            var share = 1.0
            repeat(4) { // sites wrap paragraphs in several layers, so the points climb further than one level
                parent?.let { scores.merge(it, points * share, Double::plus) }
                share *= 0.62
                parent = parent?.parent()
            }
        }
        val best = scores.maxByOrNull { it.value }?.key
        // A paragraph run split over sections has its better half one level up.
        val root = best?.parent()?.takeIf { up -> scores.getOrDefault(up, 0.0) > scores.getValue(best) * 0.75 } ?: best
        val found = root?.let(::blocks).orEmpty()
        val length = found.sumOf { it.text.length }
        val blocks = if (structured != null && structured.sumOf { it.text.length } > length * 1.5) structured else found
        return Body(if (blocks.sumOf { it.text.length } < 280) emptyList() else blocks, image = image)
    }

    private fun isLocked(page: Document) = page.select("script[type=application/ld+json]").any {
        Regex(""""isAccessibleForFree"\s*:\s*"?false""", RegexOption.IGNORE_CASE).containsMatchIn(it.data())
    }

    /** Many outlets also publish the plain text of the article for search engines. */
    private fun structuredText(page: Document): List<Block>? {
        for (script in page.select("script[type=application/ld+json]")) {
            val data = script.data()
            if ("articleBody" !in data) continue
            val text = runCatching { find(if (data.trimStart().startsWith("[")) JSONArray(data) else JSONObject(data)) }.getOrNull() ?: continue
            val parts = Text.entities(text).split(Regex("\n+")).map { Text.plain(it) }.filter { it.length > 1 && !filler.containsMatchIn(it) }
            return parts.flatMap(::sentences).map { Block(Block.Kind.Text, it) }
        }
        return null
    }

    private fun find(json: Any?): String? = when (json) {
        is JSONObject -> json.optString("articleBody").ifEmpty { null } ?: json.keys().asSequence().firstNotNullOfOrNull { find(json.opt(it)) }
        is JSONArray -> (0 until json.length()).firstNotNullOfOrNull { find(json.opt(it)) }
        else -> null
    }

    /** Some outlets run the whole text together. Paragraphs of a few sentences are easier to read. */
    private fun sentences(text: String): List<String> {
        if (text.length < 900) return listOf(text)
        val out = ArrayList<String>()
        val part = StringBuilder()
        for (sentence in text.split(Regex("""(?<=[.!?।]["”’]?)\s+(?=["“‘]?[\p{Lu}\u0980-\u09FF])"""))) {
            part.append(sentence).append(' ')
            if (part.length > 320) {
                out += part.trim().toString()
                part.clear()
            }
        }
        if (part.isNotBlank()) out += part.trim().toString()
        return out
    }

    private fun blocks(root: Element): List<Block> {
        val out = ArrayList<Block>()
        val pictures = HashMap<String, Int>()
        fun show(element: Element) {
            val (url, caption, about) = picture(element) ?: return
            val at = pictures.putIfAbsent(url.substringBefore('?'), out.size)
            // Galleries come twice, and often only the second time with their captions.
            if (at == null) out += Block(Block.Kind.Picture, caption, url, about = about) else if (out[at].text.isEmpty()) out[at] = out[at].copy(text = caption)
        }
        fun list(element: Element) {
            val wordy = linkShare(element) < 0.4
            for (item in element.children()) {
                if (item.selectFirst("img") == null) {
                    if (wordy) add(out, Block.Kind.Point, item)
                    continue
                }
                // A gallery is a list of pictures. What stands inside a figure is its caption and not a point of the list.
                val words = item.clone().apply { select("figure,picture,img").remove() }
                val gallery = words.text().isBlank() && item.select("a:has(img)").all { imageFile.containsMatchIn(it.attr("href")) }
                if (gallery || wordy) item.select("figure").ifEmpty { item.select("img") }.forEach(::show)
                if (wordy) add(out, Block.Kind.Point, words)
            }
        }
        fun walk(element: Element) {
            for (child in element.children()) when (child.tagName()) {
                "p" -> add(out, Block.Kind.Text, child)
                "h2", "h3", "h4" -> if (child.text().length < 160) add(out, Block.Kind.Heading, child)
                "blockquote" -> add(out, Block.Kind.Quote, child)
                "ul", "ol" -> list(child)
                "figure", "img", "picture" -> show(child)
                "table", "video", "audio" -> Unit
                else -> if (child.children().isEmpty() && child.tagName() == "div" && child.text().length > 80) add(out, Block.Kind.Text, child) else walk(child)
            }
        }
        walk(root)
        // A heading with nothing under it introduced something that was left out.
        while (out.lastOrNull()?.kind == Block.Kind.Heading) out.removeAt(out.lastIndex)
        return out
    }

    private fun add(out: MutableList<Block>, kind: Block.Kind, element: Element) {
        val (text, marks) = words(element)
        if (text.length < 2 || filler.containsMatchIn(text) && text.length < 160) return
        if (text.length < 200 && linkShare(element) > 0.7) return
        if (out.lastOrNull()?.text == text) return
        out += Block(kind, text, marks = marks)
    }

    /** The words of an element with single spaces between them, and what is set apart in them. */
    private fun words(element: Element): Pair<String, List<Mark>> {
        val out = StringBuilder()
        val marks = ArrayList<Mark>()
        fun gap() { if (out.isNotEmpty() && out.last() != ' ') out.append(' ') }
        fun walk(node: Node) {
            if (node is TextNode) return node.wholeText.forEach { if (it.isWhitespace() || it == '\u00A0') gap() else if (it != '\u200B' && it != '\u00AD') out.append(it) }
            if (node !is Element) return
            if (node.isBlock || node.tagName() == "br") gap()
            val from = out.length
            node.childNodes().forEach(::walk)
            val url = if (node.tagName() == "a") node.attr("abs:href").takeIf { it.startsWith("https://") || it.startsWith("http://") } else null
            val kind = when (node.tagName()) { "b", "strong" -> Mark.Kind.Strong; "i", "em", "cite" -> Mark.Kind.Slanted; "a" -> if (url != null) Mark.Kind.Link else null; else -> null }
            // Spaces at either end stay outside.
            var to = out.length
            while (to > from && out[to - 1] == ' ') to--
            if (kind != null && to > from) marks += Mark(from, to, kind, url)
            if (node.isBlock) gap()
        }
        walk(element)
        return out.trimEnd().toString() to marks
    }

    private fun picture(element: Element): Triple<String, String, String?>? {
        val img = if (element.tagName() == "img") element else element.selectFirst("img") ?: return null
        val set = img.attr("srcset").ifEmpty { element.selectFirst("source[srcset]")?.attr("srcset").orEmpty() }
        val url = largest(set) ?: listOf("data-src", "src").map { img.attr("abs:$it") }.firstOrNull { it.startsWith("http") } ?: return null
        val width = img.attr("width").toIntOrNull()
        if (!url.startsWith("http") || width != null && width < 200 || ".svg" in url || ".gif" in url) return null
        val caption = caption(element)
        val about = listOf(img.attr("alt"), element.selectFirst("figcaption")?.text().orEmpty()).map { it.trim() }.firstOrNull { it.isNotEmpty() && it != caption }
        return Triple(url, caption, about)
    }

    /** What the publisher shows below a picture. Some hide a description in the caption and put the credit in small print after it. */
    private fun caption(element: Element): String {
        val said = element.selectFirst("figcaption")
        val credit = element.selectFirst("small[class*=caption]")?.text()?.trim().orEmpty()
        val hidden = said != null && hiding.containsMatchIn(said.attr("style"))
        return if (credit.isNotEmpty() && (said == null || hidden)) credit else listOf(said?.text()?.trim().orEmpty(), credit).filter { it.isNotEmpty() }.distinct().joinToString(" · ")
    }

    private fun largest(set: String): String? = set.split(Regex(""",\s+""")).mapNotNull { part ->
        val words = part.trim().split(' ')
        val width = words.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: return@mapNotNull null
        if (words[0].startsWith("http")) words[0] to width else null
    }.filter { it.second <= 1400 }.maxByOrNull { it.second }?.first

    private fun linkShare(element: Element): Double {
        val all = element.text().length
        return if (all == 0) 1.0 else element.select("a").sumOf { it.text().length }.toDouble() / all
    }
}
