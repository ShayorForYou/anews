package com.shayor.anews.data

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Recognises when several outlets report the same event. Headlines and summaries become weighted word lists in which rare
 * words count for more, and stories whose lists are close enough are put together.
 */
object Clusters {
    private const val WINDOW = 36 * HOUR
    private const val NEAR = 0.34f
    private const val NEAR_SAME_SOURCE = 0.42f

    private val split = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val common = (
        "the a an and or but of in on at to for from by with as is are was were be been has have had it its this that these those he she they his her their " +
            "you your we our i not no new says say said after over more than how why what who when where will would could can may about into out up down amid " +
            "against off all just now first last one two year years day days week month today live update updates news video watch latest report reports " +
            "us uk former set make made get gets back people world some other most here there been being during while before between under " +
            "anime manga season episode trailer visual announced reveals"
        ).split(' ').toHashSet()

    fun words(text: String): List<String> = text.lowercase().replace("’s", "").replace("'s", "").split(split)
        .filter { (it.length > 2 || it.length == 2 && it[0].isDigit()) && it !in common }
        .map { if (it.length > 4 && it.endsWith('s') && !it.endsWith("ss")) it.dropLast(1) else it }

    private class Vector(val story: Story, val weights: Map<String, Float>)

    fun build(stories: List<Story>): List<Cluster> {
        if (stories.isEmpty()) return emptyList()
        val counted = stories.map { story ->
            val counts = HashMap<String, Float>()
            words(story.title).forEach { counts[it] = 1f }
            words(Text.shorten(story.summary, 200)).forEach { counts.putIfAbsent(it, 0.35f) }
            counts
        }
        val seen = HashMap<String, Int>()
        counted.forEach { it.keys.forEach { word -> seen.merge(word, 1, Int::plus) } }
        val total = stories.size.toFloat()
        val vectors = stories.mapIndexed { i, story ->
            val weights = counted[i].mapValuesTo(HashMap()) { (word, weight) -> weight * ln(1f + total / seen.getValue(word)) }
            val length = sqrt(weights.values.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-6f)
            weights.entries.forEach { it.setValue(it.value / length) }
            Vector(story, weights)
        }.sortedByDescending { it.story.time }

        // Comparing every pair would be slow. Only groups that share a fairly rare word are worth a look.
        val groups = ArrayList<MutableList<Vector>>()
        val index = HashMap<String, MutableList<Int>>()
        for (vector in vectors) {
            var best = -1
            var bestScore = 0f
            val candidates = HashSet<Int>()
            for (word in vector.weights.keys) if (seen.getValue(word) < 60) index[word]?.let(candidates::addAll)
            for (candidate in candidates) {
                val group = groups[candidate]
                val first = group[0]
                if (first.story.time - vector.story.time > WINDOW) continue
                val toFirst = similarity(first, vector)
                if (toFirst < NEAR * 0.55f) continue // stops one group from swallowing another through a chain of neighbours
                var score = toFirst
                var same = first.story.source == vector.story.source
                for (i in 1 until group.size) {
                    score = maxOf(score, similarity(group[i], vector))
                    same = same || group[i].story.source == vector.story.source
                }
                if (score > bestScore && score >= if (same) NEAR_SAME_SOURCE else NEAR) {
                    best = candidate
                    bestScore = score
                }
            }
            if (best < 0) {
                best = groups.size
                groups += ArrayList<Vector>(2)
            }
            groups[best] += vector
            for (word in vector.weights.keys) index.getOrPut(word) { ArrayList(2) }.let { if (best !in it) it += best }
        }
        return groups.map { group -> cluster(group.map { it.story }) }
    }

    private fun similarity(a: Vector, b: Vector): Float {
        val (small, large) = if (a.weights.size < b.weights.size) a.weights to b.weights else b.weights to a.weights
        var sum = 0f
        for ((word, weight) in small) large[word]?.let { sum += weight * it }
        return sum
    }

    private fun cluster(stories: List<Story>): Cluster {
        val newest = stories.maxOf { it.time }
        val lead = stories.maxBy { story ->
            val picture = if (story.image != null) 3f else 0f
            val words = if (story.summary.length > 60) 1f else 0f
            picture + words - (newest - story.time) / (6f * HOUR)
        }
        return Cluster(lead, listOf(lead) + stories.filter { it !== lead })
    }

    /** Coverage by many outlets counts most, then freshness, then whether the reader follows what it is about. */
    fun score(cluster: Cluster, now: Long): Double {
        val coverage = 1 + 2.0 * ln(cluster.sources.size.toDouble())
        val age = (now - cluster.newest).coerceAtLeast(0) / HOUR.toDouble()
        val fresh = 0.5.pow(age / 14)
        val interest = (if (cluster.about.isNotEmpty()) 1.8 else 1.0) * if (cluster.lead.topic == Topic.Announced || cluster.lead.topic == Topic.Trailers) 1.35 else 0.85
        val picture = if (cluster.lead.image != null) 1.3 else 0.6
        return coverage * fresh * interest * picture
    }

    /** The stories that matter most, without one outlet taking all the places. */
    fun top(clusters: List<Cluster>, now: Long, size: Int = 7): List<Cluster> {
        val perSource = HashMap<String, Int>()
        val picked = ArrayList<Cluster>()
        for ((cluster, _) in clusters.filter { now - it.newest < 2 * DAY }.map { it to score(it, now) }.sortedByDescending { it.second }) {
            if (picked.size == size) break
            if ((perSource[cluster.lead.source] ?: 0) >= 3) continue
            perSource.merge(cluster.lead.source, 1, Int::plus)
            picked += cluster
        }
        return picked
    }

    /** Whether two headlines are about the same thing, for telling if an alert would repeat an earlier one. */
    fun alike(a: String, b: String): Boolean {
        val first = words(a).toSet()
        val second = words(b).toSet()
        if (first.isEmpty() || second.isEmpty()) return a == b
        val shared = first.count { it in second }
        return shared >= 2 && shared >= 0.4 * minOf(first.size, second.size)
    }
}
