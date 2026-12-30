package com.shayor.anews.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private val Loading = background(6, "feeds")
private val Editing = background(1, "edition")

/** Everything the app knows. Screens watch its flows; whatever changes them happens away from the main thread. */
class Repository(context: Context, private val prefs: PrefStore, private val scope: CoroutineScope) {
    val http: OkHttpClient = httpClient(File(context.cacheDir, "feeds"))
    val store = Store(context)
    val aniList = AniList(http)
    private val mangaDex = MangaDex(http)
    private val arcs = Arcs(http)

    private val _follows = MutableStateFlow<Map<Int, Follow>?>(null)
    /** Null until they have been read from the phone. */
    val follows: StateFlow<Map<Int, Follow>?> = _follows
    private val _events = MutableStateFlow<List<Event>>(emptyList())
    val events: StateFlow<List<Event>> = _events
    private val _edition = MutableStateFlow<Edition?>(null)
    val edition: StateFlow<Edition?> = _edition
    private val _front = MutableStateFlow<Front?>(null)
    val front: StateFlow<Front?> = _front
    private val _frontAt = MutableStateFlow(0L)
    /** When the catalogue said what is in [front]. */
    val frontAt: StateFlow<Long> = _frontAt
    /** Whether the catalogue answered when it was last asked. The feeds may well have, all the same. */
    @Volatile var catalogued = true
        private set
    private val _week = MutableStateFlow<List<Airing>?>(null)
    val week: StateFlow<List<Airing>?> = _week
    private val _offline = MutableStateFlow(false)
    /** Whether the last look at the catalogue or the feeds failed. */
    val offline: StateFlow<Boolean> = _offline
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    /** Told about stories nobody has seen yet, and about what changed for a followed title. Set once, by the alerts. */
    var onFresh: suspend (List<Story>) -> Unit = {}
    var onEvent: suspend (Event) -> Unit = {}

    private val stories = MutableStateFlow<Map<String, Story>?>(null)
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    private val single = Mutex()
    private val syncing = Mutex()
    private val writing = Mutex()
    @Volatile private var refreshedAt = 0L
    @Volatile private var chaptersAt = 0L

    init {
        // Each part of the first screen is read on its own, so none waits for another.
        scope.launch(Dispatchers.IO) { _follows.value = store.follows().associateBy { it.id }; dirty.trySend(Unit) }
        scope.launch(Dispatchers.IO) { _events.value = store.events() }
        scope.launch(Dispatchers.IO) { kept(FRONT)?.let { (json, time) -> val old = AniList.readFront(json); if (_front.compareAndSet(null, old)) _frontAt.value = time } }
        scope.launch(Dispatchers.IO) { kept(WEEK)?.let { (json, _) -> _week.update { it ?: AniList.readWeek(json) } } }
        scope.launch(Dispatchers.IO) {
            val old = store.since(System.currentTimeMillis() - 7 * DAY).associateBy { it.url }
            stories.update { old + it.orEmpty() }
            dirty.trySend(Unit)
        }
        scope.launch(Editing) {
            for (signal in dirty) {
                if (stories.value == null || _follows.value == null) continue
                _edition.value = make()
                delay(500) // changes come in bursts, and one new edition per burst is enough
            }
        }
    }

    private fun kept(key: String): Pair<JSONObject, Long>? = store.answer(key)?.let { (json, time) -> runCatching { JSONObject(json) to time }.getOrNull() }

    /** Follows once they are loaded, for work that may start before that. */
    suspend fun followsNow(): Map<Int, Follow> = follows.first { it != null }!!

    // The catalogue

    private suspend fun loadFront(force: Boolean) = answer(FRONT, if (force) MINUTE else 2 * HOUR, { aniList.front(Season.now()) }) { _front.value = AniList.readFront(it); _frontAt.value = System.currentTimeMillis() }

    private suspend fun loadWeek(force: Boolean) {
        val from = startOf(LocalDate.now())
        // Kept under one name, but a schedule that was made yesterday starts on the wrong day.
        val stale = (kept(WEEK)?.second ?: 0) < from
        answer(WEEK, if (stale) 0 else if (force) 5 * MINUTE else 2 * HOUR, { aniList.week(from, from + 7 * DAY) }) { _week.value = AniList.readWeek(it) }
    }

    /** Schedules of days that were looked up, for as long as the app runs. */
    private val looked = java.util.concurrent.ConcurrentHashMap<LocalDate, Pair<List<Airing>, Long>>()

    /** The episodes of each day from [first] to [last], a few days at a time, in the past or the future. Fails if they can't be reached. */
    fun schedule(first: LocalDate, last: LocalDate): Flow<Map<LocalDate, List<Airing>>> = flow {
        val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()
        val now = System.currentTimeMillis()
        val known = days.mapNotNull { day -> looked[day]?.takeIf { now - it.second < 30 * MINUTE }?.let { day to it.first } }.toMap()
        if (known.isNotEmpty()) emit(known)
        // One answer holds two hundred episodes, which is enough for five days of the busiest season.
        for (part in days.filter { it !in known }.chunked(5)) {
            val by = AniList.readWeek(aniList.week(startOf(part.first()), startOf(part.last().plusDays(1)))).groupBy { dayOf(it.at) }
            val found = part.associateWith { by[it].orEmpty() }
            found.forEach { (day, slots) -> looked[day] = slots to now }
            emit(found)
        }
    }.flowOn(Dispatchers.IO)

    /** Asks again if what is kept is older than [age], and passes on what came. */
    private suspend fun answer(key: String, age: Long, ask: suspend () -> JSONObject, use: (JSONObject) -> Unit) {
        val now = System.currentTimeMillis()
        val old = withContext(Dispatchers.IO) { store.answer(key) }
        if (old != null && now - old.second < age) return
        val json = ask()
        withContext(Dispatchers.Default) {
            use(json)
            store.keepAnswer(key, json.toString(), now)
        }
    }

    /** What is known about a title at once, then what the catalogue says now. */
    fun detail(id: Int): Flow<Result<Detail>> = flow {
        val old = kept("detail2:$id")
        if (old != null) emit(Result.success(AniList.readDetail(old.first)))
        if (old != null && System.currentTimeMillis() - old.second < 3 * HOUR) return@flow
        try {
            val json = aniList.detail(id)
            store.keepAnswer("detail2:$id", json.toString(), System.currentTimeMillis())
            emit(Result.success(AniList.readDetail(json)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (old == null) emit(Result.failure(e))
        }
    }.flowOn(Dispatchers.IO)

    /** The seasons and films a title belongs to, in order. They change rarely, so they are kept for days, and for all of them at once. */
    fun parts(id: Int): Flow<List<Part>> = flow {
        val old = kept("family:$id")
        if (old != null) emit(parts(old.first.optJSONArray("titles").objects().map(Title::read)))
        if (old != null && System.currentTimeMillis() - old.second < 3 * DAY) return@flow
        try {
            val family = aniList.family(id)
            val json = JSONObject().put("titles", JSONArray(family.map { it.write() })).toString()
            for (one in family) store.keepAnswer("family:${one.id}", json, System.currentTimeMillis())
            emit(parts(family))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The page is whole without them, and the next visit asks again.
        }
    }.flowOn(Dispatchers.IO)

    /** The seasons inside a long show. Only looked for where there are enough episodes, and then kept for a week. */
    fun run(title: Title): Flow<Run> = flow {
        val out = Follow(title).released(System.currentTimeMillis())
        if (title.kind != Kind.Anime || title.format != "TV" || out < Arcs.LONG) return@flow
        fun read(json: JSONObject) = Arcs.run(json.optString("table"), Arcs.aired(json.optJSONArray("episodes") ?: JSONArray()), title, out)
        val old = kept("run:${title.id}")
        if (old != null) emit(read(old.first))
        if (old != null && System.currentTimeMillis() - old.second < (if (old.first.optString("table").isEmpty()) DAY else 7 * DAY)) return@flow
        // Either is of use without the other.
        val table = orNull { arcs.table(title) }
        val episodes = orNull { arcs.episodes(title) }
        if (table == null && episodes == null) return@flow
        val json = JSONObject().put("table", table ?: old?.first?.optString("table").orEmpty()).put("episodes", (if (episodes != null) slim(episodes) else null) ?: old?.first?.optJSONArray("episodes") ?: JSONArray())
        store.keepAnswer("run:${title.id}", json.toString(), System.currentTimeMillis())
        emit(read(json))
    }.flowOn(Dispatchers.IO)

    /** Only what is used of each episode, since there can be more than a thousand. */
    private fun slim(all: JSONArray) = JSONArray(all.objects().map { JSONObject().put("season", it.optInt("season")).put("name", it.text("name")).put("airstamp", it.text("airstamp")) })

    private suspend fun <T> orNull(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // Follows

    private suspend fun edit(change: (Map<Int, Follow>) -> Map<Int, Follow>) = writing.withLock {
        val before = followsNow()
        val after = change(before)
        if (after == before) return@withLock
        _follows.value = after
        withContext(Dispatchers.IO) {
            store.keep(after.values.filter { before[it.id] != it })
            (before.keys - after.keys).forEach(store::drop)
        }
        dirty.trySend(Unit)
    }

    suspend fun follow(title: Title) = follow(listOf(title))

    suspend fun follow(titles: List<Title>) {
        val now = System.currentTimeMillis()
        edit { all -> titles.associate { it.id to Follow(it, if (it.airing) Shelf.Current else Shelf.Planned, added = now, changed = now) } + all }
        // The first look only notes how things stand, so that later ones can tell what is new.
        runCatching { sync(titles.mapTo(HashSet()) { it.id }) }
    }

    suspend fun unfollow(id: Int) = edit { it - id }
    suspend fun change(id: Int, change: (Follow) -> Follow) = edit { all -> all[id]?.let { all + (id to change(it).copy(changed = System.currentTimeMillis())) } ?: all }
    /** The alert for an episode that had aired has been dealt with. */
    suspend fun settle(id: Int) = edit { all -> all[id]?.let { all + (id to it.copy(owed = 0, owedAt = 0)) } ?: all }
    suspend fun put(back: Follow) = edit { it + (back.id to back) }

    /** Takes over an AniList member's public lists. What is already followed here stays as it is. */
    suspend fun import(name: String): Int = take(aniList.lists(name))

    /** Takes over what a list file holds, in the same way. */
    suspend fun import(kept: List<Kept>, onShare: (Float) -> Unit): Int {
        val rest = kept.filter { it.whole == null }
        return take(kept.mapNotNull { it.whole } + if (rest.isEmpty()) emptyList() else aniList.kept(rest, onShare))
    }

    /** How many were new, or -1 if there was nothing to take. */
    private suspend fun take(found: List<Follow>): Int {
        if (found.isEmpty()) return -1
        val had = followsNow().keys
        edit { found.associateBy { f -> f.id } + it }
        return found.count { it.id !in had }
    }

    /** Brings followed titles up to date: next episodes, new chapters and sequels. */
    suspend fun sync(only: Set<Int>? = null) = syncing.withLock {
        val mine = followsNow().values.filter { only == null || it.id in only }
        if (mine.isEmpty()) return@withLock
        val states = aniList.states(mine.map { it.id }).associateBy { it.first.id }
        val events = ArrayList<Event>()
        val now = System.currentTimeMillis()
        edit { all ->
            all.mapValues { (id, follow) ->
                val (title, sequels) = states[id] ?: return@mapValues follow
                val known = follow.sequels
                if (known != null) sequels.filter { it.id !in known }.forEach { next ->
                    events += Event("sequel:${next.id}", Event.Sort.Announcement, next.id, next.name, "A sequel to ${title.name} has been announced", next.cover, null, now)
                }
                follow.renewed(title, now).copy(sequels = sequels.mapTo(HashSet()) { it.id }.apply { addAll(known.orEmpty()) })
            }
        }
        val manga = followsNow().values.filter { (only == null || it.id in only) && it.title.kind == Kind.Manga && it.shelf != Shelf.Done && it.title.format != "NOVEL" }
        if (only != null || now - chaptersAt > 20 * MINUTE) {
            if (only == null) chaptersAt = now
            for (follow in manga) runCatching { chapters(follow)?.let(events::add) }.onFailure { if (it is CancellationException) throw it }
        }
        events.forEach { onEvent(it) }
    }

    private suspend fun chapters(follow: Follow): Event? {
        delay(220) // MangaDex allows five requests a second
        val dex = follow.dex ?: mangaDex.find(follow.title)
        val newest = if (dex.isEmpty()) null else mangaDex.latest(dex).firstOrNull()
        edit { all -> all[follow.id]?.let { all + (it.id to it.copy(dex = dex, chapter = newest?.number ?: it.chapter, chapterAt = newest?.at ?: it.chapterAt, chapterUrl = newest?.url)) } ?: all }
        if (newest == null || follow.chapter == null || (newest.number.toFloatOrNull() ?: 0f) <= (follow.chapter.toFloatOrNull() ?: 0f)) return null
        return Event("ch:${follow.id}:${newest.number}", Event.Sort.Chapter, follow.id, follow.title.name, newest.news, follow.title.cover, newest.url, newest.at)
    }

    // Events

    /** Notes something the reader is told about. False if it was told before. */
    suspend fun tell(event: Event): Boolean = withContext(Dispatchers.IO) {
        store.tell(event).also { new -> if (new) _events.update { (listOf(event) + it).sortedByDescending { e -> e.time } } }
    }

    fun seen() {
        if (_events.value.none { !it.seen }) return
        _events.update { all -> all.map { if (it.seen) it else it.copy(seen = true) } }
        scope.launch(Dispatchers.IO) { store.seen() }
    }

    // News

    private fun make(): Edition {
        val now = System.currentTimeMillis()
        val on = prefs.now.sources.mapTo(HashSet()) { it.id }
        val names = _follows.value.orEmpty().values.map { it.id to Match.names(it.title) }
        val clusters = Clusters.build(stories.value.orEmpty().values.filter { it.source in on }).map { cluster ->
            val about = if (names.isEmpty()) emptySet() else names.filter { (_, of) -> cluster.stories.any { Match.mentions(it.title, of) } }.mapTo(HashSet()) { it.first }
            if (about.isEmpty()) cluster else cluster.copy(about = about)
        }.sortedByDescending { it.newest }
        return Edition(clusters, Clusters.top(clusters, now), now)
    }

    /** Called when the reader switches sources, which changes what is shown without anything arriving. */
    fun redraw() {
        dirty.trySend(Unit)
    }

    /** Loads every feed at once and returns the new stories, or null if no outlet could be reached. */
    private suspend fun loadNews(): List<Story>? = coroutineScope {
        val now = System.currentTimeMillis()
        val gate = Semaphore(6)
        val results = prefs.now.sources.map { source ->
            async(Loading) {
                gate.withPermit {
                    try {
                        val found = http.fetch(Request.Builder().url(source.feed).header("User-Agent", BROWSER).cacheControl(ASK).build(), Loading) { FeedParser.parse(it.body.byteStream(), source, now).stories }
                        accept(found.filter { now - it.time < 10 * DAY })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null // one outlet being down must not stop the others
                    }
                }
            }
        }.awaitAll()
        if (results.isNotEmpty() && results.all { it == null }) null else results.filterNotNull().flatten()
    }

    private fun accept(found: List<Story>): List<Story> {
        val fresh = store.merge(found)
        stories.update { old ->
            val next = HashMap(old.orEmpty())
            for (story in found) next[story.url]?.let { next[story.url] = it.copy(title = story.title, summary = story.summary, image = story.image ?: it.image) }
            for (story in fresh) next[story.url] = story
            next
        }
        dirty.trySend(Unit)
        return fresh
    }

    /** Some feeds come without pictures. The page of the story names one for sharing, in its first few kilobytes. */
    private suspend fun findPictures() = coroutineScope {
        val gate = Semaphore(4)
        store.bare(System.currentTimeMillis() - 3 * DAY).forEach { story ->
            launch(Loading) {
                gate.withPermit {
                    val image = try {
                        http.fetch(Request.Builder().url(story.url).header("User-Agent", BROWSER).build(), Loading) { response ->
                            val head = response.peekBody(120_000).string()
                            shared.find(head)?.value?.let { tag -> content.find(tag)?.groupValues?.get(1) }?.let(Text::betterImage)?.takeIf { it.startsWith("https://") }
                        }
                    } catch (e: Refused) {
                        null
                    } catch (e: IOException) {
                        return@withPermit // tried again next time
                    }
                    store.setImage(story.url, image)
                    if (image != null) edit(story.url) { it.copy(image = image) }
                }
            }
        }
    }

    private fun edit(url: String, change: (Story) -> Story) {
        stories.update { all -> all?.get(url)?.let { all + (url to change(it)) } ?: all }
        dirty.trySend(Unit)
    }

    suspend fun story(id: Long): Story? = stories.value?.values?.find { it.id == id } ?: withContext(Dispatchers.IO) { store.byId(id) }

    /** Stories on the phone with all the words of [text], from the outlets that are switched on. What several tell is there once. */
    suspend fun search(text: String): List<Story> = withContext(Dispatchers.IO) {
        val on = prefs.now.sources.mapTo(HashSet()) { it.id }
        val edition = _edition.value
        store.search(text.split(' ').filter { it.isNotBlank() }).filter { it.source in on || it.saved }.distinctBy { edition?.cluster(it.id)?.key ?: it.id }
    }

    suspend fun setSaved(story: Story, saved: Boolean) {
        withContext(Dispatchers.IO) { store.setSaved(story.url, if (saved) System.currentTimeMillis() else 0) }
        edit(story.url) { it.copy(saved = saved) }
        if (saved) body(story) // so it can be read without a connection
    }

    suspend fun setRead(story: Story) {
        withContext(Dispatchers.IO) { store.setRead(story.url, System.currentTimeMillis()) }
        edit(story.url) { it.copy(read = true) }
    }

    /** The readable text of a story, from the phone if it was opened before. Null when it couldn't be loaded. */
    suspend fun body(story: Story): Body? = withContext(Dispatchers.IO) {
        val text = store.body(story.url)
        val kept = text?.let { runCatching { Body.read(it) }.getOrNull() }
        if (kept != null && Body.isCurrent(text)) return@withContext kept
        try {
            val body = http.fetch(Request.Builder().url(story.url).header("User-Agent", BROWSER).header("Accept", "text/html").build()) { Reader.extract(it.body.string(), it.request.url.toString()) }
            if (body.blocks.isEmpty() && kept != null) return@withContext kept
            if (body.blocks.isNotEmpty() || body.locked) store.keepBody(story.url, body.write())
            body
        } catch (e: CancellationException) {
            throw e
        } catch (e: Refused) {
            // The publisher answered and said no. That is its choice, not a fault in the connection.
            kept ?: if (e.code in 400..499) Body(emptyList()) else null
        } catch (e: Exception) {
            kept
        }
    }

    // All of it

    /**
     * Brings everything up to date. The parts run side by side and show as they arrive. Returns the number of new stories, or
     * -1 when nothing could be reached.
     */
    suspend fun refresh(force: Boolean = false): Int = single.withLock {
        if (!force && System.currentTimeMillis() - refreshedAt < 3 * MINUTE) return@withLock 0
        _busy.value = true
        try {
            coroutineScope {
                val catalogue = async { attempt { loadFront(force) } }
                val schedule = async { attempt { loadWeek(force) } }
                val mine = async { attempt { sync() } }
                val fresh = loadNews()
                catalogued = catalogue.await()
                schedule.await()
                mine.await()
                val reached = fresh != null
                _offline.value = !reached
                if (reached) refreshedAt = System.currentTimeMillis()
                if (!fresh.isNullOrEmpty()) onFresh(fresh)
                scope.launch(Loading) {
                    attempt { findPictures() }
                    store.prune(System.currentTimeMillis())
                }
                fresh?.size ?: -1
            }
        } finally {
            _busy.value = false
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private companion object {
        const val FRONT = "front"
        const val WEEK = "week"
        /** Always asks the server whether anything changed, but doesn't load it again if not. */
        val ASK: CacheControl = CacheControl.Builder().maxAge(0, TimeUnit.SECONDS).build()
        val shared = Regex("""<meta[^>]*(?:og:image|twitter:image)["'][^>]*>""", RegexOption.IGNORE_CASE)
        val content = Regex("""content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    }
}
