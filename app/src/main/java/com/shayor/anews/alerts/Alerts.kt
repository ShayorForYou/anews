package com.shayor.anews.alerts

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.shayor.anews.MainActivity
import com.shayor.anews.R
import com.shayor.anews.data.Clusters
import com.shayor.anews.data.DAY
import com.shayor.anews.data.Event
import com.shayor.anews.data.Follow
import com.shayor.anews.data.HOUR
import com.shayor.anews.data.MINUTE
import com.shayor.anews.data.Match
import com.shayor.anews.data.PrefStore
import com.shayor.anews.data.Repository
import com.shayor.anews.data.Shelf
import com.shayor.anews.data.Story
import com.shayor.anews.data.Title
import com.shayor.anews.data.dayOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.Calendar

/** Decides what deserves an interruption. Everything is told once, and as a banner instead while the app is open. */
class Alerts(private val context: Context, private val prefs: PrefStore, private val repository: Repository) {
    private val manager = NotificationManagerCompat.from(context)
    private val lock = Mutex()

    /** Whether the app is on screen. */
    @Volatile var visible = false

    private val banners = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val banner: SharedFlow<Event> = banners

    init {
        fun channel(id: String, name: String, about: String, weight: Int) = NotificationChannel(id, name, weight).apply { description = about }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                channel(EPISODES, "New episodes", "When an episode of something you follow airs", NotificationManager.IMPORTANCE_HIGH),
                channel(CHAPTERS, "New chapters", "When a chapter of something you follow comes out", NotificationManager.IMPORTANCE_HIGH),
                channel(NEWS, "News about what you follow", "Stories that mention a title you follow, and announced sequels", NotificationManager.IMPORTANCE_DEFAULT),
                channel(DIGEST, "Daily summary", "Today's episodes and the top stories, once a day", NotificationManager.IMPORTANCE_DEFAULT),
                channel(QUIET, "During quiet hours", "Alerts at night, without sound", NotificationManager.IMPORTANCE_LOW),
            ),
        )
    }

    /** Episodes that have aired since the last look. Works without a connection, from the times noted earlier. */
    suspend fun episodes() = lock.withLock {
        val p = prefs.now
        val now = System.currentTimeMillis()
        val due = repository.followsNow().values.flatMap { follow -> due(follow, now, p.wait).map { follow to it } }
        if (due.isEmpty()) return@withLock
        // Broadcasts get moved, so the time is checked once more before anyone is told.
        withTimeoutOrNull(6000) { runCatching { repository.sync(due.mapTo(HashSet()) { it.first.id }) } }
        for ((follow, slot) in due) {
            val (episode, at) = slot
            val latest = repository.followsNow()[follow.id] ?: continue
            if (latest.title.nextEpisode == episode && latest.title.nextAt > now) continue
            if (p.episodes && follow.tells) tell(
                Event(
                    "ep:${follow.id}:$episode", Event.Sort.Episode, follow.id, follow.title.name,
                    "Episode $episode is out" + if (follow.title.episodes == episode) ", and it’s the last one" else "", follow.title.cover, null, at + p.wait * MINUTE,
                ),
            )
            if (latest.owed == episode) repository.settle(follow.id)
        }
    }

    /** Stories that weren't on the phone before. */
    suspend fun news(fresh: List<Story>) = lock.withLock {
        if (!prefs.now.news) return@withLock
        val now = System.currentTimeMillis()
        val follows = repository.followsNow().values.filter { it.news }.map { it to Match.names(it.title) }
        val told = repository.events.value.filter { it.sort == Event.Sort.News && now - it.time < 4 * DAY }.toMutableList()
        fresh.sortedByDescending { it.time }.asSequence()
            .mapNotNull { story -> follows.firstOrNull { (follow, names) -> story.time > follow.added && now - story.time < 10 * HOUR && Match.mentions(story.title, names) }?.let { story to it.first } }
            .filter { (story, follow) -> told.none { it.titleId == follow.id && Clusters.alike(it.text, story.title) } }
            .distinctBy { it.second.id }.take(3).toList()
            .forEach { (story, follow) ->
                val event = Event("news:${story.id}", Event.Sort.News, follow.id, follow.title.name, story.title, story.image ?: follow.title.cover, story.url, story.time)
                told += event
                tell(event)
            }
    }

    /** A new chapter or an announced sequel. */
    suspend fun event(event: Event) {
        val p = prefs.now
        val follow = repository.followsNow()[event.titleId]
        if (event.sort == Event.Sort.Chapter && (!p.chapters || follow?.tells == false) || event.sort == Event.Sort.Announcement && !p.sequels) return
        tell(event)
    }

    private suspend fun tell(event: Event) {
        if (!repository.tell(event)) return
        if (visible) banners.emit(event) else post(event)
    }

    suspend fun digest() {
        val now = System.currentTimeMillis()
        val follows = repository.followsNow()
        val today = LocalDate.now()
        val mine = follows.values.filter { it.shelf != Shelf.Paused && it.title.nextAt > 0 && dayOf(it.title.nextAt) == today }.sortedBy { it.title.nextAt }
        val top = withTimeoutOrNull(4000) { repository.edition.filterNotNull().first() }?.top.orEmpty().filter { now - it.newest < DAY }.take(4)
        val lines = mine.take(4).map { "${it.title.name} · Episode ${it.title.nextEpisode}" } + top.map { it.lead.title }
        if (lines.isEmpty() || visible) return
        val heading = if (mine.isEmpty()) "Today in anime" else if (mine.size == 1) "1 episode today" else "${mine.size} episodes today"
        show(
            DIGEST.hashCode(),
            NotificationCompat.Builder(context, DIGEST).setContentTitle(heading).setContentText(lines[0])
                .setStyle(NotificationCompat.InboxStyle().also { style -> lines.forEach(style::addLine) }).setContentIntent(open("home", 1)),
        )
    }

    /** An alert to try. It is not noted anywhere, and has nothing to tick off. */
    suspend fun rehearse(title: Title) = post(
        Event("try:${title.id}:", Event.Sort.Episode, title.id, title.name, if (title.nextEpisode > 0) "Episode ${title.nextEpisode} is out" else "A new episode is out", title.cover, null, System.currentTimeMillis()),
    )

    private suspend fun post(event: Event) {
        val wanted = when (event.sort) {
            Event.Sort.Episode -> EPISODES
            Event.Sort.Chapter -> CHAPTERS
            else -> NEWS
        }
        val channel = if (prefs.now.isQuiet(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))) QUIET else wanted
        val picture = if (prefs.now.saver) null else picture(event.image, event.sort == Event.Sort.News)
        val id = event.key.hashCode()
        val target = if (event.sort == Event.Sort.News) "story/${event.key.removePrefix("news:")}" else "title/${event.titleId}"
        val builder = NotificationCompat.Builder(context, channel).setContentTitle(event.heading).setContentText(event.text).setLargeIcon(picture)
            .setWhen(event.time).setShowWhen(true).setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(if (channel == NEWS || channel == QUIET) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open(target, id))
        if (event.sort == Event.Sort.News && picture != null) builder.setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?).setSummaryText(event.text))
        else builder.setStyle(NotificationCompat.BigTextStyle().bigText(event.text))
        val number = event.key.substringAfterLast(':').toFloatOrNull()?.toInt()
        if (number != null && (event.sort == Event.Sort.Episode || event.sort == Event.Sort.Chapter)) {
            val mark = Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.DONE).setData(Uri.parse("anews://done/$id"))
                .putExtra(ActionReceiver.TITLE, event.titleId).putExtra(ActionReceiver.NUMBER, number).putExtra(ActionReceiver.NOTE, id)
            builder.addAction(0, if (event.sort == Event.Sort.Episode) "Mark as watched" else "Mark as read", PendingIntent.getBroadcast(context, id, mark, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        show(id, builder)
    }

    fun clear(id: Int) = manager.cancel(id)

    @SuppressLint("MissingPermission") // checked by areNotificationsEnabled
    private fun show(id: Int, builder: NotificationCompat.Builder) {
        if (!manager.areNotificationsEnabled()) return
        manager.notify(id, builder.setSmallIcon(R.drawable.ic_stat).setColor(0xFFB32B80.toInt()).setAutoCancel(true).build())
    }

    private fun open(address: String, code: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).setAction(Intent.ACTION_VIEW).setData(Uri.parse("anews://$address"))
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private suspend fun picture(url: String?, wide: Boolean): Bitmap? = if (url == null) null else withTimeoutOrNull(5000) {
        val request = ImageRequest.Builder(context).data(url).size(if (wide) 1000 else 320, if (wide) 500 else 460).allowHardware(false).build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    companion object {
        const val EPISODES = "episodes"
        const val CHAPTERS = "chapters"
        const val NEWS = "news"
        const val DIGEST = "digest"
        const val QUIET = "quiet"

        /** Episodes whose alert is due. The system may wake the app a moment early. */
        fun due(follow: Follow, now: Long, wait: Int) = follow.slots.filter { (_, at) -> at + wait * MINUTE <= now + 5_000 && now - at < 2 * DAY }
    }
}
