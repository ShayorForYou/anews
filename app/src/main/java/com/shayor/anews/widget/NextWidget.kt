package com.shayor.anews.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.shayor.anews.AnewsApp
import com.shayor.anews.MainActivity
import com.shayor.anews.R
import com.shayor.anews.alerts.Schedule
import com.shayor.anews.alerts.work
import com.shayor.anews.data.Card
import com.shayor.anews.data.DAY
import com.shayor.anews.data.Deck
import com.shayor.anews.data.HOUR
import com.shayor.anews.data.Kind
import com.shayor.anews.data.dayOf
import com.shayor.anews.data.startOf
import com.shayor.anews.ui.dayName
import com.shayor.anews.ui.hourOf
import com.shayor.anews.ui.kit.Colours
import com.shayor.anews.ui.kit.Palette
import com.shayor.anews.ui.kit.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A card for each title on the list, which arrows turn like pages: a home screen keeps swipes to the side for itself. The countdown is
 * run by the system, so the widget is only made anew when a card is turned or something changes: an episode airs, a day begins, or the
 * list, the schedule or the colours are others.
 */
class NextWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = work(context, ::renew)

    override fun onReceive(context: Context, intent: Intent) {
        val by = intent.getIntExtra(STEP, 0)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        if (intent.action == TURN) work(context) { turn(it, id, by) } else super.onReceive(context, intent)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        if (Build.VERSION.SDK_INT < 31) work(context, ::renew) // later versions choose the right size by themselves
    }

    override fun onDeleted(context: Context, ids: IntArray) = places(context).edit { ids.forEach { remove("$it"); remove("$it at") } }

    override fun onDisabled(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(alarm(context))

    /** A card with its picture. */
    private class Face(val card: Card?, val cover: Bitmap?)

    /** What is on one widget at one moment. [old] is the card that leaves, if it was turned, [by] a step on or back. */
    private class Scene(val id: Int, val face: Face, val place: Int, val count: Int, val now: Long, val old: Face? = null, val by: Int = 0)

    private enum class Form(val layout: Int, val card: Int) {
        Small(R.layout.widget_small, R.layout.widget_card_small), Low(R.layout.widget_low, R.layout.widget_card_low), Wide(R.layout.widget_wide, R.layout.widget_card_wide)
    }

    /** Colours for day and night, and which of them hold: null leaves it to the system. */
    private class Look(val colours: Colours, val dark: Boolean, val auto: Boolean) {
        fun paint(views: RemoteViews, id: Int, method: String, pick: (Palette, Boolean) -> Color) {
            val night = pick(colours.night, true).toArgb()
            val day = pick(colours.day, false).toArgb()
            if (auto && Build.VERSION.SDK_INT >= 31) views.setColorInt(id, method, day, night) else views.setInt(id, method, if (dark) night else day)
        }

        @RequiresApi(31)
        fun tint(views: RemoteViews, id: Int, method: String, pick: (Palette, Boolean) -> Color) {
            val night = ColorStateList.valueOf(pick(colours.night, true).toArgb())
            val day = ColorStateList.valueOf(pick(colours.day, false).toArgb())
            views.setColorStateList(id, method, if (auto || !dark) day else night, if (auto || dark) night else day)
        }

        fun ink(views: RemoteViews, id: Int) = paint(views, id, "setTextColor") { of, _ -> of.ink }
        fun muted(views: RemoteViews, id: Int) = paint(views, id, "setTextColor") { of, _ -> of.muted }
        fun accent(views: RemoteViews, id: Int) = paint(views, id, "setTextColor") { _, night -> if (night) colours.glow else colours.text }
    }

    companion object {
        private val lock = Mutex()
        private const val TURN = "com.shayor.anews.TURN"
        private const val STEP = "step"
        /** How long a card takes to come in, as its animation says. */
        private const val SLIDE = 340L
        /** More cards than this are counted in figures. */
        private const val DOTS = 8

        /** Which card each widget is at, and since when. */
        private fun places(context: Context) = context.getSharedPreferences("widget", Context.MODE_PRIVATE)

        private fun ids(context: Context) = AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, NextWidget::class.java)) ?: IntArray(0)

        private fun alarm(context: Context) = PendingIntent.getBroadcast(
            context, 0, Intent(context, NextWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setData(Uri.parse("anews://widget")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(0)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Whether the home screen lets an app offer its widget. */
        fun canOffer(context: Context) = AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true
        fun offer(context: Context) { AppWidgetManager.getInstance(context)?.requestPinAppWidget(ComponentName(context, NextWidget::class.java), null, null) }

        /** Makes all widgets anew. Costs nothing while there are none. */
        suspend fun renew(app: AnewsApp) = renew(app, 0, 0)

        /** Turns to the card [by] steps on or back. When it has come in, the one that left is taken away. */
        private suspend fun turn(app: AnewsApp, id: Int, by: Int) {
            renew(app, id, by)
            val since = places(app).getLong("$id at", 0)
            delay(SLIDE + 160)
            if (places(app).getLong("$id at", 0) == since) renew(app, id, 0)
        }

        /** Makes the widgets anew, or only the one that is [turned], [by] a card on or back. */
        private suspend fun renew(app: AnewsApp, turned: Int, by: Int) = lock.withLock {
            val ids = ids(app).filter { turned == 0 || it == turned }
            if (ids.isEmpty()) return@withLock
            val now = System.currentTimeMillis()
            val prefs = app.prefs.now
            val week = withTimeoutOrNull(if (turned == 0) 1500 else 300) { app.repository.week.filterNotNull().first() }.orEmpty()
            val cards = Deck.of(app.repository.followsNow().values, week, now)
            val night = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val look = Look(Colours.find(prefs.colours, prefs.own), prefs.theme.isDark(night), prefs.theme == ThemeMode.Auto)
            val manager = AppWidgetManager.getInstance(app)
            val places = places(app)
            suspend fun face(place: Int) = cards.getOrNull(place).let { Face(it, cover(app, it?.title?.cover, prefs.saver)) }
            for (id in ids) {
                // Left alone for a while, it goes back to what comes first.
                val at = if (by != 0 || now - places.getLong("$id at", 0) < HOUR / 2) places.getInt("$id", 0) else null
                val from = Deck.step(cards, at, 0)
                val place = Deck.step(cards, at, by)
                if (by != 0) places.edit { putInt("$id", cards.getOrNull(place)?.id ?: 0); putLong("$id at", now) }
                val scene = Scene(id, face(place), place, cards.size, now, if (from != place) face(from) else null, by)
                manager.updateAppWidget(id, views(app, scene, look, manager.getAppWidgetOptions(id)))
                // The picture of the card behind this one is fetched already, so that it is there at the next touch.
                if (by != 0 && cards.size > 2) face(Deck.step(cards, scene.face.card?.id, by))
            }
            if (turned != 0) return@withLock
            // Made anew once an episode is out, and when the day is over.
            val tomorrow = startOf(LocalDate.now().plusDays(1))
            val at = minOf(tomorrow, cards.filter { it.at > now }.minOfOrNull { it.at } ?: tomorrow) + 1000
            val alarms = app.getSystemService(AlarmManager::class.java)
            if (Schedule.exact(app)) alarms.setExact(AlarmManager.RTC, at, alarm(app)) else alarms.set(AlarmManager.RTC, at, alarm(app))
        }

        private fun views(context: Context, scene: Scene, look: Look, options: Bundle): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31) return RemoteViews(
                mapOf(
                    SizeF(110f, 100f) to whole(context, scene, look, Form.Small, 0, null), SizeF(230f, 124f) to whole(context, scene, look, Form.Low, 84, null),
                    SizeF(230f, 190f) to whole(context, scene, look, Form.Wide, 104, null), SizeF(320f, 190f) to whole(context, scene, look, Form.Wide, 148, null),
                ),
            )
            // Upright, a widget is as wide as it is at least and as high as it is at most.
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 124)
            return when {
                width < 230 || height < 124 -> whole(context, scene, look, Form.Small, 0, width to height)
                height < 190 -> whole(context, scene, look, Form.Low, 84, 84 to height)
                else -> whole(context, scene, look, Form.Wide, 104, 104 to height)
            }
        }

        /** The card in its place, with the arrows over it. [cut] is the size of the picture where nothing else rounds its corners. */
        private fun whole(context: Context, scene: Scene, look: Look, form: Form, cover: Int, cut: Pair<Int, Int>?) = RemoteViews(context.packageName, form.layout).apply {
            look.paint(this, R.id.widget_ground, "setColorFilter") { of, _ -> of.card }
            setOnClickPendingIntent(android.R.id.background, open(context, scene.face.card))
            // A home screen reuses the views it has, so whatever can differ is set every time.
            removeAllViews(R.id.widget_slot)
            val face = card(context, scene.face, scene.now, look, form, cover, cut)
            addView(
                R.id.widget_slot,
                if (scene.old == null) face else RemoteViews(context.packageName, if (scene.by > 0) R.layout.widget_slide_next else R.layout.widget_slide_back).apply {
                    addView(R.id.widget_out, card(context, scene.old, scene.now, look, form, cover, cut))
                    look.paint(this, R.id.widget_sheet, "setColorFilter") { of, _ -> of.card }
                    addView(R.id.widget_new, face)
                },
            )
            setViewVisibility(R.id.widget_nav, if (scene.count > 1) View.VISIBLE else View.GONE)
            for ((view, by) in listOf(R.id.widget_back to -1, R.id.widget_next to 1)) {
                if (form == Form.Small) setInt(view, "setColorFilter", android.graphics.Color.WHITE) else look.paint(this, view, "setColorFilter") { of, _ -> of.ink }
                setOnClickPendingIntent(view, turn(context, scene.id, by))
            }
            if (form == Form.Small) return@apply
            if (Build.VERSION.SDK_INT >= 31) setViewLayoutMargin(R.id.widget_nav, RemoteViews.MARGIN_START, cover.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            removeAllViews(R.id.widget_dots)
            if (scene.count > DOTS) addView(R.id.widget_dots, RemoteViews(context.packageName, R.layout.widget_place).apply {
                setTextViewText(R.id.widget_place, "${scene.place + 1} of ${scene.count}")
                look.muted(this, R.id.widget_place)
            }) else repeat(scene.count) { one ->
                addView(R.id.widget_dots, RemoteViews(context.packageName, R.layout.widget_dot).apply {
                    look.paint(this, R.id.widget_dot, "setColorFilter") { of, night -> if (one != scene.place) lerp(of.card, of.muted, 0.45f) else if (night) look.colours.glow else look.colours.text }
                })
            }
        }

        private fun card(context: Context, face: Face, now: Long, look: Look, form: Form, cover: Int, cut: Pair<Int, Int>?) = RemoteViews(context.packageName, form.card).apply {
            val card = face.card
            val art = face.cover
            if (art != null) {
                val density = context.resources.displayMetrics.density
                setImageViewBitmap(R.id.widget_cover, if (cut == null) art else art.rounded((cut.first * density).roundToInt(), (cut.second * density).roundToInt(), 24 * density, form == Form.Small))
            } else if (form != Form.Small) setImageViewResource(R.id.widget_cover, R.drawable.mark_face)
            if (form != Form.Small && Build.VERSION.SDK_INT >= 31) setViewLayoutWidth(R.id.widget_cover, cover.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            if (form == Form.Small && art != null) {
                setTextColor(R.id.widget_title, android.graphics.Color.WHITE)
                setTextColor(R.id.widget_meta, 0xE6FFFFFF.toInt())
                for (id in intArrayOf(R.id.widget_count, R.id.widget_when)) setTextColor(id, look.colours.glow.toArgb())
            } else {
                if (form == Form.Small) setViewVisibility(R.id.widget_shade, View.GONE)
                look.ink(this, R.id.widget_title)
                look.muted(this, R.id.widget_meta)
                look.accent(this, R.id.widget_count)
                look.accent(this, R.id.widget_when)
            }
            words(context, card, now)
            if (form == Form.Wide) line(card, look)
        }

        /** How far the reader is, how much is out, and how much there will be. */
        private fun RemoteViews.line(card: Card?, look: Look) {
            for (id in intArrayOf(R.id.widget_line, R.id.widget_mine, R.id.widget_theirs)) setViewVisibility(id, if (card == null) View.GONE else View.VISIBLE)
            if (card == null) return
            setProgressBar(R.id.widget_line, card.length, card.done, false)
            setInt(R.id.widget_line, "setSecondaryProgress", card.out)
            setTextViewText(R.id.widget_mine, card.mine)
            setTextViewText(R.id.widget_theirs, card.theirs)
            look.muted(this, R.id.widget_mine)
            look.muted(this, R.id.widget_theirs)
            if (Build.VERSION.SDK_INT < 31) return
            look.tint(this, R.id.widget_line, "setProgressTintList") { _, night -> if (night) look.colours.glow else look.colours.text }
            look.tint(this, R.id.widget_line, "setSecondaryProgressTintList") { of, _ -> of.muted.copy(alpha = 0.55f) }
            look.tint(this, R.id.widget_line, "setProgressBackgroundTintList") { of, _ -> of.muted.copy(alpha = 0.22f) }
        }

        private fun RemoteViews.words(context: Context, card: Card?, now: Long) {
            val left = if (card == null || card.ready) 0 else card.at - now
            // Further off than a day, seconds mean nothing.
            val near = left in 1 until DAY
            setViewVisibility(R.id.widget_count, if (near) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_when, if (near) View.GONE else View.VISIBLE)
            if (card == null) {
                setTextViewText(R.id.widget_title, "Nothing scheduled")
                setTextViewText(R.id.widget_meta, context.getString(R.string.widget_name))
                setTextViewText(R.id.widget_when, "Find a show")
                return
            }
            setTextViewText(R.id.widget_title, card.title.name)
            val day = dayOf(card.at)
            setTextViewText(
                R.id.widget_meta,
                when {
                    card.ready -> (if (card.title.kind == Kind.Manga) "Ready to read" else "Ready to watch") + if (card.at > now) " · next ${short(day)}" else ""
                    near -> card.heading + ", ${dayName(day).lowercase()} ${hourOf(card.at)}"
                    else -> card.heading
                },
            )
            if (near) {
                setChronometerCountDown(R.id.widget_count, true)
                setChronometer(R.id.widget_count, SystemClock.elapsedRealtime() + left, "in %s", true)
            } else setTextViewText(R.id.widget_when, if (card.ready) card.heading else short(day) + " " + hourOf(card.at))
        }

        private fun short(day: LocalDate): String {
            val today = LocalDate.now()
            return if (day == today.plusDays(1)) "Tomorrow" else DateTimeFormatter.ofPattern(if (day < today.plusDays(7)) "EEEE" else "d MMM", Locale.US).format(day)
        }

        private fun turn(context: Context, id: Int, by: Int): PendingIntent {
            val intent = Intent(context, NextWidget::class.java).setAction(TURN).setData(Uri.parse("anews://widget/$id/$by")).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(STEP, by)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun intent(context: Context) = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).setAction(Intent.ACTION_VIEW)
        private fun address(card: Card?): Uri = Uri.parse(if (card == null) "anews://explore" else if (card.title.kind == Kind.Manga) "anews://chapter/${card.id}" else "anews://title/${card.id}")

        private fun open(context: Context, card: Card?): PendingIntent =
            PendingIntent.getActivity(context, 0, intent(context).setData(address(card)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private suspend fun cover(context: Context, url: String?, saver: Boolean): Bitmap? = if (url == null) null else withTimeoutOrNull(5000) {
            val request = ImageRequest.Builder(context).data(url).size(400, 566).allowHardware(false).networkCachePolicy(if (saver) CachePolicy.DISABLED else CachePolicy.ENABLED).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }

        /** Cut to a size, nearer to the top than to the foot, where the faces are, and with round corners, or only the left ones unless it is [whole]. */
        private fun Bitmap.rounded(width: Int, height: Int, radius: Float, whole: Boolean): Bitmap {
            val out = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val by = maxOf(out.width / this.width.toFloat(), out.height / this.height.toFloat())
            val place = Matrix().apply { setScale(by, by); postTranslate((out.width - this@rounded.width * by) / 2, (out.height - this@rounded.height * by) * 0.2f) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(this@rounded, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) } }
            Canvas(out).drawRoundRect(0f, 0f, out.width + if (whole) 0f else radius, out.height.toFloat(), radius, radius, paint)
            return out
        }
    }
}
