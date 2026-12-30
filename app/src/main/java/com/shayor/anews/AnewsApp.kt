package com.shayor.anews

import com.shayor.anews.ui.kit.Type
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.TextMeasurer
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.shayor.anews.alerts.Alerts
import com.shayor.anews.alerts.Schedule
import com.shayor.anews.data.PrefStore
import com.shayor.anews.data.Repository
import com.shayor.anews.data.Updates
import com.shayor.anews.widget.NextWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class AnewsApp : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var prefs: PrefStore private set
    lateinit var repository: Repository private set
    lateinit var alerts: Alerts private set
    lateinit var updates: Updates private set

    override fun onCreate() {
        super.onCreate()
        // Loading the typefaces takes longer than anything else on the first screen, so it begins at once and beside the rest.
        scope.launch {
            val measurer = TextMeasurer(createFontFamilyResolver(this@AnewsApp), Density(this@AnewsApp), LayoutDirection.Ltr, 0)
            for (style in listOf(Type.Head, Type.Title, Type.Label, Type.Meta, Type.Kana)) measurer.measure("Ag 0 つ続アニ", style)
        }
        prefs = PrefStore(this)
        repository = Repository(this, prefs, scope)
        updates = Updates(this, repository.http)
        alerts = Alerts(this, prefs, repository)
        repository.onFresh = alerts::news
        repository.onEvent = alerts::event
        // The alarm always stands at the next episode, whatever changed it.
        scope.launch {
            combine(repository.follows.filterNotNull(), prefs.flow) { follows, p -> Schedule.next(follows.values, p, System.currentTimeMillis()) }.distinctUntilChanged()
                .collect { Schedule.episode(this@AnewsApp, repository.followsNow().values, prefs.now) }
        }
        // The widget follows the list, the schedule, and the looks of the app.
        scope.launch {
            combine(repository.follows.filterNotNull(), repository.week, prefs.flow) { follows, week, p -> listOf(follows, week, p.theme, p.colours, p.own, p.english, p.saver) }.distinctUntilChanged()
                .collectLatest { delay(700); NextWidget.renew(this@AnewsApp) }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        // Pictures have a disk cache of their own, so they shouldn't also fill the one for feeds.
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { repository.http.newBuilder().cache(null).build() })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("pictures")).maxSizeBytes(200L * 1024 * 1024).build() }
        .build()
}
