package com.shayor.anews

import com.shayor.anews.ui.kit.Own
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.shayor.anews.alerts.Schedule
import com.shayor.anews.data.Event
import com.shayor.anews.data.Follow
import com.shayor.anews.data.Kept
import com.shayor.anews.data.Kind
import com.shayor.anews.data.ListFile
import com.shayor.anews.data.MINUTE
import com.shayor.anews.data.Prefs
import com.shayor.anews.data.Shelf
import com.shayor.anews.data.Refused
import com.shayor.anews.data.Repository
import com.shayor.anews.data.Story
import com.shayor.anews.data.Title
import com.shayor.anews.data.Updates
import com.shayor.anews.data.Wish
import com.shayor.anews.ui.Look
import com.shayor.anews.ui.Navigator
import com.shayor.anews.ui.Page
import com.shayor.anews.ui.kit.Refreshed
import com.shayor.anews.ui.kit.Tone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How many titles share the stage of Home. */
const val STAGED = 6

/** A short message at the top of the screen, with something to do about it, or an [event] to open. */
@Immutable
class Notice(val text: String, val action: String? = null, val event: Event? = null, val onAction: () -> Unit = {})

@Stable
class AppModel(app: Application) : AndroidViewModel(app) {
    private val anews = app as AnewsApp
    val repository = anews.repository
    private val store = anews.prefs
    val prefs: StateFlow<Prefs> = store.flow
    val navigator = Navigator()
    var notice by mutableStateOf<Notice?>(null)

    /** Once the connection is back, what was missed is made up for at once. */
    private val online = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { viewModelScope.launch { if (repository.offline.value) returned() } }
    }

    /** Marks the reader has just made. They show at once, before the next edition carries them. */
    private val saves = mutableStateMapOf<Long, Boolean>()
    private val reads = mutableStateMapOf<Long, Boolean>()

    val saved: StateFlow<List<Story>?> =
        repository.edition.map { repository.store.saved() }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        // Several can come at once. Each has its time, and what the reader does in between goes first.
        viewModelScope.launch {
            anews.alerts.banner.collect { event ->
                val mine = Notice(event.text, event = event) { open(event) }
                withTimeoutOrNull(8000) { snapshotFlow { notice }.first { it == null } }
                notice = mine
                withTimeoutOrNull(8000) { snapshotFlow { notice }.first { it !== mine } }
                delay(250)
            }
        }
        if (store.now.welcomed) Schedule.apply(app, store.now)
        runCatching { network.registerDefaultNetworkCallback(online) }
    }

    private val network get() = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    override fun onCleared() {
        runCatching { network.unregisterNetworkCallback(online) }
    }

    fun returned() {
        // Whoever comes back after a while finds something else on the stage.
        if (SystemClock.elapsedRealtime() - turnedAt > 30 * MINUTE && store.turn != turn) turn(store.turn)
        viewModelScope.launch {
            launch { checkVersion() }
            anews.alerts.episodes()
            if (repository.refresh() >= 0) prepare()
        }
    }

    val currentVersion get() = anews.updates.current
    /** A newer version of the app, if there is one. */
    val newVersion: StateFlow<String?> = anews.updates.latest

    private suspend fun checkVersion() {
        anews.updates.check()
        val version = newVersion.value ?: return
        if (anews.updates.tell(version)) notice = Notice("Anews $version is out", "Get it") { getVersion() }
    }

    fun getVersion() = browse(Updates.PAGE)

    /** The picture that is looked at closely. */
    var looking by mutableStateOf<Look?>(null)

    /** Whose turn it is on the stage of Home. It moves on with every refresh and every new opening of the app. */
    var turn by mutableIntStateOf(store.turn)
        private set
    private var turnedAt = SystemClock.elapsedRealtime()
    private var preparing: Job? = null

    private fun turn(to: Int) {
        turn = to
        turnedAt = SystemClock.elapsedRealtime()
    }

    /** Fetches the pictures for the next turn ahead of time. Only then does it count, so without a connection the stage is never bare. */
    private fun prepare() {
        val next = turn + 1
        if (store.turn == next || preparing?.isActive == true) return
        preparing = viewModelScope.launch(Dispatchers.Default) {
            delay(4000) // what is on screen comes first
            val titles = repository.front.value?.stage(next, STAGED) ?: return@launch
            val context = getApplication<Application>()
            val loader = SingletonImageLoader.get(context)
            val there = !mayLoadPictures(store.now.saver) || titles.all { title ->
                loader.execute(ImageRequest.Builder(context).data(title.cover).size(32).memoryCachePolicy(CachePolicy.DISABLED).build()) is SuccessResult
            }
            if (there) store.turn = next
        }
    }

    /** Refreshes and says what came of it. Whatever is slow goes on loading instead of keeping the reader waiting. */
    suspend fun refresh(): Refreshed {
        val work = viewModelScope.async { repository.refresh(force = true) }
        val fresh = withTimeoutOrNull(8000) { work.await() }
        if (fresh != null && fresh >= 0) {
            preparing?.cancel()
            turn(turn + 1)
            prepare()
        }
        return when {
            fresh == null -> Refreshed("Still checking")
            fresh < 0 -> Refreshed("No connection", ok = false)
            !repository.catalogued -> Refreshed("AniList is busy", ok = false)
            fresh == 0 -> Refreshed("New picks")
            else -> Refreshed(if (fresh == 1) "1 new story" else "$fresh new stories")
        }
    }

    /** Leaves the welcome screen with what was picked there. */
    fun start(titles: List<Title>) {
        change { it.copy(welcomed = true) }
        if (titles.isNotEmpty()) anews.scope.launch { repository.follow(titles) }
    }

    // Titles

    fun open(title: Title, from: Rect? = null) = navigator.open(Page.About(title.id, title), from)
    fun openTitle(id: Int) = navigator.open(Page.About(id, null), null)

    /** The title whose page should go to its newest chapter, until it has. */
    var seeking by mutableStateOf<Int?>(null)

    fun openChapter(id: Int, from: Rect? = null) {
        seeking = id
        navigator.open(Page.About(id, null), from)
    }

    /** The title the reader is about to take off their list. It leaves only once they have said so, since their place in it goes too. */
    var leaving by mutableStateOf<Follow?>(null)

    fun toggleFollow(title: Title) {
        val had = repository.follows.value?.get(title.id)
        if (had != null) leaving = had else anews.scope.launch {
            repository.follow(title)
            notice = Notice("${title.name} is on your list")
        }
    }

    fun unfollow(had: Follow) {
        leaving = null
        anews.scope.launch {
            repository.unfollow(had.id)
            notice = Notice("${had.title.name} is off your list", "Undo") { anews.scope.launch { repository.put(had) } }
        }
    }

    fun change(follow: Follow, edit: (Follow) -> Follow) {
        anews.scope.launch { repository.change(follow.id, edit) }
    }

    /** Shows an alert as it will look, for the reader to see that alerts arrive. */
    fun rehearse(title: Title) { viewModelScope.launch { anews.alerts.rehearse(title) } }

    /** The theme that is being made or changed. */
    var styling by mutableStateOf<Own?>(null)

    /** The title whose place is being typed in. */
    var placing by mutableStateOf<Follow?>(null)

    /** Notes how far the reader is. If that puts the title on another shelf, they are told, and can take it back. */
    fun setProgress(follow: Follow, value: Int) = shift(follow) { it.reached(value.coerceIn(0, it.most(System.currentTimeMillis()) ?: Int.MAX_VALUE)) }

    /** Puts a title on another shelf, and says what came of it. */
    fun move(follow: Follow, to: Shelf) = shift(follow) { it.moved(to, System.currentTimeMillis()) }

    private fun shift(follow: Follow, edit: (Follow) -> Follow) {
        anews.scope.launch {
            val before = repository.followsNow()[follow.id] ?: return@launch
            repository.change(follow.id, edit)
            val after = repository.followsNow()[follow.id] ?: return@launch
            if (after.shelf == before.shelf) return@launch
            val unit = after.title.kind.unit
            val place = when {
                after.progress == before.progress -> ""
                after.progress == 0 -> ", from the start"
                after.progress - before.progress == 1 -> " with $unit ${after.progress}"
                after.title.total == after.progress -> ", all ${after.progress} marked"
                else -> " at $unit ${after.progress}"
            }
            notice = Notice("Moved to ${after.shelf.label(after.title.kind)}$place", "Undo") {
                anews.scope.launch { repository.change(follow.id) { it.copy(shelf = before.shelf, progress = before.progress) } }
            }
        }
    }

    // Stories

    fun isSaved(story: Story) = saves[story.id] ?: story.saved
    fun isRead(story: Story) = reads[story.id] ?: story.read
    fun open(story: Story, from: Rect? = null) = navigator.open(Page.Article(story), from)

    fun openStory(id: Long) {
        viewModelScope.launch { repository.story(id)?.let { open(it) } }
    }

    fun read(story: Story) {
        if (reads.put(story.id, true) != true) viewModelScope.launch { repository.setRead(story) }
    }

    fun toggleSaved(story: Story) {
        val saved = !isSaved(story)
        saves[story.id] = saved
        anews.scope.launch { repository.setSaved(story, saved) } // outlives the screen, so the text is still fetched
    }

    fun open(event: Event, from: Rect? = null) {
        if (event.sort == Event.Sort.Chapter) return openChapter(event.titleId, from)
        if (event.sort != Event.Sort.News) return navigator.open(Page.About(event.titleId, null), from)
        viewModelScope.launch {
            val story = event.key.removePrefix("news:").toLongOrNull()?.let { repository.story(it) }
            if (story != null) open(story, from) else event.url?.let(::browse)
        }
    }

    // Settings

    /** Changes a setting, and whatever runs in the background because of it. */
    fun change(edit: (Prefs) -> Prefs) {
        val before = store.now
        store.update(edit)
        val after = store.now
        if (before.refresh != after.refresh || before.digest != after.digest || !before.welcomed && after.welcomed) Schedule.apply(getApplication(), after)
        if (before.switched != after.switched) {
            repository.redraw()
            if ((after.sources - before.sources.toSet()).isNotEmpty()) viewModelScope.launch { repository.refresh(force = true) }
        }
    }

    // Bringing a list along. It is held here so that it goes on while the reader looks around.

    var bringing by mutableStateOf(Bringing())
        private set

    /** Opens the file the reader has chosen and looks at what is in it. Nothing is taken over yet. */
    fun choose(uri: Uri) {
        if (bringing.share != null) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (name, size) = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null }
                }.getOrNull() ?: ((uri.lastPathSegment ?: "File") to 0L)
            }
            val kept = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openInputStream(uri)?.use(ListFile::read) }.getOrNull() }
            bringing = if (kept == null) Bringing(said = "$name isn’t a list from Anews, AniList or MyAnimeList", failed = true) else Bringing(Bringing.File(name, size, kept))
        }
    }

    /** Writes the whole list to a file the reader has chosen a place for. */
    fun keepCopy(to: Uri) {
        viewModelScope.launch {
            val all = repository.followsNow().values
            val done = withContext(Dispatchers.IO) {
                runCatching { getApplication<Application>().contentResolver.openOutputStream(to, "wt")!!.use { it.write(ListFile.write(all).toByteArray()) } }.isSuccess
            }
            notice = Notice(if (!done) "The copy couldn’t be saved there" else if (all.size == 1) "Copy saved with 1 title" else "Copy saved with ${all.size} titles")
        }
    }

    fun putAway() { if (bringing.share == null) bringing = Bringing() }

    fun bringFile() {
        val file = bringing.file ?: return
        bring(file) { repository.import(file.kept) { bringing = bringing.copy(share = it) } }
    }

    fun bringFrom(link: String) {
        val name = ListFile.member(link)
        if (name == null) bringing = Bringing(said = "That isn’t the link of an AniList profile", failed = true) else bring(null) { repository.import(name) }
    }

    private fun bring(file: Bringing.File?, take: suspend () -> Int) {
        if (bringing.share != null) return
        bringing = Bringing(file, 0f)
        viewModelScope.launch {
            bringing = try {
                val added = take()
                viewModelScope.launch { runCatching { repository.sync() } }
                Bringing(failed = added < 0, said = when (added) { -1 -> "AniList knows none of these titles"; 0 -> "Everything on it is in your list already"; 1 -> "1 title added"; else -> "$added titles added" })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Refused) {
                Bringing(file, said = if (e.code == 404) "No public AniList profile there" else "AniList is busy. Try again in a minute.", failed = true)
            } catch (e: Exception) {
                Bringing(file, said = "AniList can’t be reached. Check your connection.", failed = true)
            }
        }
    }

    fun remember(query: String) {
        val word = query.trim()
        if (word.length > 1) change { it.copy(searches = (listOf(word) + it.searches.filter { old -> !old.equals(word, true) }).take(8)) }
    }

    // Out of the app

    fun share(title: String, url: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, "$title\n$url")
        getApplication<Application>().startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(title: Title) = share(title.name, "https://anilist.co/${if (title.kind == Kind.Anime) "anime" else "manga"}/${title.id}")

    fun browse(url: String) {
        val tab = CustomTabsIntent.Builder().setShowTitle(true).setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(Tone.Ground.toArgb()).build()).build()
        tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { tab.launchUrl(getApplication<Application>(), Uri.parse(url)) }.onFailure { notice = Notice("No app to open this with") }
    }

    /** For services that have an app of their own, which opens instead of a browser. */
    fun launch(url: String) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(view) }.onFailure { browse(url) }
    }

    /** Whether pictures may be loaded, given the reader's data saver. */
    fun mayLoadPictures(saver: Boolean): Boolean = !saver || !(getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
}

/** A list on its way in: the [file] chosen, the [share] of it that is done while it is being taken over, and what came of it. */
@Immutable
data class Bringing(val file: File? = null, val share: Float? = null, val said: String? = null, val failed: Boolean = false) {
    @Immutable
    class File(val name: String, val size: Long, val kept: List<Kept>)
}

/** A list from the catalogue that grows as the reader scrolls. */
@Stable
class Finder(private val repository: Repository, private val scope: CoroutineScope) {
    val found = mutableStateListOf<Title>()
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    /** Whether an answer has come for the current wish. */
    var asked by mutableStateOf(false)
        private set
    private var wish: Wish? = null
    private var page = 0
    private var more = false
    private var job: Job? = null

    fun look(next: Wish, again: Boolean = false) {
        if (next == wish && !again) return
        wish = next
        page = 0
        more = true
        asked = false
        job?.cancel()
        loading = false
        load()
    }

    fun clear() {
        job?.cancel()
        wish = null
        loading = false
        failed = false
        asked = false
        found.clear()
    }

    fun load() {
        val now = wish ?: return
        if (loading || !more) return
        loading = true
        failed = false
        job = scope.launch {
            try {
                val (titles, next) = repository.aniList.search(now, page + 1)
                if (page == 0) found.clear()
                val had = found.mapTo(HashSet()) { it.id }
                found += titles.filter { it.id !in had }
                page++
                more = next
                asked = true
                loading = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                loading = false
            }
        }
    }
}
