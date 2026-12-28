package com.shayor.anews.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.shayor.anews.ui.kit.Colours
import com.shayor.anews.ui.kit.Own
import com.shayor.anews.ui.kit.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Order(val label: String) { Changed("Recent"), Next("Next episode"), Behind("Most to catch up"), Name("Name"), Score("Score") }

@Immutable
data class Prefs(
    val welcomed: Boolean = false,
    val theme: ThemeMode = ThemeMode.Dark,
    /** Which colours, by their id, and those the reader has made. */
    val colours: String = Colours.Sunset.id,
    val own: List<Own> = emptyList(),
    val english: Boolean = true,
    /** Only what differs from the catalogue, so later versions can change the defaults for everyone else. */
    val switched: Map<String, Boolean> = emptyMap(),
    val searches: List<String> = emptyList(),
    val episodes: Boolean = true,
    /** Minutes between the broadcast in Japan and the alert, for readers whose service gets episodes later. */
    val wait: Int = 0,
    val chapters: Boolean = true,
    val news: Boolean = true,
    val sequels: Boolean = true,
    /** Hour of the daily summary, or -1 for none. */
    val digest: Int = -1,
    val quiet: Boolean = true,
    /** The hours between which alerts make no sound. */
    val quietFrom: Int = 23,
    val quietTo: Int = 7,
    /** Minutes between looks at the feeds while the app is closed. */
    val refresh: Int = 60,
    val saver: Boolean = false,
    val textScale: Float = 1f,
    val serif: Boolean = false,
    /** How the reader looks at their list. */
    val order: Order = Order.Changed,
    val grid: Boolean = true,
) {
    fun isOn(source: Source) = switched[source.id] ?: source.on
    val sources: List<Source> get() = Sources.all.filter(::isOn)
    fun isQuiet(hour: Int) = quiet && if (quietFrom <= quietTo) hour in quietFrom until quietTo else hour >= quietFrom || hour < quietTo
}

class PrefStore(context: Context) {
    private val file: SharedPreferences = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(file.getString("all", null)?.let { runCatching { read(it) }.getOrNull() } ?: Prefs())
    val flow: StateFlow<Prefs> = state
    val now: Prefs get() = state.value

    /** Whose turn it is on the stage of Home when the app is opened next. It is no setting, so nothing watches it. */
    var turn: Int
        get() = file.getInt("turn", 0)
        set(value) = file.edit().putInt("turn", value).apply()

    init {
        Naming.english = now.english
    }

    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(state.value)
        if (next == state.value) return
        state.value = next
        Naming.english = next.english
        file.edit().putString("all", write(next)).apply()
    }

    companion object {
        fun write(p: Prefs): String = JSONObject()
            .put("welcomed", p.welcomed).put("theme", p.theme.name).put("colours", p.colours).put("own", JSONArray(p.own.map { JSONObject().put("id", it.id).put("name", it.name).put("light", it.light).put("sea", it.sea).put("room", it.room) })).put("english", p.english).put("switched", JSONObject(p.switched)).put("searches", JSONArray(p.searches))
            .put("episodes", p.episodes).put("wait", p.wait).put("chapters", p.chapters).put("news", p.news).put("sequels", p.sequels).put("digest", p.digest).put("quiet", p.quiet).put("quietFrom", p.quietFrom).put("quietTo", p.quietTo)
            .put("refresh", p.refresh).put("saver", p.saver).put("textScale", p.textScale.toDouble()).put("serif", p.serif).put("order", p.order.name).put("grid", p.grid).toString()

        fun read(text: String): Prefs {
            val json = JSONObject(text)
            val base = Prefs()
            return Prefs(
                welcomed = json.optBoolean("welcomed"), theme = ThemeMode.entries.find { it.name == json.optString("theme") } ?: base.theme, 
                // Lantern went by another name at first.
                colours = json.optString("colours", base.colours).let { if (it == "Stack") Colours.Lantern.id else it },
                own = json.optJSONArray("own")?.let { all -> (0 until all.length()).map { all.getJSONObject(it) }.map { Own(it.getString("id"), it.getString("name"), it.getInt("light"), it.getInt("sea"), it.getInt("room")) } } ?: base.own,
                english = json.optBoolean("english", base.english),
                switched = json.optJSONObject("switched")?.let { o -> o.keys().asSequence().associateWith { o.getBoolean(it) } } ?: base.switched, searches = json.optJSONArray("searches").strings(),
                episodes = json.optBoolean("episodes", base.episodes), wait = json.optInt("wait", base.wait), chapters = json.optBoolean("chapters", base.chapters), news = json.optBoolean("news", base.news),
                sequels = json.optBoolean("sequels", base.sequels), digest = json.optInt("digest", base.digest), quiet = json.optBoolean("quiet", base.quiet), quietFrom = json.optInt("quietFrom", base.quietFrom), quietTo = json.optInt("quietTo", base.quietTo), refresh = json.optInt("refresh", base.refresh),
                saver = json.optBoolean("saver", base.saver), textScale = json.optDouble("textScale", 1.0).toFloat(), serif = json.optBoolean("serif", base.serif),
                order = Order.entries.find { it.name == json.optString("order") } ?: base.order, grid = json.optBoolean("grid", base.grid),
            )
        }
    }
}
