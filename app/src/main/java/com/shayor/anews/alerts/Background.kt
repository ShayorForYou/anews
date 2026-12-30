package com.shayor.anews.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shayor.anews.AnewsApp
import com.shayor.anews.data.Follow
import com.shayor.anews.data.MINUTE
import com.shayor.anews.data.Prefs
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import com.shayor.anews.widget.NextWidget
import java.util.concurrent.TimeUnit

private val Context.app get() = applicationContext as AnewsApp

/** Looks at the feeds, the schedule and the chapters now and then while the app is closed. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.alerts.episodes() // before the refresh, which moves on to the episodes after them
        val reached = app.repository.refresh(force = true) >= 0
        Schedule.episode(app, app.repository.followsNow().values, app.prefs.now)
        return if (!reached && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

class DigestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        app.repository.refresh()
        app.alerts.digest()
        Schedule.digest(applicationContext, app.prefs.now, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

object Schedule {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun apply(context: Context, prefs: Prefs) {
        val work = PeriodicWorkRequestBuilder<RefreshWorker>(prefs.refresh.toLong().coerceAtLeast(15), TimeUnit.MINUTES).setInitialDelay(15, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.UPDATE, work)
        digest(context, prefs, ExistingWorkPolicy.REPLACE)
    }

    fun digest(context: Context, prefs: Prefs, policy: ExistingWorkPolicy) {
        val manager = WorkManager.getInstance(context)
        if (prefs.digest < 0) {
            manager.cancelUniqueWork("digest")
            return
        }
        manager.enqueueUniqueWork("digest", policy, OneTimeWorkRequestBuilder<DigestWorker>().setInitialDelay(wait(LocalDateTime.now(), prefs.digest)).setConstraints(online).build())
    }

    /** Measured in the [zone], since a night in which the clocks change is an hour longer or shorter. */
    fun wait(now: LocalDateTime, hour: Int, zone: ZoneId = ZoneId.systemDefault()): Duration {
        val today = now.toLocalDate().atTime(hour, 0)
        return Duration.between(now.atZone(zone), (if (today.isAfter(now)) today else today.plusDays(1)).atZone(zone))
    }

    /** The moment of the next alert, or null if nothing is coming. */
    fun next(follows: Collection<Follow>, prefs: Prefs, now: Long): Long? =
        if (!prefs.episodes) null else follows.asSequence().filter { it.tells }.flatMap { it.slots }.map { it.second + prefs.wait * MINUTE }.filter { it > now }.minOrNull()

    /** One alarm at a time, for the next episode. Whoever hears it sets the one after. */
    fun episode(context: Context, follows: Collection<Follow>, prefs: Prefs) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, EpisodeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val at = next(follows, prefs, System.currentTimeMillis())
        when {
            at == null -> alarms.cancel(intent)
            exact(context) -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    /** Whether the system lets alerts arrive on the minute. */
    fun exact(context: Context) = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
}

/** Runs [work] while the system keeps the app awake for a broadcast. */
internal fun BroadcastReceiver.work(context: Context, work: suspend (AnewsApp) -> Unit) {
    val result = goAsync()
    context.app.scope.launch {
        try {
            work(context.app)
        } finally {
            result.finish()
        }
    }
}

/** The time of an episode has come. */
class EpisodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = work(context) { app ->
        app.alerts.episodes()
        Schedule.episode(app, app.repository.followsNow().values, app.prefs.now)
    }
}

/** Alarms don't survive a restart, an update, or a change of the clock or of the right to set them. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = work(context) { app ->
        Schedule.episode(app, app.repository.followsNow().values, app.prefs.now)
        // The summary waits for a length of time, which leads to another hour once the clock or the time zone is a different one.
        if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) Schedule.digest(app, app.prefs.now, ExistingWorkPolicy.REPLACE)
        NextWidget.renew(app)
    }
}

/** The buttons on notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DONE) return
        val number = intent.getIntExtra(NUMBER, 0)
        work(context) { app ->
            app.repository.change(intent.getIntExtra(TITLE, 0)) { if (number > it.progress) it.reached(number) else it }
            app.alerts.clear(intent.getIntExtra(NOTE, 0))
        }
    }

    companion object {
        const val DONE = "com.shayor.anews.DONE"
        const val TITLE = "title"
        const val NUMBER = "number"
        const val NOTE = "note"
    }
}
